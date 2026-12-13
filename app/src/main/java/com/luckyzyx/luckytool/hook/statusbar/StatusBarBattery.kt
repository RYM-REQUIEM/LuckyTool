package com.luckyzyx.luckytool.hook.statusbar

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.systemui.ShowRealBattery
import com.luckyzyx.luckytool.hook.scopes.systemui.StatusBarBatteryBar
import com.luckyzyx.luckytool.hook.scopes.systemui.StatusBarBatteryInfoNotify
import com.luckyzyx.luckytool.hook.scopes.systemui.StatusBarBatteryView
import com.luckyzyx.luckytool.utils.A12
import com.luckyzyx.luckytool.utils.SDK

object StatusBarBattery : YukiBaseHooker() {
    override fun onHook() {
        //电池图标
        loadHooker(StatusBarBatteryView)

        //显示真实电量 (OShin)
        loadHooker(ShowRealBattery)

        //状态栏顶部/底部电量条 (OShin)
        loadHooker(StatusBarBatteryBar)

        //电池信息通知
        if (SDK >= A12) loadHooker(StatusBarBatteryInfoNotify)
    }
}