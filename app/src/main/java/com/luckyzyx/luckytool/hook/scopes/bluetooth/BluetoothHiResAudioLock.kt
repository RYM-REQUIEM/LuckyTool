package com.luckyzyx.luckytool.hook.scopes.bluetooth

import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothCodecStatus
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * Automatically locks Bluetooth A2DP codec, sample rate (up to 192 kHz), bit depth (up to 32-bit),
 * and bitrate (LHDC V5 1000 kbps / LDAC 990 kbps, etc.) whenever headphones connect or when the
 * Bluetooth stack drops back to default priority (e.g. after HFP/SCO calls).
 *
 * Respects explicit manual overrides made in Developer Options (CODEC_PRIORITY_HIGHEST) until the
 * device disconnects and reconnects.
 */
object BluetoothHiResAudioLock : YukiBaseHooker() {

    private const val TAG = "BluetoothHiResLock"
    private const val A2DP_SERVICE_CLASS = "com.android.bluetooth.a2dp.A2dpService"

    private const val CODEC_LDAC = 4
    private const val CODEC_LHDC_V3 = 9
    private const val CODEC_LHDC_V5 = 19

    // Verified from ColorOS 17 Settings.apk BluetoothLhdcAudioQualityPreferenceController:
    // MAGIC_NUMBER = 32768 (0x8000), index 0..4 -> +5, +6, +7, +8, +9
    private const val LHDC_BITRATE_STABLE = 32773L   // 0x8005 -> INDEX_0: 400 kbps (Connection)
    private const val LHDC_BITRATE_HIGH = 32774L     // 0x8006 -> INDEX_1: 500–560 kbps (Balanced)
    private const val LHDC_BITRATE_QUALITY = 32775L  // 0x8007 -> INDEX_2: 900–1000 kbps (Quality)
    private const val LHDC_BITRATE_MAX = 32776L      // 0x8008 -> INDEX_3: Max LHDC V5 (1000+ kbps)
    private const val LHDC_BITRATE_ABR = 32777L      // 0x8009 -> INDEX_4: Adaptive (ABR)

    private const val LDAC_BITRATE_MAX = 1000L       // 990 kbps (Quality)
    private const val LDAC_BITRATE_HIGH = 1001L      // 660 kbps (Balanced)
    private const val LDAC_BITRATE_STABLE = 1002L    // 330 kbps (Connection)
    private const val LDAC_BITRATE_ABR = 1003L       // Adaptive (ABR)

    private val RATE_ORDER = intArrayOf(
        BluetoothCodecConfig.SAMPLE_RATE_192000, // 0x20
        BluetoothCodecConfig.SAMPLE_RATE_176400, // 0x10
        BluetoothCodecConfig.SAMPLE_RATE_96000,  // 0x08
        BluetoothCodecConfig.SAMPLE_RATE_88200,  // 0x04
        BluetoothCodecConfig.SAMPLE_RATE_48000,  // 0x02
        BluetoothCodecConfig.SAMPLE_RATE_44100,  // 0x01
    )

    private val BITS_ORDER = intArrayOf(
        BluetoothCodecConfig.BITS_PER_SAMPLE_32, // 0x04
        BluetoothCodecConfig.BITS_PER_SAMPLE_24, // 0x02
        BluetoothCodecConfig.BITS_PER_SAMPLE_16, // 0x01
    )

    private data class DeviceSession(
        var appliedCount: Int = 0,
        var lastApplyAtMs: Long = 0L,
        var lockedOnce: Boolean = false,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessions = ConcurrentHashMap<String, DeviceSession>()
    private val pendingTasks = ConcurrentHashMap<String, Runnable>()

    @Volatile
    private var getCodecStatusMethod: Method? = null
    @Volatile
    private var setCodecConfigPrefMethod: Method? = null
    @Volatile
    private var getConnectionStateMethod: Method? = null

    override fun onHook() {
        val serviceCls = A2DP_SERVICE_CLASS.toClassOrNull() ?: return

        getCodecStatusMethod = runCatching {
            serviceCls.getDeclaredMethod("getCodecStatus", BluetoothDevice::class.java)
                .apply { isAccessible = true }
        }.getOrNull()
        setCodecConfigPrefMethod = runCatching {
            serviceCls.getDeclaredMethod(
                "setCodecConfigPreference",
                BluetoothDevice::class.java,
                BluetoothCodecConfig::class.java
            ).apply { isAccessible = true }
        }.getOrNull()
        getConnectionStateMethod = runCatching {
            serviceCls.getDeclaredMethod("getConnectionState", BluetoothDevice::class.java)
                .apply { isAccessible = true }
        }.getOrNull()

        if (getCodecStatusMethod == null || setCodecConfigPrefMethod == null) {
            YLog.warn("$TAG: A2dpService codec methods not found, skipping")
            return
        }

        // Hook codec updates (fires on connect negotiation and codec switches)
        serviceCls.resolve().firstMethodOrNull {
            name = "codecConfigUpdated"
            parameters(BluetoothDevice::class, BluetoothCodecStatus::class, Boolean::class)
        }?.hook {
            after {
                val device = args[0] as? BluetoothDevice ?: return@after
                val status = args[1] as? BluetoothCodecStatus ?: return@after
                onCodecUpdated(instance, device, status)
            }
        }

        // Reset per-device session on disconnect so next reconnect always applies cleanly
        serviceCls.resolve().method {
            name = "handleConnectionStateChanged"
        }.forEach { method ->
            method.hook {
                after {
                    val device = args.firstOrNull { it is BluetoothDevice } as? BluetoothDevice ?: return@after
                    val intArgs = args.filterIsInstance<Int>()
                    val newState = intArgs.lastOrNull() ?: return@after
                    if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        clearDevice(device.address)
                    }
                }
            }
        }
    }

    private fun clearDevice(address: String?) {
        if (address.isNullOrEmpty()) return
        pendingTasks.remove(address)?.let { mainHandler.removeCallbacks(it) }
        sessions.remove(address)
    }

    private fun onCodecUpdated(service: Any, device: BluetoothDevice, status: BluetoothCodecStatus) {
        val prefs = preferences(ModulePrefs)
        if (!prefs.getBoolean("bt_hires_lock_enabled", false)) return

        val address = device.address ?: return
        val current = status.codecConfig ?: return
        val selectableList = status.codecsSelectableCapabilities
        if (selectableList.isEmpty()) return

        val keepLocked = prefs.getBoolean("bt_hires_keep_locked", true)
        val session = sessions.computeIfAbsent(address) { DeviceSession() }

        val desired = buildDesiredConfig(current, selectableList, prefs) ?: return
        if (matchesDesired(current, desired)) {
            session.lockedOnce = true
            return
        }

        // If we already locked this device during this session:
        // - If user manually changed codec in Developer Options (CODEC_PRIORITY_HIGHEST), respect it.
        // - If stack reset priority back to default (e.g. post-call SCO -> A2DP), re-apply when keepLocked is on.
        if (session.lockedOnce) {
            if (!keepLocked) return
            if (current.codecPriority >= BluetoothCodecConfig.CODEC_PRIORITY_HIGHEST) return
        }

        val now = System.currentTimeMillis()
        if (session.appliedCount >= 4 && now - session.lastApplyAtMs < 15_000L) return

        // Debounce so initial A2DP / Oplus optional codec negotiation completes first
        pendingTasks.remove(address)?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingTasks.remove(address)
            applyPreference(service, device, address)
        }
        pendingTasks[address] = task
        mainHandler.postDelayed(task, 750L)
    }

    private fun applyPreference(service: Any, device: BluetoothDevice, address: String) {
        runCatching {
            val prefs = preferences(ModulePrefs)
            if (!prefs.getBoolean("bt_hires_lock_enabled", false)) return

            val state = getConnectionStateMethod?.invoke(service, device) as? Int
            if (state != null && state != BluetoothProfile.STATE_CONNECTED) return

            val liveStatus = getCodecStatusMethod?.invoke(service, device) as? BluetoothCodecStatus ?: return
            val current = liveStatus.codecConfig ?: return
            val selectableList = liveStatus.codecsSelectableCapabilities
            if (selectableList.isEmpty()) return

            val desired = buildDesiredConfig(current, selectableList, prefs) ?: return
            if (matchesDesired(current, desired)) {
                sessions.computeIfAbsent(address) { DeviceSession() }.lockedOnce = true
                return
            }

            val session = sessions.computeIfAbsent(address) { DeviceSession() }
            val now = System.currentTimeMillis()
            if (now - session.lastApplyAtMs < 2_000L) return

            if (!liveStatus.isCodecConfigSelectable(desired)) {
                YLog.warn("$TAG: computed config not selectable for $address -> $desired")
                return
            }

            session.appliedCount += 1
            session.lastApplyAtMs = now
            session.lockedOnce = true

            YLog.info(
                "$TAG: Applying Hi-Res A2DP config to $address: " +
                    "codec=${desired.codecType} rate=0x${desired.sampleRate.toString(16)} " +
                    "bits=0x${desired.bitsPerSample.toString(16)} spec1=${desired.codecSpecific1}"
            )
            setCodecConfigPrefMethod?.invoke(service, device, desired)
        }.onFailure {
            YLog.warn("$TAG: failed to apply codec preference -> $it")
        }
    }

    private fun buildDesiredConfig(
        current: BluetoothCodecConfig,
        selectableList: List<BluetoothCodecConfig>,
        prefs: com.highcapable.yukihookapi.hook.xposed.prefs.YukiHookPrefsBridge,
    ): BluetoothCodecConfig? {
        val prefCodec = prefs.getString("bt_hires_codec_type", "-1").toIntOrNull() ?: -1
        val targetSelectable = if (prefCodec >= 0) {
            selectableList.firstOrNull { it.codecType == prefCodec }
                ?: selectableList.firstOrNull { it.codecType == current.codecType }
        } else {
            selectableList.firstOrNull { it.codecType == current.codecType }
        } ?: return null

        val targetCodecType = targetSelectable.codecType
        val sameCodec = targetCodecType == current.codecType

        // Sample rate selection with graceful fallback to highest supported rate <= target
        val prefRate = prefs.getString("bt_hires_sample_rate", "192000")
        val targetSampleRate = resolveSampleRate(prefRate, targetSelectable.sampleRate, current.sampleRate)

        // Bits per sample selection with graceful fallback
        val prefBits = prefs.getString("bt_hires_bits_per_sample", "0")
        val targetBits = resolveBitsPerSample(prefBits, targetSelectable.bitsPerSample, current.bitsPerSample)

        // Channel mode: prefer stereo if supported
        val targetChannelMode = when {
            (targetSelectable.channelMode and BluetoothCodecConfig.CHANNEL_MODE_STEREO) != 0 ->
                BluetoothCodecConfig.CHANNEL_MODE_STEREO
            current.channelMode != BluetoothCodecConfig.CHANNEL_MODE_NONE &&
                (targetSelectable.channelMode and current.channelMode) != 0 ->
                current.channelMode
            else -> targetSelectable.channelMode
        }

        // Codec-specific bitrate parameter (LHDC V5 / LHDC V3 / LDAC)
        val prefBitrate = prefs.getString("bt_hires_bitrate_mode", "max")
        val targetSpec1 = resolveCodecSpecific1(targetCodecType, prefBitrate, current, sameCodec)
        val targetSpec2 = if (sameCodec) current.codecSpecific2 else targetSelectable.codecSpecific2
        val targetSpec3 = if (sameCodec) current.codecSpecific3 else targetSelectable.codecSpecific3
        val targetSpec4 = if (sameCodec) current.codecSpecific4 else targetSelectable.codecSpecific4

        val builder = BluetoothCodecConfig.Builder()
            .setCodecType(targetCodecType)
            .setCodecPriority(BluetoothCodecConfig.CODEC_PRIORITY_HIGHEST)
            .setSampleRate(targetSampleRate)
            .setBitsPerSample(targetBits)
            .setChannelMode(targetChannelMode)
            .setCodecSpecific1(targetSpec1)
            .setCodecSpecific2(targetSpec2)
            .setCodecSpecific3(targetSpec3)
            .setCodecSpecific4(targetSpec4)

        if (Build.VERSION.SDK_INT >= 35) {
            runCatching {
                targetSelectable.extendedCodecType?.let { builder.setExtendedCodecType(it) }
            }
        }
        return builder.build()
    }

    private fun resolveSampleRate(pref: String, supportedMask: Int, fallback: Int): Int {
        val desiredBit = when (pref) {
            "192000" -> BluetoothCodecConfig.SAMPLE_RATE_192000
            "176400" -> BluetoothCodecConfig.SAMPLE_RATE_176400
            "96000" -> BluetoothCodecConfig.SAMPLE_RATE_96000
            "88200" -> BluetoothCodecConfig.SAMPLE_RATE_88200
            "48000" -> BluetoothCodecConfig.SAMPLE_RATE_48000
            "44100" -> BluetoothCodecConfig.SAMPLE_RATE_44100
            else -> 0 // "0" -> auto max
        }
        if (desiredBit != 0 && (supportedMask and desiredBit) != 0) return desiredBit

        // Pick highest supported rate <= desired (or overall max when desiredBit == 0)
        val startIdx = if (desiredBit == 0) 0 else RATE_ORDER.indexOf(desiredBit).coerceAtLeast(0)
        for (i in startIdx until RATE_ORDER.size) {
            if ((supportedMask and RATE_ORDER[i]) != 0) return RATE_ORDER[i]
        }
        for (rate in RATE_ORDER) {
            if ((supportedMask and rate) != 0) return rate
        }
        return fallback
    }

    private fun resolveBitsPerSample(pref: String, supportedMask: Int, fallback: Int): Int {
        val desiredBit = when (pref) {
            "32" -> BluetoothCodecConfig.BITS_PER_SAMPLE_32
            "24" -> BluetoothCodecConfig.BITS_PER_SAMPLE_24
            "16" -> BluetoothCodecConfig.BITS_PER_SAMPLE_16
            else -> 0 // "0" -> auto max
        }
        if (desiredBit != 0 && (supportedMask and desiredBit) != 0) return desiredBit

        val startIdx = if (desiredBit == 0) 0 else BITS_ORDER.indexOf(desiredBit).coerceAtLeast(0)
        for (i in startIdx until BITS_ORDER.size) {
            if ((supportedMask and BITS_ORDER[i]) != 0) return BITS_ORDER[i]
        }
        for (bits in BITS_ORDER) {
            if ((supportedMask and bits) != 0) return bits
        }
        return fallback
    }

    private fun resolveCodecSpecific1(
        codecType: Int,
        bitrateMode: String,
        current: BluetoothCodecConfig,
        sameCodec: Boolean,
    ): Long {
        if (bitrateMode == "0") {
            return if (sameCodec) current.codecSpecific1 else 0L
        }
        return when (codecType) {
            CODEC_LHDC_V5, CODEC_LHDC_V3 -> when (bitrateMode) {
                "max" -> LHDC_BITRATE_MAX
                "quality" -> LHDC_BITRATE_QUALITY
                "high" -> LHDC_BITRATE_HIGH
                "stable" -> LHDC_BITRATE_STABLE
                "abr" -> LHDC_BITRATE_ABR
                else -> if (sameCodec) current.codecSpecific1 else 0L
            }
            CODEC_LDAC -> when (bitrateMode) {
                "max", "quality" -> LDAC_BITRATE_MAX
                "high" -> LDAC_BITRATE_HIGH
                "stable" -> LDAC_BITRATE_STABLE
                "abr" -> LDAC_BITRATE_ABR
                else -> if (sameCodec) current.codecSpecific1 else 0L
            }
            else -> if (sameCodec) current.codecSpecific1 else 0L
        }
    }

    private fun matchesDesired(current: BluetoothCodecConfig, desired: BluetoothCodecConfig): Boolean {
        if (current.codecType != desired.codecType) return false
        if (current.sampleRate != desired.sampleRate) return false
        if (current.bitsPerSample != desired.bitsPerSample) return false
        if (current.channelMode != desired.channelMode) return false
        if (desired.codecSpecific1 != 0L && current.codecSpecific1 != desired.codecSpecific1) return false
        return true
    }
}
