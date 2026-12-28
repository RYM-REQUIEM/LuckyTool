package com.luckyzyx.luckytool.service.normal

import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.highcapable.betterandroid.ui.component.notification.factory.Notification
import com.highcapable.betterandroid.ui.component.notification.factory.NotificationChannel
import com.highcapable.betterandroid.ui.component.notification.factory.startForeground
import com.highcapable.betterandroid.ui.component.notification.type.NotificationImportance
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.ChargingPowerUtils
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyChargingPowerEnabled
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyChargingPowerWatts
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.getBoolean
import com.luckyzyx.luckytool.utils.getInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lightweight foreground monitor active **only** while the user enables custom charging power.
 *
 * Dynamically registers `ACTION_POWER_CONNECTED` / `ACTION_POWER_DISCONNECTED` (since Android 8+
 * blocks implicit power broadcasts for manifest receivers), recalculates mA limits whenever charger
 * voltage/protocol negotiates or changes, and releases all forced votables at >= 43.0°C.
 */
class ChargingPowerMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var receiverRegistered = false
    private var thermalReleased = false

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> startLoop(immediateBurst = true)
                Intent.ACTION_POWER_DISCONNECTED -> {
                    monitorJob?.cancel()
                    monitorJob = null
                    thermalReleased = false
                }
            }
        }
    }

    @SuppressLint("WrongConstant", "InlinedApi")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !getBoolean(SettingsPrefs, keyChargingPowerEnabled, false)) {
            stopAndRelease()
            return START_NOT_STICKY
        }

        if (!promoteForeground()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        registerPowerReceiver()
        val burst = intent?.action == ACTION_REAPPLY || isPluggedIn()
        if (burst) startLoop(immediateBurst = true) else {
            // Still apply once immediately so unplugged/pre-plug votables match user target.
            scope.launch {
                runCatching { applyOnce() }
            }
        }
        return START_STICKY
    }

    @SuppressLint("WrongConstant", "InlinedApi")
    private fun promoteForeground(): Boolean = try {
        val watts = getInt(SettingsPrefs, keyChargingPowerWatts, ChargingPowerUtils.DEFAULT_WATTS)
            .coerceIn(ChargingPowerUtils.MIN_WATTS, ChargingPowerUtils.MAX_WATTS)
        val channel = NotificationChannel(
            channelId = CHANNEL_ID,
            importance = NotificationImportance.MIN,
        ) {
            name = getString(R.string.charging_power_limit_channel_name)
        }
        val notify = Notification(context = this, channel = channel) {
            smallIconResId = R.drawable.ic_baseline_charging_station_24
            contentTitle = getString(R.string.charging_power_limit_notify_title, watts)
            contentText = getString(R.string.charging_power_limit_notify_text)
            autoCancel(false)
            ongoing(true)
        }
        if (SDK >= A14) {
            startForeground(NOTIFY_ID, notify, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFY_ID, notify)
        }
        true
    } catch (@SuppressLint("NewApi") e: ForegroundServiceStartNotAllowedException) {
        LogUtils.e(TAG, "promoteForeground", "FGS blocked: $e", true)
        false
    } catch (e: Throwable) {
        LogUtils.e(TAG, "promoteForeground", "$e", true)
        false
    }

    private fun registerPowerReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(this, powerReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
    }

    private fun isPluggedIn(): Boolean {
        val sticky = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        return plugged != 0
    }

    private fun startLoop(immediateBurst: Boolean) {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            try {
                if (immediateBurst) {
                    applyOnce()
                    delay(1_500L)
                    applyOnce()
                    delay(3_000L)
                    applyOnce()
                }
                while (isActive) {
                    if (!getBoolean(SettingsPrefs, keyChargingPowerEnabled, false)) {
                        stopAndRelease()
                        break
                    }
                    if (!isPluggedIn()) break
                    delay(POLL_INTERVAL_MS)
                    applyOnce()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                LogUtils.e(TAG, "monitorLoop", "$e", true)
            }
        }
    }

    private fun applyOnce() {
        if (!getBoolean(SettingsPrefs, keyChargingPowerEnabled, false)) return
        val watts = getInt(SettingsPrefs, keyChargingPowerWatts, ChargingPowerUtils.DEFAULT_WATTS)
            .coerceIn(ChargingPowerUtils.MIN_WATTS, ChargingPowerUtils.MAX_WATTS)
        val result = ChargingPowerUtils.applyLimit(watts, thermalReleased)
        thermalReleased = result.releasedForThermal
    }

    private fun stopAndRelease() {
        monitorJob?.cancel()
        monitorJob = null
        thermalReleased = false
        scope.launch {
            try {
                runCatching { ChargingPowerUtils.clearLimit() }
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            runCatching { unregisterReceiver(powerReceiver) }
            receiverRegistered = false
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "ChargingPowerService"
        private const val CHANNEL_ID = "charging_power_limit_channel"
        private const val NOTIFY_ID = 1042
        private const val POLL_INTERVAL_MS = 5_000L

        const val ACTION_START = "com.luckyzyx.luckytool.action.CHARGING_POWER_START"
        const val ACTION_REAPPLY = "com.luckyzyx.luckytool.action.CHARGING_POWER_REAPPLY"
        const val ACTION_STOP = "com.luckyzyx.luckytool.action.CHARGING_POWER_STOP"

        fun sync(context: Context) {
            val enabled = context.getBoolean(SettingsPrefs, keyChargingPowerEnabled, false)
            val intent = Intent(context, ChargingPowerMonitorService::class.java).apply {
                action = if (enabled) ACTION_REAPPLY else ACTION_STOP
            }
            if (enabled) {
                runCatching { ContextCompat.startForegroundService(context, intent) }
                    .onFailure { LogUtils.e(TAG, "sync", "start FGS failed: $it", true) }
            } else {
                runCatching { context.stopService(intent) }
            }
        }
    }
}
