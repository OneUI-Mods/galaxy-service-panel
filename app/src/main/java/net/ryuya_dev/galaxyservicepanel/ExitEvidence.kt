package net.ryuya_dev.galaxyservicepanel

/* Independent of Android constants so the full attribution boundary can be tested on the JVM. */
data class ExitEvidence(
    val pid: Int,
    val process: String?,
    val timestamp: Long,
    val reason: ExitEvidence.Reason,
    val signal: Int,
    val importance: Int = 0,
    val description: String? = null,
) {
    enum class Reason {
        CRASH,
        NATIVE_CRASH,
        ANR,
        INITIALIZATION,
        SIGNAL,
        OTHER,
    }

    /**
     * 終了履歴がサービスパネル起因の異常終了に該当するか判定する。
     *
     * バックグラウンドブロードキャスト受信中などの非可視 ANR（`bg anr`）は除外する。
     */
    fun countable(expectedPid: Int, armedSince: Long, now: Long): Boolean {
        if (
            pid != expectedPid ||
                ("com.android.phone" != process) ||
                timestamp < armedSince ||
                timestamp > now
        )
            return false
        return when (reason) {
            Reason.CRASH,
            Reason.NATIVE_CRASH,
            Reason.INITIALIZATION -> true
            Reason.ANR -> {
                val isBackgroundAnr =
                    importance > IMPORTANCE_VISIBLE ||
                        description?.trimStart()?.startsWith("bg anr", ignoreCase = true) == true
                !isBackgroundAnr
            }
            Reason.SIGNAL -> signal == 6 || signal == 7 || signal == 11
            Reason.OTHER -> false
        }
    }

    override fun toString(): String =
        "ExitEvidence[pid=$pid, process=$process, timestamp=$timestamp, reason=$reason, signal=$signal]"

    companion object {
        /** `ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE` の定数値。 */
        const val IMPORTANCE_VISIBLE: Int = 200
    }
}
