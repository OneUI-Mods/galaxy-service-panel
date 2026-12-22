package net.ryuya_dev.galaxyservicepanel

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import dev.ryuya.xposedkit.AutoDeoptSession
import dev.ryuya.xposedkit.FileDeoptCacheStore
import net.ryuya_dev.galaxyservicepanel.compat.DexRuntimeCache
import net.ryuya_dev.galaxyservicepanel.compat.DexSymbols
import net.ryuya_dev.galaxyservicepanel.compat.compatibleDeclaredMethod
import net.ryuya_dev.galaxyservicepanel.startup.FirstUnlockGate
import io.github.libxposed.api.XposedInterface.Chain
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.HotReloadedParam
import io.github.libxposed.api.XposedModuleInterface.HotReloadingParam
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import java.lang.reflect.Modifier
import java.util.ArrayList
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Consumer

/** サービスモードの Activity だけを対象とし、共通の Activity や電話機能にはフックしない。 */
class HookEntry : XposedModule() {
    private val firstUnlock = FirstUnlockGate()
    private companion object {
        const val IDLE_STATE = "IDLE"
    }
    private val main = Handler(Looper.getMainLooper())
    private var host: Context? = null
    private var hostLoader: ClassLoader? = null
    private var reconnectState: Array<*>? = null
    @Volatile private var retired = false
    @Volatile private var autoDeopt: AutoDeoptSession? = null
    private val installed = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>()),
    )

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        DexRuntimeCache.configureModule(moduleApplicationInfo)
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (ConfigProvider.TARGET != param.packageName || HookProfile.current() == null) return
        val loader = param.classLoader
        if (!installed.add(loader)) return

        val started = AtomicBoolean()
        val bootstrap = AtomicReference<HookHandle?>()
        fun start(base: Context) {
            if (retired || started.get()) return
            val context = serviceModeContext(base) ?: return
            if (!started.compareAndSet(false, true)) return
            bootstrap.getAndSet(null)?.unhook()
            firstUnlock.run(context) {
                DexSymbols.whenPrepared(context) {
                    installGuardedActivity(context, loader)
                }
            }
        }

        // 電話プロセスではサービスモードの読み込み時点で Application が接続済みの場合がある。
        currentApplication()?.let(::start)
        if (started.get()) return
        val attach = Application::class.java.getDeclaredMethod("attach", Context::class.java)
        val handle = hook(attach).setId("service-panel-bootstrap").intercept { chain ->
            val result = chain.proceed()
            (chain.args[0] as? Context)?.let(::start)
            result
        }
        bootstrap.set(handle)
        // 初回確認から一時フックの登録までに接続された場合も拾う。
        currentApplication()?.let(::start)
        if (started.get()) bootstrap.getAndSet(null)?.unhook()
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

    override fun onHotReloading(param: HotReloadingParam): Boolean {
        return MainThreadReload.run(main) handOff@{
            val context = host
            val loader = hostLoader
            if (context == null || loader == null) {
                val pending = reconnectState
                if (pending != null) {
                    param.setSavedInstanceState(pending)
                    reconnectState = null
                } else {
                    // com.android.phone等の待機中プロセス（ServiceMode未起動）でも安全に世代交代し、拒否連発によるDEXリークを防ぐ。
                    param.setSavedInstanceState(arrayOf(IDLE_STATE))
                }
                retireHooks()
                main.removeCallbacksAndMessages(null)
                return@handOff true
            }
            if (!PanelController.canRetire()) return@handOff false
            param.setSavedInstanceState(arrayOf(context, loader, Application.getProcessName()))
            retireHooks()
            PanelController.retire()
            true
        }
    }

    private fun retireHooks() {
        retired = true
        autoDeopt?.retire()
        autoDeopt = null
        DexSymbols.detachObserver()
    }

    override fun onHotReloaded(param: HotReloadedParam) {
        DexRuntimeCache.configureModule(moduleApplicationInfo)
        val state = param.savedInstanceState as? Array<*> ?: return
        if (state.firstOrNull() == IDLE_STATE) {
            param.oldHookHandles.forEach { it.unhook() }
            return
        }
        val base = state.getOrNull(0) as? Context ?: return
        val context = serviceModeContext(base) ?: return
        val loader = state.getOrNull(1) as? ClassLoader ?: return
        if (state.getOrNull(2) != param.processName) return
        check(MainThreadReload.run(main) {
            reconnectState = state
            param.oldHookHandles.forEach { it.unhook() }
            DexSymbols.whenPrepared(context, requireProof = true) {
                if (reconnectState !== state || !installGuardedActivity(context, loader)) return@whenPrepared
                reconnectState = null
                log(4, "GalaxyServicePanel", "ONEUI_MODS_HOT_RELOAD package=${BuildConfig.APPLICATION_ID} " +
                    "version=${BuildConfig.VERSION_CODE} pid=${Process.myPid()}")
            }
            true
        }) { "Service Mode main thread was unavailable" }
    }

    private fun installGuardedActivity(context: Context, loader: ClassLoader): Boolean {
        if (retired) return false
        if (!ServicePanelCrashGuard.beginAttempt(context)) {
            log(Log.WARN, "GalaxyServicePanel", "未完了の試行が続いたため、サービスモードのフック登録を見送ります")
            return false
        }
        if (!installActivity(context, loader)) return false
        ServicePanelCrashGuard.markHealthy(context)
        host = context
        hostLoader = loader
        return true
    }

    private fun installActivity(context: Context, loader: ClassLoader): Boolean {
        val handles = ArrayList<HookHandle?>()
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
            handles.add(
                hook(create)
                    .setId("service-panel-create")
                    .intercept(
                        Hooker { chain: Chain? ->
                            val result = chain!!.proceed()
                            if (!retired) PanelController.created(chain!!.getThisObject() as Activity)
                            result
                        },
                    ),
            )
            handles.add(
                hook(resume)
                    .setId("service-panel-resume")
                    .intercept(
                        Hooker { chain: Chain? ->
                            val result = chain!!.proceed()
                            if (!retired) PanelController.resumed(chain!!.getThisObject() as Activity)
                            result
                        },
                    ),
            )
            handles.add(
                hook(pause)
                    .setId("service-panel-pause")
                    .intercept(
                        Hooker { chain: Chain? ->
                            val result = chain!!.proceed()
                            if (!retired) PanelController.paused(chain!!.getThisObject() as Activity)
                            result
                        },
                    ),
            )
            handles.add(
                hook(destroy)
                    .setId("service-panel-destroy")
                    .intercept(
                        Hooker { chain: Chain? ->
                            if (!retired) PanelController.destroyed(chain!!.getThisObject() as Activity?)
                            chain!!.proceed()
                        },
                    ),
            )
            val deopt = AutoDeoptSession(
                module = this,
                loader = loader,
                moduleInfo = runCatching { moduleApplicationInfo }.getOrNull(),
                moduleVersion = BuildConfig.VERSION_CODE,
                feature = "service_panel_activity",
                logTag = "GalaxyServicePanel",
                cacheStore = FileDeoptCacheStore(context.createDeviceProtectedStorageContext().codeCacheDir),
            )
            deopt.recordAll(listOf(create, resume, pause, destroy))
            runCatching { deopt.deoptimizeClassesSync(activity) }
            runCatching { deopt.scheduleCallGraph(context) }
            autoDeopt?.retire()
            autoDeopt = deopt
            log(
                4,
                "GalaxyServicePanel",
                "Service Mode presentation hooks ready: " + HookProfile.current()!!.name,
            )
            return true
        } catch (error: Throwable) {
            handles.forEach(Consumer { h: HookHandle? -> h!!.unhook() })
            log(
                6,
                "GalaxyServicePanel",
                "Unsupported Service Mode layout: " + error.javaClass.getSimpleName(),
            )
            return false
        }
    }
}
