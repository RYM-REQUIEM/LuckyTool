package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.BatteryManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import kotlin.math.roundToInt

/**
 * Draws a customizable Battery Bar across the top or bottom edge of the StatusBar
 * (`PhoneStatusBarView`), updating live from `Intent.ACTION_BATTERY_CHANGED`.
 */
object StatusBarBatteryBar : YukiBaseHooker() {

    private const val PHONE_STATUS_BAR_VIEW = "com.android.systemui.statusbar.phone.PhoneStatusBarView"
    private const val BAR_TAG = "luckytool_battery_bar"

    override fun onHook() {
        val enabled = preferences(ModulePrefs).getBoolean("battery_bar_enabled", false)
        if (!enabled) return

        val heightDp = preferences(ModulePrefs).getInt("battery_bar_height_dp", 2).coerceIn(1, 10)
        val atBottom = preferences(ModulePrefs).getString("battery_bar_position", "top") == "bottom"
        val customColorHex = preferences(ModulePrefs).getString("battery_bar_color", "#FF4CAF50").orEmpty()
        val chargingColorHex = preferences(ModulePrefs).getString("battery_bar_charging_color", "#FF00E676").orEmpty()
        val lowColorHex = preferences(ModulePrefs).getString("battery_bar_low_color", "#FFFF5252").orEmpty()

        val barColor = parseColorSafe(customColorHex, 0xFF4CAF50.toInt())
        val chargingColor = parseColorSafe(chargingColorHex, 0xFF00E676.toInt())
        val lowColor = parseColorSafe(lowColorHex, 0xFFFF5252.toInt())

        PHONE_STATUS_BAR_VIEW.toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull { name = "onFinishInflate"; emptyParameters() }?.hook {
                after {
                    val container = instance as? ViewGroup ?: return@after
                    attachBatteryBar(container, heightDp, atBottom, barColor, chargingColor, lowColor)
                }
            }
            firstMethodOrNull { name = "onAttachedToWindow"; emptyParameters() }?.hook {
                after {
                    val container = instance as? ViewGroup ?: return@after
                    attachBatteryBar(container, heightDp, atBottom, barColor, chargingColor, lowColor)
                }
            }
        }
    }

    private fun attachBatteryBar(
        container: ViewGroup,
        heightDp: Int,
        atBottom: Boolean,
        normalColor: Int,
        chargingColor: Int,
        lowColor: Int,
    ) {
        if (container.findViewWithTag<View>(BAR_TAG) != null) return
        val ctx = container.context ?: return
        val heightPx = (heightDp * ctx.resources.displayMetrics.density).roundToInt().coerceAtLeast(2)
        val barView = BatteryBarView(ctx, normalColor, chargingColor, lowColor).apply {
            tag = BAR_TAG
            isClickable = false
            isFocusable = false
        }
        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            heightPx,
            if (atBottom) Gravity.BOTTOM else Gravity.TOP,
        )
        runCatching {
            container.addView(barView, lp)
        }
    }

    private fun parseColorSafe(hex: String, fallback: Int): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

    private class BatteryBarView(
        context: Context,
        private val normalColor: Int,
        private val chargingColor: Int,
        private val lowColor: Int,
    ) : View(context) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private var levelPct = 100
        private var charging = false
        private var receiverRegistered = false

        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                if (level >= 0) {
                    levelPct = ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
                }
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
                invalidate()
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (!receiverRegistered) {
                runCatching {
                    val sticky = context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    receiverRegistered = true
                    receiver.onReceive(context, sticky)
                }
            }
        }

        override fun onDetachedFromWindow() {
            if (receiverRegistered) {
                runCatching { context.unregisterReceiver(receiver) }
                receiverRegistered = false
            }
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            paint.color = when {
                charging -> chargingColor
                levelPct <= 20 -> lowColor
                else -> normalColor
            }
            val fillWidth = (w * (levelPct / 100f)).coerceIn(0f, w)
            if (fillWidth > 0f) {
                canvas.drawRect(0f, 0f, fillWidth, h, paint)
            }
        }
    }
}
