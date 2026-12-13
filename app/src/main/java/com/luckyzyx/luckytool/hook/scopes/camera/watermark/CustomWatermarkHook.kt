package com.luckyzyx.luckytool.hook.scopes.camera.watermark

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.json.JSONObject
import org.luckypray.dexkit.DexKitBridge
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Native ColorOS 16/17 Custom Watermark Hook (works in BOTH OplusCamera & OppoGallery2):
 * 1) Hooks MasterWatermarkJsonReader(Context, MasterWatermarkCustomParams, JSONObject) in BOTH
 *    Camera and Gallery — intercepts the final JSON right before rendering even if Gallery cached
 *    the old JSON on disk in `files/watermark_master/` or Camera received it via GalleryConnection.
 * 2) Hooks MasterWatermarkElementProcessor.readImageFromProvider(Context, String, Params) in BOTH
 *    Camera and Gallery so `bitmapSourceType = 1` decodes custom transparent PNG 1 (left) & PNG 2 (right)
 *    directly from `/sdcard/Pictures/RequiemWatermark/`.
 * 3) Also hooks AssetManager.open(String) and Gallery's drawable loader as a backup for fresh style loads.
 */
class CustomWatermarkHook(private val dexKitBridge: DexKitBridge?) : YukiBaseHooker() {

    private fun decodeCustomLogo(pathOrName: String): Bitmap? {
        val logoPath = when {
            pathOrName == CustomWatermarkConfig.LOGO_PATH ||
                pathOrName.endsWith("/custom_logo.png") ||
                pathOrName.startsWith(CustomWatermarkConfig.LOGO_RES_PREFIX) -> CustomWatermarkConfig.LOGO_PATH
            pathOrName == CustomWatermarkConfig.LOGO_RIGHT_PATH ||
                pathOrName.endsWith("/custom_logo_right.png") ||
                pathOrName.startsWith(CustomWatermarkConfig.LOGO_RIGHT_RES_PREFIX) -> CustomWatermarkConfig.LOGO_RIGHT_PATH
            else -> return null
        }
        val logoFile = File(logoPath)
        if (!logoFile.isFile || !logoFile.canRead()) {
            YLog.warn("RequiemCustomWM: custom logo file missing/unreadable: ${logoFile.absolutePath}")
            return null
        }
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(logoFile.absolutePath, opts)?.also { bmp ->
            YLog.info("RequiemCustomWM: decoded custom logo ${bmp.width}x${bmp.height} from ${logoFile.name}")
        }
    }

    override fun onHook() {
        val prefs = preferences(ModulePrefs)
        if (!prefs.getBoolean("req_cwm_enabled", false)) return

        YLog.info("RequiemCustomWM: active in $packageName (leftLogo=${CustomWatermarkConfig.hasCustomLogoFile()}, rightLogo=${CustomWatermarkConfig.hasCustomRightLogoFile()})")

        // 0. Override market name if user set a custom device name / watermark title
        val customDeviceName = prefs.getString("req_cwm_title", "").takeIf { it.isNotBlank() }
            ?: if (prefs.getBoolean("opcam_custom_wm_name_on", false)) {
                prefs.getString("opcam_custom_wm_name", "").takeIf { it.isNotBlank() }
            } else {
                prefs.getString("custom_model_watermark", "").takeIf { it.isNotBlank() && it != "None" }
            }
        if (customDeviceName != null) {
            "android.os.SystemProperties".toClassOrNull()?.resolve()?.apply {
                method { name = "get" }.forEach { m ->
                    m.hook {
                        before {
                            val key = args.firstOrNull() as? String ?: return@before
                            if (key == "ro.vendor.oplus.market.name" ||
                                key == "ro.vendor.oplus.market.enname" ||
                                key == "ro.product.marketname"
                            ) {
                                result = customDeviceName
                            }
                        }
                    }
                }
            }
        }

        // 1. Hook MasterWatermarkJsonReader.<init>(Context, MasterWatermarkCustomParams, JSONObject) in BOTH Camera & Gallery
        "com.oplus.ocs.ipu.watermark.masterwatermark.MasterWatermarkJsonReader".toClassOrNull()?.resolve()?.apply {
            constructor {}.forEach { ctor ->
                ctor.hook {
                    before {
                        val jsonIdx = args.indexOfFirst { it is JSONObject }
                        if (jsonIdx < 0) return@before
                        val origJson = args[jsonIdx] as? JSONObject ?: return@before
                        val styleId = origJson.optString("styleId", "")
                        if (styleId.isBlank()) return@before
                        val live = CustomWatermarkConfig.load(preferences(ModulePrefs))
                        if (!CustomWatermarkConfig.shouldInterceptStyleId(styleId, live)) return@before
                        runCatching {
                            val customJsonStr = CustomWatermarkConfig.buildJsonForStyleId(styleId, live)
                            args[jsonIdx] = JSONObject(customJsonStr)
                            YLog.info("RequiemCustomWM: replaced MasterWatermarkJsonReader JSON for styleId=$styleId in $packageName (layout=${live.layoutMode}, pos=${live.position})")
                        }.onFailure {
                            YLog.warn("RequiemCustomWM: MasterWatermarkJsonReader JSON build failed -> $it")
                        }
                    }
                }
            }
            YLog.info("RequiemCustomWM: hooked MasterWatermarkJsonReader.<init> in $packageName")
        }

        // 2. Hook MasterWatermarkElementProcessor.readImageFromProvider in BOTH Camera & Gallery
        "com.oplus.ocs.ipu.watermark.masterwatermark.MasterWatermarkElementProcessor".toClassOrNull()?.resolve()?.apply {
            method { name = "readImageFromProvider" }.forEach { m ->
                m.hook {
                    before {
                        val pathArg = args.getOrNull(1) as? String ?: return@before
                        val bmp = decodeCustomLogo(pathArg)
                        if (bmp != null) {
                            result = bmp
                        }
                    }
                }
            }
            YLog.info("RequiemCustomWM: hooked MasterWatermarkElementProcessor.readImageFromProvider in $packageName")
        }

        // 3. Intercept WatermarkMasterStyle JSON asset reads dynamically (both open(String) & open(String, int))
        AssetManager::class.java.resolve().method {
            name = "open"
        }.forEach { m ->
            m.hook {
                before {
                    val assetName = args.getOrNull(0) as? String ?: return@before
                    if (!assetName.startsWith("watermark_master_styles/")) return@before
                    val live = CustomWatermarkConfig.load(preferences(ModulePrefs))
                    if (!CustomWatermarkConfig.shouldInterceptAsset(assetName, live)) return@before
                    runCatching {
                        val json = CustomWatermarkConfig.buildJsonForAsset(assetName, live)
                        result = ByteArrayInputStream(json.toByteArray(Charsets.UTF_8))
                        YLog.info("RequiemCustomWM: served custom asset JSON for $assetName (pos=${live.position}, layout=${live.layoutMode})")
                    }.onFailure {
                        YLog.warn("RequiemCustomWM: JSON build failed for $assetName -> $it")
                    }
                }
            }
        }

        // 4. Backup: Intercept Gallery's drawable-to-Bitmap resource loader for bitmapSourceType=0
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
                        val bmp = decodeCustomLogo(resName)
                        if (bmp != null) {
                            result = bmp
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
