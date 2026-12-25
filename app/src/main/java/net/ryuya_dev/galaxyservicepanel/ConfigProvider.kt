package net.ryuya_dev.galaxyservicepanel

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager.NameNotFoundException
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Process
import kotlin.jvm.JvmField
import kotlin.jvm.JvmStatic
import kotlin.math.max

/**
 * 表示設定と CrashGuard ブロック状態を公開・管理する ContentProvider。
 *
 * 設定の読み取りとステータス書き込みは自アプリおよび対象ホスト UID に限定し、
 * モジュール・ホスト・OS (`Build.FINGERPRINT`) 更新時は `query()` / `call()` 側で
 * ブロック状態を自動解除して `enabled` を復元する。
 */
class ConfigProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<String?>?,
        selection: String?,
        args: Array<String?>?,
        order: String?,
    ): Cursor {
        require(URI == uri) { "Unknown settings URI" }
        val appContext = context!!
        checkCaller(appContext)
        val result = MatrixCursor(arrayOf("enabled", "font", "nonce"))
        synchronized(Companion) {
            reconcileBlockedState(appContext)
            val prefs = settings(appContext)!!
            result.addRow(
                arrayOf<Any>(
                    if (prefs.getBoolean(KEY_ENABLED, true) && !prefs.getBoolean(KEY_BLOCKED, false)) 1 else 0,
                    prefs.getInt(KEY_FONT, 14).coerceIn(12, 20),
                    prefs.getLong(KEY_NONCE, 0L),
                ),
            )
        }
        result.setNotificationUri(appContext.contentResolver, URI)
        return result
    }

    /** 照会と更新の両方で、設定に触れる前に呼び出し元を確認する。 */
    private fun checkCaller(appContext: Context): Boolean {
        val uid = Binder.getCallingUid()
        val ownUid = Process.myUid()
        val allowed = try {
            ConfigAccess.allowed(uid, ownUid) { appContext.packageManager.getApplicationInfo(TARGET, 0).uid }
        } catch (error: NameNotFoundException) {
            throw SecurityException(error)
        }
        if (!allowed) throw SecurityException("Samsung phone UID required")
        return uid == ownUid
    }

    override fun call(method: String, arg: String?, data: Bundle?): Bundle {
        val appContext = context!!
        val own = checkCaller(appContext)
        reconcileBlockedState(appContext)
        if (method == "disable") {
            synchronized(Companion) {
                settings(appContext)!!.edit().putBoolean(KEY_ENABLED, false).commit()
            }
            changed(appContext)
            return Bundle.EMPTY
        }
        if (method == "reset") {
            require(own) { "Reset caller unavailable" }
            resetGuard(appContext)
            return Bundle.EMPTY
        }
        require(!(method != "status" || data == null)) { "Unknown status operation" }
        val state = data.getString("state", "")
        require(
            java.util.Set.of<String?>("active", "disabled", "unsupported", "blocked", "waiting")
                .contains(state),
        ) {
            "Invalid state"
        }
        val nonce = if (data.containsKey(KEY_NONCE)) data.getLong(KEY_NONCE, -1L) else null
        synchronized(Companion) {
            val prefs = settings(appContext)!!
            if (!ConfigAccess.acceptsStatus(prefs.getLong(KEY_NONCE, 0L), nonce)) return Bundle.EMPTY
            val now = System.currentTimeMillis()
            val edit =
                prefs
                    .edit()
                    .putString(KEY_STATE, state)
                    .putLong(KEY_CHECKED_AT, now)
            if (state == "blocked") {
                if (!prefs.getBoolean(KEY_BLOCKED, false)) {
                    edit.putBoolean(KEY_ENABLED_BEFORE_BLOCK, prefs.getBoolean(KEY_ENABLED, true))
                }
                edit
                    .putBoolean(KEY_BLOCKED, true)
                    .putBoolean(KEY_ENABLED, false)
                    .putInt(KEY_BLOCKED_MODULE_VERSION, BuildConfig.VERSION_CODE)
                    .putLong(KEY_BLOCKED_HOST_VERSION, currentHostVersion(appContext))
                    .putString(KEY_BLOCKED_FINGERPRINT, Build.FINGERPRINT)
            }
            // ブロック状態の欠損を防ぐため同期コミットを使用する。
            edit.commit()
        }
        // ステータス変更で設定オブザーバを再帰発火させない。
        return Bundle.EMPTY
    }

    override fun getType(uri: Uri): String? {
        return "vnd.android.cursor.item/vnd.galaxyservicepanel.config"
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        throw UnsupportedOperationException()
    }

    override fun delete(uri: Uri, where: String?, args: Array<String?>?): Int {
        throw UnsupportedOperationException()
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        where: String?,
        args: Array<String?>?,
    ): Int {
        throw UnsupportedOperationException()
    }

    companion object {
        const val PACKAGE: String = "net.ryuya_dev.galaxyservicepanel"
        const val TARGET: String = "com.sec.android.RilServiceModeApp"
        @JvmField
        val URI: Uri? = Uri.parse("content://$PACKAGE.config/settings")

        private const val KEY_ENABLED = "enabled"
        private const val KEY_ENABLED_BEFORE_BLOCK = "enabled_before_block"
        private const val KEY_FONT = "font"
        private const val KEY_NONCE = "nonce"
        private const val KEY_STATE = "state"
        private const val KEY_CHECKED_AT = "checked_at"
        private const val KEY_BLOCKED = "blocked"
        private const val KEY_BLOCKED_MODULE_VERSION = "blocked_module_version"
        private const val KEY_BLOCKED_HOST_VERSION = "blocked_host_version"
        private const val KEY_BLOCKED_FINGERPRINT = "blocked_fingerprint"

        internal fun statusData(state: String, nonce: Long) = Bundle().apply {
            putString(KEY_STATE, state)
            putLong(KEY_NONCE, nonce)
        }

        internal fun resetEpoch(context: Context): Long = settings(context)!!.getLong(KEY_NONCE, 0L)

        private val resetWorker =
            BackgroundExecutors.serial("ServicePanelGuardReset", daemon = true, idleMillis = 10_000L)

        @JvmStatic
        fun settings(context: Context): SharedPreferences? {
            return context.getSharedPreferences("config", Context.MODE_PRIVATE)
        }

        @JvmStatic
        fun changed(context: Context) {
            context.contentResolver.notifyChange(URI!!, null)
        }

        /**
         * ブロック保存時からモジュール・ホスト・OS のいずれかが更新されたか判定する純粋関数。
         */
        @JvmStatic
        fun shouldAutoRelease(
            blocked: Boolean,
            savedModuleVersion: Int,
            savedHostVersion: Long,
            savedFingerprint: String,
            currentModuleVersion: Int,
            currentHostVersion: Long,
            currentFingerprint: String,
        ): Boolean =
            GuardReleasePolicy.shouldAutoRelease(
                blocked = blocked,
                savedModuleVersion = savedModuleVersion,
                savedHostVersion = savedHostVersion,
                savedFingerprint = savedFingerprint,
                currentModuleVersion = currentModuleVersion,
                currentHostVersion = currentHostVersion,
                currentFingerprint = currentFingerprint,
            )

        /**
         * モジュール・ホスト・OS が更新されていた場合、`ConfigProvider` 側のブロック状態を
         * 自動解除して `enabled` を元に戻し、`nonce` を進めて同期保存 (`commit()`) する。
         */
        @Synchronized
        @JvmStatic
        fun reconcileBlockedState(context: Context): Boolean {
            val prefs = settings(context) ?: return false
            val blocked = prefs.getBoolean(KEY_BLOCKED, false)
            if (!blocked) return false
            val savedModuleVersion = prefs.getInt(KEY_BLOCKED_MODULE_VERSION, 0)
            val savedHostVersion = prefs.getLong(KEY_BLOCKED_HOST_VERSION, 0L)
            val savedFingerprint = prefs.getString(KEY_BLOCKED_FINGERPRINT, "") ?: ""
            val hostVersion = currentHostVersion(context)
            if (
                !GuardReleasePolicy.shouldAutoRelease(
                    blocked = true,
                    savedModuleVersion = savedModuleVersion,
                    savedHostVersion = savedHostVersion,
                    savedFingerprint = savedFingerprint,
                    currentModuleVersion = BuildConfig.VERSION_CODE,
                    currentHostVersion = hostVersion,
                    currentFingerprint = Build.FINGERPRINT,
                )
            ) {
                return false
            }
            val restoreEnabled = prefs.getBoolean(KEY_ENABLED_BEFORE_BLOCK, true)
            val nextNonce = max(prefs.getLong(KEY_NONCE, 0L) + 1L, System.currentTimeMillis())
            prefs
                .edit()
                .putBoolean(KEY_BLOCKED, false)
                .putBoolean(KEY_ENABLED, restoreEnabled)
                .putLong(KEY_NONCE, nextNonce)
                .putString(KEY_STATE, "waiting")
                .remove(KEY_ENABLED_BEFORE_BLOCK)
                .remove(KEY_BLOCKED_MODULE_VERSION)
                .remove(KEY_BLOCKED_HOST_VERSION)
                .remove(KEY_BLOCKED_FINGERPRINT)
                .commit()
            return true
        }

        /**
         * ユーザー操作により保護状態を同期解除 (`commit()`) し、DexKit キャッシュも再探索可能にする。
         */
        @Synchronized
        @JvmStatic
        fun resetGuard(context: Context) {
            val prefs = settings(context) ?: return
            val nextNonce = max(prefs.getLong(KEY_NONCE, 0L) + 1L, System.currentTimeMillis())
            prefs
                .edit()
                .putBoolean(KEY_BLOCKED, false)
                .putBoolean(KEY_ENABLED, true)
                .putLong(KEY_NONCE, nextNonce)
                .putString(KEY_STATE, "waiting")
                .remove(KEY_ENABLED_BEFORE_BLOCK)
                .remove(KEY_BLOCKED_MODULE_VERSION)
                .remove(KEY_BLOCKED_HOST_VERSION)
                .remove(KEY_BLOCKED_FINGERPRINT)
                .commit()
            changed(context)
            val appContext = context.applicationContext ?: context
            resetWorker.execute {
                runCatching {
                    appContext.contentResolver.call(
                        Uri.parse("content://$PACKAGE.dexkit/ready"),
                        "reset",
                        null,
                        null,
                    )
                }
            }
        }

        private fun currentHostVersion(context: Context): Long =
            runCatching {
                context.packageManager.getPackageInfo(TARGET, 0).longVersionCode
            }.getOrDefault(0L)
    }
}

/** 初期世代の 0 と未指定の通知を区別する。 */
internal object ConfigAccess {
    inline fun allowed(callerUid: Int, ownUid: Int, targetUid: () -> Int) =
        callerUid == ownUid || callerUid == targetUid()

    fun acceptsStatus(currentNonce: Long, reportedNonce: Long?) =
        reportedNonce != null && reportedNonce == currentNonce
}
