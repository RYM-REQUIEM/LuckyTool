package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import android.widget.TextView
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import java.io.File
import kotlin.math.roundToInt

/**
 * Displays compact hardware metrics (CPU / battery temperature and optionally free RAM)
 * next to the StatusBar clock (`StatClock`).
 */
object HardwareIndicator : YukiBaseHooker() {

    private const val STAT_CLOCK_MODERN = "com.oplus.systemui.statusbar.widget.StatClock"
    private const val STAT_CLOCK_LEGACY = "com.oplusos.systemui.statusbar.widget.StatClock"
    private const val SAMPLE_INTERVAL_MS = 2_500L

    @Volatile
    private var lastSampleAt = 0L

    @Volatile
    private var cachedMetrics = ""

    @Volatile
    private var cpuThermalPath: String? = null

    private val updatingClock = ThreadLocal<Boolean>()

    override fun onHook() {
        val enabled = preferences(ModulePrefs).getBoolean("hardware_indicator_enabled", false)
        if (!enabled) return

        val showTemp = preferences(ModulePrefs).getBoolean("hardware_indicator_show_temp", true)
        val showRam = preferences(ModulePrefs).getBoolean("hardware_indicator_show_ram", false)
        if (!showTemp && !showRam) return

        val clockClass = STAT_CLOCK_MODERN.toClassOrNull() ?: STAT_CLOCK_LEGACY.toClassOrNull() ?: return
        clockClass.resolve().apply {
            firstMethodOrNull {
                name = "setText"
                parameters(CharSequence::class, TextView.BufferType::class)
            }?.hook {
                before {
                    if (updatingClock.get() == true) return@before
                    val view = instance as? TextView ?: return@before
                    val origText = args[0] as? CharSequence ?: return@before
                    val metrics = sampleMetrics(view.context, showTemp, showRam)
                    if (metrics.isEmpty()) return@before
                    val origStr = origText.toString()
                    if (!origStr.contains(metrics)) {
                        updatingClock.set(true)
                        try {
                            args[0] = "$origStr $metrics"
                        } finally {
                            updatingClock.remove()
                        }
                    }
                }
            }
        }
    }

    private fun sampleMetrics(context: Context?, showTemp: Boolean, showRam: Boolean): String {
        val now = SystemClock.elapsedRealtime()
        if (now - lastSampleAt < SAMPLE_INTERVAL_MS && cachedMetrics.isNotEmpty()) {
            return cachedMetrics
        }
        val parts = ArrayList<String>(2)
        if (showTemp) {
            val tempC = readCpuOrBatteryTempC(context)
            if (tempC != null) {
                parts.add("${tempC}°")
            }
        }
        if (showRam) {
            val ramPct = readUsedRamPercent()
            if (ramPct != null) {
                parts.add("${ramPct}%")
            }
        }
        val built = if (parts.isEmpty()) "" else "[${parts.joinToString(" ")}]"
        cachedMetrics = built
        lastSampleAt = now
        return built
    }

    private fun readCpuOrBatteryTempC(context: Context?): Int? {
        val zonePath = cpuThermalPath ?: findCpuThermalZonePath().also { cpuThermalPath = it }
        if (zonePath != null) {
            val raw = runCatching { File(zonePath).readText().trim().toFloatOrNull() }.getOrNull()
            if (raw != null && raw > 0f) {
                val celsius = if (raw > 200f) raw / 1000f else if (raw > 100f) raw / 10f else raw
                if (celsius in 10f..115f) return celsius.roundToInt()
            }
        }
        if (context != null) {
            val intent = runCatching {
                context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            }.getOrNull()
            val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            if (tenths > 0) return (tenths / 10f).roundToInt()
        }
        return null
    }

    private fun findCpuThermalZonePath(): String? {
        return runCatching {
            val thermalDir = File("/sys/class/thermal")
            val zones = thermalDir.listFiles { file -> file.name.startsWith("thermal_zone") } ?: return null
            val preferredNames = listOf("cpu-0", "cpu", "cpuss", "socd", "tsens", "shell_front", "battery")
            var fallback: String? = null
            for (keyword in preferredNames) {
                for (zone in zones) {
                    val typeFile = File(zone, "type")
                    val tempFile = File(zone, "temp")
                    if (!typeFile.canRead() || !tempFile.canRead()) continue
                    val type = runCatching { typeFile.readText().trim().lowercase() }.getOrDefault("")
                    if (type.contains(keyword)) return tempFile.absolutePath
                    if (fallback == null && type.isNotEmpty()) fallback = tempFile.absolutePath
                }
            }
            fallback
        }.getOrNull()
    }

    private fun readUsedRamPercent(): Int? {
        return runCatching {
            var totalKb = 0L
            var availKb = 0L
            File("/proc/meminfo").forEachLine { line ->
                when {
                    line.startsWith("MemTotal:") -> totalKb = extractKb(line)
                    line.startsWith("MemAvailable:") -> availKb = extractKb(line)
                }
            }
            if (totalKb > 0L && availKb >= 0L) {
                (((totalKb - availKb).toFloat() / totalKb.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
            } else {
                null
            }
        }.getOrNull()
    }

    private fun extractKb(line: String): Long {
        val parts = line.trim().split(Regex("\\s+"))
        return if (parts.size >= 2) parts[1].toLongOrNull() ?: 0L else 0L
    }
}
