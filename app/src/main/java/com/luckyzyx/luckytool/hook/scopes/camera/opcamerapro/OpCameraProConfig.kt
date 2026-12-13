package com.luckyzyx.luckytool.hook.scopes.camera.opcamerapro

import android.annotation.SuppressLint
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.xposed.prefs.YukiHookPrefsBridge
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class MergeStrategy {
    SKIP,
    OVERRIDE,
}

data class VendorTagEntry(
    val vendorTag: String,
    val type: String,
    val count: String,
    val value: Any,
)

data class OpCamVendorSettings(
    val enable25MP: Boolean = false,
    val enableMasterMode: Boolean = false,
    val enableMasterRawMax: Boolean = false,
    val enablePortraitZoom: Boolean = false,
    val enable720p60fps: Boolean = false,
    val enableSlowVideo480fps: Boolean = false,
    val enableNewMacroMode: Boolean = false,
    val enableMacroTele: Boolean = false,
    val enableMacroDepthFusion: Boolean = false,
    val enableHeifBlurEdit: Boolean = false,
    val enableStyleEffect: Boolean = false,
    val enableScaleFocus: Boolean = false,
    val enableLivePhotoFovOptimize: Boolean = false,
    val enable10bitPhoto: Boolean = false,
    val enableHeifLivePhoto: Boolean = false,
    val enable10bitLivePhoto: Boolean = false,
    val enableTolStyleFilter: Boolean = false,
    val enableMasterFilter: Boolean = false,
    val enableGrandTourFilter: Boolean = false,
    val enableDesertFilter: Boolean = false,
    val enableVignetteGrainFilter: Boolean = false,
    val enableJzkMovieFilter: Boolean = false,
    val enableNewBeautyMenu: Boolean = false,
    val enableSuperTextScanner: Boolean = false,
    val enableSoftLightPhotoMode: Boolean = false,
    val enableSoftLightNightMode: Boolean = false,
    val enableSoftLightProMode: Boolean = false,
    val enableMeisheFilter: Boolean = false,
    val enablePreviewHdr: Boolean = false,
    val enableVideoAutoFps: Boolean = false,
    val enableQuickLaunch: Boolean = false,
    val enableLivePhotoHighBitrate: Boolean = false,
    val livePhotoBitrate: Int = 45,
    val livePhotoMaxDuration: Int = 3200,
    val livePhotoMinDuration: Int = 500,
    val enableVideoStopSoundImmediate: Boolean = false,
    val enableForcePortraitForThirdParty: Boolean = false,
    val enableFrontCameraZoom: Boolean = false,
    val enablePortraitRearFlash: Boolean = false,
    val enableAiHdSwitch: Boolean = false,
    val enableTeleSdsr: Boolean = false,
    val enableDolbyVideo: Boolean = false,
    val enableDolbyVideo60fps: Boolean = false,
    val enableDolbyVideoSat: Boolean = false,
    val enableFrontDolbyVideo: Boolean = false,
    val enableVideoLockLens: Boolean = false,
    val enableVideoLockWb: Boolean = false,
    val enableMicStatusCheck: Boolean = false,
    val enableJiangWenFilter: Boolean = false,
    val aiHdZoomValue: Int = 60,
    val teleSdsrZoomValue: Int = 20,
    val enableHasselbladWatermarkGuide: Boolean = false,
    val enableHasselbladWatermark: Boolean = false,
    val enableHasselbladWatermarkDefault: Boolean = false,
    val enableGlobalEv: Boolean = false,
    val enableOs15NewFilter: Boolean = false,
    val enableSwitchLensFocalLength: Boolean = false,
    val enableMotionCapture: Boolean = false,
    val enable4K120fpsVideo: Boolean = false,
    val enable1080p120fpsVideo: Boolean = false,
    val enableDolbyVideo120fps: Boolean = false,
    val enableMultiFrameBurstShot: Boolean = false,
    val enableVideoSoundFocus: Boolean = false,
    val enableFront4KVideo: Boolean = false,
    val enableAiScenePreset: Boolean = false,
    val enableISOExtension: Boolean = false,
    val enableLivePhoto: Boolean = false,
    val enableMasterModeLivePhoto: Boolean = false,
    val enableSoftLightFilter: Boolean = false,
    val enableFlashFilter: Boolean = false,
    val enableXPAN: Boolean = false,
    val enableGRFilter: Boolean = false,
    val unlockFilterInMasterMode: Boolean = false,
    val enableGRWatermark: Boolean = false,
    val enableLUMO: Boolean = false,
    val enableHasselbladHighPixel: Boolean = false,
    val enableLiquidGlassUi: Boolean = false,
    val enableHasselbladOrangeUi: Boolean = false,
    val enableForceHdrButton: Boolean = false,
    val enableForceDolbyButton: Boolean = false,
    val enableCustomWatermarkName: Boolean = false,
    val deviceName: String = "",
)

data class OpGallerySettings(
    val enableAIComposition: Boolean = false,
    val enableAIEliminate: Boolean = false,
    val enableAIDeblur: Boolean = false,
    val enableAIQualityEnhance: Boolean = false,
    val enableAIDeReflection: Boolean = false,
    val enableAIBestTake: Boolean = false,
    val enableOliveCoverProXDR: Boolean = false,
    val enableLumoWatermark: Boolean = false,
    val enableAILighting: Boolean = false,
    val enableHasselbladWatermark: Boolean = false,
    val enableGRWatermark: Boolean = false,
)

object OpCameraProConfig {
    private const val TAG = "RequiemOpCamPro"
    @SuppressLint("SdCardPath")
    private const val LEGACY_CONFIG_PATH = "/sdcard/Android/OplusCameraPro/config.json"

    private fun readLegacyJson(): JSONObject? = runCatching {
        val f = File(LEGACY_CONFIG_PATH)
        if (f.isFile && f.canRead()) JSONObject(f.readText()) else null
    }.getOrNull()

    fun isEnabled(prefs: YukiHookPrefsBridge): Boolean =
        prefs.getBoolean("opcam_pro_enabled", false)

    fun loadCameraSettings(prefs: YukiHookPrefsBridge): OpCamVendorSettings {
        val useLegacy = prefs.getBoolean("opcam_use_legacy_json", true)
        val legacyV = if (useLegacy) readLegacyJson()?.optJSONObject("vendorTags") else null
        fun b(key: String, legacyKey: String): Boolean =
            prefs.getBoolean(key, false) || (legacyV?.optBoolean(legacyKey, false) == true)
        fun s(key: String, legacyKey: String): String {
            val v = prefs.getString(key, "")
            return if (v.isNotBlank()) v else legacyV?.optString(legacyKey, "").orEmpty()
        }
        return OpCamVendorSettings(
            enable25MP = b("opcam_25mp", "enable25MP"),
            enableMasterMode = b("opcam_master_mode", "enableMasterMode"),
            enableMasterRawMax = b("opcam_master_raw_max", "enableMasterRawMax"),
            enablePortraitZoom = b("opcam_portrait_zoom", "enablePortraitZoom"),
            enable720p60fps = b("opcam_720p60", "enable720p60fps"),
            enableSlowVideo480fps = b("opcam_slow480", "enableSlowVideo480fps"),
            enableNewMacroMode = b("opcam_new_macro", "enableNewMacroMode"),
            enableMacroTele = b("opcam_macro_tele", "enableMacroTele"),
            enableMacroDepthFusion = b("opcam_macro_depth", "enableMacroDepthFusion"),
            enableHeifBlurEdit = b("opcam_heif_blur", "enableHeifBlurEdit"),
            enableStyleEffect = b("opcam_style_effect", "enableStyleEffect"),
            enableScaleFocus = b("opcam_scale_focus", "enableScaleFocus"),
            enableLivePhotoFovOptimize = b("opcam_live_fov", "enableLivePhotoFovOptimize"),
            enable10bitPhoto = b("opcam_10bit_photo", "enable10bitPhoto"),
            enableHeifLivePhoto = b("opcam_heif_live", "enableHeifLivePhoto"),
            enable10bitLivePhoto = b("opcam_10bit_live", "enable10bitLivePhoto"),
            enableTolStyleFilter = b("opcam_tol_filter", "enableTolStyleFilter"),
            enableMasterFilter = b("opcam_master_filter", "enableMasterFilter"),
            enableGrandTourFilter = b("opcam_grand_tour_filter", "enableGrandTourFilter"),
            enableDesertFilter = b("opcam_desert_filter", "enableDesertFilter"),
            enableVignetteGrainFilter = b("opcam_vignette_filter", "enableVignetteGrainFilter"),
            enableJzkMovieFilter = b("opcam_jzk_filter", "enableJzkMovieFilter"),
            enableNewBeautyMenu = b("opcam_beauty_menu", "enableNewBeautyMenu"),
            enableSuperTextScanner = b("opcam_super_text", "enableSuperTextScanner"),
            enableSoftLightPhotoMode = b("opcam_soft_photo", "enableSoftLightPhotoMode"),
            enableSoftLightNightMode = b("opcam_soft_night", "enableSoftLightNightMode"),
            enableSoftLightProMode = b("opcam_soft_pro", "enableSoftLightProMode"),
            enableMeisheFilter = b("opcam_meishe_filter", "enableMeisheFilter"),
            enablePreviewHdr = b("opcam_preview_hdr", "enablePreviewHdr"),
            enableVideoAutoFps = b("opcam_video_autofps", "enableVideoAutoFps"),
            enableQuickLaunch = b("opcam_quick_launch", "enableQuickLaunch"),
            enableLivePhotoHighBitrate = b("opcam_live_bitrate_on", "enableLivePhotoHighBitrate"),
            livePhotoBitrate = legacyV?.optInt("livePhotoBitrate", 45) ?: 45,
            livePhotoMaxDuration = legacyV?.optInt("livePhotoMaxDuration", 3200) ?: 3200,
            livePhotoMinDuration = legacyV?.optInt("livePhotoMinDuration", 500) ?: 500,
            enableVideoStopSoundImmediate = b("opcam_video_stop_sound", "enableVideoStopSoundImmediate"),
            enableForcePortraitForThirdParty = b("opcam_3p_portrait", "enableForcePortraitForThirdParty"),
            enableFrontCameraZoom = b("opcam_front_zoom", "enableFrontCameraZoom"),
            enablePortraitRearFlash = b("opcam_portrait_flash", "enablePortraitRearFlash"),
            enableAiHdSwitch = b("opcam_ai_hd", "enableAiHdSwitch"),
            enableTeleSdsr = b("opcam_tele_sdsr", "enableTeleSdsr"),
            enableDolbyVideo = b("opcam_dolby_video", "enableDolbyVideo"),
            enableDolbyVideo60fps = b("opcam_dolby_60", "enableDolbyVideo60fps"),
            enableDolbyVideoSat = b("opcam_dolby_sat", "enableDolbyVideoSat"),
            enableFrontDolbyVideo = b("opcam_front_dolby", "enableFrontDolbyVideo"),
            enableVideoLockLens = b("opcam_lock_lens", "enableVideoLockLens"),
            enableVideoLockWb = b("opcam_lock_wb", "enableVideoLockWb"),
            enableMicStatusCheck = b("opcam_mic_check", "enableMicStatusCheck"),
            enableJiangWenFilter = b("opcam_jiangwen_filter", "enableJiangWenFilter"),
            aiHdZoomValue = legacyV?.optInt("aiHdZoomValue", 60) ?: 60,
            teleSdsrZoomValue = legacyV?.optInt("teleSdsrZoomValue", 20) ?: 20,
            enableHasselbladWatermarkGuide = b("opcam_hasselblad_wm", "enableHasselbladWatermarkGuide"),
            enableHasselbladWatermark = b("opcam_hasselblad_wm", "enableHasselbladWatermark"),
            enableHasselbladWatermarkDefault = b("opcam_hasselblad_wm_default", "enableHasselbladWatermarkDefault"),
            enableGlobalEv = b("opcam_global_ev", "enableGlobalEv"),
            enableOs15NewFilter = b("opcam_os15_filter", "enableOs15NewFilter"),
            enableSwitchLensFocalLength = b("opcam_switch_focal", "enableSwitchLensFocalLength"),
            enableMotionCapture = b("opcam_motion_capture", "enableMotionCapture"),
            enable4K120fpsVideo = b("opcam_4k120", "enable4K120fpsVideo"),
            enable1080p120fpsVideo = b("opcam_1080p120", "enable1080p120fpsVideo"),
            enableDolbyVideo120fps = b("opcam_dolby_120", "enableDolbyVideo120fps"),
            enableMultiFrameBurstShot = b("opcam_burst_shot", "enableMultiFrameBurstShot"),
            enableVideoSoundFocus = b("opcam_sound_focus", "enableVideoSoundFocus"),
            enableFront4KVideo = b("opcam_front_4k", "enableFront4KVideo"),
            enableAiScenePreset = b("opcam_ai_scene", "enableAiScenePreset"),
            enableISOExtension = b("opcam_iso_ext", "enableISOExtension"),
            enableLivePhoto = b("opcam_live_photo", "enableLivePhoto"),
            enableMasterModeLivePhoto = b("opcam_master_live", "enableMasterModeLivePhoto"),
            enableSoftLightFilter = b("opcam_soft_filter", "enableSoftLightFilter"),
            enableFlashFilter = b("opcam_flash_filter", "enableFlashFilter"),
            enableXPAN = b("opcam_xpan", "enableXPAN"),
            enableGRFilter = b("opcam_gr_filter", "enableGRFilter"),
            unlockFilterInMasterMode = b("opcam_unlock_master_filters", "unlockFilterInMasterMode"),
            enableGRWatermark = b("opcam_gr_wm", "enableGRWatermark"),
            enableLUMO = b("opcam_lumo", "enableLUMO"),
            enableHasselbladHighPixel = b("opcam_hasselblad_hp", "enableHasselbladHighPixel"),
            enableLiquidGlassUi = b("opcam_liquid_glass_ui", "enableLiquidGlassUi"),
            enableHasselbladOrangeUi = b("opcam_hasselblad_orange_ui", "enableHasselbladOrangeUi"),
            enableForceHdrButton = b("opcam_force_hdr_button", "enableForceHdrButton"),
            enableForceDolbyButton = b("opcam_force_dolby_button", "enableForceDolbyButton"),
            enableCustomWatermarkName = b("opcam_custom_wm_name_on", "enableCustomWatermarkName"),
            deviceName = s("opcam_custom_wm_name", "deviceName"),
        )
    }

    fun loadGallerySettings(prefs: YukiHookPrefsBridge): OpGallerySettings {
        val useLegacy = prefs.getBoolean("opcam_use_legacy_json", true)
        val legacy = if (useLegacy) readLegacyJson() else null
        val legacyG = legacy?.optJSONObject("gallerySettings")
        val legacyV = legacy?.optJSONObject("vendorTags")
        fun bg(key: String, legacyKey: String): Boolean =
            prefs.getBoolean(key, false) || (legacyG?.optBoolean(legacyKey, false) == true)
        fun bv(key: String, legacyKey: String): Boolean =
            prefs.getBoolean(key, false) || (legacyV?.optBoolean(legacyKey, false) == true)
        return OpGallerySettings(
            enableAIComposition = bg("opgal_ai_composition", "enableAIComposition"),
            enableAIEliminate = bg("opgal_ai_eliminate", "enableAIEliminate"),
            enableAIDeblur = bg("opgal_ai_deblur", "enableAIDeblur"),
            enableAIQualityEnhance = bg("opgal_ai_enhance", "enableAIQualityEnhance"),
            enableAIDeReflection = bg("opgal_ai_dereflection", "enableAIDeReflection"),
            enableAIBestTake = bg("opgal_ai_best_take", "enableAIBestTake"),
            enableOliveCoverProXDR = bg("opgal_olive_proxdr", "enableOliveCoverProXDR"),
            enableLumoWatermark = bg("opgal_lumo_wm", "enableLumoWatermark"),
            enableAILighting = bg("opgal_ai_lighting", "enableAILighting"),
            enableHasselbladWatermark = bv("opcam_hasselblad_wm", "enableHasselbladWatermark"),
            enableGRWatermark = bv("opcam_gr_wm", "enableGRWatermark"),
        )
    }

    fun isOplusCameraConfig(configName: String): Boolean =
        configName.contains("oplus_camera_config", ignoreCase = true)

    fun buildVendorTagMap(settings: OpCamVendorSettings, osCode: Int): Map<String, String> {
        val entries = mutableListOf<VendorTagEntry>()
        collectVendorTags(settings, osCode, entries)
        val map = LinkedHashMap<String, String>(entries.size)
        for (e in entries) {
            map[e.vendorTag] = e.value.toString()
        }
        return map
    }

    fun patchCameraConfigJson(originalJson: String, settings: OpCamVendorSettings, osCode: Int): String {
        return try {
            val isObjectWithFileData = !originalJson.trim().startsWith("[") &&
                originalJson.contains("\"file_data\"")
            val jsonObject = if (isObjectWithFileData) JSONObject(originalJson) else null
            val jsonArray = jsonObject?.getJSONArray("file_data") ?: JSONArray(originalJson)

            val tagIndexMap = HashMap<String, Int>(jsonArray.length())
            for (i in 0 until jsonArray.length()) {
                val tag = jsonArray.optJSONObject(i)?.optString("VendorTag").orEmpty()
                if (tag.isNotEmpty()) tagIndexMap[tag] = i
            }

            val toApply = mutableListOf<VendorTagEntry>()
            collectVendorTags(settings, osCode, toApply)
            if (toApply.isEmpty()) return originalJson

            toApply.forEach { entry ->
                val obj = JSONObject().apply {
                    put("VendorTag", entry.vendorTag)
                    put("Type", entry.type)
                    put("Count", entry.count)
                    put("Value", entry.value)
                }
                val idx = tagIndexMap[entry.vendorTag]
                if (idx != null) jsonArray.put(idx, obj) else jsonArray.put(obj)
            }

            if (jsonObject != null) {
                jsonObject.put("file_data", jsonArray)
                jsonObject.toString(4)
            } else {
                jsonArray.toString(4)
            }
        } catch (t: Throwable) {
            YLog.warn("$TAG: patchCameraConfigJson failed -> $t")
            originalJson
        }
    }

    private fun addTag(
        out: MutableList<VendorTagEntry>,
        entry: VendorTagEntry,
        strategy: MergeStrategy = MergeStrategy.OVERRIDE,
    ) {
        val existing = out.indexOfFirst { it.vendorTag == entry.vendorTag }
        when {
            existing == -1 -> out.add(entry)
            strategy == MergeStrategy.OVERRIDE -> out[existing] = entry
        }
    }

    fun collectVendorTags(settings: OpCamVendorSettings, osCode: Int, out: MutableList<VendorTagEntry>) {
            try {
                // 每次添加配置前先重新加载，确保使用最新配置
                // prefs loaded dynamically

                val vendorTags = settings

                // 25MP Turbo RAW Resolution Enhance
                if (vendorTags.enable25MP) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.turboraw.re.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.turboraw.re.open.bydefault",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.main.full.qbc.output.sizes",
                            "Int32",
                            "10",
                            "5888x4416x5888x3312x5888x2704x5888x2174x4416x4416"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // Master Mode (Version 2)
                if (vendorTags.enableMasterMode) {
                    addTag(out,
                        VendorTagEntry(
                            "com.oplus.feature.master.mode.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out,
                        VendorTagEntry(
                            "com.oplus.feature.master.ui.mode.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.master.mode.version",
                            "Float",
                            "1",
                            "2.0"
                        ),
                        MergeStrategy.OVERRIDE
                    )
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.camera.feature.super_text_two",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.camera.feature.super_text",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.camera.master.video.type",
    //                        "int32",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.feature.none.sat.rear.mode",
    //                        "String",
    //                        "1",
    //                        "underWater"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.feature.under.water.mode.support",
    //                        "String",
    //                        "8",
    //                        "1,120,187,259,1,0,-1,515"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
                }

                // 大师模式 RAW MAX 格式
                if (vendorTags.enableMasterRawMax) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.master.hq.raw.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 人像模式变焦
                if (vendorTags.enablePortraitZoom) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.rear.portrait.zoom.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    // addTag(out, 
                    //     VendorTagEntry(
                    //         "com.oplus.portrait.photo.ratio.support",
                    //         "Byte",
                    //         "1",
                    //         "1"
                    //     ),
                    //     MergeStrategy.OVERRIDE
                    // )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.save.portrait.zoom.value",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.portrait.preview.rear.sizes",
                            "Int32",
                            "8",
                            "1280x960x960x960x1664x936x2112x960"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.rear.sub.portrait.previewsize",
                            "Int32",
                            "8",
                            "320x240x240x240x416x234x528x240"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 720P 60FPS Video
                if (vendorTags.enable720p60fps) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.video.720p.60fps.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 慢动作视频超广角480FPS
                if (vendorTags.enableSlowVideo480fps) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.slowvideo.ultra.wide.480fps.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 新版微距模式
                if (vendorTags.enableNewMacroMode) {
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.feature.macro.closeup.max.zoom.value",
    //                        "Float",
    //                        "1",
    //                        "30.0" // 提高变焦倍率至30x
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.tilt.shift.macro.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 微距模式调用长焦
                if (vendorTags.enableMacroTele) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.macro.closeup.none.sat.tele.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 微距景深融合
                if (vendorTags.enableMacroDepthFusion) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.macro.depth.of.field.fusion.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // HEIF模式下相册支持编辑背景虚化
                if (vendorTags.enableHeifBlurEdit) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.heif.blur.edit.in.gallery.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 后置人像模式预览大小


                // 大师模式-滤镜参数预设
                if (vendorTags.enableStyleEffect) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.effect.style.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 大师模式-Pro-放大对焦
                if (vendorTags.enableScaleFocus) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.feature.scale.focus",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 实况照片fov优化
                if (vendorTags.enableLivePhotoFovOptimize) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.livephoto.support.fov.optimize",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 10bit照片
                if (vendorTags.enable10bitPhoto) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.10bits.heic.encode.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 实况HEIF照片
                if (vendorTags.enableHeifLivePhoto) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.heif.support.livephoto",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                } else {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.heif.support.livephoto",
                            "Byte",
                            "1",
                            "0"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 实况10bit照片
                if (vendorTags.enable10bitLivePhoto) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.livephoto.support.10bit",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                } else {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.livephoto.support.10bit",
                            "Byte",
                            "1",
                            "0"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 光影有声滤镜
                if (vendorTags.enableTolStyleFilter) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.tol.style.filter.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // grand tour系列滤镜
                if (vendorTags.enableGrandTourFilter) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.support.grand.tour.filter",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

    //            // 沙漠系列滤镜
    //            if (vendorTags.enableDesertFilter) {
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.desert.filter.type.support",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //            }

    //            // vignette grain 滤镜
    //            if (vendorTags.enableVignetteGrainFilter) {
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.vignette.grain.filter.type.support",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //            }

                // 姜文滤镜
                if (vendorTags.enableJiangWenFilter) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.director.filter.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.director.filter.rus",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 贾樟柯滤镜
                if (vendorTags.enableJzkMovieFilter) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.support.jzk.movie.filter",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.support.filter.watermark.list",
                            "String",
                            "1",
                            "jzk-movie.cube.rgb.bin"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 新版美颜菜单
                if (vendorTags.enableNewBeautyMenu) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.ocs.camera.ipu.face.beauty.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.facebeauty.version",
                            "Int32",
                            "1",
                            "7"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.face.beauty.custom.menu.version",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.custom.beauty.back.camera.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.face.beauty.custom.menu.refinement.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

    //            // 超级文本扫描
    //            if (vendorTags.enableSuperTextScanner) {
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.feature.super.text.scanner.support",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //            }

                // 照片模式柔光滤镜
                if (vendorTags.enableSoftLightPhotoMode) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.ocs.camera.ipu.soft.light.photo.mode.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 夜景模式柔光滤镜
                if (vendorTags.enableSoftLightNightMode) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.ocs.camera.ipu.soft.light.night.mode.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 大师模式柔光滤镜
                if (vendorTags.enableSoftLightProMode) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.ocs.camera.ipu.soft.light.professional.mode.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

    //            // meishe 系列滤镜
    //            if (vendorTags.enableMeisheFilter) {
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.ocs.camera.ipu.meishe.filter.support",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //            }

                // 视频自动帧率
                if (vendorTags.enableVideoAutoFps) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.video.auto.fps.setting.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 双击音量键快捷启动相机
                if (vendorTags.enableQuickLaunch) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.quick.launch.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 实况视频码率
                if (vendorTags.enableLivePhotoHighBitrate) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.livephoto.video.bitrate",
                            "Int32",
                            "1",
                            vendorTags.livePhotoBitrate.toString()
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 实况照片时长
                addTag(out, 
                    VendorTagEntry(
                        "com.oplus.camera.livephoto.video.max.duration",
                        "Int32",
                        "1",
                        vendorTags.livePhotoMaxDuration.toString()
                    ),
                    MergeStrategy.OVERRIDE
                )

                addTag(out, 
                    VendorTagEntry(
                        "com.oplus.camera.livephoto.video.min.duration",
                        "Int32",
                        "1",
                        vendorTags.livePhotoMinDuration.toString()
                    ),
                    MergeStrategy.OVERRIDE
                )

                // 停止录制立即播放提示音
                if (vendorTags.enableVideoStopSoundImmediate) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.video.stop.record.sound.play.immediate",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

    //            // 第三方app调用官方相机时可以选择人像模式
    //            if (vendorTags.enableForcePortraitForThirdParty) {
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.force.portrait.when.parse.intent",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //            }

                // 前置拍照变焦
                if (vendorTags.enableFrontCameraZoom) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.front.camera.wide.zoom.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 人像模式后置闪光灯
                if ((osCode >= 35) && vendorTags.enablePortraitRearFlash) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.portrait.rear.flash.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // AI 超清望远算法相关功能
                if (vendorTags.enableAiHdSwitch) {
                    // AI 超清望远算法介入倍率
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.ai.hd.zoom.value.default",
                            "Float",
                            "1",
                            vendorTags.aiHdZoomValue.toString()
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // AI 超清望远算法
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.ai.hd.switch.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 超清长焦算法相关功能
                if (vendorTags.enableTeleSdsr) {
                    // 超清长焦算法介入倍率
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.ai.hd.gan.zoom.value",
                            "float",
                            "1",
                            vendorTags.teleSdsrZoomValue.toString()
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 超清长焦算法
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.tele.sdsr.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 杜比视频60fps
                if (vendorTags.enableDolbyVideo60fps) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.video.dv.60fps.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 长焦杜比视频
                if (vendorTags.enableDolbyVideoSat) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.video.dv.sat.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 前置杜比视频
                if (vendorTags.enableFrontDolbyVideo) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.video.front.dv.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 杜比视频支持
                if (vendorTags.enableDolbyVideo) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.video.dv.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 视频录制支持锁定镜头
                if (vendorTags.enableVideoLockLens) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.video.lock.lens.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 锁定镜头变焦范围配置
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.video.lock.lens.zoom.range",
                            "Float",
                            "8",
                            "0.6, 4, 1, 6, 3, 18, 6, 18"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 视频录制锁定白平衡
                if (vendorTags.enableVideoLockWb) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.video.lock.wb.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 视频录制检测麦克风状态
                if (vendorTags.enableMicStatusCheck) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.mic.status.check.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 哈苏水印相关功能
                if (vendorTags.enableHasselbladWatermark) {
                    // 哈苏水印指导支持
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.hasselblad.watermark.guide.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 启用哈苏风格
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.use.hasselblad.style.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 自定义哈苏水印
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.support.custom.hasselblad.watermark",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 哈苏水印默认开启
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.support.custom.hasselblad.watermark.sellmode.default.open",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // EV调节功能
                if (vendorTags.enableGlobalEv) {
                    // 照片EV调节
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.global.ev.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 视频EV调节
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.video.global.ev.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 人像EV调节
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.portrait.global.ev.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // ColorOS15新机滤镜
                if (vendorTags.enableOs15NewFilter) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.os15.new.filter.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 点击变焦倍率切换焦距
                if (vendorTags.enableSwitchLensFocalLength) {
                    // 启用点击变焦倍率切换焦距
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.switch.lens.focal.length.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 通用焦距定义
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.available.more.lens.focal.length",
                            "String",
                            "5",
                            "1.22(28),1.52(35),3.7(85),13.43(300),30(668)"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // SAT模式焦距定义
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.available.sat.more.lens.focal.length",
                            "String",
                            "5",
                            "1.22(28),1.52(35),3.7(85),13.43(300),30(668)"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 非SAT模式焦距定义
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.available.none.sat.more.lens.focal.length",
                            "String",
                            "5",
                            "1.22(28),1.52(35),3.7(85),13.43(300),30(668)"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 人像模式非SAT焦距定义
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.available.none.sat.portrait.lens.focal.length",
                            "String",
                            "2",
                            "1.52(35),3.7(85)"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 人像模式35mm焦距点
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.portrait.zoom.point.focal.length.35mm.value",
                            "Float",
                            "1",
                            "1.52"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 运动模式
                if (vendorTags.enableMotionCapture) {
                    // 启用运动模式
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.motion.capture.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 启用运动模式SAT
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.motion.capture.sat.support",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )

                    // 运动模式最大变焦值
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.motion.capture.max.zoom.value",
                            "Float",
                            "1",
                            "30.0"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 4K 120FPS视频
                if (vendorTags.enable4K120fpsVideo) {
                    // 启用4K 120FPS视频
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.video.4k.120fps.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 启用120FPS指导
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.120fps.guide.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 4K 120FPS视频变焦范围
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.video.4k.120fps.zoom.range",
                            "Float",
                            "2",
                            "1,10"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 4K 120FPS视频最大变焦列表
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.video.4k120fps.max.zoom.list",
                            "Float",
                            "3",
                            "1,2.9,10"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 1080P 120FPS视频
                if (vendorTags.enable1080p120fpsVideo) {
                    // 启用1080P 120FPS视频
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.video.1080p.120fps.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 1080P 120FPS视频变焦范围
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.video.1080p.120fps.zoom.range",
                            "Float",
                            "2",
                            "1,10"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 1080P 120FPS视频最大变焦列表
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.video.1080p120fps.max.zoom.list",
                            "Float",
                            "3",
                            "1,2.9,10"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 杜比视界120FPS视频
                if (vendorTags.enableDolbyVideo120fps) {
                    // 启用杜比视界120FPS视频
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.video.dv.120fps.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 无影抓拍
                if (vendorTags.enableMultiFrameBurstShot) {
                    // 启用无影抓拍
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.support.multi.frame.burst.shot",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    // 启用无影抓拍集群
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.support.multi.frame.burst.shot.cluster",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 声音聚焦
                if (vendorTags.enableVideoSoundFocus) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.video.sound.focus.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // 前置4K视频
                if (vendorTags.enableFront4KVideo) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.front.video.4k.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // AI场景预设
                if (vendorTags.enableAiScenePreset) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.ai.scene.preset.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.preset.scene.detect.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // Live Photo
                if (vendorTags.enableLivePhoto) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.livephoto.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.livephoto.color.dataspace.value",
                            "String",
                            "3",
                            "1,2,2"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.livephoto.gyro.threshould.vector",
                            "Float",
                            "2",
                            "2.6, 2.6"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.livephoto.clear.video",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.livephoto.video.bitrate",
                            "Int32",
                            "1",
                            vendorTags.livePhotoBitrate.toString()
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.livephoto.video.max.duration",
                            "Int32",
                            "1",
                            vendorTags.livePhotoMaxDuration.toString()
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.livephoto.video.min.duration",
                            "Int32",
                            "1",
                            vendorTags.livePhotoMinDuration.toString()
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                if (vendorTags.enableMasterModeLivePhoto) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.livephoto.mastermode.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    if (!(osCode >= 35)) {
                        addTag(out, 
                            VendorTagEntry(
                                "com.oplus.camera.livephoto.enable.eis",
                                "Byte",
                                "1",
                                "0"
                            ),
                            MergeStrategy.OVERRIDE
                        )
                        addTag(out, 
                            VendorTagEntry(
                                "com.oplus.camera.livephoto.enable.frc",
                                "Byte",
                                "1",
                                "0"
                            ),
                            MergeStrategy.OVERRIDE
                        )
                    }
                }

                if (vendorTags.enableSoftLightFilter) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.soft.light.filter.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                if (vendorTags.enableFlashFilter) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.flash.filter.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                if ((osCode >= 35) && vendorTags.enableXPAN) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.xpan.mode.version",
                            "Int32",
                            "1",
                            "3"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.xpan.mode.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.xpan.legacy.ui.style",
                            "Byte",
                            "1",
                            "0"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                if (!(osCode >= 35) && vendorTags.enableStyleEffect) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.master.mode.vignette.process.in.lsc.and.soft",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.feature.master.mode.vignette.process.in.lsc",
                            "Byte",
                            "1",
                            "0"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                if ((osCode >= 35) && vendorTags.enablePreviewHdr) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.ai.perception.detect.support",
                            "Byte",
                            "1",
                            "0"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.preview.hdr.brightness.ratio",
                            "Float",
                            "1",
                            "5"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.preview.hdr.video.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.preview.hdr.video.brightness.ratio",
                            "Float",
                            "1",
                            "5"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.capture.hdr.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.preview.hdr.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.preview.hdr.transform.support",
                            "Byte",
                            "1",
                            "0"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.preview.merge.hdr.transform.support",
                            "Byte",
                            "1",
                            "0"
                        ),
                        MergeStrategy.OVERRIDE
                    )
    //
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.camera.preview.hdr.transform.lut.video.support",
    //                        "Byte",
    //                        "1",
    //                        "0"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.preview.hdr.cap.mode.value",
                            "String",
                            "5",
                            "common,night,highPixel,sticker,idPhoto"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.capture.hdr.cap.mode.value",
                            "String",
                            "6",
                            "common,portrait,night,highPixel,sticker,idPhoto"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.camera.preview.hdr.livephoto.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                }

                if ((osCode >= 34) && vendorTags.enableLUMO) {
                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.lumo.setting.guide.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )

                    addTag(out, 
                        VendorTagEntry(
                            "com.oplus.video.guide.support",
                            "Byte",
                            "1",
                            "1"
                        ),
                        MergeStrategy.OVERRIDE
                    )
                }

                // Safe High-Pixel Enhancements (NOTE: com.oplus.camera.hasselblad.super.definition.support
                // crashes on non-Hasselblad 50MP HALs like OnePlus 13R IMX906, so use safe high-pixel tags!)
                if ((osCode >= 35) && vendorTags.enableHasselbladHighPixel) {
                    addTag(out, VendorTagEntry("com.oplus.feature.high.pixel.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.high.pixel.face.rectify.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.high.pixel.preevlist.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.high.pixel.mode.4k.live.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                }

                // ColorOS 17 Liquid Glass Camera UI (cross-window glass blur + flagship Hasselblad Orange accents)
                if (vendorTags.enableLiquidGlassUi) {
                    addTag(out, VendorTagEntry("com.oplus.camera.support.cross.window.blur", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.disable.blur.background.drawable", "Byte", "1", "0"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.blending.blur.animation.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.blur.to.clean.animation.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.button.blur.radius", "Int32", "1", "60"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.shutter.button.blur.radius", "Int32", "1", "65"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.zoom.blur.radius", "Int32", "1", "55"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.hint.blur.radius", "Int32", "1", "50"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.setting.blur.radius", "Int32", "1", "55"), MergeStrategy.OVERRIDE)
                    // Flagship Hasselblad Orange shutter & UI accents alongside Liquid Glass
                    addTag(out, VendorTagEntry("com.oplus.use.hasselblad.style.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.professional.use.hasselblad.style.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                }

                // Standalone Hasselblad Flagship Orange UI Accent Theme
                if (vendorTags.enableHasselbladOrangeUi) {
                    addTag(out, VendorTagEntry("com.oplus.use.hasselblad.style.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.professional.use.hasselblad.style.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                }

                // Forced HDR / ProXDR Switch & Live Vivid HDR Preview
                if (vendorTags.enableForceHdrButton) {
                    addTag(out, VendorTagEntry("com.oplus.camera.capture.hdr.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.capture.hdr.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.preview.hdr.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.preview.hdr.enable", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.preview.hdr.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.preview.hdr.video.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.preview.hdr.brightness.ratio", "Float", "1", "5.0"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.preview.hdr.video.brightness.ratio", "Float", "1", "5.0"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.preview.hdr.livephoto.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.preview.hdr.front.portrait.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.preview.hdr.transform.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.preview.hdr.transform.video.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.support.hdr.color.transform", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.common.cap.preview.sdr.to.hdr.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.ultra.hdr.enable", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.local.hdr", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.preview.show_hdr_icon", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.hdr.auto.first.setting.highlight", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.video.live.hdr.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.video.live.hdr.sat.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.video.3hdr.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.video.3hdr.10bit.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.video.hlg10.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.video.10bit.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.video.10bit.enable", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.photo.10bit.enable", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.10bits.heic.encode.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.preview.hdr.cap.mode.value", "String", "6", "common,portrait,night,highPixel,sticker,idPhoto"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.capture.hdr.cap.mode.value", "String", "6", "common,portrait,night,highPixel,sticker,idPhoto"), MergeStrategy.OVERRIDE)
                }

                // Forced Dolby Vision Video Toggle + Remember Forever
                if (vendorTags.enableForceDolbyButton) {
                    addTag(out, VendorTagEntry("com.oplus.configure.video.dolby", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.video.dolby.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.dolby.video.60fps.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.video.dolby.sat.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.feature.front.video.dolby.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.dolby.switch.remember.forever", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.camera.dolby.video.based.on.hlg", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.support.dolby.video.live.shot", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                    addTag(out, VendorTagEntry("com.oplus.dolby.video.watermark.support", "Byte", "1", "1"), MergeStrategy.OVERRIDE)
                }

                if (false) {
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.available.gr.mode.zoomvalues",
    //                        "String",
    //                        "4",
    //                        "1.26(28),1.575(35),2.0(40),2.50(50)"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.gr.mode.marked.zoomvalues",
    //                        "String",
    //                        "2",
    //                        "1.26(28),2.0(40)"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.camera.master.video.feature.list",
    //                        "Int32",
    //                        "5",
    //                        "1,1,1,1,1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.camera.master.video.type",
    //                        "int32",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.feature.master.video.focus.peaking.histogram.oplus.r.support",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.feature.fine.food.mode.support",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
    //
    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.gr.mode.support",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )

    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.camera.mode.data.db.version",
    //                        "Byte",
    //                        "1",
    //                        "5"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )

    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.camera.video.bitrate.increase.support",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )

    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.camera.video.livephoto.support",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )

    //                if ((osCode >= 35) && vendorTags.enableHasselbladHighPixel) {
    //                    addTag(out, 
    //                        VendorTagEntry(
    //                            "com.oplus.camera.hasselblad.super.definition.support",
    //                            "Byte",
    //                            "1",
    //                            "1"
    //                        ),
    //                        MergeStrategy.OVERRIDE
    //                    )
                    //}

    //                addTag(out, 
    //                    VendorTagEntry(
    //                        "com.oplus.feature.professional.dng.encode.inAps",
    //                        "Byte",
    //                        "1",
    //                        "1"
    //                    ),
    //                    MergeStrategy.OVERRIDE
    //                )
                }

            } catch (e: Exception) {
                YLog.debug("OPCameraPro: Error in addConfig: ${e.message}")
            }
        }
}
