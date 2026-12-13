package com.luckyzyx.luckytool.ui.compose.scopes.apps

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.CameraFilter
import com.luckyzyx.luckytool.ui.compose.components.AppPickerDialog
import com.luckyzyx.luckytool.ui.compose.components.ChoiceItem
import com.luckyzyx.luckytool.ui.compose.components.MultiChoiceDialog
import com.luckyzyx.luckytool.ui.compose.components.PrefRow
import com.luckyzyx.luckytool.ui.compose.components.PrefRowInset
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.CameraUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.PrefState
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.arraySummaryLine
import com.luckyzyx.luckytool.utils.checkPackName
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 相机页：相机调试项、水印、滤镜与其它成像开关。
 * 每项都显式声明键、默认值与条件可见性（osCode = getOSVersionCode 判 OS 版本、
 * SDK = Android API 级别）；水印与滤镜含自定义取值与多选对话框。
 * 整页仅在装有 com.oplus.camera 或 com.oneplus.camera 时出现（见 spec.isVisible）。
 * open 菜单（openApp 跳转）不在本页呈现。
 */
object OplusCameraPage {

    val spec = PageSpec(
        pageKey = "oplus_camera",
        prefsName = ModulePrefs,
        packName = "com.oplus.camera",
        scopes = arrayOf("com.oplus.camera", "com.oneplus.camera"),
        restartEnabled = true,
        isVisible = { checkPackName("com.oneplus.camera") || checkPackName("com.oplus.camera") },
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }

        // 调试 UI 选项
        group {
            if (getOSVersionCode >= 30) {
                switch(
                    key = "enable_camera_debug_ui_option",
                    title = c.getString(R.string.enable_camera_debug_ui_option),
                    summary = c.getString(R.string.enable_camera_debug_ui_option_summary).trimIndent(),
                )
            }
            // 默认打开相册的应用选择（单选一个应用 → AppPickerDialog）
            if (getOSVersionCode >= 26) {
                custom(
                    key = "custom_camera_open_gallery_by_default",
                    title = c.getString(R.string.custom_camera_open_gallery_by_default),
                ) { slot ->
                    val current by state.stringFlow("custom_camera_open_gallery_by_default")
                        .collectAsStateWithLifecycle()
                    var show by remember { mutableStateOf(false) }
                    PrefRowInset {
                        PrefRow(
                            title = stringResource(R.string.custom_camera_open_gallery_by_default),
                            summary = arraySummaryLine(current.ifBlank { stringResource(R.string.not_set) }),
                            onClick = { show = true },
                            colors = itemColors(slot),
                        )
                    }
                    if (show) {
                        AppPickerDialog(
                            title = stringResource(R.string.custom_camera_open_gallery_by_default),
                            onDismiss = { show = false },
                            onConfirm = { apps ->
                                val packName = apps.firstOrNull()?.packageName.orEmpty()
                                state.set("custom_camera_open_gallery_by_default", packName)
                                sendValue("custom_camera_open_gallery_by_default", packName)
                            },
                        )
                    }
                }
            }
            if (getOSVersionCode >= 28) {
                switch(
                    key = "enable_camera_night_zoom_30x",
                    title = c.getString(R.string.enable_camera_night_zoom_30x),
                )
                switch(
                    key = "enable_video_capture_roulette_zoom",
                    title = c.getString(R.string.enable_video_capture_roulette_zoom),
                )
            }
            if (getOSVersionCode >= 26) {
                switch(
                    key = "remove_camera_flash_limit",
                    title = c.getString(R.string.remove_camera_flash_limit),
                )
            }
        }
        // 水印
        group(title = c.getString(R.string.CameraWaterMark)) {
            switch(
                key = "remove_watermark_word_limit",
                title = c.getString(R.string.remove_watermark_word_limit),
            )
            if (SDK >= A13) {
                switch(
                    key = "enable_frame_watermark_style",
                    title = c.getString(R.string.enable_frame_watermark_style),
                    onChange = { newValue ->
                        if (newValue) state.set("enable_hasselblad_watermark_style", false)
                    },
                )
                switch(
                    key = "enable_hasselblad_watermark_style",
                    title = c.getString(R.string.enable_hasselblad_watermark_style),
                    onChange = { newValue ->
                        if (newValue) state.set("enable_frame_watermark_style", false)
                    },
                )
                if (!Build.FINGERPRINT.contains("RMX", true)) {
                    editText(
                        key = "custom_model_watermark",
                        title = c.getString(R.string.custom_model_watermark),
                        default = "None",
                    )
                }
            }
            // 滤镜
            if (SDK >= A13) {
                group(title = c.getString(R.string.CameraFilter)) {
                    if (getOSVersionCode >= 34) {
                        switch(
                            key = "remove_filter_model_limit",
                            title = c.getString(R.string.remove_filter_model_limit),
                        )
                    }
                    custom(
                        key = "camera_universal_filter_settings",
                        title = c.getString(R.string.camera_universal_filter_settings),
                    ) { slot ->
                        var showDialog by remember { mutableStateOf(false) }
                        val saved = state.getStringSet("camera_universal_filter_settings")
                        val filters = CameraUtils.getCameraFilters(c).apply {
                            forEach { it.isEnable = it.key in saved }
                        }
                        PrefRowInset {
                            PrefRow(
                                title = stringResource(R.string.camera_universal_filter_settings),
                                summary = filters.filter { it.isEnable }.map { it.title }.toString(),
                                onClick = { showDialog = true },
                                colors = itemColors(slot),
                            )
                        }
                        if (showDialog) {
                            CameraFilterDialog(
                                c = c,
                                state = state,
                                data = FilterDialogData(
                                    key = "camera_universal_filter_settings",
                                    title = stringResource(R.string.camera_universal_filter_settings),
                                    filters = filters,
                                    onSaved = { set ->
                                        if (set.contains("master_filter")) {
                                            state.set("enable_hasselblad_watermark_style", true)
                                        }
                                    },
                                ),
                                onDismiss = { showDialog = false },
                            )
                        }
                    }
                    custom(
                        key = "camera_portrait_filter_settings",
                        title = c.getString(R.string.camera_portrait_filter_settings),
                    ) { slot ->
                        var showDialog by remember { mutableStateOf(false) }
                        val saved = state.getStringSet("camera_portrait_filter_settings")
                        val filters = CameraUtils.getPortraitCameraFilters(c).apply {
                            forEach { it.isEnable = it.key in saved }
                        }
                        PrefRowInset {
                            PrefRow(
                                title = stringResource(R.string.camera_portrait_filter_settings),
                                summary = filters.filter { it.isEnable }.map { it.title }.toString(),
                                onClick = { showDialog = true },
                                colors = itemColors(slot),
                            )
                        }
                        if (showDialog) {
                            CameraFilterDialog(
                                c = c,
                                state = state,
                                data = FilterDialogData(
                                    key = "camera_portrait_filter_settings",
                                    title = stringResource(R.string.camera_portrait_filter_settings),
                                    filters = filters,
                                ),
                                onDismiss = { showDialog = false },
                            )
                        }
                    }
                    custom(
                        key = "camera_video_filter_settings",
                        title = c.getString(R.string.camera_video_filter_settings),
                    ) { slot ->
                        var showDialog by remember { mutableStateOf(false) }
                        val saved = state.getStringSet("camera_video_filter_settings")
                        val filters = CameraUtils.getVideoCameraFilters(c).apply {
                            forEach { it.isEnable = it.key in saved }
                        }
                        PrefRowInset {
                            PrefRow(
                                title = stringResource(R.string.camera_video_filter_settings),
                                summary = filters.filter { it.isEnable }.map { it.title }.toString(),
                                onClick = { showDialog = true },
                                colors = itemColors(slot),
                            )
                        }
                        if (showDialog) {
                            CameraFilterDialog(
                                c = c,
                                state = state,
                                data = FilterDialogData(
                                    key = "camera_video_filter_settings",
                                    title = stringResource(R.string.camera_video_filter_settings),
                                    filters = filters,
                                ),
                                onDismiss = { showDialog = false },
                            )
                        }
                    }
                }
            }
            // 其他
            if (SDK >= A13) {
                group(title = c.getString(R.string.settings_other_preference)) {
                    switch(
                        key = "enable_10_bit_image_support",
                        title = c.getString(R.string.enable_10_bit_image_support),
                        summary = c.getString(R.string.enable_10_bit_image_support_summary),
                    )
                }
            }
        }
        // Встроенный OPCameraPro
        group(
            title = c.getString(R.string.opcam_pro_category),
            summary = c.getString(R.string.opcam_pro_category_summary),
        ) {
            switch(
                key = "opcam_pro_enabled",
                title = c.getString(R.string.opcam_pro_enabled),
                summary = c.getString(R.string.opcam_pro_enabled_summary),
            )
            if (state.getBoolean("opcam_pro_enabled", false)) {
                switch(
                    key = "opcam_use_legacy_json",
                    title = c.getString(R.string.opcam_use_legacy_json),
                    summary = c.getString(R.string.opcam_use_legacy_json_summary),
                    default = true,
                )
                switch(key = "opcam_master_mode", title = c.getString(R.string.opcam_master_mode), summary = c.getString(R.string.opcam_master_mode_summary))
                switch(key = "opcam_master_raw_max", title = c.getString(R.string.opcam_master_raw_max))
                switch(key = "opcam_master_live", title = c.getString(R.string.opcam_master_live))
                switch(key = "opcam_xpan", title = c.getString(R.string.opcam_xpan), summary = c.getString(R.string.opcam_xpan_summary))
                switch(key = "opcam_25mp", title = c.getString(R.string.opcam_25mp))
                switch(key = "opcam_hasselblad_hp", title = c.getString(R.string.opcam_hasselblad_hp))
                switch(key = "opcam_lumo", title = c.getString(R.string.opcam_lumo))
                switch(key = "opcam_iso_ext", title = c.getString(R.string.opcam_iso_ext), summary = c.getString(R.string.opcam_iso_ext_summary))
                switch(key = "opcam_4k120", title = c.getString(R.string.opcam_4k120), summary = c.getString(R.string.opcam_4k120_summary))
                switch(key = "opcam_1080p120", title = c.getString(R.string.opcam_1080p120))
                switch(key = "opcam_dolby_video", title = c.getString(R.string.opcam_dolby_video))
                switch(key = "opcam_dolby_60", title = c.getString(R.string.opcam_dolby_60))
                switch(key = "opcam_dolby_120", title = c.getString(R.string.opcam_dolby_120))
                switch(key = "opcam_front_4k", title = c.getString(R.string.opcam_front_4k))
                switch(key = "opcam_lock_lens", title = c.getString(R.string.opcam_lock_lens))
                switch(key = "opcam_lock_wb", title = c.getString(R.string.opcam_lock_wb))
                switch(key = "opcam_sound_focus", title = c.getString(R.string.opcam_sound_focus))
                switch(key = "opcam_preview_hdr", title = c.getString(R.string.opcam_preview_hdr), summary = c.getString(R.string.opcam_preview_hdr_summary))
                switch(key = "opcam_live_photo", title = c.getString(R.string.opcam_live_photo))
                switch(key = "opcam_10bit_photo", title = c.getString(R.string.opcam_10bit_photo))
                switch(key = "opcam_10bit_live", title = c.getString(R.string.opcam_10bit_live))
                switch(key = "opcam_ai_hd", title = c.getString(R.string.opcam_ai_hd))
                switch(key = "opcam_tele_sdsr", title = c.getString(R.string.opcam_tele_sdsr))
                switch(key = "opcam_motion_capture", title = c.getString(R.string.opcam_motion_capture))
                switch(key = "opcam_burst_shot", title = c.getString(R.string.opcam_burst_shot))
                switch(key = "opcam_portrait_flash", title = c.getString(R.string.opcam_portrait_flash))
                switch(key = "opcam_portrait_zoom", title = c.getString(R.string.opcam_portrait_zoom))
                switch(key = "opcam_new_macro", title = c.getString(R.string.opcam_new_macro))
                switch(key = "opcam_global_ev", title = c.getString(R.string.opcam_global_ev))
                switch(key = "opcam_switch_focal", title = c.getString(R.string.opcam_switch_focal))
                switch(key = "opcam_master_filter", title = c.getString(R.string.opcam_master_filter))
                switch(key = "opcam_gr_filter", title = c.getString(R.string.opcam_gr_filter))
                switch(key = "opcam_jzk_filter", title = c.getString(R.string.opcam_jzk_filter))
                switch(key = "opcam_tol_filter", title = c.getString(R.string.opcam_tol_filter))
                switch(key = "opcam_soft_filter", title = c.getString(R.string.opcam_soft_filter))
                switch(key = "opcam_flash_filter", title = c.getString(R.string.opcam_flash_filter))
                switch(key = "opcam_style_effect", title = c.getString(R.string.opcam_style_effect))
                switch(key = "opcam_unlock_master_filters", title = c.getString(R.string.opcam_unlock_master_filters))
                switch(key = "opcam_hasselblad_wm", title = c.getString(R.string.opcam_hasselblad_wm), summary = c.getString(R.string.opcam_hasselblad_wm_summary))
                switch(key = "opcam_gr_wm", title = c.getString(R.string.opcam_gr_wm), summary = c.getString(R.string.opcam_gr_wm_summary))
                switch(key = "opcam_custom_wm_name_on", title = c.getString(R.string.opcam_custom_wm_name_on))
                if (state.getBoolean("opcam_custom_wm_name_on", false)) {
                    editText(
                        key = "opcam_custom_wm_name",
                        title = c.getString(R.string.opcam_custom_wm_name),
                        dialogMessage = c.getString(R.string.opcam_custom_wm_name_summary),
                        default = "",
                    )
                }
            }
        }
    }

    private data class FilterDialogData(
        val key: String,
        val title: String,
        val filters: List<CameraFilter>,
        val onSaved: (Set<String>) -> Unit = {},
    )

    /** 滤镜多选对话框：勾选集写回 state.set 并回调 onSaved */
    @Composable
    private fun CameraFilterDialog(
        c: Context,
        state: PrefState,
        data: FilterDialogData,
        onDismiss: () -> Unit,
    ) {
        // items / selectedKeys 用 remember(data) 固定身份：MultiChoiceDialog 的临时勾选按两者记忆，
        // 每次重组重建集合会把用户刚点的勾选重置回初始值
        val items = remember(data) {
            data.filters.map { filter -> ChoiceItem(key = filter.key, title = filter.title) }
        }
        val selectedKeys = remember(data) {
            data.filters.filter { it.isEnable }.map { it.key }.toSet()
        }
        MultiChoiceDialog(
            title = data.title,
            items = items,
            selectedKeys = selectedKeys,
            onDismiss = onDismiss,
            onConfirm = { keys ->
                state.set(data.key, keys)
                data.onSaved(keys)
                onDismiss()
            },
        )
    }
}