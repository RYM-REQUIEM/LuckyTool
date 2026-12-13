package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.BatteryManager
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * Replaces the ColorOS fullscreen charging animation with AOSP wired charging ripple
 * and plays the AOSP `aosp_charging_started.ogg` sound effect when charging connects.
 */
object AospCharging : YukiBaseHooker() {

    private const val TAG = "AospCharging"
    private const val CHARGING_ANIM_IMPL = "com.oplus.systemui.keyguard.charginganim.ChargingAnimationImpl"
    private const val WIRED_RIPPLE_CONTROLLER = "com.android.systemui.charging.WiredChargingRippleController"

    @Volatile
    private var lastPlugged = false

    @Volatile
    private var rippleControllerRef: Any? = null

    override fun onHook() {
        val enabled = preferences(ModulePrefs).getBoolean("aosp_charging_animation", false)
        if (!enabled) return

        val playSound = preferences(ModulePrefs).getBoolean("aosp_charging_sound", true)

        WIRED_RIPPLE_CONTROLLER.toClassOrNull()?.resolve()?.apply {
            firstConstructorOrNull { }?.hook {
                after {
                    rippleControllerRef = instance
                    runCatching {
                        instance.asResolver().firstField { name = "rippleEnabled" }.set(true)
                    }
                }
            }
            firstMethodOrNull { name = "startRipple"; emptyParameters() }?.hook {
                before {
                    runCatching {
                        instance.asResolver().firstField { name = "rippleEnabled" }.set(true)
                    }
                }
            }
        }

        val animClass = CHARGING_ANIM_IMPL.toClassOrNull() ?: return
        animClass.resolve().apply {
            firstMethodOrNull {
                name = "dispatchAnimStateChange"
                parameters(Int::class, Boolean::class)
            }?.intercept {
                null
            }
            firstMethodOrNull {
                name = "updateAnimeState"
                parameters(Int::class, String::class)
            }?.intercept {
                null
            }
            method { name = "onBatteryStateChanged" }.forEach {
                it.hook {
                    before {
                        val arg = args.firstOrNull() ?: return@before
                        val ctx = runCatching {
                            instance.asResolver().firstField { name = "mContext" }.get<Context>()
                        }.getOrNull() ?: appContext

                        val plugged = when (arg) {
                            is Int -> arg == BatteryManager.BATTERY_PLUGGED_AC ||
                                arg == BatteryManager.BATTERY_PLUGGED_USB ||
                                arg == BatteryManager.BATTERY_PLUGGED_WIRELESS
                            else -> runCatching {
                                arg.asResolver().firstMethodOrNull { name = "isPluggedIn" }?.invoke<Boolean>()
                            }.getOrNull() ?: false
                        }

                        val justPlugged = plugged && !lastPlugged
                        lastPlugged = plugged
                        if (justPlugged) {
                            triggerRipple()
                            if (playSound && ctx != null) {
                                playChargingSound(ctx)
                            }
                        }
                        // Suppress ColorOS full-screen SuperVOOC charging overlay
                        if (plugged) result = null
                    }
                }
            }
        }
    }

    private fun triggerRipple() {
        val controller = rippleControllerRef ?: return
        runCatching {
            controller.asResolver().apply {
                firstFieldOrNull { name = "rippleEnabled" }?.set(true)
                val method = firstMethodOrNull { name = "startRippleWithDebounce\$vendor__oplus__packages__apps__systemui__android_common__SystemUI_core" }
                    ?: firstMethodOrNull { name = "startRipple" }
                method?.invoke()
            }
        }.onFailure { YLog.error("$TAG: triggerRipple failed", it) }
    }

    private fun playChargingSound(hostContext: Context) {
        runCatching {
            val moduleCtx = hostContext.createPackageContext(moduleAppResources.configuration.let { "com.luckyzyx.luckytool" }, Context.CONTEXT_IGNORE_SECURITY)
            val afd = moduleCtx.resources.openRawResourceFd(R.raw.aosp_charging_started) ?: return
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                setOnCompletionListener { it.release() }
                setOnErrorListener { mp, _, _ -> mp.release(); true }
                prepare()
                start()
            }
            @Suppress("UNUSED_VARIABLE")
            val started = player
        }.onFailure { YLog.error("$TAG: playChargingSound failed", it) }
    }
}
