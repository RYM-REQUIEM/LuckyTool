package com.luckyzyx.luckytool.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.luckyzyx.luckytool.service.normal.ChargingPowerMonitorService
import com.luckyzyx.luckytool.utils.ChargingPowerUtils
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyChargingPowerEnabled
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyChargingPowerWatts
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.getBoolean
import com.luckyzyx.luckytool.utils.getInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Restores custom charging power limit after reboot when enabled in SettingsPrefs.
 */
class ChargingPowerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!context.getBoolean(SettingsPrefs, keyChargingPowerEnabled, false)) return

        val pending = goAsync()
        val appContext = context.applicationContext
        val watts = appContext.getInt(SettingsPrefs, keyChargingPowerWatts, ChargingPowerUtils.DEFAULT_WATTS)
            .coerceIn(ChargingPowerUtils.MIN_WATTS, ChargingPowerUtils.MAX_WATTS)

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                ChargingPowerUtils.applyLimit(watts)
                ChargingPowerMonitorService.sync(appContext)
            } catch (e: Throwable) {
                LogUtils.e("ChargingPowerReceiver", "BOOT_COMPLETED", "$e", true)
            } finally {
                pending.finish()
            }
        }
    }
}
