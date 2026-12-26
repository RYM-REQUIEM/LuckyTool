package com.luckyzyx.luckytool.ui.compose.scopes.related

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.components.ColorPickerDialog
import com.luckyzyx.luckytool.ui.compose.components.PrefColorPreview
import com.luckyzyx.luckytool.ui.compose.components.PrefRow
import com.luckyzyx.luckytool.ui.compose.components.PrefRowInset
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A12
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.arraySummaryLine
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 声音相关页：SystemUI 音量条 / 音量对话框相关的开关与取值。
 * 每项都显式声明键、默认值与条件可见性（osCode = getOSVersionCode 判 OS 版本、
 * SDK = Android API 级别），写值后经 sendPrefsValue("com.android.systemui") 通知宿主。
 * 音量条百分比颜色这一项用 custom 渲染：点击弹 Compose ui/components/ColorPickerDialog，
 * 以 #AARRGGBB 十六进制字符串存储（默认 "#FFFFFFFF" 即不透明白），选色后立即 sendValue 通知 SystemUI。
 */
object SoundRelatedPage {

    /** 音量条百分比文字颜色在偏好中的键，值为 #AARRGGBB 字符串 */
    private const val PERCENT_COLOR_KEY = "custom_volume_bar_percent_color"

    /** 页面配置：页面键、偏好文件与 SystemUI、设置两个作用域。 */
    val spec = PageSpec(
        pageKey = "sound_related",
        prefsName = ModulePrefs,
        packName = "com.android.systemui",
        scopes = arrayOf("com.android.systemui", "com.android.settings", "com.android.bluetooth", "com.oplus.melody"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        val osCode = getOSVersionCode
        group {
            switch(
                key = "disable_headphone_high_volume_warning",
                title = c.getString(R.string.disable_headphone_high_volume_warning),
                summary = c.getString(R.string.disable_headphone_high_volume_warning_summary),
            )
            slider(
                key = "media_volume_level",
                title = c.getString(R.string.media_volume_level),
                valueRange = 0..50,
                default = 0,
                summary = c.getString(R.string.media_volume_level_summary),
            )
            if (SDK >= A12) {
// 仅 Android 12 及以上提供把最低音量调到 0 的开关
                switch(
                    key = "minimum_volume_level_can_be_zero",
                    title = c.getString(R.string.minimum_volume_level_can_be_zero),
                )
            }
            if (osCode >= 27) {
// ColorOS 13.1 起提供按应用调节媒体音量能力
                switch(
                    key = "enable_app_specific_media_volume",
                    title = c.getString(R.string.enable_app_specific_media_volume),
                    summary = arraySummaryLine(
                        c.getString(R.string.need_restart_system),
                        c.getString(R.string.enable_app_specific_media_volume_summary),
                        c.getString(R.string.enable_app_specific_media_volume_tips)
                    ),
                )
            }
            if (osCode >= 30) {
// ColorOS 14.0 起可单独关闭音量条粗细效果
                switch(
                    key = "disable_volume_bar_thickness_effect",
                    title = c.getString(R.string.disable_volume_bar_thickness_effect),
                )
            }
            if (SDK >= A13) {
                // Android 13 起音量条显示位置通过该枚举选择
                list(
                    key = "set_volume_bar_display_position",
                    title = c.getString(R.string.set_volume_bar_display_position),
                    entries = c.resources.getStringArray(R.array.set_volume_bar_display_position_entries),
                    entryValues = arrayOf("0", "1", "2"),
                    default = "0",
                    summary = c.getString(R.string.current_mode) + ": %s",
                )
            }
            slider(
                key = "custom_volume_dialog_background_transparency",
                title = c.getString(R.string.custom_volume_dialog_background_transparency),
                valueRange = -1..10,
                default = -1,
                summary = c.getString(R.string.force_enable_systemui_blur_feature_tips),
                notify = true,
            )
            switch(
                key = "enable_volume_bar_percent_display",
                title = c.getString(R.string.enable_volume_bar_percent_display),
            )
            if (state.getBoolean("enable_volume_bar_percent_display", false)) {
                // 百分比显示开启后才允许配置文字颜色
                custom(
                    key = PERCENT_COLOR_KEY,
                    title = c.getString(R.string.custom_volume_bar_percent_color),
                ) {
                    val hex by state.stringFlow(PERCENT_COLOR_KEY, "#FFFFFFFF")
                        .collectAsStateWithLifecycle()
                    val color = remember(hex) {
                        try {
                            Color(hex.toColorInt())
                        } catch (_: Throwable) {
                            // 历史值不是合法颜色时用透明色兜底，避免页面组合崩溃
                            Color.Transparent
                        }
                    }
                    var showPicker by remember { mutableStateOf(false) }
                    PrefRowInset {
                        PrefRow(
                            title = stringResource(R.string.custom_volume_bar_percent_color),
                            summary = stringResource(R.string.current_color, hex),
                            trailing = {
                                PrefColorPreview(color = color)
                            },
                            onClick = { showPicker = true },
                        )
                    }
                    if (showPicker) {
                        ColorPickerDialog(
                            initialHex = hex,
                            onDismiss = { showPicker = false },
                            onColorSelected = { _, newHex ->
                                state.set(PERCENT_COLOR_KEY, newHex)
                                sendValue(PERCENT_COLOR_KEY, newHex)
                                showPicker = false
                            },
                        )
                    }
                }
            }
            switch(
                key = "disable_audio_focus",
                title = c.getString(R.string.disable_audio_focus),
                summary = arraySummaryLine(
                    c.getString(R.string.disable_audio_focus_summary),
                    c.getString(R.string.need_restart_system),
                ),
            )
            switch(
                key = "aosp_volume_panel_enabled",
                title = c.getString(R.string.aosp_volume_panel_enabled),
                summary = c.getString(R.string.aosp_volume_panel_enabled_summary),
            )
            switch(
                key = "hide_volume_live_caption_button",
                title = c.getString(R.string.hide_volume_live_caption_button),
                summary = c.getString(R.string.hide_volume_live_caption_button_summary),
            )
        }
        group(
            title = c.getString(R.string.bt_hires_category),
            summary = c.getString(R.string.bt_hires_category_summary),
        ) {
            switch(
                key = "bt_hires_lock_enabled",
                title = c.getString(R.string.bt_hires_lock_enabled),
                summary = c.getString(R.string.bt_hires_lock_enabled_summary),
            )
            if (state.getBoolean("bt_hires_lock_enabled", false)) {
                list(
                    key = "bt_hires_codec_type",
                    title = c.getString(R.string.bt_hires_codec_type),
                    entries = arrayOf(
                        c.getString(R.string.bt_hires_codec_auto),
                        "LHDC V5",
                        "LHDC V3 / V4",
                        "LDAC",
                        "aptX Adaptive",
                        "aptX HD",
                        "AAC",
                    ),
                    entryValues = arrayOf("-1", "19", "9", "4", "16", "3", "1"),
                    default = "-1",
                    summary = arraySummaryLine(
                        c.getString(R.string.current_mode) + ": %s",
                        c.getString(R.string.bt_hires_codec_type_summary),
                    ),
                )
                list(
                    key = "bt_hires_sample_rate",
                    title = c.getString(R.string.bt_hires_sample_rate),
                    entries = arrayOf(
                        c.getString(R.string.bt_hires_auto_max),
                        "192 kHz",
                        "176.4 kHz",
                        "96 kHz",
                        "88.2 kHz",
                        "48 kHz",
                        "44.1 kHz",
                    ),
                    entryValues = arrayOf("0", "192000", "176400", "96000", "88200", "48000", "44100"),
                    default = "192000",
                    summary = arraySummaryLine(
                        c.getString(R.string.current_mode) + ": %s",
                        c.getString(R.string.bt_hires_sample_rate_summary),
                    ),
                )
                list(
                    key = "bt_hires_bits_per_sample",
                    title = c.getString(R.string.bt_hires_bits_per_sample),
                    entries = arrayOf(
                        c.getString(R.string.bt_hires_auto_max),
                        "32-bit",
                        "24-bit",
                        "16-bit",
                    ),
                    entryValues = arrayOf("0", "32", "24", "16"),
                    default = "0",
                    summary = arraySummaryLine(
                        c.getString(R.string.current_mode) + ": %s",
                        c.getString(R.string.bt_hires_bits_per_sample_summary),
                    ),
                )
                list(
                    key = "bt_hires_bitrate_mode",
                    title = c.getString(R.string.bt_hires_bitrate_mode),
                    entries = arrayOf(
                        c.getString(R.string.bt_hires_bitrate_auto),
                        c.getString(R.string.bt_hires_bitrate_max),
                        c.getString(R.string.bt_hires_bitrate_quality),
                        c.getString(R.string.bt_hires_bitrate_high),
                        c.getString(R.string.bt_hires_bitrate_stable),
                        c.getString(R.string.bt_hires_bitrate_abr),
                    ),
                    entryValues = arrayOf("0", "max", "quality", "high", "stable", "abr"),
                    default = "max",
                    summary = arraySummaryLine(
                        c.getString(R.string.current_mode) + ": %s",
                        c.getString(R.string.bt_hires_bitrate_mode_summary),
                    ),
                )
                switch(
                    key = "bt_hires_keep_locked",
                    title = c.getString(R.string.bt_hires_keep_locked),
                    summary = c.getString(R.string.bt_hires_keep_locked_summary),
                    default = true,
                )
            }
            switch(
                key = "melody_cn_unlock_enabled",
                title = c.getString(R.string.melody_cn_unlock_enabled),
                summary = c.getString(R.string.melody_cn_unlock_enabled_summary),
            )
        }
    }
}