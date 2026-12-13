package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ported from ONextBox: AospVolumeHooker + ColorOs16AospVolumeHooker + AospVolumePanelHooker.
 * Replaces ColorOS side volume dialog with native AOSP VolumeDialogPlugin (C17) or
 * VolumeDialogImpl (C16), bridges OEM state callbacks, and routes the expanded settings button
 * to Settings.Panel.ACTION_VOLUME with automatic fallback to stock ColorOS dialog on error.
 */
object AospVolumePanel : YukiBaseHooker() {

    private const val TAG = "AospVolumePanel"
    private const val OPLUS_SYSUI_COMPONENT =
        "com.oplus.systemui.dagger.DaggerOplusReferenceGlobalRootComponent\$OplusReferenceSysUIComponentImpl"
    private const val AOSP_PREFIX = "com.android.systemui.dagger.DaggerReferenceGlobalRootComponent\$"
    private const val C17_PRODUCER =
        "com.android.systemui.volume.dialog.domain.interactor.VolumeDialogCallbacksInteractor\$VolumeDialogEventModelProducer"
    private const val C16_CALLBACK = "com.android.systemui.volume.VolumeDialogImpl\$7"

    private val optionalNames = listOf(
        "setPip", "setSplitScreen", "setOneHanded", "setBubbles",
        "setTaskViewFactory", "setStartingSurface", "setDisplayAreaHelper", "setRecentTasks",
        "setBackAnimation", "setDesktopMode", "setAppZoomOut", "setAppHandles", "setScrollToTop"
    )

    private val strippedC16Modules = setOf(
        "com.android.systemui.dagger.GlobalModule",
        "com.android.systemui.dagger.AndroidInternalsModule",
        "com.android.systemui.dagger.FrameworkServicesModule",
        "com.android.systemui.util.kotlin.GlobalCoroutinesModule",
        "com.android.systemui.unfold.UnfoldTransitionModule",
        "com.android.systemui.unfold.UnfoldSharedModule",
        "com.android.systemui.unfold.UnfoldSharedInternalModule",
        "com.android.systemui.unfold.UnfoldRotationProviderInternalModule",
        "com.android.systemui.unfold.HingeAngleProviderInternalModule",
        "com.android.systemui.unfold.FoldStateProviderModule",
        "com.android.systemui.util.leak.LeakModule",
        "com.android.systemui.dagger.SharedLibraryModule",
        "com.android.systemui.mediaprojection.devicepolicy.MediaProjectionDevicePolicyModule",
        "com.android.systemui.util.kotlin.SysUICoroutinesModule",
        "com.android.systemui.dagger.PerDisplayRepositoriesModule",
        "com.android.systemui.unfold.SysUIUnfoldModule",
        "com.android.systemui.rotationlock.DeviceStateAutoRotateModule",
        "com.android.systemui.statusbar.notification.row.icon.AppIconProviderModule",
        "com.android.systemui.statusbar.notification.row.icon.NotificationIconStyleProviderModule"
    )

    private val bypass = ThreadLocal.withInitial { false }
    @Volatile
    private var c16Component = WeakReference<Any>(null)
    @Volatile
    private var bridgeInstalled = false

    override fun onHook() {
        if (!preferences(ModulePrefs).getBoolean("aosp_volume_panel_enabled", false)) return
        val loader = appClassLoader ?: return

        hookExpandedPanelRoute(loader)

        if (getOSVersionCode >= 40) {
            hookColorOs17(loader)
        } else {
            hookColorOs16(loader)
        }
    }

    private fun hookColorOs17(loader: ClassLoader) {
        val hostCls = OPLUS_SYSUI_COMPONENT.toClassOrNull() ?: return
        val volumeDialogMethod = runCatching { hostCls.getDeclaredMethod("volumeDialog") }.getOrNull() ?: return
        hostCls.resolve().firstMethodOrNull {
            name = "volumeDialog"
            emptyParameters()
        }?.hook {
            before {
                if (bypass.get() == true) return@before
                val host = instance
                try {
                    installCallbackBridge(loader, C17_PRODUCER)
                    val nativeDialog = createGraphDialog(host, colorOs16 = false)
                    val session = Session(nativeDialog, isolateScope = true) {
                        bypass.set(true)
                        try {
                            requireNotNull(volumeDialogMethod.invoke(host))
                        } finally {
                            bypass.remove()
                        }
                    }
                    result = session.proxy()
                } catch (t: Throwable) {
                    YLog.warn("$TAG: C17 native volume unavailable, retaining stock -> $t")
                }
            }
        }
    }

    private fun hookColorOs16(loader: ClassLoader) {
        val hostCls = OPLUS_SYSUI_COMPONENT.toClassOrNull() ?: return
        val moduleCls = "com.oplus.systemui.volume.dagger.OplusVolumeModule".toClassOrNull() ?: return
        val provideMethod = moduleCls.declaredMethods.firstOrNull {
            it.name == "provideVolumeDialog" && it.parameterCount == 11
        } ?: return

        hostCls.resolve().constructor { }.forEach { ctor ->
            ctor.hook {
                after { c16Component = WeakReference(instance) }
            }
        }

        moduleCls.resolve().firstMethodOrNull {
            name = "provideVolumeDialog"
            parameterCount = 11
        }?.hook {
            before {
                if (bypass.get() == true) return@before
                val owner = c16Component.get() ?: return@before
                val callArgs = args.clone()
                try {
                    installCallbackBridge(loader, C16_CALLBACK)
                    val nativeDialog = createGraphDialog(owner, colorOs16 = true)
                    val session = Session(nativeDialog, isolateScope = false) {
                        bypass.set(true)
                        try {
                            requireNotNull(provideMethod.invoke(null, *callArgs))
                        } finally {
                            bypass.remove()
                        }
                    }
                    result = session.proxy()
                } catch (t: Throwable) {
                    YLog.warn("$TAG: C16 native volume unavailable, retaining stock -> $t")
                }
            }
        }
    }

    private fun hookExpandedPanelRoute(loader: ClassLoader) {
        val modelCls = "com.android.systemui.volume.dialog.settings.ui.viewmodel.VolumeDialogSettingsButtonViewModel"
            .toClassOrNull() ?: return
        val activityStarterMethod = runCatching {
            Class.forName("com.android.systemui.plugins.ActivityStarter", false, loader)
                .getMethod("startActivity", Intent::class.java, Boolean::class.javaPrimitiveType)
        }.getOrNull() ?: return

        modelCls.resolve().firstMethodOrNull {
            name = "onButtonClicked"
            emptyParameters()
        }?.hook {
            before {
                val host = instance
                val opened = runCatching {
                    val context = field(host, "context") as Context
                    val intent = Intent(Settings.Panel.ACTION_VOLUME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    intent.component = intent.resolveActivity(context.packageManager) ?: return@runCatching false
                    val interactor = field(host, "interactor")
                    val globalState = field(interactor, "volumePanelGlobalStateInteractor")
                    activityStarterMethod.invoke(field(globalState, "activityStarter"), intent, true)
                    val visibility = field(interactor, "visibilityInteractor")
                    runCatching {
                        visibility.javaClass.getMethod("dismissDialog", Int::class.javaPrimitiveType)
                            .invoke(visibility, 5)
                    }
                    true
                }.getOrElse {
                    YLog.debug("$TAG: expanded panel route failed -> $it")
                    false
                }
                if (opened) result = null
            }
        }
    }

    @Synchronized
    private fun installCallbackBridge(loader: ClassLoader, producerName: String) {
        if (bridgeInstalled) return
        val callbacks = Class.forName("com.android.systemui.plugins.VolumeDialogController\$Callbacks", false, loader)
        val state = Class.forName("com.android.systemui.plugins.VolumeDialogController\$State", false, loader)
        val producer = Class.forName(producerName, false, loader)
        val update = producer.getMethod("onStateChanged", state).apply { isAccessible = true }
        val dispatcher = Class.forName("com.android.systemui.volume.VolumeDialogControllerImpl\$C", false, loader)

        val bridgeMethods = dispatcher.declaredMethods.filter { m ->
            val p = m.parameterTypes
            m.name == "onStateChanged" && m.returnType == Void.TYPE && p.firstOrNull() == state &&
                (p.drop(1) == listOf(Int::class.javaPrimitiveType) ||
                    p.drop(1) == listOf(Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)) &&
                runCatching { producer.getMethod(m.name, *p).declaringClass == callbacks }.getOrDefault(false)
        }
        if (bridgeMethods.isEmpty()) {
            bridgeInstalled = true
            return
        }

        val callbackMapField = dispatcher.getDeclaredField("mCallbackMap").apply { isAccessible = true }
        val copyState = state.getMethod("copy")
        val failedOnce = AtomicBoolean(false)

        bridgeMethods.forEach { target ->
            dispatcher.resolve().firstMethodOrNull {
                name = "onStateChanged"
                parameters(*target.parameterTypes)
            }?.hook {
                after {
                    runCatching {
                        val listeners = callbackMapField.get(instance) as? Map<*, *> ?: return@runCatching
                        val source = args[0] ?: return@runCatching
                        val targets = listeners.entries.filter { producer.isInstance(it.key) }
                        if (targets.isEmpty()) return@runCatching
                        val snapshot = copyState.invoke(source)
                        targets.forEach { entry ->
                            val subscriber = entry.key
                            val handler = entry.value as? Handler ?: return@forEach
                            handler.post {
                                if (listeners[subscriber] === handler) {
                                    runCatching { update.invoke(subscriber, snapshot) }
                                }
                            }
                        }
                    }.onFailure { err ->
                        if (failedOnce.compareAndSet(false, true)) {
                            YLog.warn("$TAG: callback bridge delivery error -> $err")
                        }
                    }
                }
            }
        }
        bridgeInstalled = true
    }

    private fun createGraphDialog(host: Any, colorOs16: Boolean): Any {
        val loader = host.javaClass.classLoader!!
        val parameterCount = if (colorOs16) 24 else 23
        val optionals = if (colorOs16) optionalNames.take(11) else optionalNames
        val hostRoot = requireNotNull(host.javaClass.declaredFields.single {
            it.type.name.endsWith("\$OplusReferenceGlobalRootComponentImpl")
        }.apply { isAccessible = true }.get(host))

        val rootType = Class.forName(AOSP_PREFIX + "ReferenceGlobalRootComponentImpl", false, loader)
        val rootCtor = rootType.declaredConstructors.single().apply { isAccessible = true }
        val root = rootCtor.newInstance(*rootCtor.parameterTypes.map { resolveArg(hostRoot, it, colorOs16) }.toTypedArray())
        shareProviders(hostRoot, root)

        val sysUiType = Class.forName(AOSP_PREFIX + "ReferenceSysUIComponentImpl", false, loader)
        val sysUiCtor = sysUiType.declaredConstructors.single().apply { isAccessible = true }
        require(sysUiCtor.parameterCount == parameterCount && sysUiCtor.parameterTypes[0] == rootType)

        var optIdx = 0
        val sysUiArgs = sysUiCtor.parameterTypes.mapIndexed { idx, param ->
            when {
                idx == 0 -> root
                param == java.util.Optional::class.java -> boundArg(host, optionals[optIdx++], colorOs16)
                else -> resolveArg(host, param, colorOs16)
            }
        }.toTypedArray()
        require(optIdx == optionals.size)

        val graph = sysUiCtor.newInstance(*sysUiArgs)
        shareProviders(host, graph)
        require(field(graph, "volumeDialogControllerImplProvider") === field(host, "volumeDialogControllerImplProvider"))

        return if (colorOs16) {
            requireNotNull(graph.javaClass.getDeclaredMethod("volumeDialog").apply { isAccessible = true }.invoke(graph))
                .also { require(it.javaClass.name == "com.android.systemui.volume.VolumeDialogImpl") }
        } else {
            requireNotNull(graph.javaClass.getDeclaredMethod("volumeDialogPlugin").apply { isAccessible = true }.invoke(graph))
        }
    }

    private fun resolveArg(host: Any, type: Class<*>, colorOs16: Boolean): Any {
        if (colorOs16) {
            val shell = when (type.name) {
                "com.android.wm.shell.sysui.ShellInterface" -> "setShell"
                "com.android.wm.shell.shared.ShellTransitions" -> "setShellTransitions"
                "com.android.wm.shell.keyguard.KeyguardTransitions" -> "setKeyguardTransitions"
                else -> null
            }
            if (shell != null) return boundArg(host, shell, true).also { require(type.isInstance(it)) }
        }
        if (type.name == "android.content.Context") {
            val provider = field(host, "provideApplicationContextProvider")
            return requireNotNull(provider.javaClass.getMethod("get").apply { isAccessible = true }.invoke(provider))
        }
        val matches = host.javaClass.declaredFields.filter {
            !Modifier.isStatic(it.modifiers) && it.type == type
        }
        if (matches.size == 1) {
            val value = matches.single().apply { isAccessible = true }.get(host)
            if (value != null) return value
        }
        require(type.name.startsWith("com.android.systemui.") && type.simpleName.endsWith("Module")) {
            "Unresolved volume graph argument: ${type.name}"
        }
        type.declaredConstructors.singleOrNull { it.parameterCount == 0 }?.let {
            return it.apply { isAccessible = true }.newInstance()
        }
        require(
            colorOs16 && type.name in strippedC16Modules && type.superclass == Any::class.java &&
                Modifier.isFinal(type.modifiers) && type.declaredConstructors.isEmpty() &&
                type.declaredFields.none { !Modifier.isStatic(it.modifiers) }
        ) { "Volume graph module has unaudited state: ${type.name}" }
        val unsafe = Class.forName("sun.misc.Unsafe")
        val allocator = unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        return unsafe.getMethod("allocateInstance", Class::class.java).invoke(allocator, type)
    }

    private fun boundArg(host: Any, name: String, colorOs16: Boolean): Any {
        if (!colorOs16) return field(host, name)
        val provider = field(host, "${name}Provider")
        require(provider.javaClass.name == "dagger.internal.InstanceFactory")
        return requireNotNull(provider.javaClass.getMethod("get").invoke(provider))
    }

    private fun shareProviders(host: Any, target: Any) {
        val original = host.javaClass.declaredFields.associateBy { it.name }
        target.javaClass.declaredFields.filter {
            it.name.endsWith("Provider") && !it.name.startsWith("factoryProvider") &&
                !it.name.startsWith("provideVolumeDialog") && it.name != "volumeDialogComponentProvider"
        }.forEach { to ->
            val from = original[to.name] ?: return@forEach
            if (from.type != to.type || Modifier.isStatic(from.modifiers)) return@forEach
            val value = from.apply { isAccessible = true }.get(host) ?: return@forEach
            to.apply { isAccessible = true }.set(target, value)
        }
    }

    private fun field(instance: Any, name: String): Any =
        requireNotNull(instance.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(instance))

    private class Session(
        private val native: Any,
        private val isolateScope: Boolean,
        private val stockFactory: () -> Any
    ) {
        private val loader = native.javaClass.classLoader!!
        private val dialogType = Class.forName("com.android.systemui.plugins.VolumeDialog", false, loader)
        private val main = Handler(Looper.getMainLooper())
        private var stock: Any? = null
        private var failed = false
        private var destroyed = false
        private var initialized = false
        private var initArgs: Array<out Any?>? = null
        private var ownedScope: Any? = null

        fun proxy(): Any {
            if (isolateScope) runCatching { installIsolatedScope() }
            return Proxy.newProxyInstance(loader, arrayOf(dialogType)) { proxy, method, args ->
                when (method.name) {
                    "toString" -> "LuckyTool AOSP Volume"
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.getOrNull(0)
                    "init" -> {
                        if (!destroyed && !initialized) {
                            initialized = true
                            initArgs = args ?: emptyArray()
                            try {
                                method.invoke(stock ?: native, *initArgs!!)
                            } catch (error: Throwable) {
                                fallback(error)
                            }
                        }
                        null
                    }
                    "destroy" -> {
                        destroyed = true
                        runCatching { dialogType.getMethod("destroy").invoke(stock ?: native) }
                        cancelScope()
                        null
                    }
                    else -> method.invoke(stock ?: native, *(args ?: emptyArray()))
                }
            }
        }

        private fun fallback(error: Throwable) {
            if (Looper.myLooper() != Looper.getMainLooper()) {
                main.post { fallback(error) }
                return
            }
            if (failed || destroyed) return
            failed = true
            YLog.warn("$TAG: native volume failed, restoring stock -> $error")
            runCatching { dialogType.getMethod("destroy").invoke(native) }
            cancelScope()
            runCatching {
                stock = stockFactory()
                initArgs?.let { args ->
                    dialogType.methods.single { it.name == "init" }.invoke(stock, *args)
                }
            }
        }

        private fun installIsolatedScope() {
            fun type(name: String) = Class.forName(name, false, loader)
            val scopeType = type("kotlinx.coroutines.CoroutineScope")
            val contextType = type("kotlin.coroutines.CoroutineContext")
            val functionType = type("kotlin.jvm.functions.Function2")
            val original = field(native, "applicationCoroutineScope")
            val originalContext = scopeType.getMethod("getCoroutineContext").invoke(original)
            val callback = Proxy.newProxyInstance(loader, arrayOf(functionType)) { proxy, method, args ->
                when (method.name) {
                    "invoke" -> {
                        (args?.getOrNull(1) as? Throwable)?.let { err -> main.post { fallback(err) } }
                        type("kotlin.Unit").getField("INSTANCE").get(null)
                    }
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.getOrNull(0)
                    else -> "LuckyTool Volume Exception Handler"
                }
            }
            val handler = type("kotlinx.coroutines.CoroutineExceptionHandlerKt")
                .getMethod("CoroutineExceptionHandler", functionType).invoke(null, callback)
            val job = type("kotlinx.coroutines.SupervisorKt")
                .getMethod("SupervisorJob", type("kotlinx.coroutines.Job")).invoke(null, null)
            val plus = contextType.getMethod("plus", contextType)
            val context = plus.invoke(plus.invoke(originalContext, job), handler)
            ownedScope = type("kotlinx.coroutines.CoroutineScopeKt")
                .getMethod("CoroutineScope", contextType).invoke(null, context)
            native.javaClass.getDeclaredField("applicationCoroutineScope").apply { isAccessible = true }
                .set(native, ownedScope)
        }

        private fun cancelScope() {
            ownedScope?.let { scope ->
                runCatching {
                    Class.forName("kotlinx.coroutines.CoroutineScopeKt", false, loader)
                        .getMethod(
                            "cancel",
                            Class.forName("kotlinx.coroutines.CoroutineScope", false, loader),
                            CancellationException::class.java
                        )
                        .invoke(null, scope, null)
                }
            }
            ownedScope = null
        }
    }
}
