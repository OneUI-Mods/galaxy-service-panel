package net.ryuya_dev.galaxyservicepanel

/** 一度の登録では試行開始から正常確認まで同じリセット世代を使う。 */
internal class GuardedInstallCoordinator {
    private var lastReportedBlockedEpoch: Long? = null

    fun attempt(
        resetEpoch: Long,
        beginAttempt: (Long) -> Boolean,
        install: () -> Boolean,
        isBlocked: (Long) -> Boolean,
        markHealthy: (Long) -> Unit,
        onBlocked: () -> Unit,
        reportBlocked: () -> Unit,
    ): Boolean {
        if (beginAttempt(resetEpoch)) {
            if (install()) {
                markHealthy(resetEpoch)
                lastReportedBlockedEpoch = null
                return true
            }
            // 上限に達した試行も登録自体は許可される。失敗した時点で停止状態を反映する。
            if (!isBlocked(resetEpoch)) return false
        }
        onBlocked()
        if (lastReportedBlockedEpoch != resetEpoch) {
            lastReportedBlockedEpoch = resetEpoch
            reportBlocked()
        }
        return false
    }
}
