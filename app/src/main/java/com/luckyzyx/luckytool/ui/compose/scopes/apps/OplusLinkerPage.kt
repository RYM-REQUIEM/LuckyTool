package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 互联页：强制开启与 iPhone 互通支持的开关。
 * 仅在 osCode >= 37 时渲染；改动需要重启系统。
 */
object OplusLinkerPage {

    val spec = PageSpec(
        pageKey = "oplus_linker",
        prefsName = ModulePrefs,
        packName = "com.oplus.linker",
        scopes = arrayOf("com.oplus.linker", "com.oplus.padconnect", "com.android.contacts", "com.android.bluetooth"),
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        if (getOSVersionCode >= 37) {
            switch(
                key = "force_enable_iphone_shared_support",
                title = c.getString(R.string.force_enable_iphone_shared_support),
                summary = c.getString(R.string.need_restart_system),
            )
        }
        switch(
            key = "bypass_same_account_unlock_check",
            title = c.getString(R.string.bypass_same_account_unlock_check),
            summary = c.getString(R.string.bypass_same_account_unlock_check_summary),
        )
    }
}