package net.ryuya_dev.galaxyservicepanel

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings.Global
import java.io.ByteArrayOutputStream
import java.util.ArrayList
import java.util.StringJoiner
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * `com.android.phone` プロセス内でサービスパネルの異常終了を監視・抑止する CrashGuard。
 *
 * - ディスク書込 (`commit()`) および `PackageManager` / `ActivityManager` / `Settings.Global` の
 *   参照はすべて専用の単一バックグラウンドスレッド ([IO]) へ逃がし、メインスレッド ANR を防ぐ。
 * - ホストバージョン・ブート回数・プロセス名はプロセス単位でキャッシュする。
 * - `Build.FINGERPRINT` 更新時もモジュール版・ホスト版更新と同様に保護を自動解除する。
 */
class PhoneGuard(context: Context) {
    private val appContext: Context = context.applicationContext ?: context
    private val start: Long =
        System.currentTimeMillis() - SystemClock.elapsedRealtime() +
            Process.getStartElapsedRealtime()

    /** バックグラウンドスレッドで `arm` を実行し、許可可否を [onResult] へ返す。 */
    fun armAsync(nonce: Long, onResult: (Boolean) -> Unit) {
        submit {
            val allowed = runCatching { arm(nonce) }.getOrDefault(false)
            onResult(allowed)
        }
    }

    /** バックグラウンドスレッドで `disarm` を実行する。 */
    fun disarmAsync() {
        submit {
            runCatching { disarm() }
        }
    }

    /**
     * 実行時例外を通常の `CrashWindow`（120 秒以内に 3 回）へ計上し、
     * しきい値到達時のみ `blocked=true` を返す。
     */
    fun recordRuntimeFailureAsync(nonce: Long, onResult: (Boolean) -> Unit) {
        submit {
            val blocked = runCatching { recordRuntimeFailure(nonce) }.getOrDefault(false)
            onResult(blocked)
        }
    }

    /**
     * パネル表示前の監視を開始する。必ずバックグラウンドスレッド ([IO]) から呼び出すこと。
     */
    fun arm(nonce: Long): Boolean {
        val now = System.currentTimeMillis()
        val saved = preferences()
        val currentHostVersion = hostVersion()
        val currentFingerprint = Build.FINGERPRINT
        val boot = bootCount()
        val currentProcess = processName()

        reconcileVersionOrNonce(saved, nonce, currentHostVersion, currentFingerprint)

        val previousPid = saved.getInt("pid", -1)
        var times = readFailures(saved)
        times = CrashWindow.record(times, 0L, now, false)
        val sameProcess =
            previousPid == Process.myPid() &&
                saved.getInt("boot", -2) == boot &&
                abs(saved.getLong("start", 0L) - start) < 2000L
        if (!sameProcess && !evaluatedPreviousExit && previousPid > 0 && saved.getBoolean("armed", false)) {
            evaluatedPreviousExit = true
            try {
                val exits =
                    appContext
                        .getSystemService(ActivityManager::class.java)
                        ?.getHistoricalProcessExitReasons(ConfigProvider.TARGET, previousPid, 4)
                        .orEmpty()
                val armedSince = saved.getLong("armed_since", Long.MAX_VALUE)
                for (exit in exits) {
                    val reason =
                        when (exit.reason) {
                            ApplicationExitInfo.REASON_CRASH -> ExitEvidence.Reason.CRASH
                            ApplicationExitInfo.REASON_CRASH_NATIVE ->
                                ExitEvidence.Reason.NATIVE_CRASH
                            ApplicationExitInfo.REASON_ANR -> ExitEvidence.Reason.ANR
                            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE ->
                                ExitEvidence.Reason.INITIALIZATION
                            ApplicationExitInfo.REASON_SIGNALED -> ExitEvidence.Reason.SIGNAL
                            else -> ExitEvidence.Reason.OTHER
                        }
                    val trace =
                        if (reason == ExitEvidence.Reason.CRASH) readBoundedTrace(exit) else null
                    val evidence =
                        ExitEvidence(
                            pid = exit.pid,
                            process = exit.processName,
                            timestamp = exit.timestamp,
                            reason = reason,
                            signal = exit.status,
                            importance = exit.importance,
                            description = exit.description,
                            trace = trace,
                        )
                    times =
                        CrashWindow.record(
                            times,
                            exit.timestamp,
                            now,
                            evidence.countable(
                                expectedPid = previousPid,
                                armedSince = armedSince,
                                now = now,
                                expectedProcess = currentProcess,
                            ),
                        )
                }
            } catch (_: RuntimeException) {
                // 終了履歴が取得できない場合はクラッシュとみなさない。
            }
        }
        val blocked = saved.getBoolean("blocked", false) || CrashWindow.blocked(times)
        saved
            .edit()
            .putInt("pid", Process.myPid())
            .putInt("boot", boot)
            .putLong("start", start)
            .putLong("armed_since", now)
            .putBoolean("armed", !blocked)
            .putString("failures", joinFailures(times))
            .putBoolean("blocked", blocked)
            .commit()
        return !blocked
    }

    /** パネル非表示・復元時に監視フラグを解除する。 */
    fun disarm() {
        preferences().edit().putBoolean("armed", false).commit()
    }

    /**
     * 実行時エラー 1 件を `CrashWindow`（120 秒以内に 3 回）へ記録する。
     * 1 回の一過性例外ではブロックせず、しきい値到達時のみ `true` を返す。
     */
    fun recordRuntimeFailure(nonce: Long): Boolean {
        val now = System.currentTimeMillis()
        val saved = preferences()
        if (nonce > 0L) {
            reconcileVersionOrNonce(saved, nonce, hostVersion(), Build.FINGERPRINT)
        }
        val updated = recordFailureIntoWindow(readFailures(saved), now)
        val blocked = saved.getBoolean("blocked", false) || CrashWindow.blocked(updated)
        saved
            .edit()
            .putBoolean("armed", false)
            .putString("failures", joinFailures(updated))
            .putBoolean("blocked", blocked)
            .commit()
        return blocked
    }

    private fun reconcileVersionOrNonce(
        saved: SharedPreferences,
        nonce: Long,
        currentHostVersion: Long,
        currentFingerprint: String,
    ) {
        val savedModuleVersion = saved.getInt("module_version", 0)
        val savedHostVersion = saved.getLong("host_version", 0L)
        val savedFingerprint = saved.getString("fingerprint", "") ?: ""
        val versionChanged =
            shouldResetForUpdate(
                savedModuleVersion = savedModuleVersion,
                savedHostVersion = savedHostVersion,
                savedFingerprint = savedFingerprint,
                currentModuleVersion = BuildConfig.VERSION_CODE,
                currentHostVersion = currentHostVersion,
                currentFingerprint = currentFingerprint,
            )
        if (saved.getLong("nonce", 0L) != nonce || versionChanged) {
            saved
                .edit()
                .clear()
                .putLong("nonce", nonce)
                .putInt("module_version", BuildConfig.VERSION_CODE)
                .putLong("host_version", currentHostVersion)
                .putString("fingerprint", currentFingerprint)
                .commit()
        } else if (savedFingerprint.isEmpty() && currentFingerprint.isNotEmpty()) {
            saved.edit().putString("fingerprint", currentFingerprint).commit()
        }
    }

    private fun preferences(): SharedPreferences {
        cachedPrefs?.let { return it }
        return appContext
            .getSharedPreferences("galaxy-service-panel-guard", Context.MODE_PRIVATE)
            .also { cachedPrefs = it }
    }

    private fun hostVersion(): Long {
        val existing = cachedHostVersion
        if (existing != null) return existing
        val resolved =
            runCatching {
                appContext.packageManager.getPackageInfo(ConfigProvider.TARGET, 0).longVersionCode
            }.getOrDefault(0L)
        cachedHostVersion = resolved
        return resolved
    }

    private fun bootCount(): Int {
        val existing = cachedBootCount
        if (existing != null) return existing
        val resolved =
            runCatching {
                Global.getInt(appContext.contentResolver, Global.BOOT_COUNT, -1)
            }.getOrDefault(-1)
        cachedBootCount = resolved
        return resolved
    }

    private fun processName(): String {
        val existing = cachedProcessName
        if (!existing.isNullOrEmpty()) return existing
        val resolved =
            runCatching { Application.getProcessName() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: ExitEvidence.DEFAULT_PROCESS
        cachedProcessName = resolved
        return resolved
    }

    companion object {
        private const val MAX_TRACE_BYTES = 64 * 1024

        @Volatile private var cachedPrefs: SharedPreferences? = null
        @Volatile private var cachedHostVersion: Long? = null
        @Volatile private var cachedBootCount: Int? = null
        @Volatile private var cachedProcessName: String? = null
        @Volatile private var evaluatedPreviousExit: Boolean = false

        private val IO =
            ThreadPoolExecutor(
                1,
                1,
                10,
                TimeUnit.SECONDS,
                LinkedBlockingQueue(),
                ThreadFactory { task -> Thread(task, "ServicePanelGuard").apply { isDaemon = true } },
            ).apply { allowCoreThreadTimeOut(true) }

        internal fun canRetire(): Boolean = IO.activeCount == 0 && IO.queue.isEmpty()

        internal fun retire() {
            IO.shutdown()
        }

        private fun submit(task: () -> Unit) {
            if (IO.isShutdown) return
            runCatching { IO.execute(task) }
        }

        /** モジュール版・ホスト版・`Build.FINGERPRINT` のいずれかが変化したか判定する純粋関数。 */
        internal fun shouldResetForUpdate(
            savedModuleVersion: Int,
            savedHostVersion: Long,
            savedFingerprint: String,
            currentModuleVersion: Int,
            currentHostVersion: Long,
            currentFingerprint: String,
        ): Boolean =
            GuardReleasePolicy.shouldResetGuardForUpdate(
                savedModuleVersion = savedModuleVersion,
                savedHostVersion = savedHostVersion,
                savedFingerprint = savedFingerprint,
                currentModuleVersion = currentModuleVersion,
                currentHostVersion = currentHostVersion,
                currentFingerprint = currentFingerprint,
            )

        /**
         * 実行時エラー 1 件を `CrashWindow` に追加する純粋関数。
         * 同一ミリ秒内で連続失敗した場合も重複除外されず 1 件ずつ計上する。
         */
        internal fun recordFailureIntoWindow(
            saved: MutableList<Long?>,
            now: Long,
        ): MutableList<Long?> = GuardReleasePolicy.recordFailureIntoWindow(saved, now)

        private fun readFailures(saved: SharedPreferences): MutableList<Long?> {
            val times: MutableList<Long?> = ArrayList()
            for (item in TextCompatibility.split(saved.getString("failures", "") ?: "", ",")) {
                item.toLongOrNull()?.let { times.add(it) }
            }
            return times
        }

        private fun joinFailures(times: List<Long?>): String {
            val joiner = StringJoiner(",")
            for (time in times) {
                if (time != null) joiner.add(time.toString())
            }
            return joiner.toString()
        }

        /** Java クラッシュのスタックトレースを上限 64 KB まで安全に読み取る。 */
        private fun readBoundedTrace(exit: ApplicationExitInfo): String? =
            runCatching {
                exit.traceInputStream?.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    var remaining = MAX_TRACE_BYTES
                    while (remaining > 0) {
                        val read = input.read(buffer, 0, minOf(buffer.size, remaining))
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        remaining -= read
                    }
                    output.toString(Charsets.UTF_8.name())
                }
            }.getOrNull()
    }
}
