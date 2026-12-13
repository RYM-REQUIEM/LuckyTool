package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.Context
import android.hardware.display.DisplayManager
import android.provider.Settings
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import kotlin.math.roundToInt

/**
 * Unlocks 144 Hz / extreme high refresh rate options in OplusSettings
 * (`ScreenRefreshUtils`, `ScreenRefreshRateController`, `ScreenRefreshRateFragment`)
 * on OnePlus/OPPO devices whose panel or custom DTBO advertises >120 Hz display modes.
 *
 * Syncs selection state with `Settings.Global.extreme_refresh_rate_enabled`,
 * `Settings.Secure.oplus_customize_screen_refresh_rate`, and `Settings.Secure.choice_mode_rate`
 * so `GlobalExtremeRefreshRate` in system_server applies the chosen rate globally.
 */
object SettingsRefreshRateUnlock : YukiBaseHooker() {

    private const val UTILS_CLASS = "com.oplus.settings.feature.display.ScreenRefreshUtils"
    private const val CONTROLLER_CLASS = "com.oplus.settings.feature.display.ScreenRefreshRateController"
    private const val FRAGMENT_CLASS = "com.oplus.settings.feature.display.ScreenRefreshRateFragment"

    private const val GLOBAL_EXTREME_TOGGLE_KEY = "extreme_refresh_rate_enabled"
    private const val SECURE_PICK_MODE_KEY = "oplus_customize_screen_refresh_rate"
    private const val SECURE_CHOICE_RATE_KEY = "choice_mode_rate"
    private const val EXTREME_PICK_MODE = 4
    private const val DEFAULT_HIGH_PICK_MODE = 3

    override fun onHook() {
        val enableUnlock = preferences(ModulePrefs).getBoolean("unlock_settings_144hz_refresh_rate", false) ||
            preferences(ModulePrefs).getBoolean("enable_global_extreme_refresh_rate", false)
        if (!enableUnlock) return

        val panelMaxHz = detectPanelMaxHz()

        UTILS_CLASS.toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull { name = "get144hzProperties"; emptyParameters() }?.intercept {
                panelMaxHz >= 140
            }
            firstMethodOrNull { name = "getExtremeRefreshLevelRate"; emptyParameters() }?.intercept {
                val orig = proceed() as? Int ?: 0
                maxOf(orig, panelMaxHz.coerceAtLeast(120))
            }
            firstMethodOrNull { name = "getGameExceedRefreshRate"; emptyParameters() }?.intercept {
                val orig = proceed() as? Int ?: 0
                maxOf(orig, panelMaxHz.coerceAtLeast(120))
            }
            firstMethodOrNull { name = "getMaxScreenRate"; emptyParameters() }?.intercept {
                val orig = proceed() as? Int ?: 0
                maxOf(orig, panelMaxHz)
            }
            firstMethodOrNull { name = "getMaxRefreshModeRate"; emptyParameters() }?.intercept {
                val orig = proceed() as? Int ?: 0
                maxOf(orig, panelMaxHz)
            }
            firstMethodOrNull { name = "getDisplayMaxRefreshRate"; parameters(Context::class) }?.intercept {
                val ctx = args[0] as Context
                val hwMax = queryDisplayMaxHz(ctx).takeIf { it > 0 } ?: panelMaxHz
                val orig = proceed() as? Float ?: 0f
                maxOf(orig, hwMax.toFloat())
            }
            firstMethodOrNull { name = "checkMaxRefreshSupport"; parameters(Context::class) }?.intercept {
                val ctx = args[0] as Context
                val hwMax = queryDisplayMaxHz(ctx)
                if (hwMax >= 90) true else proceed()
            }
            firstMethodOrNull { name = "setChoiceModeRate"; parameters(Context::class, Int::class) }?.hook {
                before {
                    val ctx = args[0] as Context
                    val chosenHz = args[1] as? Int ?: return@before
                    syncExtremeKeys(ctx, chosenHz)
                }
            }
            firstMethodOrNull { name = "setRateMode"; parameters(Context::class, Int::class) }?.hook {
                before {
                    val ctx = args[0] as Context
                    val requestedMode = args[1] as? Int ?: return@before
                    val maxHz = queryDisplayMaxHz(ctx).takeIf { it > 0 } ?: panelMaxHz
                    if (requestedMode == EXTREME_PICK_MODE ||
                        (requestedMode == DEFAULT_HIGH_PICK_MODE && maxHz >= 140)
                    ) {
                        val choice = Settings.Secure.getInt(ctx.contentResolver, SECURE_CHOICE_RATE_KEY, maxHz)
                        syncExtremeKeys(ctx, if (choice > 120) choice else maxHz)
                    } else {
                        runCatching {
                            Settings.Global.putInt(ctx.contentResolver, GLOBAL_EXTREME_TOGGLE_KEY, 0)
                        }
                    }
                }
            }
        }

        CONTROLLER_CLASS.toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "get144hzRateMode"
                parameters(Context::class, Int::class)
            }?.intercept {
                val ctx = args[0] as Context
                val hwMax = queryDisplayMaxHz(ctx).takeIf { it > 0 } ?: panelMaxHz
                if (hwMax >= 140) EXTREME_PICK_MODE else proceed()
            }
            firstMethodOrNull { name = "getMaxRefreshMode"; emptyParameters() }?.intercept {
                val orig = proceed() as? Int ?: 0
                if (panelMaxHz >= 140) maxOf(orig, EXTREME_PICK_MODE) else orig
            }
        }

        FRAGMENT_CLASS.toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull { name = "applyRefreshRateSetting"; parameters(Int::class) }?.hook {
                after {
                    val mode = args[0] as Int
                    val ctx = runCatching {
                        instance.asResolver().firstField { name = "mContext" }.get<Context>()
                    }.getOrNull() ?: return@after
                    val hwMax = queryDisplayMaxHz(ctx).takeIf { it > 0 } ?: panelMaxHz
                    if (mode == EXTREME_PICK_MODE && hwMax > 120) {
                        syncExtremeKeys(ctx, hwMax)
                    } else if (mode != EXTREME_PICK_MODE && mode != DEFAULT_HIGH_PICK_MODE) {
                        runCatching {
                            Settings.Global.putInt(ctx.contentResolver, GLOBAL_EXTREME_TOGGLE_KEY, 0)
                        }
                    }
                }
            }
        }
    }

    private fun syncExtremeKeys(context: Context, chosenHz: Int) {
        runCatching {
            val resolver = context.contentResolver
            if (chosenHz > 120) {
                Settings.Global.putInt(resolver, GLOBAL_EXTREME_TOGGLE_KEY, 1)
                Settings.Secure.putInt(resolver, SECURE_CHOICE_RATE_KEY, chosenHz)
                Settings.Secure.putInt(resolver, SECURE_PICK_MODE_KEY, EXTREME_PICK_MODE)
            } else {
                Settings.Global.putInt(resolver, GLOBAL_EXTREME_TOGGLE_KEY, 0)
            }
        }
    }

    private fun detectPanelMaxHz(): Int {
        val ctx = appContext ?: return 120
        return queryDisplayMaxHz(ctx).takeIf { it > 0 } ?: 120
    }

    private fun queryDisplayMaxHz(context: Context): Int {
        return runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return 0
            @Suppress("DEPRECATION")
            val modes = dm.getDisplay(0)?.supportedModes ?: return 0
            modes.maxOfOrNull { it.refreshRate.roundToInt() } ?: 0
        }.getOrDefault(0)
    }
}
