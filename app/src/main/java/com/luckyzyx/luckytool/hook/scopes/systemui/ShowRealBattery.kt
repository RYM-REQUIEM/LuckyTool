package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Intent
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import java.io.File

/**
 * Ported from OShin: ShowRealBattery.
 * Replaces ColorOS smoothed battery percentage with real hardware chip SOC
 * from /sys/class/oplus_chg/battery/chip_soc in SystemUI BatteryControllerImpl.
 */
object ShowRealBattery : YukiBaseHooker() {

    private const val TAG = "ShowRealBattery"
    private const val OPLUS_CHIP_SOC_PATH = "/sys/class/oplus_chg/battery/chip_soc"

    override fun onHook() {
        if (!preferences(ModulePrefs).getBoolean("show_real_battery", false)) return

        val cls = "com.android.systemui.statusbar.policy.BatteryControllerImpl".toClassOrNull() ?: return
        cls.resolve().firstMethodOrNull {
            name = "onReceive"
            parameters("android.content.Context", "android.content.Intent")
        }?.hook {
            before {
                val intent = args[1] as? Intent ?: return@before
                if (intent.action != Intent.ACTION_BATTERY_CHANGED) return@before
                runCatching {
                    val socFile = File(OPLUS_CHIP_SOC_PATH)
                    if (socFile.exists() && socFile.canRead()) {
                        val socValue = socFile.readText().trim().toIntOrNull()
                        if (socValue != null && socValue in 0..100) {
                            intent.putExtra("level", socValue)
                            intent.putExtra("scale", 100)
                        }
                    }
                }.onFailure { YLog.debug("$TAG: failed to read chip_soc -> ${it.message}") }
            }
        }
    }
}
