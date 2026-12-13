package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A15
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.checkPackName
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.isZh

/**
 * 相册页：水印、滤镜、图库显示与编辑器的开关与取值。
 * 仅在 osCode >= 27 且装有 com.coloros.gallery3d 时出现（见 spec.isVisible）。
 * open 菜单（openApp 跳转）不在本页呈现。
 */
object OplusGalleryPage {

    val spec = PageSpec(
        pageKey = "oplus_gallery",
        prefsName = ModulePrefs,
        packName = "com.coloros.gallery3d",
        scopes = arrayOf("com.coloros.gallery3d", "com.oneplus.gallery", "com.oplus.aiunit"),
        restartEnabled = true,
        isVisible = {
            getOSVersionCode >= 27 && (checkPackName("com.coloros.gallery3d") || checkPackName("com.oneplus.gallery"))
        },
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        if (getOSVersionCode < 27) return@PageSpec
        // 水印
        group(title = c.getString(R.string.GalleryWaterMark)) {
            switch(
                key = "replace_oneplus_model_watermark",
                title = c.getString(R.string.replace_oneplus_model_watermark),
                summary = c.getString(R.string.replace_oneplus_model_watermark_summary),
            )
            if (getOSVersionCode < 30) {
                switch(
                    key = "remove_gallery_watermark_word_limit",
                    title = c.getString(R.string.remove_watermark_word_limit),
                )
            }
            if (getOSVersionCode >= 34) {
                switch(
                    key = "enable_ai_master_watermark",
                    title = c.getString(R.string.enable_ai_master_watermark),
                )
            }
            switch(
                key = "enable_hassel_watermark",
                title = c.getString(R.string.enable_hassel_watermark),
            )
            switch(
                key = "enable_privacy_watermark",
                title = c.getString(R.string.enable_privacy_watermark),
            )
            if (getOSVersionCode in 27..33 && isZh(c)) {
                switch(
                    key = "enable_spring_festival_watermark",
                    title = c.getString(R.string.enable_spring_festival_watermark),
                    summary = c.getString(R.string.enable_spring_festival_watermark_summary),
                )
                switch(
                    key = "enable_national_day_watermark",
                    title = c.getString(R.string.enable_national_day_watermark),
                    summary = c.getString(R.string.enable_national_day_watermark_summary),
                )
            }
            // 滤镜
            if (getOSVersionCode < 34) {
                group(title = c.getString(R.string.CameraFilter)) {
                    switch(
                        key = "enable_gallery_jiangwen_filter",
                        title = c.getString(R.string.camera_filter_jiangwen),
                    )
                }
            }
        }
        // 视图
        group(title = c.getString(R.string.GalleryView)) {
            switch(
                key = "enable_photo_listview_senior_picked",
                title = c.getString(R.string.enable_photo_listview_senior_picked),
            )
            list(
                key = "set_photo_view_thumb_line_display_mode",
                title = c.getString(R.string.set_photo_view_thumb_line_display_mode),
                entries = c.resources.getStringArray(R.array.universal_switch_entries),
                entryValues = arrayOf("0", "1", "2"),
                default = "0",
                summary = c.getString(R.string.current_mode) + ": %s",
            )
        }
        // 编辑器
        group(title = c.getString(R.string.GalleryEditor)) {
            switch(
                key = "enable_photo_editor_gif_synthesis",
                title = c.getString(R.string.enable_photo_editor_gif_synthesis),
            )
            switch(
                key = "enable_lns_cut_photo",
                title = c.getString(R.string.enable_lns_cut_photo),
            )
            if (SDK < A15) {
                switch(
                    key = "remove_aigc_elimination_limit",
                    title = c.getString(R.string.remove_aigc_elimination_limit),
                    summary = c.getString(R.string.remove_aigc_elimination_limit_summary),
                )
            }
        }
        // Встроенный OPCameraPro (Галерея AI и водяные знаки)
        group(
            title = c.getString(R.string.opgal_pro_category),
            summary = c.getString(R.string.opgal_pro_category_summary),
        ) {
            switch(
                key = "opcam_pro_enabled",
                title = c.getString(R.string.opcam_pro_enabled),
                summary = c.getString(R.string.opcam_pro_enabled_summary),
            )
            if (state.getBoolean("opcam_pro_enabled", false)) {
                switch(key = "opgal_ai_composition", title = c.getString(R.string.opgal_ai_composition))
                switch(key = "opgal_ai_eliminate", title = c.getString(R.string.opgal_ai_eliminate))
                switch(key = "opgal_ai_deblur", title = c.getString(R.string.opgal_ai_deblur))
                switch(key = "opgal_ai_enhance", title = c.getString(R.string.opgal_ai_enhance))
                switch(key = "opgal_ai_dereflection", title = c.getString(R.string.opgal_ai_dereflection))
                switch(key = "opgal_ai_best_take", title = c.getString(R.string.opgal_ai_best_take))
                switch(key = "opgal_ai_lighting", title = c.getString(R.string.opgal_ai_lighting))
                switch(key = "opgal_olive_proxdr", title = c.getString(R.string.opgal_olive_proxdr))
                switch(key = "opgal_lumo_wm", title = c.getString(R.string.opgal_lumo_wm))
                switch(key = "opcam_hasselblad_wm", title = c.getString(R.string.opcam_hasselblad_wm), summary = c.getString(R.string.opcam_hasselblad_wm_summary))
                switch(key = "opcam_gr_wm", title = c.getString(R.string.opcam_gr_wm), summary = c.getString(R.string.opcam_gr_wm_summary))
            }
        }
    }
}