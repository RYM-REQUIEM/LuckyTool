package com.luckyzyx.luckytool.hook.scopes.melody

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * Unlocks Chinese Wireless Headphones (com.oplus.melody) features on Global / IN ColorOS 16/17:
 * - Spoofs CN region properties inside com.oplus.melody so custom themes, 3D animations, extra
 *   earbud settings and Fluid Cloud / Seedling headphone capsules are not hidden by Global gates.
 * - Forces 3D model support, custom DIY themes, carousel themes and removes theme blacklists in
 *   WhitelistConfigDTO$Function (without enabling Realme's duplicate RlmMoreFunction button).
 * - Forces PerformanceChecker$PerformanceLevel.High & disables LightOS check so detail_model.vfxms
 *   renders as interactive 3D instead of falling back to static PNG.
 * - Enables Fluid Cloud / Seedling capsule feature flags queried via OplusFeatureConfigManager.
 */
object MelodyCnUnlock : YukiBaseHooker() {

    private val CN_REGION_KEYS = setOf(
        "ro.oplus.region",
        "ro.vendor.oplus.regionmark",
        "ro.oppo.regionmark",
        "persist.sys.oplus.region",
        "persist.sys.oppo.region",
        "ro.oplus.image.my_region.type",
    )

    private val EXP_BOOL_KEYS = setOf(
        "ro.oplus.is_exp",
        "persist.sys.oplus.is_exp",
        "ro.vendor.oplus.exp",
    )

    override fun onHook() {
        if (!preferences(ModulePrefs).getBoolean("melody_cn_unlock_enabled", false)) return

        // 1. Spoof CN region properties strictly inside com.oplus.melody
        "android.os.SystemProperties".toClassOrNull()?.resolve()?.apply {
            method {
                name = "get"
            }.forEach { m ->
                m.hook {
                    before {
                        val key = args.firstOrNull() as? String ?: return@before
                        when {
                            key in CN_REGION_KEYS -> result = "CN"
                            key in EXP_BOOL_KEYS -> result = "false"
                            key == "ro.oplus.os_type" -> result = "full"
                        }
                    }
                }
            }
            method {
                name = "getBoolean"
            }.forEach { m ->
                m.hook {
                    before {
                        val key = args.firstOrNull() as? String ?: return@before
                        if (key in EXP_BOOL_KEYS) result = false
                    }
                }
            }
        }

        // 2. Unlock OplusFeatureConfigManager flags for Fluid Cloud / Seedling / 3D / Themes
        "com.oplus.content.OplusFeatureConfigManager".toClassOrNull()?.resolve()?.apply {
            method {
                name = "hasFeature"
                parameters(String::class)
            }.forEach { m ->
                m.hook {
                    before {
                        val feature = args[0] as? String ?: return@before
                        when {
                            feature.contains("exp", ignoreCase = true) ||
                                feature.contains("oversea", ignoreCase = true) ||
                                feature.contains("global", ignoreCase = true) -> {
                                if (feature.contains("region", ignoreCase = true) ||
                                    feature.contains("exp", ignoreCase = true)
                                ) {
                                    result = false
                                }
                            }
                            feature.contains("seedling", ignoreCase = true) ||
                                feature.contains("fluid", ignoreCase = true) ||
                                feature.contains("capsule", ignoreCase = true) ||
                                feature.contains("melody", ignoreCase = true) ||
                                feature.contains("spatial", ignoreCase = true) ||
                                feature.contains("lhdc", ignoreCase = true) -> {
                                result = true
                            }
                        }
                    }
                }
            }
        }

        // 3. Force 3D animation model, custom DIY themes & carousel themes in WhitelistConfigDTO$Function
        // NOTE: Do NOT force getRlmMoreFunction — that creates a duplicate "More Settings" button on OnePlus/OPPO!
        "com.oplus.melody.common.data.WhitelistConfigDTO\$Function".toClassOrNull()?.resolve()?.apply {
            val forceOneGetters = setOf(
                "getSupport3DModel",
                "getCustomDress",
                "getCarouselDress",
                "getSpatialVip",
                "getPromptVolume",
                "getShareCustomEq",
                "getWearingVideoTutorial",
            )
            method {
                name { it in forceOneGetters }
                returnType = Int::class
            }.forEach { m ->
                m.intercept { 1 }
            }
            // Clear dress/theme filter blacklist so previously installed or CN-only themes aren't hidden
            firstMethodOrNull {
                name = "getDressFilterList"
                emptyParameters()
            }?.intercept { emptyList<String>() }
        }

        // 4. Force VFX 3D ModelViewer PerformanceLevel.High & disable LightOS gate
        val perfLevelEnum = "com.oplusos.vfxmodelviewer.view.PerformanceChecker\$PerformanceLevel".toClassOrNull()
        val highLevel = runCatching {
            perfLevelEnum?.getDeclaredField("High")?.get(null)
        }.getOrNull()
        if (highLevel != null) {
            "com.oplusos.vfxmodelviewer.view.PerformanceChecker".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "getPerformanceLevel"
                    emptyParameters()
                }?.intercept { highLevel }
            }
            "com.oplusos.vfxmodelviewer.view.ModelViewer\$Companion".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "getPerformanceLevel"
                    emptyParameters()
                }?.intercept { highLevel }
            }
        }

        // Prevent PhoneUtils.isOplusOsLight (O.u) from blocking 3D model
        "com.oplus.melody.common.util.O".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "u"
                emptyParameters()
                returnType = Boolean::class
            }?.intercept { false }
        }

        // Log MelodyDetailModelView.c() result for verification
        "com.oplus.melody.ui.widget.MelodyDetailModelView".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "c"
                emptyParameters()
                returnType = Boolean::class
            }?.hook {
                after {
                    YLog.info("RequiemMelody: MelodyDetailModelView.is3DModelSupported() -> $result")
                }
            }
        }
    }
}
