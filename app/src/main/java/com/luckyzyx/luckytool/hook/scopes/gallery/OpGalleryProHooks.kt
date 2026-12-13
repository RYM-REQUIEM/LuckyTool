package com.luckyzyx.luckytool.hook.scopes.gallery

import android.content.res.AssetManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.scopes.camera.opcamerapro.OpCameraProConfig
import com.luckyzyx.luckytool.hook.scopes.camera.opcamerapro.OpGallerySettings
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * Integrated OPCameraPro Gallery hooks (ColorOS 15/16/17, Global/IN & CN):
 * - ConfigAbilityWrapper boolean feature flags (AI Composition, AI Eliminate, AI Deblur,
 *   AI Quality Enhance, AI De-Reflection, AI Best Take, AI Portrait Lighting, Live Photo ProXDR,
 *   Hasselblad & LUMO watermarks).
 * - Hasselblad watermark constructor compatibility (both C15 and C16/C17 parameter order).
 * - GR watermark style replacement from RequiemTools module assets.
 */
class OpGalleryProHooks(private val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    private val grAssetMappings = mapOf(
        "watermark_master_styles/personalize_retroCamera_1.json" to "gr_style_1.json",
        "watermark_master_styles/personalize_retroCamera_2.json" to "gr_style_2.json",
        "watermark_master_styles/personalize_retroCamera_3.json" to "gr_style_3.json",
        "watermark_master_styles/personalize_retroCamera_4.json" to "gr_style_4.json",
        "watermark_master_styles/personalize_retroCamera_5.json" to "gr_style_5.json",
    )

    override fun onHook() {
        val prefs = preferences(ModulePrefs)
        if (!OpCameraProConfig.isEnabled(prefs)) return

        val settings = OpCameraProConfig.loadGallerySettings(prefs)
        hookConfigAbilityWrapper(settings)
        if (settings.enableHasselbladWatermark) {
            hookHasselbladWatermark()
        }
        if (settings.enableGRWatermark && getOSVersionCode >= 35) {
            hookGrWatermark()
        }
    }

    private fun hookConfigAbilityWrapper(s: OpGallerySettings) {
        val anyEnabled = s.enableAIComposition || s.enableAIEliminate || s.enableAIDeblur ||
            s.enableAIQualityEnhance || s.enableAIDeReflection || s.enableAIBestTake ||
            s.enableOliveCoverProXDR || s.enableLumoWatermark || s.enableAILighting ||
            s.enableHasselbladWatermark
        if (!anyEnabled) return

        val clsData = runCatching {
            dexKitBridge.findClass {
                searchPackages("com.oplus.aiunit.vision")
                matcher {
                    methods {
                        add {
                            usingStrings("ConfigAbilityWrapper", "getInt configAbility is null, configId:")
                        }
                    }
                }
            }.singleOrNull()
        }.getOrNull() ?: return

        val targetCls = clsData.name.toClassOrNull() ?: return
        val method = targetCls.resolve().firstMethodOrNull {
            returnType = Boolean::class
            parameters(String::class, Boolean::class, Boolean::class, Int::class)
        } ?: targetCls.resolve().firstMethodOrNull {
            returnType = Boolean::class
            parameters(String::class, Boolean::class, Boolean::class)
        } ?: return

        method.hook {
            before {
                val id = args.getOrNull(0) as? String ?: return@before
                val shouldUnlock = when (id) {
                    "feature_is_support_ai_composition" -> s.enableAIComposition
                    "feature_is_support_ai_eliminate" -> s.enableAIEliminate
                    "feature_is_support_ai_deblur" -> s.enableAIDeblur
                    "feature_is_support_image_quality_enhance" -> s.enableAIQualityEnhance
                    "feature_is_support_ai_dereflection" -> s.enableAIDeReflection
                    "feature_is_support_ai_best_take" -> s.enableAIBestTake
                    "feature_is_support_ai_lighting" -> s.enableAILighting
                    "feature_is_support_olive_sdr_to_hdr",
                    "feature_is_support_olive_extract_uhdr_frame" -> s.enableOliveCoverProXDR
                    "feature_is_support_lumo_watermark" -> s.enableLumoWatermark
                    "feature_is_support_hassel_watermark",
                    "is_support_hassel_device",
                    "is_hassel_watermark_supported",
                    "feature_is_support_hassel_device",
                    "is_camera_support_hasseblad_super_definition" -> s.enableHasselbladWatermark
                    else -> false
                }
                if (shouldUnlock) {
                    args[0] = "feature_is_support_olive"
                }
            }
        }
    }

    private fun hookHasselbladWatermark() {
        val clsData = runCatching {
            dexKitBridge.findClass {
                searchPackages("com.oplus.aiunit.vision")
                matcher {
                    methods { add { usingStrings(", subWatermarkType=") } }
                }
            }.singleOrNull()
        }.getOrNull() ?: return

        val cls = clsData.name.toClassOrNull() ?: return
        cls.resolve().constructor {}.forEach { ctor ->
            ctor.hook {
                before {
                    when {
                        args.size >= 3 && args[0] is Boolean && args[2] is Int -> args[0] = true
                        args.size >= 3 && args[0] is String && args[1] is Int && args[2] is Boolean -> args[2] = true
                    }
                }
            }
        }
    }

    private fun hookGrWatermark() {
        AssetManager::class.java.resolve().firstMethodOrNull {
            name = "open"
            parameters(String::class)
        }?.hook {
            before {
                val fileName = args.getOrNull(0) as? String ?: return@before
                val replacement = grAssetMappings[fileName] ?: return@before
                runCatching {
                    result = moduleAppResources.assets.open(replacement)
                }.onFailure {
                    YLog.warn("RequiemOpCamPro: GR asset replacement failed -> $it")
                }
            }
        }

        "com.oplus.gallery.framework.abilities.watermark.masterstyle.WatermarkMasterStyle\$Companion"
            .toClassOrNull()?.resolve()?.firstMethodOrNull {
                name = "isRealmeGRFrame"
            }?.hook {
                after {
                    val arg = args.firstOrNull() as? String ?: return@after
                    if (arg.contains("personalize_retroCamera_")) {
                        result = true
                    }
                }
            }
    }
}
