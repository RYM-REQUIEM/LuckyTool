package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.ContentResolver
import android.provider.Settings
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * Permanently removes the Live Caption (ODI Captions) toggle button from both the stock ColorOS
 * volume dialog and the AOSP native volume panel, even if Android System Intelligence resets
 * `odi_captions_volume_ui_enabled=1` after every reboot.
 */
object HideVolumeLiveCaption : YukiBaseHooker() {

    private val CAPTION_SETTING_KEYS = setOf(
        "odi_captions_volume_ui_enabled",
        "show_live_caption_toggle_in_volume_control",
    )

    private val CAPTION_VIEW_FIELDS = listOf(
        "mODICaptionsView",
        "mODICaptionsIcon",
        "mVolumeCaptionLayout",
        "mCaptionsView",
        "mODICaptionsTooltipView",
    )

    override fun onHook() {
        if (!preferences(ModulePrefs).getBoolean("hide_volume_live_caption_button", false)) return

        // 1. Intercept Settings.Secure lookups inside SystemUI so reboot resets to 1 are ignored
        Settings.Secure::class.java.resolve().apply {
            method {
                name { it == "getInt" || it == "getIntForUser" }
                returnType = Int::class
            }.forEach { m ->
                m.hook {
                    before {
                        val key = args.getOrNull(1) as? String ?: return@before
                        if (key in CAPTION_SETTING_KEYS) {
                            result = 0
                        }
                    }
                }
            }
            method {
                name { it == "getString" || it == "getStringForUser" }
                returnType = String::class
            }.forEach { m ->
                m.hook {
                    before {
                        val key = args.getOrNull(1) as? String ?: return@before
                        if (key in CAPTION_SETTING_KEYS) {
                            result = "0"
                        }
                    }
                }
            }
        }

        // 2. Stock ColorOS 15/16/17 & AOSP VolumeDialogImpl view-level hide
        listOf(
            "com.oplus.systemui.volume.view.OplusVolumeDialogView",
            "com.oplus.systemui.volume.OplusVolumeDialogImpl",
            "com.android.systemui.volume.VolumeDialogImpl",
        ).forEach { clsName ->
            clsName.toClassOrNull()?.resolve()?.apply {
                method {
                    name {
                        it == "initDialog" || it == "updateODICaptionsH" ||
                            it == "initODICaptionsH" || it == "showCaptionsView" ||
                            (!it.startsWith("access$") && !it.contains('$') && it.contains("Caption", ignoreCase = true))
                    }
                    optional()
                }.forEach { m ->
                    m.hook {
                        before {
                            if (method.returnType == Boolean::class.javaPrimitiveType) {
                                result = false
                            }
                        }
                        after {
                            instanceOrNull?.let(::hideCaptionFields)
                        }
                    }
                }
            }
        }

        // 3. AOSP VolumeDialogPlugin (Android 16/17) captions toggle button
        listOf(
            "com.android.systemui.volume.CaptionsToggleImageButton",
            "com.oplus.systemui.volume.OplusCaptionsToggleImageButton",
        ).forEach { clsName ->
            clsName.toClassOrNull()?.resolve()?.apply {
                method {
                    name = "setVisibility"
                    parameters(Int::class)
                    optional()
                }.forEach { m ->
                    m.hook {
                        before {
                            args[0] = View.GONE
                        }
                    }
                }
                constructor {
                    optional()
                }.forEach { c ->
                    c.hook {
                        after {
                            (instance as? View)?.visibility = View.GONE
                        }
                    }
                }
            }
        }

        // 4. AOSP C17 VolumeDialogCaptionsButtonInteractor -> hide button state
        "com.android.systemui.volume.dialog.captions.domain.VolumeDialogCaptionsButtonInteractor"
            .toClassOrNull()?.resolve()?.apply {
                method {
                    name { it.contains("isEnabled", ignoreCase = true) || it.contains("isVisible", ignoreCase = true) }
                    returnType = Boolean::class
                    optional()
                }.forEach { it.intercept { false } }
            }
    }

    private fun hideCaptionFields(host: Any?) {
        if (host == null) return
        var cls: Class<*>? = host.javaClass
        while (cls != null && cls != Any::class.java) {
            for (fieldName in CAPTION_VIEW_FIELDS) {
                runCatching {
                    val f = cls.getDeclaredField(fieldName)
                    f.isAccessible = true
                    (f.get(host) as? View)?.visibility = View.GONE
                }
            }
            cls = cls.superclass
        }
    }
}
