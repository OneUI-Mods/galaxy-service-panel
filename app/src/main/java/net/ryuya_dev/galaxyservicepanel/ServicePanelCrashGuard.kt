package net.ryuya_dev.galaxyservicepanel

import android.content.Context
import dev.ryuya.xposedkit.AppCrashGuard
import java.io.File

/** 画面表示を保護する PhoneGuard とは別に、フック登録の未完了試行を記録する。 */
internal object ServicePanelCrashGuard {
    const val FILE_NAME = "galaxyservicepanel_hook_crash_guard.properties"
    private const val TAG = "GalaxyServicePanel"
    private val guard = AppCrashGuard(FILE_NAME, TAG)

    private fun stateFile(context: Context): File {
        // 初回ロック解除前に起動した場合も同じ記録を参照する。
        val deContext = context.createDeviceProtectedStorageContext()
        return File(deContext.filesDir, FILE_NAME)
    }

    fun beginAttempt(
        context: Context,
        moduleVersion: Int = BuildConfig.VERSION_CODE,
        resetEpoch: Long = 0L,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = beginAttempt(
        stateFile(context), moduleVersion, guard.hostSignature(context), resetEpoch, nowMs,
    )

    fun markHealthy(
        context: Context,
        moduleVersion: Int = BuildConfig.VERSION_CODE,
        resetEpoch: Long = 0L,
    ) = markHealthy(stateFile(context), moduleVersion, guard.hostSignature(context), resetEpoch)

    fun isBlocked(
        context: Context,
        moduleVersion: Int = BuildConfig.VERSION_CODE,
        resetEpoch: Long = 0L,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = isBlocked(
        stateFile(context), moduleVersion, guard.hostSignature(context), resetEpoch, nowMs,
    )

    fun syncResetEpoch(
        context: Context,
        moduleVersion: Int = BuildConfig.VERSION_CODE,
        resetEpoch: Long,
    ): Boolean = syncResetEpoch(
        stateFile(context), moduleVersion, guard.hostSignature(context), resetEpoch,
    )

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
