package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * Renders full-card album artwork (Big Media Art) as the Quick Settings media player
 * card background on ColorOS 15–17 (`OplusQsBaseMediaPanelView` / `OplusQsMediaPanelView`
 * / `SepQsLargeMediaPanelView`).
 */
object BigMediaArt : YukiBaseHooker() {

    private const val BASE_MEDIA_PANEL = "com.oplus.systemui.qs.media.OplusQsBaseMediaPanelView"
    private const val LEGACY_MEDIA_PANEL = "com.oplus.systemui.qs.media.OplusQsMediaPanelView"

    private val appliedDrawables = WeakHashMap<View, Drawable>()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onHook() {
        val enabled = preferences(ModulePrefs).getBoolean("big_media_art_enabled", false)
        if (!enabled) return

        val dimPercent = preferences(ModulePrefs).getInt("big_media_art_dim", 45).coerceIn(10, 85)
        val dimAlpha = (dimPercent * 255f / 100f).roundToInt().coerceIn(25, 220)

        val targetClass = BASE_MEDIA_PANEL.toClassOrNull() ?: LEGACY_MEDIA_PANEL.toClassOrNull() ?: return
        targetClass.resolve().apply {
            method {
                name { it in setOf("bindMediaDataInner", "bindMediaData", "bindCoverImg") }
            }.forEach {
                it.hook {
                    after {
                        val panelView = instance as? View ?: return@after
                        val mediaData = args.firstOrNull() ?: return@after
                        applyArtworkBackground(panelView, mediaData, dimAlpha)
                    }
                }
            }

            firstMethodOrNull { name = "resetCoverImg"; emptyParameters() }?.hook {
                after {
                    val panelView = instance as? View ?: return@after
                    val bgView = resolveBgView(panelView) ?: panelView
                    synchronized(appliedDrawables) { appliedDrawables.remove(bgView) }
                }
            }

            firstMethodOrNull { name = "updateColor"; emptyParameters() }?.hook {
                after {
                    val panelView = instance as? View ?: return@after
                    val bgView = resolveBgView(panelView) ?: panelView
                    val cached = synchronized(appliedDrawables) { appliedDrawables[bgView] }
                    if (cached != null) {
                        bgView.background = cached
                    }
                }
            }
        }
    }

    private fun resolveBgView(panelView: View): View? = runCatching {
        panelView.asResolver().firstFieldOrNull { name = "bg" }?.get<View>()
    }.getOrNull()

    private fun applyArtworkBackground(panelView: View, mediaData: Any, dimAlpha: Int) {
        val artwork = runCatching {
            mediaData.asResolver().firstFieldOrNull { name = "artwork" }?.get<Icon>()
        }.getOrNull() ?: run {
            val coverImg = runCatching {
                panelView.asResolver().firstFieldOrNull { name = "coverImg" }?.get<ImageView>()
            }.getOrNull()
            val coverDrawable = coverImg?.drawable
            if (coverDrawable != null) {
                applyDrawableToBg(panelView, coverDrawable, dimAlpha)
            }
            return
        }

        val ctx = panelView.context ?: return
        runCatching {
            artwork.loadDrawableAsync(ctx, { drawable ->
                if (drawable != null) {
                    applyDrawableToBg(panelView, drawable, dimAlpha)
                }
            }, mainHandler)
        }.onFailure {
            val fallback = runCatching { artwork.loadDrawable(ctx) }.getOrNull() ?: return
            applyDrawableToBg(panelView, fallback, dimAlpha)
        }
    }

    private fun applyDrawableToBg(panelView: View, source: Drawable, dimAlpha: Int) {
        val bgView = resolveBgView(panelView) ?: panelView
        val ctx = panelView.context ?: return
        val cornerRadius = runCatching {
            panelView.asResolver().firstFieldOrNull { name = "viewRadius" }?.get<Float>()
        }.getOrNull() ?: (20f * ctx.resources.displayMetrics.density)

        val width = bgView.width.coerceAtLeast(360)
        val height = bgView.height.coerceAtLeast(180)
        val scaledBitmap = drawableToCroppedBitmap(source, width, height, dimAlpha) ?: return

        val artLayer = BitmapDrawable(ctx.resources, scaledBitmap)
        val scrim = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.argb((dimAlpha + 40).coerceAtMost(235), 10, 10, 14),
                Color.argb((dimAlpha - 10).coerceAtLeast(45), 14, 14, 18),
            )
        ).apply {
            this.cornerRadius = cornerRadius
        }
        val layered = LayerDrawable(arrayOf(artLayer, scrim))
        synchronized(appliedDrawables) { appliedDrawables[bgView] = layered }
        bgView.clipToOutline = true
        bgView.background = layered
    }

    private fun drawableToCroppedBitmap(drawable: Drawable, targetW: Int, targetH: Int, dimAlpha: Int): Bitmap? {
        return runCatching {
            val srcW = drawable.intrinsicWidth.coerceAtLeast(targetW / 2)
            val srcH = drawable.intrinsicHeight.coerceAtLeast(targetH / 2)
            val outW = targetW.coerceAtMost(720)
            val outH = (outW.toFloat() * targetH / targetW).roundToInt().coerceAtLeast(120)
            val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            val scale = maxOf(outW.toFloat() / srcW, outH.toFloat() / srcH)
            val drawW = (srcW * scale).roundToInt()
            val drawH = (srcH * scale).roundToInt()
            val left = (outW - drawW) / 2
            val top = (outH - drawH) / 2
            val prevBounds = Rect(drawable.bounds)
            drawable.setBounds(left, top, left + drawW, top + drawH)
            drawable.draw(canvas)
            drawable.bounds = prevBounds

            val tintPaint = Paint().apply {
                color = Color.argb((dimAlpha * 0.45f).roundToInt(), 0, 0, 0)
            }
            canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), tintPaint)
            bitmap
        }.getOrNull()
    }
}
