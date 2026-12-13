package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.camera.CustomCameraOpenGalleryByDefault
import com.luckyzyx.luckytool.hook.scopes.camera.CustomModelWaterMark
import com.luckyzyx.luckytool.hook.scopes.camera.EnableCameraDebugUIOption
import com.luckyzyx.luckytool.hook.scopes.camera.HookCameraConfig
import com.luckyzyx.luckytool.hook.scopes.camera.RemoveCameraFlashLimit
import com.luckyzyx.luckytool.hook.scopes.camera.RemoveFilterModelLimit
import com.luckyzyx.luckytool.hook.scopes.camera.RemoveWatermarkWordLimit
import com.luckyzyx.luckytool.hook.scopes.camera.opcamerapro.OpCameraProCameraHooks
import com.luckyzyx.luckytool.hook.scopes.camera.watermark.CustomWatermarkHook
import com.luckyzyx.luckytool.hook.utils.getAppVerInfo
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode

object HookCamera : YukiBaseHooker() {
    override fun onHook() {
        val osCode = getOSVersionCode

        //HookCameraConfig (always load — do not gate behind cached appVer)
        if (SDK >= A13) loadHooker(HookCameraConfig)

        val appVer = preferences(ModulePrefs).getAppVerInfo(packageName)

        //Source BuildConfig
        val brand = "com.oplus.camera.filter.BuildConfig".toClassOrNull()?.resolve()
            ?.firstField { name = "FLAVOR_b" }?.get<String>() ?: ""

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //内置 OPCameraPro 相机增强 (always run when enabled, independent of appVer cache)
            loadHooker(OpCameraProCameraHooks(dexKitBridge))
            //原生兼容自定义水印引擎
            loadHooker(CustomWatermarkHook(dexKitBridge))

            if (appVer?.versionCommit.isNullOrBlank()) return@create

            //自定义机型水印
            val isRealme = brand.contains("realme", true)
            if (SDK >= A13 && isRealme.not()) loadHooker(CustomModelWaterMark(dexKitBridge))

            //移除自定义水印字数限制
            if (preferences(ModulePrefs).getBoolean("remove_watermark_word_limit", false)) {
                loadHooker(RemoveWatermarkWordLimit(dexKitBridge))
            }

            //自定义默认打开相册
            if (osCode >= 26) loadHooker(CustomCameraOpenGalleryByDefault(dexKitBridge))

            //启用DebugUI选项
            if (preferences(ModulePrefs).getBoolean("enable_camera_debug_ui_option", false)) {
                if (osCode >= 30) loadHooker(EnableCameraDebugUIOption(dexKitBridge))
            }

            //移除闪光灯使用限制
            if (preferences(ModulePrefs).getBoolean("remove_camera_flash_limit", false)) {
                if (osCode >= 26) loadHooker(RemoveCameraFlashLimit(dexKitBridge))
            }
        }

        //移除滤镜机型限制
        if (preferences(ModulePrefs).getBoolean("remove_filter_model_limit", false)) {
            if (osCode >= 34) loadHooker(RemoveFilterModelLimit)
        }

    }
}