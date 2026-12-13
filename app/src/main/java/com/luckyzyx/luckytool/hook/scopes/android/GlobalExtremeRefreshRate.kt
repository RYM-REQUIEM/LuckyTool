package com.luckyzyx.luckytool.hook.scopes.android

import android.content.Context
import android.database.ContentObserver
import android.graphics.Point
import android.os.Handler
import android.provider.Settings
import android.view.Display
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Global extreme refresh rate (e.g. 144 Hz on custom DTBO or OEM-capped panels)
 * and optional fixed peak refresh rate floor in system_server.
 *
 * Reads both LuckyTool ModulePrefs and ONextBox-compatible Settings.Global / Settings.Secure keys
 * so native Settings picker choices (144 Hz / EXTREME_PICK_MODE = 4) and LuckyTool toggles
 * work seamlessly together.
 */
object GlobalExtremeRefreshRate : YukiBaseHooker() {

    private const val TAG = "GlobalExtremeRefreshRate"
    private const val POLICY_CLASS = "com.android.server.wm.OplusRefreshRatePolicyImpl"
    private const val CONFIGS_CLASS = "com.android.server.wm.OplusRefreshRateConfigs"
    private const val UTILS_CLASS = "com.android.server.wm.OplusRefreshRateUtils"

    private const val GLOBAL_EXTREME_TOGGLE_KEY = "extreme_refresh_rate_enabled"
    private const val SECURE_PICK_MODE_KEY = "oplus_customize_screen_refresh_rate"
    private const val SECURE_CHOICE_RATE_KEY = "choice_mode_rate"
    private const val EXTREME_PICK_MODE = 4
    private const val DEFAULT_HIGH_PICK_MODE = 3
    private const val MIN_EXTREME_HZ = 120f

    private data class Target(
        val rateId: Int = -1,
        val hertz: Float = 0f,
        val lowerHighRateIds: Set<Int> = emptySet(),
    ) {
        val isActive: Boolean get() = rateId > 0 && hertz > MIN_EXTREME_HZ
    }

    @Volatile
    private var policyRef: Any? = null

    @Volatile
    private var contextRef: Context? = null

    @Volatile
    private var currentTarget = Target()

    private val observerRegistered = AtomicBoolean(false)
    private val applyingChoice = AtomicBoolean(false)

    private var rateIdByRateMethod: Method? = null
    private var rateByIdMethod: Method? = null
    private var updateDisplayInfoMethod: Method? = null

    override fun onHook() {
        val enableGlobal144 = preferences(ModulePrefs).getBoolean("enable_global_extreme_refresh_rate", false)
        val forceFixedHz = preferences(ModulePrefs).getInt("force_fixed_refresh_rate_hz", 0)
        if (!enableGlobal144 && forceFixedHz <= 0) return

        val policyClass = POLICY_CLASS.toClassOrNull() ?: run {
            YLog.error("$TAG: $POLICY_CLASS not found")
            return
        }
        val configsClass = CONFIGS_CLASS.toClassOrNull()
        val utilsClass = UTILS_CLASS.toClassOrNull()

        rateIdByRateMethod = utilsClass?.declaredMethods?.firstOrNull {
            it.name == "getRefreshRateIdByRate" && it.parameterCount == 1 && it.parameterTypes[0] == Float::class.javaPrimitiveType
        }?.apply { isAccessible = true }
        rateByIdMethod = utilsClass?.declaredMethods?.firstOrNull {
            it.name == "getRefreshRateById" && it.parameterCount == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType
        }?.apply { isAccessible = true }
        updateDisplayInfoMethod = policyClass.declaredMethods.firstOrNull {
            it.name == "updateDisplayInfo" && it.parameterCount == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType
        }?.apply { isAccessible = true }

        configsClass?.resolve()?.apply {
            firstMethodOrNull { name = "isExtremeHighEnable"; emptyParameters() }?.intercept {
                if (currentTarget.isActive) true else proceed()
            }
            firstMethodOrNull { name = "isSupport144Hz"; parameters(String::class) }?.intercept {
                if (currentTarget.isActive || enableGlobal144) true else proceed()
            }
        }

        policyClass.resolve().apply {
            firstConstructorOrNull { }?.hook {
                after {
                    val policy = instance
                    val displayId = runCatching {
                        policy.asResolver().firstField { name = "mDisplayId" }.get<Int>()
                    }.getOrNull() ?: 0
                    if (displayId != 0) return@after
                    val ctx = runCatching {
                        policy.asResolver().firstField { name = "mContext" }.get<Context>()
                    }.getOrNull() ?: return@after
                    policyRef = policy
                    contextRef = ctx
                    registerSettingsObserver(ctx)
                    refreshTarget(enableGlobal144, forceFixedHz, force = false)
                }
            }

            firstMethodOrNull {
                name = "initSupportModes"
                parameters("android.view.DisplayInfo")
            }?.hook {
                after {
                    if (instance === policyRef) {
                        refreshTarget(enableGlobal144, forceFixedHz, force = false)
                    }
                }
            }

            firstMethodOrNull {
                name = "supportExtremeHighRateBoost"
                parameters(String::class)
            }?.intercept {
                if (currentTarget.isActive) true else proceed()
            }

            firstMethodOrNull {
                name = "isExtremeSettingMode"
                parameters(Int::class)
            }?.intercept {
                val mode = args[0] as Int
                if (currentTarget.isActive && (mode == EXTREME_PICK_MODE || mode == DEFAULT_HIGH_PICK_MODE)) {
                    true
                } else {
                    proceed()
                }
            }

            firstMethodOrNull { name = "getMaxRateIdInLimit144"; emptyParameters() }?.intercept {
                val t = currentTarget
                if (t.isActive) t.rateId else proceed()
            }

            firstMethodOrNull { name = "getCurrentDefaultRateId"; emptyParameters() }?.intercept {
                val t = currentTarget
                if (t.isActive) t.rateId else proceed()
            }

            firstMethodOrNull {
                name = "adjustRefreshRateId"
                parameters(Int::class)
            }?.intercept {
                val original = proceed() as? Int ?: (args[0] as Int)
                remapRateId(original)
            }

            firstMethodOrNull {
                name = "adjustRefreshForDefaultMax"
                parameters(Int::class, String::class)
            }?.intercept {
                val original = proceed() as? Int ?: (args[0] as Int)
                remapRateId(original)
            }

            firstMethodOrNull {
                name = "getFinalDisplayRefreshRateId"
                parameters(Int::class)
            }?.intercept {
                val original = proceed() as? Int ?: (args[0] as Int)
                remapRateId(original)
            }

            firstMethodOrNull {
                name = "forceMaxRefreshRateSettings"
                parameters(Int::class)
            }?.intercept {
                val original = proceed() as? Int ?: (args[0] as Int)
                remapRateId(original)
            }

            firstMethodOrNull {
                name = "isExtremeHighRatePkg"
                parameters(String::class)
            }?.intercept {
                if (currentTarget.isActive) true else proceed()
            }

            firstMethodOrNull {
                name = "getPkgRefreshRateId"
                parameters(String::class, String::class)
            }?.intercept {
                val original = proceed() as? Int ?: return@intercept 0
                if (forceFixedHz > 0) currentTarget.rateId.takeIf { it > 0 } ?: original
                else remapRateId(original)
            }

            firstMethodOrNull {
                name = "updateCurrentSettingMode"
                parameters(Int::class, Boolean::class)
            }?.hook {
                after {
                    if (instance === policyRef) {
                        refreshTarget(enableGlobal144, forceFixedHz, force = false)
                    }
                }
            }
        }
    }

    private fun remapRateId(originalRateId: Int): Int {
        val target = currentTarget
        if (!target.isActive) return originalRateId
        return if (originalRateId in target.lowerHighRateIds) target.rateId else originalRateId
    }

    private fun registerSettingsObserver(context: Context) {
        if (!observerRegistered.compareAndSet(false, true)) return
        val handler = runCatching {
            policyRef?.asResolver()?.firstField { name = "mHandler" }?.get<Handler>()
        }.getOrNull() ?: Handler(context.mainLooper)
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                val enableGlobal = preferences(ModulePrefs).getBoolean("enable_global_extreme_refresh_rate", false)
                val fixedHz = preferences(ModulePrefs).getInt("force_fixed_refresh_rate_hz", 0)
                refreshTarget(enableGlobal, fixedHz, force = true)
            }
        }
        runCatching {
            val resolver = context.contentResolver
            resolver.registerContentObserver(Settings.Global.getUriFor(GLOBAL_EXTREME_TOGGLE_KEY), false, observer)
            resolver.registerContentObserver(Settings.Secure.getUriFor(SECURE_PICK_MODE_KEY), false, observer)
            resolver.registerContentObserver(Settings.Secure.getUriFor(SECURE_CHOICE_RATE_KEY), false, observer)
        }.onFailure { YLog.error("$TAG: registerSettingsObserver failed", it) }
    }

    private fun refreshTarget(enableGlobal144: Boolean, forceFixedHz: Int, force: Boolean) {
        val policy = policyRef ?: return
        val context = contextRef ?: return
        val next = resolveTarget(policy, context, enableGlobal144, forceFixedHz)
        val changed = next != currentTarget
        currentTarget = next
        if ((changed || force) && applyingChoice.compareAndSet(false, true)) {
            try {
                updateDisplayInfoMethod?.invoke(policy, 0)
            } catch (e: Throwable) {
                YLog.error("$TAG: updateDisplayInfo failed", e)
            } finally {
                applyingChoice.set(false)
            }
        }
    }

    private fun resolveTarget(
        policy: Any,
        context: Context,
        enableGlobal144: Boolean,
        forceFixedHz: Int,
    ): Target {
        val resolver = context.contentResolver
        val displayInfo = runCatching {
            policy.asResolver().firstField { name = "mDisplayInfo" }.get<Any>()
        }.getOrNull() ?: return Target()

        val displayService = runCatching {
            policy.asResolver().firstField { name = "sService" }.get<Any>()
        }.getOrNull()

        val resolution = runCatching {
            displayService?.asResolver()?.firstMethodOrNull { name = "getCurrentResolution" }?.invoke<Point>()
        }.getOrNull()

        val supportedModes = runCatching {
            displayInfo.asResolver().firstField { name = "supportedModes" }.get<Array<*>>()
        }.getOrNull()?.filterIsInstance<Display.Mode>() ?: return Target()

        val maxSupportedHz = supportedModes
            .filter { mode -> resolution == null || (mode.physicalWidth == resolution.x && mode.physicalHeight == resolution.y) }
            .maxOfOrNull { it.refreshRate } ?: 0f

        val requestedHz: Float = when {
            forceFixedHz > 0 -> forceFixedHz.toFloat()
            Settings.Global.getInt(resolver, GLOBAL_EXTREME_TOGGLE_KEY, 0) == 1 &&
                Settings.Secure.getInt(resolver, SECURE_PICK_MODE_KEY, 0) == EXTREME_PICK_MODE ->
                Settings.Secure.getInt(resolver, SECURE_CHOICE_RATE_KEY, 0).toFloat()
            enableGlobal144 && maxSupportedHz > MIN_EXTREME_HZ -> maxSupportedHz
            else -> 0f
        }
        if (requestedHz <= MIN_EXTREME_HZ) return Target()

        val hasMatchingMode = supportedModes.any { mode ->
            val resOk = resolution == null || (mode.physicalWidth == resolution.x && mode.physicalHeight == resolution.y)
            resOk && abs(mode.refreshRate - requestedHz) < 1.0f
        }
        if (!hasMatchingMode) return Target()

        val rateId = runCatching {
            rateIdByRateMethod?.invoke(null, requestedHz) as? Int
        }.getOrNull() ?: return Target()
        if (rateId <= 0) return Target()

        val officialHz = runCatching {
            rateByIdMethod?.invoke(null, rateId) as? Float
        }.getOrNull() ?: requestedHz

        if (officialHz <= MIN_EXTREME_HZ) return Target()

        val lowerHighRateIds = if (forceFixedHz > 0) {
            (1..10).toSet() - rateId
        } else {
            (1..10).filterTo(mutableSetOf()) { id ->
                val hz = runCatching { rateByIdMethod?.invoke(null, id) as? Float }.getOrNull() ?: return@filterTo false
                hz >= 90f && hz + 0.5f < officialHz
            }
        }
        return Target(rateId = rateId, hertz = officialHz, lowerHighRateIds = lowerHighRateIds)
    }
}
