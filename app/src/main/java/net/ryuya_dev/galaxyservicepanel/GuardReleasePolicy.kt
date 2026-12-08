package net.ryuya_dev.galaxyservicepanel

/**
 * CrashGuard のブロック自動解除条件と実行時失敗の窓計上を担う純粋ロジック。
 *
 * Android フレームワーククラス（`Uri` 等）の静的初期化を伴わないため JVM ユニットテストから直接検証できる。
 */
internal object GuardReleasePolicy {
    /**
     * ブロック保存時からモジュール版・ホスト版・OS フィンガープリントのいずれかが更新されたか判定する。
     */
    fun shouldAutoRelease(
        blocked: Boolean,
        savedModuleVersion: Int,
        savedHostVersion: Long,
        savedFingerprint: String,
        currentModuleVersion: Int,
        currentHostVersion: Long,
        currentFingerprint: String,
    ): Boolean {
        if (!blocked) return false
        if (currentModuleVersion > 0 && savedModuleVersion != currentModuleVersion) return true
        if (savedHostVersion > 0L && currentHostVersion > 0L && savedHostVersion != currentHostVersion) {
            return true
        }
        if (
            savedFingerprint.isNotEmpty() &&
                currentFingerprint.isNotEmpty() &&
                savedFingerprint != currentFingerprint
        ) {
            return true
        }
        return false
    }

    /**
     * `PhoneGuard` 側のバージョン・OS フィンガープリント変化を判定する。
     */
    fun shouldResetGuardForUpdate(
        savedModuleVersion: Int,
        savedHostVersion: Long,
        savedFingerprint: String,
        currentModuleVersion: Int,
        currentHostVersion: Long,
        currentFingerprint: String,
    ): Boolean {
        if (savedModuleVersion != currentModuleVersion) return true
        if (savedHostVersion > 0L && currentHostVersion > 0L && savedHostVersion != currentHostVersion) {
            return true
        }
        if (
            savedFingerprint.isNotEmpty() &&
                currentFingerprint.isNotEmpty() &&
                savedFingerprint != currentFingerprint
        ) {
            return true
        }
        return false
    }

    /**
     * 実行時エラー 1 件を `CrashWindow`（120 秒以内に 3 回）へ追加する。
     * 同一ミリ秒内で連続失敗した場合も重複除外されず 1 件ずつ計上する。
     */
    fun recordFailureIntoWindow(
        saved: MutableList<Long?>,
        now: Long,
    ): MutableList<Long?> {
        val pruned = CrashWindow.record(saved, 0L, now, false)
        var stamp = now
        while (stamp > 1L && pruned.contains(stamp)) {
            stamp--
        }
        return CrashWindow.record(pruned, stamp, now, true)
    }
}
