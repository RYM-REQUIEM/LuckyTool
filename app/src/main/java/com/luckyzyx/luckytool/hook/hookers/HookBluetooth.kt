package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.bluetooth.BluetoothHiResAudioLock

object HookBluetooth : YukiBaseHooker() {
    override fun onHook() {
        loadHooker(BluetoothHiResAudioLock)
    }
}
