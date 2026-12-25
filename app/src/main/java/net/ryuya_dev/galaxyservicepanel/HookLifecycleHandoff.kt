package net.ryuya_dev.galaxyservicepanel

import dev.ryuya.xposedkit.HotReloadGate
import net.ryuya_dev.galaxyservicepanel.startup.FirstUnlockGate

/** 次世代へ渡すのはホスト側のオブジェクトとプロセス名だけにする。 */
internal class HookLifecycleHandoff<Host : Any>(
    private val hotReloadGate: HotReloadGate,
    firstUnlock: FirstUnlockGate,
) {
    companion object {
        const val IDLE_STATE = "IDLE"
    }

    @Volatile var pendingTarget: Array<Any>? = null
        private set
    private var pendingBootstraps = 0
    private var host: Host? = null
    private var hostLoader: ClassLoader? = null

    init {
        hotReloadGate.addRetireAction { firstUnlock.cancel() }
    }

    /** Application の接続前は引き継げる Context がないので退避させない。 */
    @Synchronized
    fun awaitingAttach() {
        pendingBootstraps++
    }

    @Synchronized
    fun begin(context: Host, loader: ClassLoader, processName: String): Array<Any> {
        if (pendingBootstraps > 0) pendingBootstraps--
        val target = arrayOf<Any>(context, loader, processName)
        pendingTarget = target
        return target
    }

    @Synchronized
    fun installed(context: Host, loader: ClassLoader) {
        host = context
        hostLoader = loader
        pendingTarget = null
    }

    @Synchronized
    fun handOff(
        processName: () -> String,
        save: (Array<out Any>) -> Unit,
        canRetirePanel: () -> Boolean,
        retirePanel: () -> Unit,
    ): Boolean {
        if (pendingBootstraps > 0) return false
        val context = host
        val loader = hostLoader
        if (context == null || loader == null) {
            // ロック解除、シンボル準備、保護解除の待機中はパネルを初期化しない。
            return hotReloadGate.tryRetire {
                save(pendingTarget ?: arrayOf(IDLE_STATE))
                pendingTarget = null
            }
        }
        if (!canRetirePanel()) return false
        val retired = hotReloadGate.tryRetire {
            save(arrayOf<Any>(context, loader, processName()))
            host = null
            hostLoader = null
            pendingTarget = null
        }
        if (retired) retirePanel()
        return retired
    }
}
