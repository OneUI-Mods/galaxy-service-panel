package net.ryuya_dev.galaxyservicepanel

/**
 * `ApplicationExitInfo` から抽出した終了証跡の判定モデル。
 *
 * JVM ユニットテストから直接検証できるよう Android 定数に依存しない設計としている。
 * - プロセス名はハードコードせず、実行時プロセス名 ([expectedProcess]) と一致比較する。
 * - Java クラッシュ (`CRASH`) でスタックトレースが取得できた場合は、本モジュールまたは
 *   ServiceMode 画面の関与があるときのみ計上し、無関係なテレフォニー/RIL クラッシュの誤カウントを防ぐ。
 * - トレース取得不可なクラッシュやネイティブクラッシュ等はフォアグラウンドかつ `armedSince` 以降のみ計上する。
 */
data class ExitEvidence(
    val pid: Int,
    val process: String?,
    val timestamp: Long,
    val reason: Reason,
    val signal: Int,
    val importance: Int = 0,
    val description: String? = null,
    val trace: String? = null,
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
     */
    fun countable(
        expectedPid: Int,
        armedSince: Long,
        now: Long,
        expectedProcess: String = DEFAULT_PROCESS,
    ): Boolean {
        if (
            pid != expectedPid ||
                expectedProcess.isEmpty() ||
                expectedProcess != process ||
                timestamp < armedSince ||
                timestamp > now
        ) {
            return false
        }
        return when (reason) {
            Reason.CRASH -> {
                if (!trace.isNullOrBlank()) {
                    hasRelevantTrace(trace)
                } else {
                    isForeground()
                }
            }
            Reason.NATIVE_CRASH,
            Reason.INITIALIZATION -> isForeground()
            Reason.ANR -> {
                val isBackgroundAnr =
                    !isForeground() ||
                        description?.trimStart()?.startsWith("bg anr", ignoreCase = true) == true
                !isBackgroundAnr
            }
            Reason.SIGNAL -> (signal == 6 || signal == 7 || signal == 11) && isForeground()
            Reason.OTHER -> false
        }
    }

    private fun isForeground(): Boolean = importance <= IMPORTANCE_VISIBLE

    override fun toString(): String =
        "ExitEvidence[pid=$pid, process=$process, timestamp=$timestamp, reason=$reason, signal=$signal]"

    companion object {
        /** `ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE` の定数値。 */
        const val IMPORTANCE_VISIBLE: Int = 200

        /** 既存呼び出し元の互換用既定プロセス名。実機では `Application.getProcessName()` を渡す。 */
        const val DEFAULT_PROCESS: String = "com.android.phone"

        /** Java クラッシュのスタックトレースから本モジュールまたは ServiceMode 画面の関与を識別する文字列。 */
        private val TRACE_MARKERS =
            listOf(
                ConfigProvider.PACKAGE,
                "RilServiceModeApp",
                "ServiceMode",
            )

        /** スタックトレースに本モジュールまたは ServiceMode 画面の関与が含まれるか判定する。 */
        fun hasRelevantTrace(trace: String): Boolean =
            TRACE_MARKERS.any { marker -> trace.contains(marker) }
    }
}
