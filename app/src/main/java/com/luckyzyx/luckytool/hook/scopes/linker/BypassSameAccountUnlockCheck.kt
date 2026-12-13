package com.luckyzyx.luckytool.hook.scopes.linker

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * Bypasses same-HeyTap-account unlock / cross-device synergy checks
 * (`com.oplus.padconnect` and `com.oplus.linker` / OPSynergy).
 */
object BypassSameAccountUnlockCheck : YukiBaseHooker() {

    private const val PADCONNECT_CHECKER = "com.oplus.padconnect.ui.view.SameAccountCheck"
    private const val SYNERGY_NFC_ACCOUNT = "com.oplus.interconnect.nfc.account.AccountFetchProxyKt"
    private const val SAME_ACCOUNT_STATE = "com.oplus.linker.remotecontrol.base.SameAccountState"

    override fun onHook() {
        if (!preferences(ModulePrefs).getBoolean("bypass_same_account_unlock_check", false)) return

        // Legacy / PadConnect checker
        PADCONNECT_CHECKER.toClassOrNull()?.resolve()?.apply {
            method {
                name { it.contains("sameAccount", ignoreCase = true) || it.contains("unlock", ignoreCase = true) }
                returnType = Boolean::class
            }.forEach {
                it.intercept {
                    true
                }
            }
        }

        // OPSynergy / OPlusLinker cross-device account check
        SYNERGY_NFC_ACCOUNT.toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "checkAccountEqual"
                returnType = Boolean::class
            }?.intercept {
                true
            }
        }

        SAME_ACCOUNT_STATE.toClassOrNull()?.resolve()?.apply {
            val sameVal = firstFieldOrNull { name = "SAME_ACCOUNT" }?.get<Int>() ?: 1
            firstFieldOrNull { name = "UN_SAME_ACCOUNT" }?.set(sameVal)
        }
    }
}
