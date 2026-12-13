package com.luckyzyx.luckytool.hook.scopes.camera.opcamerapro

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * Integrated OPCameraPro camera hooks (ColorOS 15/16/17):
 * - UpdateHelper.getValidConfigData -> patches VendorTags JSON dynamically
 * - FilterGroupManager (C16/C17 initFromIpu + legacy) -> Master/XPAN/JZK/TOL/Pro filters
 * - ProtobufFeatureConfig$FeatureTable.parseFrom -> filters in Pro, LivePhoto in Master, portrait flash
 * - ConfigFeatureImpl.isFeatureValueLegal -> 120 FPS video unlock
 * - DexKit ISOExtension (10..12800), PreviewHDR front-camera fix, DeviceName custom watermark
 */
class OpCameraProCameraHooks(private val dexKitBridge: DexKitBridge?) : YukiBaseHooker() {

    private val configNameLocal = ThreadLocal<String>()

    override fun onHook() {
        val prefs = preferences(ModulePrefs)
        if (!OpCameraProConfig.isEnabled(prefs)) return

        val osCode = getOSVersionCode
        val settings = OpCameraProConfig.loadCameraSettings(prefs)
        val tagMap = OpCameraProConfig.buildVendorTagMap(settings, osCode)

        YLog.info(
            "RequiemOpCamPro: init osCode=$osCode tags=${tagMap.size} " +
                "liquidGlass=${settings.enableLiquidGlassUi} hdrBtn=${settings.enableForceHdrButton} " +
                "dolbyBtn=${settings.enableForceDolbyButton} master=${settings.enableMasterMode} xpan=${settings.enableXPAN}"
        )

        hookLiveVendorTagGetters(tagMap)
        hookCameraConfigJson(osCode)
        hookP010PreviewGuard(settings)
        hookFilterGroup(settings, osCode)
        hookProtobufFeature(settings)
        hookVideo120Fps(settings)
        if (dexKitBridge != null) {
            hookIsoExtension(settings, dexKitBridge)
            hookPreviewHdr(settings, dexKitBridge)
            hookDeviceName(settings, dexKitBridge)
        }
    }

    /**
     * ColorOS 15/16/17 CameraConfig.y() reads FeatureApi.getProjectSupportFeatureValue() FIRST,
     * then falls back to CameraUnitUtils -> CameraAdapterUtils -> CameraConfigHelper,
     * while APS/IPU/Watermark read ApsUtils & VendorConfigure & BaseProcessUnitSDK.
     * Hooking all of them ensures every enabled VendorTag takes effect immediately on ColorOS 17.
     */
    private fun hookLiveVendorTagGetters(tagMap: Map<String, String>) {
        if (tagMap.isEmpty()) return

        val getterTargets = listOf(
            "com.oplus.ocs.camera.config.FeatureApi" to "getProjectSupportFeatureValue",
            "com.oplus.ocs.camera.configure.CameraConfigure" to "getProjectSupportFeatureValue",
            "com.oplus.ocs.camera.appinterface.adapter.CameraUnitUtils" to "getVendorTagConfig",
            "com.oplus.ocs.camera.appinterface.adapter.CameraAdapterUtils" to "getVendorTagConfig",
            "com.oplus.ocs.camera.producer.info.CameraConfigHelper" to "getConfigValue",
            "com.oplus.ocs.camera.consumer.apsAdapter.adapter.ApsUtils" to "getVendorTagConfig",
            "com.oplus.ocs.camera.ipuapi.process.watermark.config.VendorConfigure" to "getVendorTagConfig",
            "com.oplus.ocs.camera.ipusdk.processunit.BaseProcessUnitSDK" to "getVendorTagConfig",
        )

        var hookedCount = 0
        for ((clsName, methodName) in getterTargets) {
            val cls = clsName.toClassOrNull() ?: continue
            val m = cls.resolve().firstMethodOrNull {
                name = methodName
                parameters(String::class)
            } ?: continue
            m.hook {
                after {
                    val key = args.firstOrNull() as? String ?: return@after
                    val overrideVal = tagMap[key] ?: return@after
                    result = overrideVal
                }
            }
            hookedCount++
        }
        YLog.info("RequiemOpCamPro: hooked $hookedCount/${getterTargets.size} VendorTag/FeatureApi getters")
    }

    private fun hookCameraConfigJson(osCode: Int) {
        "com.oplus.ocs.camera.consumer.apsAdapter.update.UpdateHelper".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull { name = "getValidConfigData" }?.hook {
                before {
                    configNameLocal.set(args.getOrNull(1) as? String ?: "")
                }
                after {
                    val configName = configNameLocal.get().orEmpty()
                    configNameLocal.remove()
                    val original = result as? String ?: return@after
                    if (OpCameraProConfig.isOplusCameraConfig(configName)) {
                        val liveSettings = OpCameraProConfig.loadCameraSettings(preferences(ModulePrefs))
                        result = OpCameraProConfig.patchCameraConfigJson(original, liveSettings, osCode)
                    }
                }
            }
        }
    }

    private fun hookFilterGroup(settings: OpCamVendorSettings, osCode: Int) {
        // C16/C17 OplusCamera FilterGroupManager.initFromIpu(Context, HashMap)
        "com.oplus.camera.filter.FilterGroupManager".toClassOrNull()?.let { mgrCls ->
            mgrCls.resolve().firstMethodOrNull {
                name = "initFromIpu"
                parameters(Context::class, HashMap::class)
            }?.hook {
                after {
                    val context = args.getOrNull(0) as? Context ?: return@after
                    runCatching {
                        if (settings.unlockFilterInMasterMode) {
                            val photoGroup = getStaticField(mgrCls, "sFilterGroup")
                            if (photoGroup != null) setStaticField(mgrCls, "sProFilterGroup", photoGroup)
                        }
                        if (settings.enableMasterFilter) {
                            getStaticField(mgrCls, "sFilterGroup")?.let { group ->
                                addFilterByResName(context, group, "Serenity.cube.rgb.bin", "camera_filter_oplus_master_serenity", true)
                                addFilterByResName(context, group, "Radiance.cube.rgb.bin", "camera_filter_oplus_master_radiance", true)
                                addFilterByResName(context, group, "Emerald.cube.rgb.bin", "camera_filter_oplus_master_emerald", true)
                                runCatching {
                                    val f = mgrCls.getDeclaredField("sMasterFilterSize").apply { isAccessible = true }
                                    if (f.getInt(null) < 3) f.setInt(null, 3)
                                }
                            }
                        }
                        if (settings.enableJzkMovieFilter) {
                            getStaticField(mgrCls, "sFilterGroup")?.let {
                                addFilterByResName(context, it, "jzk-movie.cube.rgb.bin", "camera_filter_type_director_joint_filter_JZK", true)
                            }
                        }
                        if (settings.enableTolStyleFilter) {
                            getStaticField(mgrCls, "sFilterGroup")?.let {
                                addFilterByResName(context, it, "tone-of-light.cube.rgb.bin", "tol_filter_type", true)
                            }
                        }
                        if (settings.enableXPAN) {
                            getStaticField(mgrCls, "sHasselbladXpanFilterGroup")?.let { xpan ->
                                addFilterByResName(context, xpan, "Delta400.3dl.rgb.bin", "camera_filter_oplus_soft", false)
                                addFilterByResName(context, xpan, "fuji_cc.bin", "camera_filter_oplus_qing_xin", false)
                                addFilterByResName(context, xpan, "fuji-nc.bin", "camera_filter_oplus_fu_gu", false)
                                addFilterByResName(context, xpan, "fuji-proNegHi.bin", "camera_filter_oplus_tong_tou", false)
                            }
                        }
                        if (settings.enableGRFilter && osCode >= 35) {
                            getStaticField(mgrCls, "sFilterGroup")?.let { group ->
                                addFilterByResName(context, group, "gr.posi.rgba.bin", "camera_gr_filter_posi", true)
                                addFilterByResName(context, group, "gr.nega.rgba.bin", "camera_gr_filter_nega", true)
                                addFilterByResName(context, group, "gr.bw.rgba.bin", "camera_gr_filter_bw", true)
                                addFilterByResName(context, group, "gr.hi.bw.rgba.bin", "camera_gr_filter_hi_bw", true)
                            }
                        }
                    }.onFailure {
                        YLog.warn("RequiemOpCamPro: FilterGroupManager hook error -> $it")
                    }
                }
            }
        }
    }

    /**
     * Prevents CamX HAL stream configuration error (-38 Function not implemented) when
     * Preview HDR is enabled on modes whose HAL pipelines do not support 10-bit YCBCR_P010 (format=54),
     * such as High-Pixel (50MP), Portrait, XPAN, and Front Camera.
     */
    private fun hookP010PreviewGuard(settings: OpCamVendorSettings) {
        if (!settings.enablePreviewHdr && !settings.enableForceHdrButton) return
        val hookedP010 = java.util.concurrent.atomic.AtomicBoolean(false)
        fun attachToLoader(cl: ClassLoader?) {
            if (cl == null || !hookedP010.compareAndSet(false, true)) return
            runCatching {
                val baseModeCls = cl.loadClass("com.oplus.ocs.camera.producer.mode.BaseMode")
                baseModeCls.resolve().firstMethodOrNull {
                    name = "isPreviewP010"
                    parameters(String::class)
                }?.hook {
                    before {
                        result = false
                    }
                }
                YLog.info("RequiemOpCamPro: hooked BaseMode.isPreviewP010 -> safe 8-bit HDR preview")
            }.onFailure {
                hookedP010.set(false)
            }
        }
        // Try appClassLoader first
        attachToLoader(appClassLoader)
        // Also catch child PathClassLoader created for /product/framework/com.oplus.camera.unit.sdk.jar
        if (!hookedP010.get()) {
            dalvik.system.PathClassLoader::class.java.resolve().constructor {}.forEach { ctor ->
                ctor.hook {
                    after {
                        val dexPath = args.firstOrNull() as? String ?: return@after
                        if (dexPath.contains("camera.unit.sdk")) {
                            attachToLoader(instance as? ClassLoader)
                        }
                    }
                }
            }
        }
    }

    private fun hookProtobufFeature(settings: OpCamVendorSettings) {
        val needsProto = settings.enableStyleEffect ||
            settings.enableMasterModeLivePhoto ||
            settings.enablePortraitRearFlash
        if (!needsProto) return
        val tableCls = "com.oplus.ocs.camera.configure.ProtobufFeatureConfig\$FeatureTable".toClassOrNull() ?: return
        val featureCls = "com.oplus.ocs.camera.configure.ProtobufFeatureConfig\$Feature".toClassOrNull() ?: return

        tableCls.resolve().firstMethodOrNull {
            name = "parseFrom"
            parameters(ByteArray::class)
        }?.hook {
            after {
                val original = result ?: return@after
                runCatching {
                    val builder = original.javaClass.getMethod("toBuilder").invoke(original) ?: return@runCatching
                    val strPoolField = builder.javaClass.getDeclaredField("strPool_").apply { isAccessible = true }
                    @Suppress("UNCHECKED_CAST")
                    val strPool = strPoolField.get(builder) as? List<String> ?: return@runCatching
                    if (strPool.isEmpty()) return@runCatching

                    if (settings.enableStyleEffect) {
                        applyProtoMod(
                            builder, strPool, featureCls, "professional_mode",
                            listOf("rear_main", "rear_wide", "rear_tele"),
                            listOf(ProtoFeatureSpec("com.oplus.camera.feature.filter", "feature_filter_index", "[0~100]", "0", "main_menu,other_app,video_other_app,quick_launch,watch,gimbal", "int"))
                        )
                    }
                    if (settings.enableMasterModeLivePhoto) {
                        applyProtoMod(
                            builder, strPool, featureCls, "professional_mode",
                            listOf("rear_main", "rear_wide", "rear_tele"),
                            listOf(ProtoFeatureSpec("com.oplus.camera.feature.live_photo", "com.oplus.camera.feature.live_photo", "", "", "main_menu", "string"))
                        )
                    }
                    if (settings.enablePortraitRearFlash) {
                        applyProtoMod(
                            builder, strPool, featureCls, "portrait_mode",
                            listOf("rear_sat", "rear_portrait"),
                            listOf(
                                ProtoFeatureSpec("com.oplus.preview.flash.mode", "com.oplus.preview.flash.mode", "", "", "main_menu,other_app,video_other_app,quick_launch,watch,gimbal", "int"),
                                ProtoFeatureSpec("com.oplus.preview.flash.mode", "pref_camera_flashmode_key", "[on,off,torch,auto]", "off", "main_menu,other_app,video_other_app,quick_launch,watch,gimbal", "string"),
                            )
                        )
                    }
                    result = builder.javaClass.getMethod("build").invoke(builder)
                }.onFailure {
                    YLog.warn("RequiemOpCamPro: ProtobufFeature error -> $it")
                }
            }
        }
    }

    private fun hookVideo120Fps(settings: OpCamVendorSettings) {
        if (!settings.enable1080p120fpsVideo && !settings.enable4K120fpsVideo) return
        "com.oplus.ocs.camera.configure.ConfigFeatureImpl".toClassOrNull()?.resolve()?.firstMethodOrNull {
            name = "isFeatureValueLegal"
            parameters(String::class, Any::class)
        }?.hook {
            before {
                if (args[0] == "com.oplus.configure.video.fps" && args[1] == "video_120fps") {
                    result = true
                }
            }
        }
    }

    private fun hookIsoExtension(settings: OpCamVendorSettings, bridge: DexKitBridge) {
        if (!settings.enableISOExtension) return
        val cl = appClassLoader ?: return
        runCatching {
            bridge.findMethod {
                matcher { usingStrings("OplusCameraCharacteristics", "getSupportProExtensionISO, fail to get metadata") }
            }.singleOrNull()?.getMethodInstance(cl)?.hook {
                before { result = false }
            }
            bridge.findMethod {
                matcher { usingStrings("OplusCameraCharacteristics", "getProExtensionIsoRange, fail to get metadata") }
            }.singleOrNull()?.getMethodInstance(cl)?.hook {
                before { result = intArrayOf(10, 12800) }
            }
        }
    }

    private fun hookPreviewHdr(settings: OpCamVendorSettings, bridge: DexKitBridge) {
        if (!settings.enablePreviewHdr && !settings.enableForceHdrButton) return
        runCatching {
            val clsData = bridge.findClass {
                matcher { methods { add { usingStrings("DATASPACE_DISPLAY_P3_HLG") } } }
            }.singleOrNull() ?: return
            clsData.name.toClassOrNull()?.resolve()?.firstMethodOrNull {
                name = "h"
                parameters(String::class)
            }?.hook {
                after {
                    runCatching {
                        val bField = instance.javaClass.getDeclaredField("b").apply { isAccessible = true }
                        val cam = bField.get(instance) ?: return@runCatching
                        val isFront = cam.javaClass.getMethod("isFrontCamera").invoke(cam) as? Boolean
                        if (isFront == true) result = false
                    }
                }
            }
        }
    }

    private fun hookDeviceName(settings: OpCamVendorSettings, bridge: DexKitBridge) {
        val customName = settings.deviceName.takeIf { settings.enableCustomWatermarkName && it.isNotBlank() }
            ?: preferences(ModulePrefs).getString("req_cwm_title", "").takeIf { it.isNotBlank() }
            ?: preferences(ModulePrefs).getString("custom_model_watermark", "").takeIf { it.isNotBlank() && it != "None" }
            ?: return

        // 1. SystemProperties override inside Camera process (market.name / market.enname)
        "android.os.SystemProperties".toClassOrNull()?.resolve()?.apply {
            method { name = "get" }.forEach { m ->
                m.hook {
                    before {
                        val key = args.firstOrNull() as? String ?: return@before
                        if (key == "ro.vendor.oplus.market.name" ||
                            key == "ro.vendor.oplus.market.enname" ||
                            key == "ro.product.marketname"
                        ) {
                            result = customName
                        }
                    }
                }
            }
        }

        // 2. Legacy DexKit hook for SystemPropertiesAddonUt
        val cl = appClassLoader ?: return
        runCatching {
            bridge.findMethod {
                matcher { usingStrings("SystemPropertiesAddonUt", "getSystemProperties fail, return default value") }
            }.singleOrNull()?.getMethodInstance(cl)?.hook {
                before {
                    val key = args.firstOrNull() as? String ?: return@before
                    if (key == "ro.vendor.oplus.market.name" || key == "ro.vendor.oplus.market.enname") {
                        result = customName
                    }
                }
            }
        }
        YLog.info("RequiemOpCamPro: custom device watermark name active -> $customName")
    }

    private data class ProtoFeatureSpec(
        val name: String,
        val key: String,
        val range: String,
        val defaultVal: String,
        val entryType: String,
        val valueType: String,
    )

    @Suppress("UNCHECKED_CAST")
    private fun applyProtoMod(
        tableBuilder: Any,
        strPool: List<String>,
        featureCls: Class<*>,
        targetMode: String,
        cameraTypes: List<String>,
        specs: List<ProtoFeatureSpec>,
    ) {
        val camTableBuilder = tableBuilder.javaClass.getMethod("getCameraFeatureTableBuilder").invoke(tableBuilder) ?: return
        val modeMap = camTableBuilder.javaClass.getMethod("getMutableModeFeatureTables").invoke(camTableBuilder) as? MutableMap<String, Any> ?: return
        val modeObj = modeMap[targetMode] ?: return
        val modeBuilder = modeObj.javaClass.getMethod("toBuilder").invoke(modeObj) ?: return
        val camTypeMap = modeBuilder.javaClass.getMethod("getMutableCameraTypeFeatureTables").invoke(modeBuilder) as? MutableMap<Int, Any> ?: return

        var changed = false
        for (camType in cameraTypes) {
            val idx = strPool.indexOf(camType)
            if (idx < 0) continue
            val camObj = camTypeMap[idx] ?: continue
            val camBuilder = camObj.javaClass.getMethod("toBuilder").invoke(camObj) ?: continue
            var added = false
            for (spec in specs) {
                val nIdx = strPool.indexOf(spec.name)
                val kIdx = strPool.indexOf(spec.key)
                val rIdx = strPool.indexOf(spec.range)
                val dIdx = strPool.indexOf(spec.defaultVal)
                val eIdx = strPool.indexOf(spec.entryType)
                val vIdx = strPool.indexOf(spec.valueType)
                if (nIdx < 0 || kIdx < 0 || rIdx < 0 || dIdx < 0 || eIdx < 0 || vIdx < 0) continue
                val fb = featureCls.getMethod("newBuilder").invoke(null) ?: continue
                fb.javaClass.getMethod("setFeatureNameIndex", Int::class.javaPrimitiveType).invoke(fb, nIdx)
                fb.javaClass.getMethod("setFeatureKeyNameIndex", Int::class.javaPrimitiveType).invoke(fb, kIdx)
                fb.javaClass.getMethod("setFeatureValueRangeIndex", Int::class.javaPrimitiveType).invoke(fb, rIdx)
                fb.javaClass.getMethod("setFeatureDefaultValueIndex", Int::class.javaPrimitiveType).invoke(fb, dIdx)
                fb.javaClass.getMethod("setEntryTypeIndex", Int::class.javaPrimitiveType).invoke(fb, eIdx)
                fb.javaClass.getMethod("setFeatureValueTypeIndex", Int::class.javaPrimitiveType).invoke(fb, vIdx)
                val built = fb.javaClass.getMethod("build").invoke(fb) ?: continue
                camBuilder.javaClass.getMethod("addFeatureList", featureCls).invoke(camBuilder, built)
                added = true
            }
            if (added) {
                camTypeMap[idx] = camBuilder.javaClass.getMethod("build").invoke(camBuilder) ?: continue
                changed = true
            }
        }
        if (changed) {
            modeMap[targetMode] = modeBuilder.javaClass.getMethod("build").invoke(modeBuilder) ?: return
        }
    }

    private fun getStaticField(cls: Class<*>, name: String): Any? = runCatching {
        cls.getDeclaredField(name).apply { isAccessible = true }.get(null)
    }.getOrNull()

    private fun setStaticField(cls: Class<*>, name: String, value: Any?) {
        runCatching { cls.getDeclaredField(name).apply { isAccessible = true }.set(null, value) }
    }

    private fun addFilterByResName(context: Context, filterGroup: Any, bin: String, resName: String, frontAndBack: Boolean) {
        val typeList = runCatching {
            filterGroup.javaClass.getDeclaredField("mBackTypeList").apply { isAccessible = true }.get(filterGroup) as? List<*>
        }.getOrNull()
        if (typeList != null && typeList.contains(bin)) return
        val resId = context.resources.getIdentifier(resName, "string", context.packageName)
        if (resId == 0) return
        val mName = if (frontAndBack) "addFrontAndBack" else "addBack"
        runCatching {
            filterGroup.javaClass.getMethod(mName, String::class.java, Int::class.javaPrimitiveType)
                .invoke(filterGroup, bin, resId)
        }
    }
}
