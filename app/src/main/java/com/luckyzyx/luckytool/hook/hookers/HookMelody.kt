package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.melody.MelodyCnUnlock

object HookMelody : YukiBaseHooker() {
    override fun onHook() {
        loadHooker(MelodyCnUnlock)
    }
}
