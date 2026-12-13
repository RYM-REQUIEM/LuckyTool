package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.drawable.Drawable
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import kotlin.math.roundToInt

/**
 * Enhances SystemUI / COUI material glass and native ColorOS surface blur
 * (SoftLight COUI pass + Native OplusBlurManager/OplusRenderEffect pass).
 *
 * Compatible with both ColorOS 16 and ColorOS 17 (supports both 7-arg and 8-arg
 * `OplusRenderEffect.createGradientBlurEffect` overloads).
 */
object SoftLightGlass : YukiBaseHooker() {

    private const val TAG = "SoftLightGlass"
    private const val COUI_BLUR_EFFECT_COMPANION = "com.coui.appcompat.COUIMaterialBlurEffect\$Companion"
    private const val COUI_BLUR_BUILDER = "com.coui.appcompat.uiutil.COUIBackgroundBlurBuilder"
    private const val OPLUS_BLUR_MANAGER = "com.oplus.graphics.OplusBlurManager"
    private const val OPLUS_BLUR_PARAM = "com.oplus.graphics.OplusBlurParam"
    private const val OPLUS_RENDER_EFFECT = "com.oplus.graphics.OplusRenderEffect"
    private const val BACKGROUND_BLUR_DRAWABLE = "com.android.internal.graphics.drawable.BackgroundBlurDrawable"
    private const val BLUR_TILE_MODE_MIRROR = 2f

    override fun onHook() {
        val enabled = preferences(ModulePrefs).getBoolean("soft_light_glass_enabled", false)
        if (!enabled) return

        val couiPass = preferences(ModulePrefs).getBoolean("soft_light_coui_pass", true)
        val nativePass = preferences(ModulePrefs).getBoolean("soft_light_native_pass", true)
        val liquidStyle = preferences(ModulePrefs).getBoolean("soft_light_liquid_glass", false)
        val strengthPct = preferences(ModulePrefs).getInt("soft_light_glass_strength", 100).coerceIn(50, 200)
        val strength = strengthPct / 100f

        if (couiPass) {
            hookCouiMaterialBlur(strength, liquidStyle)
            hookCouiBackgroundBlurBuilder(strength, liquidStyle)
        }
        if (nativePass) {
            hookNativeBlurManager(strength, liquidStyle)
            hookBackgroundBlurDrawable(strength)
            hookOplusRenderEffect(strength)
        }
    }

    private fun hookCouiMaterialBlur(strength: Float, liquidStyle: Boolean) {
        val companionClass = COUI_BLUR_EFFECT_COMPANION.toClassOrNull() ?: return
        companionClass.resolve().apply {
            method {
                name { it.startsWith("setViewBlurEffect") }
            }.forEach {
                it.hook {
                    before {
                        if (args.size >= 6 && args[1] is Float) {
                            val origRadius = args[1] as Float
                            if (origRadius > 0f) {
                                args[1] = (origRadius * (0.9f + 0.35f * strength)).coerceAtMost(240f)
                            }
                            if (liquidStyle && args[2] is Int) {
                                val c1 = args[2] as Int
                                val newAlpha = ((Color.alpha(c1) * 0.72f)).roundToInt().coerceIn(0, 255)
                                args[2] = Color.argb(newAlpha, Color.red(c1), Color.green(c1), Color.blue(c1))
                            }
                        } else if (args.size >= 2 && args[1] != null) {
                            runCatching {
                                val params = args[1]!!
                                val radiusField = params.javaClass.declaredFields.firstOrNull { f ->
                                    f.name == "blurRadius" && f.type == Float::class.javaPrimitiveType
                                } ?: params.javaClass.superclass?.declaredFields?.firstOrNull { f ->
                                    f.name == "blurRadius" && f.type == Float::class.javaPrimitiveType
                                }
                                if (radiusField != null) {
                                    radiusField.isAccessible = true
                                    val orig = radiusField.getFloat(params)
                                    if (orig > 0f) {
                                        radiusField.setFloat(params, (orig * (0.9f + 0.35f * strength)).coerceAtMost(240f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun hookCouiBackgroundBlurBuilder(strength: Float, liquidStyle: Boolean) {
        val builderClass = COUI_BLUR_BUILDER.toClassOrNull() ?: return
        builderClass.resolve().apply {
            firstMethodOrNull {
                name = "setBlurRadius"
                parameters(Int::class)
            }?.hook {
                before {
                    val radius = args[0] as Int
                    if (radius > 0) {
                        args[0] = (radius * (0.9f + 0.3f * strength)).roundToInt().coerceIn(1, 240)
                    }
                }
            }
            firstMethodOrNull {
                name = "createBlurParams"
                emptyParameters()
            }?.hook {
                after {
                    val blurParam = result ?: return@after
                    adjustBlurParam(blurParam, strength, liquidStyle)
                }
            }
        }
    }

    private fun hookBackgroundBlurDrawable(strength: Float) {
        val drawableClass = BACKGROUND_BLUR_DRAWABLE.toClassOrNull() ?: return
        drawableClass.resolve().apply {
            firstMethodOrNull {
                name = "setBlurRadius"
                parameters(Int::class)
            }?.hook {
                before {
                    val radius = args[0] as Int
                    if (radius > 0) {
                        val density = appContext?.resources?.displayMetrics?.density ?: return@before
                        val minSpread = (18f * density * strength).roundToInt()
                        val scaled = (radius * (0.95f + 0.30f * strength)).roundToInt()
                        args[0] = maxOf(scaled, minSpread).coerceIn(1, 300)
                    }
                }
            }
        }
    }

    private fun hookNativeBlurManager(strength: Float, liquidStyle: Boolean) {
        val blurManager = OPLUS_BLUR_MANAGER.toClassOrNull() ?: return
        val paramClass = OPLUS_BLUR_PARAM.toClassOrNull() ?: return

        val toFloatArray = runCatching { paramClass.getMethod("toFloatArray") }.getOrNull() ?: return
        val fromFloatArray = runCatching { paramClass.getMethod("fromFloatArray", FloatArray::class.java) }.getOrNull() ?: return
        val ctor: Constructor<*> = runCatching { paramClass.getDeclaredConstructor().apply { isAccessible = true } }.getOrNull() ?: return

        blurManager.declaredMethods.filter {
            it.name == "setBackgroundBlurRadius" &&
                it.parameterCount >= 3 &&
                it.parameterTypes.last() == paramClass
        }.forEach { targetMethod ->
            blurManager.resolve().firstMethodOrNull {
                name = targetMethod.name
                parameters(*targetMethod.parameterTypes)
            }?.hook {
                before {
                    val radiusIdx = targetMethod.parameterCount - 2
                    val paramIdx = targetMethod.parameterCount - 1
                    val radius = args[radiusIdx] as? Int ?: return@before
                    if (radius <= 0) return@before
                    val origParam = args[paramIdx] ?: return@before
                    val ctx = appContext ?: return@before

                    val data = runCatching { (toFloatArray.invoke(origParam) as? FloatArray)?.copyOf() }.getOrNull()
                        ?: return@before
                    if (data.size != 18) return@before
                    // Preserve launcher mirrored transition blur mode
                    if (data[1] == BLUR_TILE_MODE_MIRROR) return@before

                    // Switch kawase mode 2 -> 3 (quality kawase)
                    if (data[0] == 2f) data[0] = 3f
                    if (data[3] == 1f && data[11] > 0f && data[11] < 1f) {
                        val dark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                        val neutral = if (dark) 0.30f else 0.62f
                        val mixAmount = if (liquidStyle) 0f else (0.30f * strength).coerceAtMost(0.75f)
                        for (ch in 8..10) {
                            data[ch] += mixAmount * (neutral - data[ch])
                        }
                        if (liquidStyle) {
                            data[11] = (data[11] * (1f - 0.55f * strength).coerceIn(0.15f, 1f))
                        }
                    }

                    val nextParam = runCatching {
                        ctor.newInstance().also { fromFloatArray.invoke(it, data) }
                    }.getOrNull() ?: return@before

                    val density = ctx.resources.displayMetrics.density
                    val spreadMin = (18f * density * strength).roundToInt()
                    args[radiusIdx] = maxOf((radius * (0.95f + 0.30f * strength)).roundToInt(), spreadMin).coerceIn(1, 320)
                    args[paramIdx] = nextParam
                }
            }
        }
    }

    private fun hookOplusRenderEffect(strength: Float) {
        val effectClass = OPLUS_RENDER_EFFECT.toClassOrNull() ?: return
        // Hook both 7-arg (F,F,Z,F,I,I,I) on C17 and 8-arg (..., RenderEffect) overloads
        effectClass.declaredMethods.filter {
            it.name == "createGradientBlurEffect" &&
                Modifier.isStatic(it.modifiers) &&
                it.returnType == RenderEffect::class.java &&
                it.parameterCount >= 4 &&
                it.parameterTypes[0] == Float::class.javaPrimitiveType
        }.forEach { method ->
            effectClass.resolve().firstMethodOrNull {
                name = method.name
                parameters(*method.parameterTypes)
            }?.hook {
                before {
                    val radius = args[0] as? Float ?: return@before
                    if (radius > 0f) {
                        args[0] = (radius * (0.9f + 0.25f * strength)).coerceAtMost(240f)
                    }
                }
            }
        }
    }

    private fun adjustBlurParam(blurParam: Any, strength: Float, liquidStyle: Boolean) {
        runCatching {
            val dark = ((appContext?.resources?.configuration?.uiMode ?: 0) and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val mixField = blurParam.javaClass.declaredFields.firstOrNull { it.name == "mMixColor" }?.apply { isAccessible = true }
                ?: return
            val mix = mixField.get(blurParam) as? FloatArray ?: return
            if (mix.size == 4 && mix[3] > 0f && mix[3] < 1f) {
                val neutral = if (dark) 0.30f else 0.62f
                val amount = if (liquidStyle) 0f else (0.28f * strength).coerceAtMost(0.75f)
                for (i in 0..2) mix[i] += amount * (neutral - mix[i])
                if (liquidStyle) mix[3] *= (1f - 0.5f * strength).coerceIn(0.2f, 1f)
            }
        }
    }
}
