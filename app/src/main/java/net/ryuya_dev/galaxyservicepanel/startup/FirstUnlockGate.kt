package net.ryuya_dev.galaxyservicepanel.startup

import android.content.Context
import android.util.Log
import dev.ryuya.xposedkit.CancelHandle
import dev.ryuya.xposedkit.UnlockGate

/** 初回のロック解除まで待機し、世代交代後は新しい通知も受け付けない。 */
internal class FirstUnlockGate internal constructor(
    private val isUnlocked: (Context?) -> Boolean,
    private val subscribe: (Context?, () -> Unit) -> CancelHandle,
    private val onError: (Throwable) -> Unit,
) {
    constructor() : this(
        { UnlockGate.isUnlocked(checkNotNull(it)) },
        { context, ready -> UnlockGate.whenUnlocked(checkNotNull(context), ready) },
        { error -> Log.e("FirstUnlockGate", "ロック解除後の初期化に失敗しました", error) },
    )

    private class Subscription {
        var handle: CancelHandle? = null
        var notified = false
    }

    @Volatile private var cancelled = false
    private var waiting: Subscription? = null

    fun run(context: Context?, ready: () -> Unit) {
        val host: Context?
        val request = synchronized(this) {
            if (cancelled || waiting != null) return
            host = context?.applicationContext ?: context
            if (isUnlocked(host)) null else Subscription().also { waiting = it }
        }
        if (request == null) {
            // ネイティブ初期化の順序を保つため、解除済みなら呼び出し元で同期実行する。
            if (!cancelled) ready()
            return
        }

        // 通知とハンドルが揃った時点でロック内で一度だけ取り出し、実行はロック外にする。
        fun takeDelivery(): (() -> Unit)? {
            if (waiting !== request || !request.notified || request.handle == null) return null
            waiting = null
            return {
                // 遅延通知はフックの保護範囲外なので、例外を電話プロセスへ伝播させない。
                if (!cancelled) runCatching(ready).onFailure(onError)
            }
        }

        val handle = try {
            subscribe(host) {
                synchronized(this) {
                    request.notified = true
                    takeDelivery()
                }?.invoke()
            }
        } catch (error: Throwable) {
            synchronized(this) { waiting = null }
            throw error
        }
        val action = synchronized(this) {
            if (waiting === request) {
                request.handle = handle
                takeDelivery()
            } else {
                { cancelHandle(handle) }
            }
        }
        action?.invoke()
    }

    fun cancel() {
        val handle = synchronized(this) {
            cancelled = true
            waiting?.handle.also { waiting = null }
        }
        cancelHandle(handle)
    }

    private fun cancelHandle(handle: CancelHandle?) {
        runCatching { handle?.cancel() }.onFailure(onError)
    }
}
