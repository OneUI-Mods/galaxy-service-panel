package net.ryuya_dev.galaxyservicepanel

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** 所有スレッドで終了処理を実行する。実行できない場合は開始前に断る。 */
internal object MainThreadReload {
    fun run(main: Handler, retire: () -> Boolean): Boolean {
        if (Looper.myLooper() === main.looper) return retire()
        val state = AtomicInteger(WAITING)
        val complete = CountDownLatch(1)
        var result = false
        var failure: Throwable? = null
        if (!main.post {
                if (!state.compareAndSet(WAITING, RUNNING)) return@post
                try {
                    result = retire()
                } catch (error: Throwable) {
                    failure = error
                } finally {
                    complete.countDown()
                }
            }) return false
        var interrupted = false
        try {
            val completed = try {
                complete.await(750, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                interrupted = true
                false
            }
            if (!completed) {
                if (state.compareAndSet(WAITING, CANCELLED)) return false
                // 終了処理の開始後に取り消すと旧世代が無効のまま残るため、完了を待つ。
                while (complete.count != 0L) {
                    try {
                        complete.await()
                    } catch (_: InterruptedException) {
                        interrupted = true
                    }
                }
            }
            failure?.let { throw it }
            return result
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    private const val WAITING = 0
    private const val RUNNING = 1
    private const val CANCELLED = 2
}
