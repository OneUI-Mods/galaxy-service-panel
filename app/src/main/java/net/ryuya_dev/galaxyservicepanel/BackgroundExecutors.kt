package net.ryuya_dev.galaxyservicepanel

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** 投入直後から処理終了までを数え、キューから取り出した直後の退避も防ぐ。 */
internal class SerialWorker(name: String, daemon: Boolean, idleMillis: Long) :
    ThreadPoolExecutor(
        1, 1, idleMillis, TimeUnit.MILLISECONDS, LinkedBlockingQueue(),
        { task -> Thread(task, name).apply { isDaemon = daemon } },
    ) {
    private val outstanding = AtomicInteger()

    init {
        allowCoreThreadTimeOut(true)
    }

    @Synchronized
    override fun execute(command: Runnable) {
        outstanding.incrementAndGet()
        try {
            super.execute {
                try {
                    command.run()
                } finally {
                    outstanding.decrementAndGet()
                }
            }
        } catch (error: Throwable) {
            outstanding.decrementAndGet()
            throw error
        }
    }

    fun canRetire() = outstanding.get() == 0

    /** 退避の判定から停止が完了するまで新規投入を直列化する。 */
    @Synchronized
    fun whileIdle(action: () -> Boolean): Boolean = canRetire() && action()
}

internal object BackgroundExecutors {
    fun serial(name: String, daemon: Boolean = false, idleMillis: Long = 30_000) =
        SerialWorker(name, daemon, idleMillis)

    /** ネイティブライブラリのロード失敗などを回復対象とし、仮想マシンの致命的障害は伝播させる。 */
    inline fun <T> recover(onFailure: (Throwable) -> T, action: () -> T): T =
        try {
            action()
        } catch (error: Throwable) {
            if (error is VirtualMachineError || error is ThreadDeath) throw error
            if (error is InterruptedException) Thread.currentThread().interrupt()
            onFailure(error)
        }
}
