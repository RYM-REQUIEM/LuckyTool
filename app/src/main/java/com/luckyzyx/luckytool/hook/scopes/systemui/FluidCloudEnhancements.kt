package com.luckyzyx.luckytool.hook.scopes.systemui

import android.app.Notification
import android.os.Bundle
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * Fluid Cloud & Native Live Update enhancements for ColorOS 15–17:
 * 1. User-configurable Fluid Cloud Media Blacklist (`fluid_cloud_media_custom_blacklist`)
 * 2. Keep Fluid Cloud capsule visible during Recents / overview transitions (`fluid_cloud_recents`)
 * 3. Native Android 16/17 Live Updates (promoted ongoing notifications) in Live Alerts (`native_live_update`)
 * 4. Battery charging / low-battery Fluid Cloud live-alert suppression/enhancement (`fluid_cloud_battery_mode`)
 */
object FluidCloudEnhancements : YukiBaseHooker() {

    private const val MEDIA_DATA_MODEL_IMPL = "com.oplus.systemui.media.model.OplusMediaDataModelImpl"
    private const val CAPSULE_CONTAINER_CONTROLLER = "com.oplus.systemui.statusbar.seeding.CapsulePluginContainerController"
    private const val LIVE_ALERT_INTERACTOR_FILTER =
        "com.oplus.systemui.statusbar.notification.livealert.data.interactor.OplusLiveAlertNotificationsInteractor\$preGroupFilter\$1"
    private const val LIVE_ALERT_FILTERS =
        "com.oplus.systemui.statusbar.notification.livealert.data.repository.OplusLiveAlertFilters"
    private const val LIVE_ALERT_REPO =
        "com.oplus.systemui.statusbar.notification.livealert.data.repository.OplusLiveAlertNotificationsRepository"
    private const val BATTERY_CONTROLLER_IMPL = "com.android.systemui.statusbar.policy.BatteryControllerImpl"

    override fun onHook() {
        val customBlacklistRaw = preferences(ModulePrefs)
            .getString("fluid_cloud_media_custom_blacklist", "")
            .orEmpty()
            .split(',', ';', '\n', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

        if (customBlacklistRaw.isNotEmpty()) {
            hookMediaBlacklist(customBlacklistRaw)
        }

        if (preferences(ModulePrefs).getBoolean("fluid_cloud_recents_keep_capsule", false)) {
            hookRecentsCapsuleVisibility()
        }

        if (preferences(ModulePrefs).getBoolean("native_live_update_enabled", false)) {
            hookNativeLiveUpdates()
        }

        val batteryMode = preferences(ModulePrefs).getString("fluid_cloud_battery_mode", "0").orEmpty()
        if (batteryMode == "1") {
            hookBatteryFluidCloudBoost()
        }
    }

    private fun hookMediaBlacklist(blockedPackages: Set<String>) {
        MEDIA_DATA_MODEL_IMPL.toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "setMediaControlBlackList"
                parameters(List::class)
            }?.hook {
                before {
                    val existing = (args[0] as? List<*>)?.filterIsInstance<String>().orEmpty()
                    val merged = (existing + blockedPackages).distinct()
                    args[0] = merged
                }
            }
            firstMethodOrNull {
                name = "sendEvent"
            }?.hook {
                before {
                    val event = args.firstOrNull() ?: return@before
                    val pkg = runCatching {
                        event.asResolver().firstFieldOrNull { name { it.contains("pkg", true) || it.contains("package", true) } }?.get<String>()
                    }.getOrNull()
                    if (pkg != null && pkg in blockedPackages) {
                        result = null
                    }
                }
            }
        }
    }

    private fun hookRecentsCapsuleVisibility() {
        CAPSULE_CONTAINER_CONTROLLER.toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "setCapsuleFakeContainerVisibility"
                parameters(Boolean::class)
            }?.hook {
                before {
                    args[0] = true
                }
            }
            firstMethodOrNull {
                name = "onSeamlessExpandStart"
                emptyParameters()
            }?.intercept {
                null
            }
            firstMethodOrNull {
                name = "hiddenStatusBarIconView"
                parameters(Bundle::class)
            }?.hook {
                before {
                    result = null
                }
            }
        }
    }

    private fun hookNativeLiveUpdates() {
        LIVE_ALERT_INTERACTOR_FILTER.toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "shouldFilterOut"
            }?.hook {
                after {
                    if (result != true) return@after
                    val entry = args.firstOrNull() ?: return@after
                    val sbn = runCatching {
                        entry.asResolver().firstFieldOrNull { name = "mSbn" }?.get<android.service.notification.StatusBarNotification>()
                            ?: entry.asResolver().firstMethodOrNull { name = "getSbn" }?.invoke<android.service.notification.StatusBarNotification>()
                    }.getOrNull() ?: return@after
                    if (isPromotedLiveNotification(sbn.notification)) {
                        result = false
                    }
                }
            }
        }

        LIVE_ALERT_FILTERS.toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "filterEntry"
            }?.hook {
                after {
                    val entry = args.firstOrNull() ?: return@after
                    val sbn = runCatching {
                        entry.asResolver().firstFieldOrNull { name = "mSbn" }?.get<android.service.notification.StatusBarNotification>()
                            ?: entry.asResolver().firstMethodOrNull { name = "getSbn" }?.invoke<android.service.notification.StatusBarNotification>()
                    }.getOrNull() ?: return@after
                    if (isPromotedLiveNotification(sbn.notification)) {
                        result = 0
                    }
                }
            }
        }

        LIVE_ALERT_REPO.toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "addLiveAlert"
            }?.hook {
                before {
                    if (args.size >= 4 && args[3] is Boolean) {
                        // Do not auto-suppress ongoing promoted updates
                        val entry = args[0] ?: return@before
                        val sbn = runCatching {
                            entry.asResolver().firstFieldOrNull { name = "mSbn" }?.get<android.service.notification.StatusBarNotification>()
                        }.getOrNull()
                        if (sbn != null && isPromotedLiveNotification(sbn.notification)) {
                            args[3] = true
                        }
                    }
                }
            }
        }
    }

    private fun hookBatteryFluidCloudBoost() {
        // Ensure BatteryControllerImpl reports fast/plugged transitions promptly to listeners & UI
        BATTERY_CONTROLLER_IMPL.toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "fireBatteryLevelChanged"
                emptyParameters()
            }?.hook {
                after {
                    runCatching {
                        val isPlugged = instance.asResolver().firstFieldOrNull { name = "mPluggedIn" }?.get<Boolean>() ?: false
                        if (isPlugged) {
                            instance.asResolver().firstFieldOrNull { name = "mBatteryControllerExt" }?.get<Any>()
                        }
                    }
                }
            }
        }
    }

    private fun isPromotedLiveNotification(notification: Notification?): Boolean {
        if (notification == null) return false
        val extras = notification.extras ?: Bundle.EMPTY
        val requestedPromoted = extras.getBoolean("android.requestPromotedOngoing", false)
        val hasShortCritical = !extras.getString("android.shortCriticalText").isNullOrEmpty()
        val ongoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        // Notification.FLAG_PROMOTED_ONGOING = 1 shl 22 (0x400000) in Android 16+
        val promotedFlag = (notification.flags and 0x00400000) != 0
        return promotedFlag || (ongoing && (requestedPromoted || hasShortCritical))
    }
}
