package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.BuildConfig
import com.luckyzyx.luckytool.utils.ModulePrefs
import dalvik.system.InMemoryDexClassLoader
import java.lang.reflect.InvocationTargetException
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ported from ONextBox: C16StackedSignalHooker.
 * Restores ColorOS 16 compact dual-SIM stacked signal bar rendering on ColorOS 17
 * using the compiled c16-stacked-signal.dex donor asset.
 */
object StackedSignalIcon : YukiBaseHooker() {

    private const val TAG = "StackedSignalIcon"
    private const val PREFIX = "com.android.systemui.statusbar.pipeline.shared.ui.composable."
    private const val STRATEGY = PREFIX + "OplusStackedMobileIconLayoutStrategy"

    @Volatile
    private var donorDrawing: Drawing? = null
    private val preparing = AtomicBoolean(false)
    private val failed = AtomicBoolean(false)

    override fun onHook() {
        if (!preferences(ModulePrefs).getBoolean("c16_stacked_signal_icon", false)) return

        val loader = appClassLoader ?: return
        val strategyCls = STRATEGY.toClassOrNull() ?: run {
            YLog.debug("$TAG: $STRATEGY not present on this ROM")
            return
        }
        val targetMethod = strategyCls.declaredMethods.firstOrNull {
            it.name.startsWith("SignalIcon-") && it.parameterCount == 7
        } ?: run {
            YLog.debug("$TAG: SignalIcon-* 7-arg method not found")
            return
        }

        val composerType = "androidx.compose.runtime.Composer".toClassOrNull() ?: return
        val group = if (composerType.methods.any { it.name == "startReplaceGroup" }) {
            "ReplaceGroup"
        } else {
            "ReplaceableGroup"
        }
        val startGroup = runCatching {
            composerType.getMethod("start$group", Int::class.javaPrimitiveType)
        }.getOrNull() ?: return
        val endGroup = runCatching {
            composerType.getMethod("end$group")
        }.getOrNull() ?: return

        prepareDonorAsync(loader)

        strategyCls.resolve().firstMethodOrNull {
            name = targetMethod.name
            parameterCount = 7
        }?.hook {
            before {
                val composer = args[5] ?: return@before
                val drawing = donorDrawing ?: run {
                    prepareDonorAsync(loader)
                    return@before
                }
                try {
                    startGroup.invoke(composer, 0x4f4e1637)
                    drawing.render(args, composer)
                    endGroup.invoke(composer)
                    result = null
                } catch (error: InvocationTargetException) {
                    throw error.targetException
                } catch (t: Throwable) {
                    YLog.warn("$TAG: donor render failed, falling back to stock -> $t")
                }
            }
        }
    }

    private fun prepareDonorAsync(loader: ClassLoader) {
        if (donorDrawing != null || failed.get()) return
        if (!preparing.compareAndSet(false, true)) return
        Thread({
            try {
                donorDrawing = Drawing(loader)
                YLog.debug("$TAG: C16 stacked signal donor ready")
            } catch (t: Throwable) {
                failed.set(true)
                YLog.warn("$TAG: donor unavailable, retaining stock drawing -> $t")
            } finally {
                preparing.set(false)
            }
        }, "LuckyTool-C16Signal").apply { isDaemon = true }.start()
    }

    private class Drawing(private val loader: ClassLoader) {
        private fun type(name: String): Class<*> = Class.forName(name, false, loader)

        private val context = Class.forName("android.app.ActivityThread")
            .getMethod("currentApplication").invoke(null) as Context

        private val donor = InMemoryDexClassLoader(
            ByteBuffer.wrap(
                context.createPackageContext(BuildConfig.APPLICATION_ID, 0)
                    .assets.open("c16-stacked-signal.dex").use { it.readBytes() }
            ),
            loader
        )

        private fun port(name: String): Class<*> = Class.forName("com.mi.onextbox.port.c16.$name", true, donor)

        private val four = port("FourBarsDimensions").getField("INSTANCE").get(null)
        private val five = port("FiveBarsDimensions").getField("INSTANCE").get(null)
        private val dimensions = port("StackedMobileIconDimensions")
        private val width = port("BarsDependentDimensions").getMethod("getTotalWidth-XSAIIZE")
        private val height = dimensions.getField("IconHeightSp").getLong(null)
        private val iconSpacing = dimensions.getField("IconSpacingSp").getLong(null)
        private val callback = port("StackedMobileIconKt\$StackedMobileIcon\$3\$1")
            .declaredConstructors.single().apply { isAccessible = true }

        private val dualType = type("com.android.systemui.statusbar.pipeline.mobile.ui.model.DualSim")
        private val primary = dualType.getMethod("getPrimary")
        private val secondary = dualType.getMethod("getSecondary")
        private val cellType = primary.returnType
        private val levels = cellType.getMethod("getNumberOfLevels")

        private val composerType = type("androidx.compose.runtime.Composer")
        private val consume = composerType.getMethod("consume", type("androidx.compose.runtime.CompositionLocal"))
        private val densityLocal = type("androidx.compose.ui.platform.CompositionLocalsKt")
            .getMethod("getLocalDensity").invoke(null)
        private val toDp = type("androidx.compose.ui.unit.FontScaling")
            .getMethod("toDp-GaN1DYA", Long::class.javaPrimitiveType)
        private val modifierType = type("androidx.compose.ui.Modifier")
        private val rowScope = type("androidx.compose.foundation.layout.RowScopeInstance")
            .getField("INSTANCE").get(null)
        private val alignInRow = type("androidx.compose.foundation.layout.RowScope").getMethod(
            "align", modifierType, type("androidx.compose.ui.Alignment\$Vertical")
        )
        private val centerVertically = type("androidx.compose.ui.Alignment\$Companion")
            .getMethod("getCenterVertically")
            .invoke(type("androidx.compose.ui.Alignment").getField("Companion").get(null))
        private val size = type("androidx.compose.foundation.layout.SizeKt").getMethod(
            "size-VpY3zN4", modifierType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType
        )
        private val horizontalPadding = type("androidx.compose.foundation.layout.PaddingKt").getMethod(
            "padding-VpY3zN4", modifierType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType
        )
        private val canvas = type("androidx.compose.foundation.CanvasKt").getMethod(
            "Canvas", modifierType, type("kotlin.jvm.functions.Function1"), composerType, Int::class.javaPrimitiveType
        )

        init {
            preflight()
        }

        fun render(args: Array<Any?>, composer: Any) {
            val dual = args[0] ?: return
            val bars = maxOf(
                levels.invoke(primary.invoke(dual)) as Int,
                levels.invoke(secondary.invoke(dual)) as Int
            ) - 1
            val dims = if (bars == 5) five else four
            val density = consume.invoke(composer, densityLocal)
            val aligned = alignInRow.invoke(rowScope, args[4], centerVertically)
            val spaced = horizontalPadding.invoke(null, aligned, toDp.invoke(density, iconSpacing), 0f)
            val modifier = size.invoke(null, spaced, toDp.invoke(density, width.invoke(dims)), toDp.invoke(density, height))
            canvas.invoke(null, modifier, callback.newInstance(dims, bars, dual, args[2]), composer, 0)
        }

        private fun preflight() {
            val scopeType = type("androidx.compose.ui.graphics.drawscope.CanvasDrawScope")
            val scope = scopeType.getConstructor().newInstance()
            val draw = scopeType.declaredMethods.single { it.name == "draw-yzxVdVo" }
            val density = type("androidx.compose.ui.unit.DensityImpl")
                .getConstructor(Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
                .newInstance(3f, 1f)
            val direction = type("androidx.compose.ui.unit.LayoutDirection").getField("Ltr").get(null)
            val hostCanvasType = type("androidx.compose.ui.graphics.AndroidCanvas")
            val hostCanvas = hostCanvasType.getConstructor().newInstance()
            val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            try {
                hostCanvasType.getDeclaredField("internalCanvas").apply { isAccessible = true }
                    .set(hostCanvas, Canvas(bitmap))
                val packedSize = (96f.toRawBits().toLong() shl 32) or (96f.toRawBits().toLong() and 0xffffffffL)
                val cell = cellType.getConstructor(
                    Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType
                )
                val dual = dualType.getConstructor(
                    Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, cellType, cellType
                )
                for (count in 4..5) {
                    val model = dual.newInstance(
                        1, 2,
                        cell.newInstance(count, count + 1, false, false),
                        cell.newInstance(1, count + 1, false, false)
                    )
                    draw.invoke(
                        scope, density, direction, hostCanvas, packedSize,
                        callback.newInstance(if (count == 5) five else four, count, model, -0x100000000L)
                    )
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
