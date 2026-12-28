package com.luckyzyx.luckytool.ui.compose.scopes.apps

import android.content.Context
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.service.normal.ChargingPowerMonitorService
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.ui.compose.components.PrefRow
import com.luckyzyx.luckytool.ui.compose.components.PrefRowInset
import com.luckyzyx.luckytool.ui.compose.components.PrefRowValue
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ChargingPowerUtils
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyChargingPowerEnabled
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyChargingPowerWatts
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.getBoolean
import com.luckyzyx.luckytool.utils.getInt
import com.luckyzyx.luckytool.utils.putBoolean
import com.luckyzyx.luckytool.utils.putInt
import com.luckyzyx.luckytool.utils.sendPrefsValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 电池页：电池健康度、充电与耗电优化相关的开关与取值。
 */
object OplusBatteryPage {

    private const val TAG = "OplusBatteryPage"
    private const val LIVE_POLL_MS = 2_500L

    private val telemetry = mutableStateOf(ChargingPowerUtils.ChargingTelemetry())
    private val telemetryLoaded = mutableStateOf(false)
    private val limitEnabled = mutableStateOf(false)
    private val limitWatts = mutableIntStateOf(ChargingPowerUtils.DEFAULT_WATTS)
    private val thermalReleased = mutableStateOf(false)
    private val applying = mutableStateOf(false)

    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var appContext: Context? = null

    private suspend fun loadChargingState(c: Context) {
        val en = c.getBoolean(SettingsPrefs, keyChargingPowerEnabled, false)
        val snap = withContext(Dispatchers.IO) { ChargingPowerUtils.readTelemetry() }
        val maxWatts = if (snap.supported) {
            snap.devicePowerW.coerceIn(ChargingPowerUtils.MIN_WATTS, ChargingPowerUtils.MAX_WATTS)
        } else {
            ChargingPowerUtils.DEFAULT_WATTS
        }
        val watts = c.getInt(SettingsPrefs, keyChargingPowerWatts, maxWatts)
            .coerceIn(ChargingPowerUtils.MIN_WATTS, maxWatts)
        limitEnabled.value = en
        limitWatts.intValue = watts
        telemetry.value = snap
        thermalReleased.value = snap.isThermalRelease
        telemetryLoaded.value = true
    }

    private fun applyPowerSetting(c: Context, enabled: Boolean, watts: Int) {
        val maxWatts = if (telemetry.value.supported) {
            telemetry.value.devicePowerW.coerceIn(ChargingPowerUtils.MIN_WATTS, ChargingPowerUtils.MAX_WATTS)
        } else {
            ChargingPowerUtils.MAX_WATTS
        }
        val clamped = watts.coerceIn(ChargingPowerUtils.MIN_WATTS, maxWatts)
        limitEnabled.value = enabled
        limitWatts.intValue = clamped
        c.putBoolean(SettingsPrefs, keyChargingPowerEnabled, enabled)
        c.putInt(SettingsPrefs, keyChargingPowerWatts, clamped)
        worker.launch {
            applying.value = true
            try {
                if (enabled) {
                    val result = withContext(Dispatchers.IO) {
                        ChargingPowerUtils.applyLimit(clamped, thermalReleased.value)
                    }
                    telemetry.value = result.telemetry
                    thermalReleased.value = result.releasedForThermal
                    ChargingPowerMonitorService.sync(c.applicationContext)
                } else {
                    ChargingPowerMonitorService.sync(c.applicationContext)
                    withContext(Dispatchers.IO) { ChargingPowerUtils.clearLimit() }
                    telemetry.value = withContext(Dispatchers.IO) { ChargingPowerUtils.readTelemetry() }
                    thermalReleased.value = false
                }
            } catch (e: Throwable) {
                LogUtils.e(TAG, "applyPowerSetting", "$e", true)
            } finally {
                applying.value = false
            }
        }
    }

    private fun formatWatts(value: Double): String =
        String.format(Locale.US, "%.1f W", value)

    private fun formatVolts(mv: Int): String =
        String.format(Locale.US, "%.2f V", mv / 1000.0)

    private fun formatTemp(deciC: Int): String =
        String.format(Locale.US, "%.1f°C", deciC / 10.0)

    /** 电池页配置：宿主包 com.oplus.battery 及单包作用域，按 Android 版本与开关状态声明电池健康、充电与耗电优化项。 */
    val spec = PageSpec(
        pageKey = "oplus_battery",
        prefsName = ModulePrefs,
        packName = "com.oplus.battery",
        scopes = arrayOf("com.oplus.battery"),
        restartEnabled = true,
        onLoad = { c ->
            appContext = c.applicationContext
            loadChargingState(c)
        },
        onRefresh = { appContext?.let { loadChargingState(it) } },
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        // 电池健康相关项依赖 Android 13 起的框架字段，低版本整组不渲染
        if (SDK >= A13) {
            switch(
                key = "open_battery_health",
                title = c.getString(R.string.open_battery_health),
                summary = c.getString(R.string.open_battery_health_summary),
            )
            // 自定义百分比与模块计算开关只在开启电池健康后提供
            if (state.getBoolean("open_battery_health", false)) {
                editText(
                    key = "customize_battery_health_data_percentage",
                    title = c.getString(R.string.customize_battery_health_data_percentage),
                    dialogMessage = c.getString(R.string.customize_battery_health_data_percentage),
                    default = "",
                )
                switch(
                    key = "display_module_calculates_battery_health_data",
                    title = c.getString(R.string.display_module_calculates_battery_health_data),
                    summary = c.getString(R.string.display_module_calculates_battery_health_data_summary),
                )
            }
            switch(
                key = "enable_stop_charging_at_80",
                title = c.getString(R.string.enable_stop_charging_at_80),
            )
            switch(
                key = "show_phone_usage_screen_time",
                title = c.getString(R.string.show_phone_usage_screen_time),
            )
            switch(
                key = "open_screen_power_save",
                title = c.getString(R.string.open_screen_power_save),
                summary = c.getString(R.string.open_screen_power_save_summary),
            )
        }
        switch(
            key = "remove_auto_enter_super_power_save",
            title = c.getString(R.string.remove_auto_enter_super_power_save),
            summary = c.getString(R.string.remove_auto_enter_super_power_save_summary),
            // 该键由 SystemUI 进程读取，写盘后经 dataChannel 推送给已驻留的宿主监听
            onChange = {
                c.sendPrefsValue(
                    "com.android.systemui", "remove_auto_enter_super_power_save", it
                )
            },
        )
        switch(
            key = "remove_battery_temperature_control",
            title = c.getString(R.string.remove_battery_temperature_control),
            summary = c.getString(R.string.remove_battery_temperature_control_summary),
        )

        val snap = telemetry.value
        val supported = snap.supported
        val loaded = telemetryLoaded.value
        val enabled = limitEnabled.value
        val targetW = limitWatts.intValue.coerceIn(ChargingPowerUtils.MIN_WATTS, snap.devicePowerW)
        val ratedW = snap.devicePowerW

        group(
            title = c.getString(R.string.charging_power_limit_group),
            summary = if (loaded && supported) {
                c.getString(R.string.charging_power_limit_group_summary_fmt, ratedW)
            } else {
                c.getString(R.string.charging_power_limit_group_summary)
            },
        ) {
            custom(
                key = "charging_power_live_status",
                title = c.getString(R.string.charging_power_live_title),
            ) {
                // Keep live voltage/current/wattage updating while this page is on screen.
                LaunchedEffect(Unit) {
                    while (isActive) {
                        delay(LIVE_POLL_MS)
                        val latest = withContext(Dispatchers.IO) { ChargingPowerUtils.readTelemetry() }
                        telemetry.value = latest
                        thermalReleased.value = latest.isThermalRelease
                    }
                }
                val liveSummary = when {
                    !loaded -> c.getString(R.string.charging_power_status_loading)
                    !supported -> c.getString(R.string.charging_power_unsupported)
                    else -> buildString {
                        append(snap.activeProtocolLabel)
                        if (snap.online) {
                            append(" · USB ")
                            append(formatVolts(snap.vbusMv))
                            append(" / ")
                            append(snap.ibusMa)
                            append(" mA")
                            if (snap.adapterPowerMw > 0) {
                                append(" (")
                                append(formatWatts(snap.adapterPowerW))
                                append(")")
                            }
                        }
                        append("\nBAT ")
                        append(formatVolts(snap.vbatMv))
                        append(" / ")
                        append(snap.ibatMa)
                        append(" mA (")
                        append(formatWatts(snap.battPowerW))
                        append(") · ")
                        append(formatTemp(snap.battTempDeciC))
                        append("\n")
                        append(snap.primaryLimiterLabel)
                        append(" · ")
                        append(c.getString(R.string.charging_power_rated_fmt, ratedW))
                    }
                }
                val liveBadge = when {
                    !loaded -> "…"
                    !supported -> "N/A"
                    snap.online -> formatWatts(snap.usbPowerW)
                    else -> formatWatts(0.0)
                }
                PrefRowInset {
                    PrefRow(
                        title = c.getString(R.string.charging_power_live_title),
                        summary = liveSummary,
                        trailing = { PrefRowValue(liveBadge, enabled = loaded && supported) },
                        onClick = {
                            worker.launch {
                                val latest = withContext(Dispatchers.IO) { ChargingPowerUtils.readTelemetry() }
                                telemetry.value = latest
                                thermalReleased.value = latest.isThermalRelease
                            }
                        },
                    )
                }
            }
            switch(
                title = c.getString(R.string.charging_power_limit_enable),
                summary = when {
                    !loaded -> c.getString(R.string.charging_power_status_loading)
                    !supported -> c.getString(R.string.charging_power_unsupported)
                    enabled && thermalReleased.value -> c.getString(R.string.charging_power_thermal_released)
                    enabled && snap.anyForceActive -> c.getString(R.string.charging_power_active_fmt, targetW)
                    enabled -> c.getString(R.string.charging_power_standby_fmt, targetW)
                    else -> c.getString(R.string.charging_power_limit_enable_summary)
                },
                checked = { limitEnabled.value },
                enabled = { loaded && supported && !applying.value },
                itemKey = "charging_power_limit_enable",
            ) { checked ->
                applyPowerSetting(c, checked, limitWatts.intValue)
            }
            slider(
                title = c.getString(R.string.charging_power_limit_slider),
                summary = c.getString(R.string.charging_power_limit_slider_summary_fmt, ratedW),
                value = { limitWatts.intValue.coerceIn(ChargingPowerUtils.MIN_WATTS, ratedW) },
                valueRange = ChargingPowerUtils.MIN_WATTS..ratedW.coerceAtLeast(ChargingPowerUtils.MIN_WATTS),
                step = 1,
                valueLabel = { "$it W" },
                enabled = { loaded && supported && !applying.value },
                itemKey = "charging_power_limit_watts",
            ) { stepped ->
                applyPowerSetting(c, limitEnabled.value, stepped)
            }
        }
        note(
            text = c.getString(R.string.charging_power_limit_note, ratedW),
            visible = loaded && supported,
            itemKey = "charging_power_limit_note",
        )

        group(title = c.getString(R.string.BatteryOptimization)) {
            switch(
                key = "remove_battery_restrict_plugin",
                title = c.getString(R.string.remove_battery_restrict_plugin),
            )
            switch(
                key = "keep_google_services_network",
                title = c.getString(R.string.keep_google_services_network),
                summary = c.getString(R.string.keep_google_services_network_summary),
            )
            switch(
                key = "restore_default_battery_optimization_whitelist",
                title = c.getString(R.string.restore_default_battery_optimization_whitelist),
            )
        }
    }
}