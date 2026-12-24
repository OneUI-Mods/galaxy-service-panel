package net.ryuya_dev.galaxyservicepanel.startup

import dev.ryuya.xposedkit.CancelHandle
import dev.ryuya.xposedkit.UnlockGate

/** 登録中のロック解除を含め、初回通知の処理と購読解除を共通実装に委ねる。 */
internal class UnlockStartup(
    private val isUnlocked: () -> Boolean,
    private val subscribe: (() -> Unit) -> (() -> Unit),
) {
    fun run(ready: () -> Unit): CancelHandle =
        UnlockGate.run(isUnlocked, { check -> CancelHandle(subscribe(check)) }, ready)
}
