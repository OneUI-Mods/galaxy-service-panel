package net.ryuya_dev.galaxyservicepanel

import android.content.Context
import dev.ryuya.xposedkit.AppCrashGuard
import java.io.File

/** 画面表示を保護する PhoneGuard とは別に、フック登録の未完了試行を記録する。 */
internal object ServicePanelCrashGuard {
    const val FILE_NAME = "galaxyservicepanel_hook_crash_guard.properties"
    private const val TAG = "GalaxyServicePanel"
    private val guard = AppCrashGuard(FILE_NAME, TAG)

    /** 同じ登録試行内では端末保護ストレージとホスト識別子を一度だけ取得する。 */
    fun forHost(context: Context): Host {
        val deContext = context.createDeviceProtectedStorageContext()
        return Host(File(deContext.filesDir, FILE_NAME), guard.hostSignature(context))
    }

    class Host(private val file: File, private val signature: String) {
        fun beginAttempt(nonce: Long) =
            beginAttempt(file, BuildConfig.VERSION_CODE, signature, nonce)

        fun isBlocked(nonce: Long) =
            isBlocked(file, BuildConfig.VERSION_CODE, signature, nonce)

        fun markHealthy(nonce: Long) =
            markHealthy(file, BuildConfig.VERSION_CODE, signature, nonce)
    }

    internal fun beginAttempt(
        file: File,
        moduleVersion: Int,
        hostSignature: String,
        resetEpoch: Long = 0L,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = guard.beginAttempt(
        file, moduleVersion, hostSignature, resetEpoch, nowMs, failOpenOnWriteError = true,
    )

    internal fun markHealthy(
        file: File,
        moduleVersion: Int,
        hostSignature: String,
        resetEpoch: Long = 0L,
    ) = guard.markHealthy(file, moduleVersion, hostSignature, resetEpoch)

    internal fun isBlocked(
        file: File,
        moduleVersion: Int,
        hostSignature: String,
        resetEpoch: Long = 0L,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = guard.isBlocked(file, moduleVersion, hostSignature, resetEpoch, nowMs)

    internal fun syncResetEpoch(
        file: File,
        moduleVersion: Int,
        hostSignature: String,
        resetEpoch: Long,
    ): Boolean = guard.syncResetEpoch(file, moduleVersion, hostSignature, resetEpoch)
}
