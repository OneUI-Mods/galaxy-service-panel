package net.ryuya_dev.galaxyservicepanel.compat

import android.content.*
import android.database.Cursor
import android.net.Uri
import android.os.*
import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import net.ryuya_dev.galaxyservicepanel.BackgroundExecutors
import net.ryuya_dev.galaxyservicepanel.BuildConfig
import net.ryuya_dev.galaxyservicepanel.ConfigProvider
import org.json.JSONObject

/** モジュール管理下の固定ターゲットを解析しキャッシュするプロバイダ。外部から任意 APK やクエリは受け付けない。 */
class DexKitProvider : ContentProvider() {
    private val worker = BackgroundExecutors.serial("DexKitFirstStartup")
    private val cache = DiscoveryCache(worker, ::reportFailure) {
        val app = checkNotNull(context)
        app.contentResolver.notifyChange(Uri.parse("content://${app.packageName}.dexkit/ready"), null)
    }

    private fun reportFailure(error: Throwable) {
        Log.w("GalaxyServicePanel", "探索キャッシュを更新できませんでした", error)
    }

    private val discoveryStarts = AtomicInteger()

    override fun onCreate(): Boolean {
        // 起動時のメインスレッドブロックを避けるため、バックグラウンド単一スレッドで初期化する。
        worker.execute { BackgroundExecutors.recover(::reportFailure) { refresh() } }
        return true
    }

    private fun catalog(): JSONObject =
        DexKitProvider::class
            .java
            .classLoader!!
            .getResourceAsStream("oneui-dexkit-profiles.json")!!
            .bufferedReader()
            .use { JSONObject(it.readText()) }

    private fun identity(pkg: String): Pair<String, List<File>>? =
        try {
            val app = context!!
            val info = app.packageManager.getApplicationInfo(pkg, 0)
            val version = app.packageManager.getPackageInfo(pkg, 0)
            val paths = (listOf(info.sourceDir) + info.splitSourceDirs.orEmpty()).map(::File)
            val moduleVersion = app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode
            val key =
                buildIdentityKey(
                    schema = DexKitConfig.SCHEMA,
                    moduleVersion = moduleVersion,
                    profileHash = DexKitConfig.PROFILE_HASH,
                    sdkInt = Build.VERSION.SDK_INT,
                    fingerprint = Build.FINGERPRINT,
                    packageName = pkg,
                    hostVersionCode = version.longVersionCode,
                    lastUpdateTime = version.lastUpdateTime,
                    apkEntries = paths.map { "${it.path}:${it.length()}:${it.lastModified()}" },
                )
            key to paths
        } catch (_: Exception) {
            null
        }

    private fun refresh(
        epoch: Long = cache.epoch,
        nonce: Long = ConfigProvider.resetEpoch(context!!),
    ): Map<String, Pair<String, List<File>>> {
        val app = context ?: return emptyMap()
        val identities = mutableMapOf<String, Pair<String, List<File>>>()
        for (pkg in DexKitConfig.TARGETS) {
            val profileSdk = DexKitConfig.resolveProfileSdk(pkg, Build.VERSION.SDK_INT) ?: continue
            val (identity, files) = identity(pkg) ?: continue
            val generation = "$identity|reset=$nonce"
            identities[pkg] = generation to files
            cache.request(pkg, generation, epoch) {
                val store = GenerationStore(File(app.filesDir, "dexkit-bindings/$pkg"))
                val result = store.readOrExplore(generation) {
                    explore(pkg, files, profileSdk)
                }
                if (!result.transient) store.pruneExcept(setOf(GenerationStore.digest(generation)))
                result
            }
        }
        return identities
    }

    private fun explore(pkg: String, files: List<File>, profileSdk: Int): Map<String, String?> {
        discoveryStarts.incrementAndGet()
        val profiles = catalog().getJSONArray("profiles")
        val output = linkedMapOf<String, String?>()
        var matchedProfile = false
        for (i in 0 until profiles.length()) {
            val profile = profiles.getJSONObject(i)
            if (
                profile.getString("package") != pkg ||
                    profile.getInt("sdk") != profileSdk
            )
                continue
            // プロファイルはベース APK を対象とする。未知の split は推測しない。
            val resolved = DexKitEngine.explore(files.first(), profile)
            for ((key, value) in resolved) {
                if (!output.containsKey(key)) output[key] = value
                else if (output[key] != value) output[key] = null
            }
            matchedProfile = true
        }
        check(matchedProfile) { "No reviewed Android profile" }
        return output
    }

    private fun clearAllCaches() {
        val app = context ?: return
        cache.reset(clearFiles = {
            for (dirName in listOf("dexkit-bindings", "dexkit-features")) {
                File(app.filesDir, dirName).listFiles()?.forEach { sub ->
                    if (sub.isDirectory) GenerationStore(sub).clear()
                }
            }
        }, refresh = { refresh() })
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val uid = Binder.getCallingUid()
        val own = uid == context!!.applicationInfo.uid
        if (method == "reset") {
            require(own) { "Reset caller unavailable" }
            clearAllCaches()
            return Bundle.EMPTY
        }
        if (method == "status") {
            require(own || uid == 2000 || uid == 0) { "Status caller unavailable" }
            refresh()
            val results = cache.completed()
            return Bundle().apply {
                putString("state", if (cache.preparing()) "preparing" else "idle")
                putInt("completed", results.size)
                putInt("discoveryStarts", discoveryStarts.get())
                for ((pkg, value) in results) {
                    putString(pkg, value.state)
                    putInt("$pkg.unresolved", value.bindings.values.count { it == null })
                }
            }
        }
        require(
            method in setOf("bindings", "feature_begin", "feature_finish", "feature_release") &&
                arg != null &&
                (own || arg in DexKitConfig.HOSTS),
        ) {
            "Unsupported request"
        }
        require(own || context!!.packageManager.getPackagesForUid(uid).orEmpty().contains(arg)) {
            "Host UID mismatch"
        }
        if (method.startsWith("feature_")) return feature(method, checkNotNull(extras))
        val epoch = cache.epoch
        val nonce = ConfigProvider.resetEpoch(context!!)
        val identities = refresh(epoch, nonce)
        val merged = linkedMapOf<String, String?>()
        var retry = false
        var ready = DexKitConfig.TARGETS.isNotEmpty()
        for (pkg in DexKitConfig.TARGETS) {
            val expected = identities[pkg]
            val result = expected?.let { cache.lookup(pkg, it.first) }
            if (expected == null || result == null) {
                ready = false
                retry = true
                continue
            }
            if (result.state != "ready" || !DexKitConfig.resolved(pkg, result.bindings)) {
                ready = false
                continue
            }
            DexRuntimeCache.putList(merged, "$pkg|paths", expected.second.map { it.path })
            for ((key, value) in result.bindings) merged["$pkg|$key"] = value
        }
        if (epoch != cache.epoch || nonce != ConfigProvider.resetEpoch(context!!)) {
            ready = false
            retry = true
        }
        return Bundle().apply {
            putInt("moduleVersion", BuildConfig.VERSION_CODE)
            putLong("nonce", nonce)
            putBoolean("ready", ready)
            putBoolean("retry", retry)
            if (ready) {
                val bytes = GenerationStore.encode(GenerationStore.Result("ready", merged))
                check(bytes.size <= 512 * 1024) { "Binding bundle too large" }
                putByteArray("snapshot", bytes)
            }
        }
    }

    /** 許可された機能プレフィックスかつインストール済みターゲット APK のみにキャッシュアクセスを許可する。 */
    private fun feature(method: String, request: Bundle): Bundle {
        val rule = checkNotNull(request.getString("rule"))
        require(rule.length <= 4096 && DexKitConfig.FEATURE_PREFIXES.any { rule.startsWith(it) }) {
            "Unrecognized feature rule"
        }
        val apk = checkNotNull(request.getString("apk"))
        val sources =
            DexKitConfig.TARGETS.mapNotNull { pkg ->
                identity(pkg)?.let { Triple(pkg, it.first, it.second) }
            }
        val source =
            sources.singleOrNull { (_, _, files) -> files.any { it.path == apk } }
                ?: throw SecurityException("Feature APK is not an installed target")
        val store = GenerationStore(File(context!!.filesDir, "dexkit-features/${source.first}"))
        val generation = source.second + "|reset=" + ConfigProvider.resetEpoch(context!!) + "|feature=" + rule
        return Bundle().apply {
            when (method) {
                "feature_begin" -> {
                    val claim = store.beginExternal(generation)
                    claim.token?.let { putString("token", it) }
                    val bytes = GenerationStore.encode(claim.result)
                    check(bytes.size <= 512 * 1024)
                    putByteArray("snapshot", bytes)
                }
                "feature_release" -> {
                    putBoolean(
                        "released",
                        store.releaseExternal(generation, checkNotNull(request.getString("token"))),
                    )
                }
                else -> {
                    val bytes = checkNotNull(request.getByteArray("snapshot"))
                    require(bytes.size <= 512 * 1024)
                    val saved =
                        store.finishExternal(
                            generation,
                            checkNotNull(request.getString("token")),
                            GenerationStore.decode(bytes),
                        )
                    if (saved) {
                        store.pruneExcess(GenerationStore.digest(generation))
                    }
                    putBoolean("saved", saved)
                }
            }
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int =
        throw UnsupportedOperationException()

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?,
    ): Int = throw UnsupportedOperationException()

    companion object {
        /** 世代識別子キーを `|` 区切りで組み立てる。 */
        internal fun buildIdentityKey(
            schema: Int,
            moduleVersion: Long,
            profileHash: String,
            sdkInt: Int,
            fingerprint: String,
            packageName: String,
            hostVersionCode: Long,
            lastUpdateTime: Long,
            apkEntries: List<String>,
        ): String {
            val parts =
                buildList {
                    add(schema.toString())
                    add(moduleVersion.toString())
                    add(profileHash)
                    add(sdkInt.toString())
                    add(fingerprint)
                    add(packageName)
                    add(hostVersionCode.toString())
                    add(lastUpdateTime.toString())
                    addAll(apkEntries)
                }
            return parts.joinToString("|")
        }
    }
}
