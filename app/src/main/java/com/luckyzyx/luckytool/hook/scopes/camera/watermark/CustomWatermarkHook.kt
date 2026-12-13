package com.luckyzyx.luckytool.hook.scopes.camera.watermark

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Native ColorOS 16/17 Custom Watermark Hook (works in BOTH Gallery & Camera):
 * 1) Hooks AssetManager.open(String) to dynamically serve the user's Custom Watermark Studio
 *    JSON for `watermark_master_styles/text_style_1.json` and/or `personalize_brand_1.json`.
 *    Because settings are read live on every open(), changes take effect without rebuilding.
 * 2) Hooks Gallery's drawable-to-Bitmap loader (`(Context, String, String) -> Bitmap`, e.g. nm6.c)
 *    discovered dynamically via DexKit so any `requiem_custom_wm_logo*` resource name decodes
 *    the user's custom transparent PNG/JPG directly from `/sdcard/Pictures/RequiemWatermark/custom_logo.png`.
 */
class CustomWatermarkHook(private val dexKitBridge: DexKitBridge?) : YukiBaseHooker() {

    override fun onHook() {
        val prefs = preferences(ModulePrefs)
        if (!prefs.getBoolean("req_cwm_enabled", false)) return

        YLog.info("RequiemCustomWM: active in $packageName (logoExists=${CustomWatermarkConfig.hasCustomLogoFile()})")

        // 1. Intercept WatermarkMasterStyle JSON asset reads dynamically
        AssetManager::class.java.resolve().firstMethodOrNull {
            name = "open"
            parameters(String::class)
        }?.hook {
            before {
                val assetName = args.getOrNull(0) as? String ?: return@before
                if (!assetName.startsWith("watermark_master_styles/")) return@before
                val live = CustomWatermarkConfig.load(preferences(ModulePrefs))
                if (!CustomWatermarkConfig.shouldInterceptAsset(assetName, live)) return@before
                runCatching {
                    val json = CustomWatermarkConfig.buildJsonForAsset(assetName, live)
                    result = ByteArrayInputStream(json.toByteArray(Charsets.UTF_8))
                    YLog.info("RequiemCustomWM: served custom JSON for $assetName (pos=${live.position}, layout=${live.layoutMode})")
                }.onFailure {
                    YLog.warn("RequiemCustomWM: JSON build failed for $assetName -> $it")
                }
            }
        }

        // 2. Intercept Gallery's bitmap resource loader for custom PNG/JPG logo
        if (dexKitBridge != null && (packageName.contains("gallery"))) {
            hookGalleryCustomLogoLoader(dexKitBridge)
        }
    }

    private fun hookGalleryCustomLogoLoader(bridge: DexKitBridge) {
        val cl = appClassLoader ?: return
        runCatching {
            val candidates = bridge.findMethod {
                searchPackages("com.oplus.aiunit.vision")
                matcher {
                    returnType = Bitmap::class.java.name
                    paramTypes(Context::class.java.name, String::class.java.name, String::class.java.name)
                    invokeMethods {
                        add { name = "getIntrinsicWidth" }
                        add { name = "getIntrinsicHeight" }
                    }
                }
            }
            if (candidates.isEmpty()) {
                YLog.warn("RequiemCustomWM: Gallery logo loader method not found via DexKit")
                return
            }
            candidates.forEach { methodData ->
                methodData.getMethodInstance(cl).hook {
                    before {
                        val resName = args.getOrNull(1) as? String ?: return@before
                        if (!resName.startsWith(CustomWatermarkConfig.LOGO_RES_PREFIX)) return@before
                        val logoFile = File(CustomWatermarkConfig.LOGO_PATH)
                        if (!logoFile.isFile || !logoFile.canRead()) {
                            YLog.warn("RequiemCustomWM: custom logo file missing/unreadable: ${logoFile.absolutePath}")
                            return@before
                        }
                        val opts = BitmapFactory.Options().apply {
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                        val bmp = BitmapFactory.decodeFile(logoFile.absolutePath, opts)
                        if (bmp != null) {
                            result = bmp
                            YLog.info("RequiemCustomWM: loaded custom logo ${bmp.width}x${bmp.height} for $resName")
                        }
                    }
                }
            }
            YLog.info("RequiemCustomWM: hooked ${candidates.size} Gallery logo loader(s)")
        }.onFailure {
            YLog.warn("RequiemCustomWM: hookGalleryCustomLogoLoader failed -> $it")
        }
    }
}
