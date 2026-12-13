package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * Unlocks full GMS availability on CN/region-restricted builds by filtering out
 * `cn.google.services` and `com.google.android.feature.services_updater` from
 * PackageManagerService / SystemConfig feature queries and system available features.
 */
object GmsRegionRestriction : YukiBaseHooker() {

    private const val TAG = "GmsRegionRestriction"
    private const val PMS_CLASS = "com.android.server.pm.PackageManagerService"
    private const val COMPUTER_ENGINE_CLASS = "com.android.server.pm.ComputerEngine"
    private const val SYSTEM_CONFIG_CLASS = "com.android.server.SystemConfig"

    private val BLOCKED_FEATURES = setOf(
        "cn.google.services",
        "com.google.android.feature.services_updater",
    )

    override fun onHook() {
        hookHasSystemFeature(PMS_CLASS)
        hookHasSystemFeature(COMPUTER_ENGINE_CLASS)
        hookSystemConfig()
    }

    private fun hookHasSystemFeature(className: String) {
        val clazz = className.toClassOrNull() ?: return
        clazz.resolve().apply {
            method { name = "hasSystemFeature" }.forEach {
                it.hook {
                    before {
                        val name = args.firstOrNull() as? String ?: return@before
                        if (name in BLOCKED_FEATURES) result = false
                    }
                }
            }
            firstMethodOrNull {
                name = "getSystemAvailableFeatures"
            }?.hook {
                after {
                    val resultObj = result ?: return@after
                    @Suppress("UNCHECKED_CAST")
                    when (resultObj) {
                        is Array<*> -> {
                            val filtered = resultObj.filter { entry ->
                                val featureName = runCatching {
                                    entry?.javaClass?.getField("name")?.get(entry) as? String
                                }.getOrNull()
                                featureName !in BLOCKED_FEATURES
                            }
                            if (filtered.size != resultObj.size) {
                                val typedArray = java.lang.reflect.Array.newInstance(
                                    resultObj.javaClass.componentType!!,
                                    filtered.size,
                                ) as Array<Any?>
                                filtered.forEachIndexed { index, item -> typedArray[index] = item }
                                result = typedArray
                            }
                        }
                        else -> {
                            runCatching {
                                val list = resultObj.javaClass.getMethod("getList").invoke(resultObj) as? MutableList<*>
                                    ?: return@runCatching
                                val iterator = list.iterator()
                                while (iterator.hasNext()) {
                                    val item = iterator.next() ?: continue
                                    val featureName = runCatching {
                                        item.javaClass.getField("name").get(item) as? String
                                    }.getOrNull()
                                    if (featureName in BLOCKED_FEATURES) iterator.remove()
                                }
                            }.onFailure { YLog.error("$TAG: filter ParceledListSlice failed", it) }
                        }
                    }
                }
            }
        }
    }

    private fun hookSystemConfig() {
        val sysConfig = SYSTEM_CONFIG_CLASS.toClassOrNull() ?: return
        sysConfig.resolve().apply {
            firstMethodOrNull { name = "getAvailableFeatures" }?.hook {
                after {
                    val map = result as? MutableMap<*, *> ?: return@after
                    BLOCKED_FEATURES.forEach { map.remove(it) }
                }
            }
        }
    }
}
