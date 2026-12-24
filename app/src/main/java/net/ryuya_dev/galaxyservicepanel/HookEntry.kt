package net.ryuya_dev.galaxyservicepanel

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import dev.ryuya.xposedkit.AutoDeoptSession
import dev.ryuya.xposedkit.FileDeoptCacheStore
import dev.ryuya.xposedkit.HookTransaction
import dev.ryuya.xposedkit.HotReloadGate
import dev.ryuya.xposedkit.PendingOldHooks
import dev.ryuya.xposedkit.ProcessGuards
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.HotReloadedParam
import io.github.libxposed.api.XposedModuleInterface.HotReloadingParam
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import net.ryuya_dev.galaxyservicepanel.compat.DexRuntimeCache
import net.ryuya_dev.galaxyservicepanel.compat.DexSymbols
import net.ryuya_dev.galaxyservicepanel.compat.compatibleDeclaredMethod
import net.ryuya_dev.galaxyservicepanel.startup.FirstUnlockGate

/** サービスモードの Activity だけを対象とし、共通の Activity や電話機能にはフックしない。 */
class HookEntry : XposedModule() {
    private companion object {
        const val TAG = "GalaxyServicePanel"
    }

    private val main = Handler(Looper.getMainLooper())
    private val firstUnlock = FirstUnlockGate()
    private val hotReloadGate = HotReloadGate(::logCleanupFailure)
    private val pendingOldHooks = PendingOldHooks(::logCleanupFailure)
    private val lifecycle = HookLifecycleHandoff<Context>(hotReloadGate, firstUnlock)
    private val guard = GuardedInstallCoordinator()
    private val guardWorker =
        BackgroundExecutors.serial("ServicePanelHookGuard", daemon = true, idleMillis = 10_000L)
    @Volatile private var guardObserver: GuardObserver? = null
    @Volatile private var loadedProcessName: String? = null
    @Volatile private var autoDeopt: AutoDeoptSession? = null
    private val installed = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>()),
    )

    init {
        hotReloadGate.addRetireAction { main.removeCallbacksAndMessages(null) }
        hotReloadGate.addRetireAction { guardWorker.shutdown() }
        hotReloadGate.addRetireAction {
            autoDeopt?.retire()
            autoDeopt = null
        }
        hotReloadGate.addRetireAction { pendingOldHooks.unhookAll() }
        hotReloadGate.addRetireAction { detachGuardObserver() }
        hotReloadGate.addRetireAction { DexSymbols.detachObserver() }
    }

    private fun logCleanupFailure(error: Throwable) {
        Log.w(TAG, "フックまたは監視の解除に失敗しました", error)
    }

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        loadedProcessName = param.processName
        DexRuntimeCache.configureModule(moduleApplicationInfo)
    }

    private fun currentProcessName(): String = loadedProcessName ?: Application.getProcessName()

    override fun onPackageReady(param: PackageReadyParam) {
        if (ConfigProvider.TARGET != param.packageName || HookProfile.current() == null) return
        // 電話プロセスに後から読み込まれるパッケージも対象とする。
        if (ProcessGuards.isIsolatedProcess() || ProcessGuards.isSystemProcess(currentProcessName())) return
        val loader = param.classLoader
        hotReloadGate.track()
        hotReloadGate.runOrBypass(bypass = {}) {
            if (installed.add(loader)) bootstrapActivity(loader)
        }
    }

    private fun bootstrapActivity(loader: ClassLoader) {
        val started = AtomicBoolean()
        val bootstrap = AtomicReference<HookHandle?>()
        val cleanup = hotReloadGate.addRetireAction { bootstrap.getAndSet(null)?.unhook() }

        fun start(base: Context) {
            if (hotReloadGate.isRetired || started.get()) return
            val context = serviceModeContext(base) ?: return
            if (!started.compareAndSet(false, true)) return
            val target = lifecycle.begin(context, loader, currentProcessName())
            cleanup.cancel()
            runCatching { bootstrap.getAndSet(null)?.unhook() }.onFailure(::logCleanupFailure)
            prepareActivity(context, loader, target, isHotReload = false)
        }

        // 電話プロセスではサービスモードの読み込み時点で Application が接続済みの場合がある。
        currentApplication()?.let(::start)
        if (started.get()) return
        val attach = Application::class.java.getDeclaredMethod("attach", Context::class.java)
        val handle = hook(attach).setId("service-panel-bootstrap").intercept { chain ->
            hotReloadGate.invoke(chain) {
                val result = chain.proceed()
                (chain.args[0] as? Context)?.let(::start)
                result
            }
        }
        bootstrap.set(handle)
        // 初回確認から一時フックの登録までに接続された場合も拾う。
        currentApplication()?.let(::start)
        if (started.get()) bootstrap.getAndSet(null)?.unhook()
    }

    private fun prepareActivity(
        context: Context,
        loader: ClassLoader,
        target: Array<Any>,
        isHotReload: Boolean,
    ) {
        firstUnlock.run(context) {
            if (hotReloadGate.isRetired || lifecycle.pendingTarget !== target) return@run
            DexSymbols.whenPrepared(context, requireProof = isHotReload) {
                installGuardedActivity(context, loader, target, isHotReload)
            }
        }
    }

    private fun currentApplication(): Application? =
        runCatching {
            Class.forName("android.app.AppGlobals")
                .getMethod("getInitialApplication")
                .invoke(null) as? Application
        }.getOrNull()

    private fun serviceModeContext(base: Context): Context? {
        val context = when (base.packageName) {
            ConfigProvider.TARGET -> base
            "com.android.phone" -> try {
                base.createPackageContext(ConfigProvider.TARGET, 0)
            } catch (_: PackageManager.NameNotFoundException) {
                return null
            } catch (_: SecurityException) {
                return null
            }
            else -> return null
        }
        return context.takeIf {
            it.packageName == ConfigProvider.TARGET && it.applicationInfo.uid == Process.myUid()
        }
    }

    override fun onHotReloading(param: HotReloadingParam): Boolean =
        MainThreadReload.run(main) {
            lifecycle.handOff(
                processName = ::currentProcessName,
                save = { param.setSavedInstanceState(it) },
                canRetirePanel = { PanelController.canRetire() },
                retirePanel = { PanelController.retire() },
            )
        }

    override fun onHotReloaded(param: HotReloadedParam) {
        pendingOldHooks.track(param.oldHookHandles)
        try {
            DexRuntimeCache.configureModule(moduleApplicationInfo)
            loadedProcessName = param.processName
            val state = param.savedInstanceState as? Array<*> ?: return
            if (state.firstOrNull() == HookLifecycleHandoff.IDLE_STATE) return
            val base = state.getOrNull(0) as? Context ?: return
            val context = serviceModeContext(base) ?: return
            val loader = state.getOrNull(1) as? ClassLoader ?: return
            if (state.getOrNull(2) != param.processName) return
            check(MainThreadReload.run(main) {
                pendingOldHooks.unhookAfter {
                    hotReloadGate.track()
                    installed.add(loader)
                    val handoff = lifecycle.begin(context, loader, currentProcessName())
                    prepareActivity(context, loader, handoff, isHotReload = true)
                    true
                }
            }) { "サービスモードのメインスレッドに接続できませんでした" }
        } finally {
            // 保存情報の不備やメインスレッドへの切り替え失敗でも旧世代を残さない。
            pendingOldHooks.unhookAll()
        }
    }

    private fun queryResetNonce(context: Context): Long = runCatching {
        val uri = ConfigProvider.URI ?: return 0L
        val client = context.contentResolver.acquireUnstableContentProviderClient(uri) ?: return 0L
        try {
            client.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(2) else 0L
            } ?: 0L
        } finally {
            runCatching { client.close() }
        }
    }.getOrDefault(0L)

    private fun runGuardTask(action: () -> Unit) {
        if (hotReloadGate.isRetired || guardWorker.isShutdown) return
        try {
            guardWorker.execute {
                if (hotReloadGate.isRetired || guardWorker.isShutdown) return@execute
                runCatching(action).onFailure { Log.w(TAG, "保護状態の同期に失敗しました", it) }
            }
        } catch (_: RejectedExecutionException) {
            // 退避による停止と投入が競合した場合は処理を破棄する。
        }
    }

    private fun reportBlockedStatus(context: Context) {
        val uri = ConfigProvider.URI ?: return
        val observer = guardObserver
        runGuardTask {
            // 初回照会と監視登録の間にリセットされた場合は、古い停止状態を上書きしない。
            if (observer != null && observer.checkForReset()) return@runGuardTask
            if (hotReloadGate.isRetired || guardWorker.isShutdown) return@runGuardTask
            val data = Bundle().apply { putString("state", "blocked") }
            DexRuntimeCache.callUnstable(context, uri, "status", null, data)
        }
    }

    private fun installGuardedActivity(
        context: Context,
        loader: ClassLoader,
        target: Array<Any>,
        isHotReload: Boolean,
        prefetchedResetEpoch: Long? = null,
    ): Boolean {
        if (hotReloadGate.isRetired || lifecycle.pendingTarget !== target) return false
        val resetEpoch = prefetchedResetEpoch ?: queryResetNonce(context)
        val success = guard.attempt(
            resetEpoch = resetEpoch,
            beginAttempt = { ServicePanelCrashGuard.beginAttempt(context, resetEpoch = it) },
            install = { installActivity(context, loader) },
            isBlocked = { ServicePanelCrashGuard.isBlocked(context, resetEpoch = it) },
            markHealthy = { ServicePanelCrashGuard.markHealthy(context, resetEpoch = it) },
            onBlocked = { onCrashGuardBlocked(context, loader, target, resetEpoch, isHotReload) },
            reportBlocked = { reportBlockedStatus(context) },
        )
        if (!success) return false
        detachGuardObserver()
        lifecycle.installed(context, loader)
        if (isHotReload) {
            log(Log.INFO, TAG, "ONEUI_MODS_HOT_RELOAD package=${BuildConfig.APPLICATION_ID} " +
                "version=${BuildConfig.VERSION_CODE} pid=${Process.myPid()}")
        }
        return true
    }

    private fun onCrashGuardBlocked(
        context: Context,
        loader: ClassLoader,
        target: Array<Any>,
        resetEpoch: Long,
        isHotReload: Boolean,
    ) {
        log(Log.WARN, TAG, "未完了の試行が続いたため、サービスモードのフック登録を見送ります")
        val uri = ConfigProvider.URI ?: return
        val current = guardObserver
        if (current != null && current.target === target) {
            current.blockedEpoch = resetEpoch
            return
        }
        detachGuardObserver()
        val observer = GuardObserver(context, loader, target, resetEpoch, isHotReload)
        guardObserver = observer
        runCatching { context.contentResolver.registerContentObserver(uri, false, observer) }
            .onFailure {
                detachGuardObserver()
                Log.w(TAG, "保護解除の監視を開始できませんでした", it)
            }
    }

    private fun detachGuardObserver() {
        val observer = guardObserver ?: return
        guardObserver = null
        runCatching { observer.context.contentResolver.unregisterContentObserver(observer) }
            .onFailure(::logCleanupFailure)
    }

    private inner class GuardObserver(
        val context: Context,
        private val loader: ClassLoader,
        val target: Array<Any>,
        @Volatile var blockedEpoch: Long,
        private val isHotReload: Boolean,
    ) : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            if (guardObserver === this) runGuardTask { checkForReset() }
        }

        fun checkForReset(): Boolean {
            val nextNonce = queryResetNonce(context)
            if (guardObserver !== this || hotReloadGate.isRetired) return true
            if (nextNonce <= 0L || nextNonce == blockedEpoch) return false
            main.post {
                if (guardObserver !== this || nextNonce == blockedEpoch) return@post
                // 同じ通知が複数届いても、新しい世代を使って試行するのは一度だけにする。
                blockedEpoch = nextNonce
                installGuardedActivity(context, loader, target, isHotReload, prefetchedResetEpoch = nextNonce)
            }
            return true
        }
    }

    private fun installActivity(context: Context, loader: ClassLoader): Boolean {
        val transaction = HookTransaction(::logCleanupFailure)
        try {
            val activity =
                DexSymbols.findClass(ConfigProvider.TARGET + ".ServiceModeApp", false, loader)
            check(Activity::class.java.isAssignableFrom(activity) && activity.classLoader === loader)
            fun lifecycle(name: String, vararg parameters: Class<*>) =
                activity.compatibleDeclaredMethod(name, *parameters).also {
                    check(!Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE)
                }

            val create = lifecycle("onCreate", Bundle::class.java)
            val resume = lifecycle("onResume")
            val pause = lifecycle("onPause")
            val destroy = lifecycle("onDestroy")
            transaction.addHook(
                hook(create).setId("service-panel-create").intercept { chain ->
                    hotReloadGate.invoke(chain) {
                        val result = chain.proceed()
                        PanelController.created(chain.getThisObject() as Activity)
                        result
                    }
                },
            )
            transaction.addHook(
                hook(resume).setId("service-panel-resume").intercept { chain ->
                    hotReloadGate.invoke(chain) {
                        val result = chain.proceed()
                        PanelController.resumed(chain.getThisObject() as Activity)
                        result
                    }
                },
            )
            transaction.addHook(
                hook(pause).setId("service-panel-pause").intercept { chain ->
                    hotReloadGate.invoke(chain) {
                        val result = chain.proceed()
                        PanelController.paused(chain.getThisObject() as Activity)
                        result
                    }
                },
            )
            transaction.addHook(
                hook(destroy).setId("service-panel-destroy").intercept { chain ->
                    hotReloadGate.invoke(chain) {
                        PanelController.destroyed(chain.getThisObject() as Activity?)
                        chain.proceed()
                    }
                },
            )
            val deopt = AutoDeoptSession(
                module = this,
                loader = loader,
                moduleInfo = runCatching { moduleApplicationInfo }.getOrNull(),
                moduleVersion = BuildConfig.VERSION_CODE,
                feature = "service_panel_activity",
                logTag = TAG,
                cacheStore = FileDeoptCacheStore(context.createDeviceProtectedStorageContext().codeCacheDir),
            )
            transaction.addCleanup { deopt.retire() }
            deopt.recordAll(listOf(create, resume, pause, destroy))
            runCatching { deopt.deoptimizeClassesSync(activity) }
            runCatching { deopt.scheduleCallGraph(context) }
            autoDeopt?.retire()
            log(Log.INFO, TAG, "Service Mode presentation hooks ready: " + HookProfile.current()!!.name)
            transaction.commit()
            autoDeopt = deopt
            return true
        } catch (error: Throwable) {
            transaction.rollback()
            log(Log.ERROR, TAG, "Unsupported Service Mode layout: " + error.javaClass.simpleName)
            return false
        }
    }
}
