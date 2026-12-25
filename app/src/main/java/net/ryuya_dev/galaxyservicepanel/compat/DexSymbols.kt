package net.ryuya_dev.galaxyservicepanel.compat

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.lang.reflect.Field
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.util.WeakHashMap
import java.util.concurrent.RejectedExecutionException
import net.ryuya_dev.galaxyservicepanel.BackgroundExecutors
import net.ryuya_dev.galaxyservicepanel.BuildConfig

/**
 * APK 単位で検証済みのシンボルキャッシュを使ってリフレクションを解決する。
 * フックコールバック内では DexKit ブリッジ生成や Binder 呼び出しを一切行わない。
 */
object DexSymbols {
    private data class Group(
        val paths: List<String>,
        val bindings: Map<String, String?>,
        val ambiguous: Boolean = false,
    ) {
        val classes =
            bindings.entries
                .filter { it.key.startsWith("C:") && it.value != null }
                .associate { it.value!! to it.key.removePrefix("C:") }
        val invocations =
            bindings.entries
                .filter { it.key.startsWith("M:") }
                .groupBy { entry ->
                    val key = entry.key
                    val params = key.substringAfter('(').removeSuffix(")")
                    key.substringBefore('(') +
                        "#" +
                        if (params.isEmpty()) 0 else params.count { it == ',' } + 1
                }
                .mapValues { (_, entries) -> entries.map { it.value }.distinct() }
        val members =
            buildMap<String, String> {
                for ((key, value) in bindings) {
                    if (value == null || (!key.startsWith("M:") && !key.startsWith("F:"))) continue
                    val owner = key.substring(2).substringBefore('#')
                    val actualOwner = bindings["C:$owner"] ?: owner
                    val legacy = key.substringAfter('#').substringBefore('(')
                    val suffix = if (key.startsWith("M:")) "(" + key.substringAfter('(') else ""
                    val actualKey = key.take(2) + actualOwner + "#" + value + suffix
                    val old = get(actualKey)
                    put(actualKey, if (old != null && old != legacy) "!ambiguous" else legacy)
                }
            }
    }

    private data class Snapshot(val epoch: Long, val groups: List<Group>)

    @Volatile private var snapshot = Snapshot(0, emptyList())
    private val owners = WeakHashMap<ClassLoader, Pair<Long, Group?>>()
    private val binderWorker =
        BackgroundExecutors.serial("DexKitSymbols", daemon = true, idleMillis = 10_000L)
    @Volatile private var subscription: Subscription? = null

    internal fun canRetire() = binderWorker.canRetire()

    internal fun whileIdle(action: () -> Boolean) = binderWorker.whileIdle(action)

    internal fun refresh() {
        subscription?.request()
    }

    internal fun retire() {
        binderWorker.shutdown()
        subscription?.close()
        subscription = null
    }

    /** 監視を手動解除後も維持し、検証が完了した世代ごとに一度だけ通知する。 */
    internal fun whenPrepared(context: Context, action: (Long) -> Unit) {
        require(context.packageName in DexKitConfig.HOSTS)
        DexRuntimeCache.configure(context)
        subscription?.close()
        val next = Subscription(context, action)
        subscription = next
        next.request()
    }

    private class Subscription(
        private val context: Context,
        private val action: (Long) -> Unit,
    ) {
        private val uri = Uri.parse("content://${DexKitConfig.MODULE_ID}.dexkit/ready")
        private val main = Handler(Looper.getMainLooper())
        private val retry = Runnable { request() }
        private var delayMillis = 1_000L
        private var registered = false
        private var delivered: Long? = null
        private val observer = object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean) {
                request()
            }
        }

        fun request() {
            if (subscription !== this || binderWorker.isShutdown) return
            main.removeCallbacks(retry)
            try {
                binderWorker.execute {
                    if (subscription !== this) return@execute
                    val shouldRetry = BackgroundExecutors.recover({
                        Log.w("GalaxyServicePanel", "探索結果を取得できませんでした", it)
                        true
                    }) {
                        if (!registered) {
                            context.contentResolver.registerContentObserver(uri, false, observer)
                            registered = true
                        }
                        read()
                    }
                    main.removeCallbacks(retry)
                    if (shouldRetry && subscription === this) {
                        main.postDelayed(retry, delayMillis)
                        delayMillis = (delayMillis * 2).coerceAtMost(60_000L)
                    } else {
                        delayMillis = 1_000L
                    }
                }
            } catch (_: RejectedExecutionException) {
                // 退避済みの世代では再投入しない。
            }
        }

        /** 準備中と一時障害だけを再試行し、非対応の確定後は変更通知を待つ。 */
        private fun read(): Boolean {
            val result = DexRuntimeCache.callUnstable(context, uri, "bindings", context.packageName, null)
                ?: return true
            if (result.getInt("moduleVersion") != BuildConfig.VERSION_CODE) return true
            val nonce = result.getLong("nonce", -1L)
            if (nonce < 0) return true
            if (delivered != null && delivered != nonce) {
                snapshot = Snapshot(snapshot.epoch + 1, emptyList())
                delivered = null
            }
            if (!result.getBoolean("ready")) {
                val retryable = result.getBoolean("retry", true)
                if (!retryable) Log.w("GalaxyServicePanel", "必須のシンボルを解決できませんでした")
                return retryable
            }
            if (nonce == delivered) return false
            val decoded = GenerationStore.decode(result.getByteArray("snapshot") ?: return true)
            if (decoded.state != "ready") return true
            val groups = DexKitConfig.TARGETS.map { pkg ->
                val values = decoded.bindings.filterKeys { it.startsWith("$pkg|") }
                    .mapKeys { it.key.substringAfter('|') }
                val paths = DexRuntimeCache.list(values, "paths")
                val bindings = values.filterKeys {
                    it.startsWith("C:") || it.startsWith("M:") || it.startsWith("F:")
                }
                if (paths.isEmpty() || paths.any { it.isBlank() } || !DexKitConfig.resolved(pkg, bindings)) {
                    return false
                }
                Group(paths, bindings)
            }
            if (subscription !== this || groups.isEmpty()) return false
            snapshot = Snapshot(snapshot.epoch + 1, groups)
            action(nonce)
            delivered = nonce
            return false
        }

        fun close() {
            main.removeCallbacksAndMessages(null)
            if (registered) runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }

    fun provenTarget(loader: ClassLoader?): Boolean {
        val data = group(loader)?.bindings ?: return false
        return DexKitConfig.TARGETS.any { DexKitConfig.resolved(it, data) }
    }

    private fun group(loader: ClassLoader?): Group? {
        if (loader == null) return null
        val current = snapshot
        synchronized(owners) {
            owners[loader]
                ?.takeIf { it.first == current.epoch }
                ?.let {
                    check(it.second?.ambiguous != true) { "Ambiguous APK classloader" }
                    return it.second
                }
        }
        val text = loader.toString()
        val matches = current.groups.filter { it.paths.any { path -> text.contains(path) } }
        // 他プラグインの同名クラスや曖昧な ClassLoader には絶対にフォールバックしない。
        val found =
            if (matches.size > 1) Group(emptyList(), emptyMap(), true) else matches.singleOrNull()
        synchronized(owners) { owners[loader] = current.epoch to found }
        check(found?.ambiguous != true) { "Ambiguous APK classloader" }
        return found
    }

    fun findClass(name: String?, initialize: Boolean, loader: ClassLoader?): Class<*> {
        if (name == null) throw NullPointerException("name")
        if (name.startsWith("[")) {
            var dimensions = 0
            while (name.getOrNull(dimensions) == '[') dimensions++
            if (name.getOrNull(dimensions) == 'L' && name.endsWith(';')) {
                val component =
                    findClass(name.substring(dimensions + 1, name.length - 1), false, loader)
                return java.lang.reflect.Array.newInstance(component, *IntArray(dimensions))
                    .javaClass
            }
        }
        val existing =
            try {
                Class.forName(name, false, loader)
            } catch (_: ClassNotFoundException) {
                null
            }
        val requested = group(loader)
        val source =
            if (requested?.bindings?.containsKey("C:$name") == true) requested
            else existing?.let { group(it.classLoader) } ?: requested
        if (source != null) {
            val key = "C:$name"
            if (source.bindings.containsKey(key)) {
                val actual =
                    source.bindings[key]
                        ?: throw ClassNotFoundException("Unproven updated class: $name")
                val resolved = Class.forName(actual, false, loader)
                // リネーム後のプラグインクラスが親ローダーの別 APK クラスと衝突するのを防ぐ。
                if (actual != name && group(resolved.classLoader) !== source) {
                    throw ClassNotFoundException("Updated class belongs to another APK: $name")
                }
                return if (initialize) Class.forName(actual, true, loader) else resolved
            }
        }
        if (existing != null) return if (initialize) Class.forName(name, true, loader) else existing
        val candidates =
            snapshot.groups
                .mapNotNull { candidate ->
                    val actual = candidate.bindings["C:$name"] ?: return@mapNotNull null
                    val type =
                        try {
                            Class.forName(actual, false, loader)
                        } catch (_: ClassNotFoundException) {
                            return@mapNotNull null
                        }
                    if (group(type.classLoader) !== candidate) null else type
                }
                .distinct()
        val type =
            candidates.singleOrNull()
                ?: throw ClassNotFoundException("Missing or ambiguous updated class: $name")
        return if (initialize) Class.forName(type.name, true, loader) else type
    }

    fun findClass(name: String?): Class<*> =
        findClass(name, true, DexSymbols::class.java.classLoader)

    fun findClass(name: String?, loader: ClassLoader?): Class<*> = findClass(name, false, loader)

    fun logicalName(type: Class<*>): String {
        if (!type.isArray) return group(type.classLoader)?.classes?.get(type.name) ?: type.name
        var component = type
        var dimensions = 0
        while (component.isArray) {
            dimensions++
            component = component.componentType!!
        }
        return if (component.isPrimitive) type.name
        else "[".repeat(dimensions) + "L" + logicalName(component) + ";"
    }

    private fun symbolType(type: Class<*>): String =
        if (type.isArray) symbolType(type.componentType!!) + "[]" else logicalName(type)

    private fun methodKey(owner: Class<*>, name: String, params: Array<out Class<*>?>): String =
        "M:${logicalName(owner)}#$name(${params.joinToString(",") { symbolType(it ?: throw NullPointerException("parameter type")) }})"

    private fun methodName(owner: Class<*>, name: String, params: Array<out Class<*>?>): String {
        val data = group(owner.classLoader)?.bindings ?: return name
        val key = methodKey(owner, name, params)
        return if (data.containsKey(key))
            data[key] ?: throw NoSuchMethodException("Unproven updated method: $key")
        else name
    }

    fun declaredMethod(owner: Class<*>, name: String?, vararg params: Class<*>?): Method =
        if (name == null) throw NullPointerException("name")
        else if (params.any { it == null }) owner.getDeclaredMethod(name, *params)
        else owner.getDeclaredMethod(methodName(owner, name, params), *params)

    fun publicMethod(owner: Class<*>, name: String?, vararg params: Class<*>?): Method {
        if (name == null) throw NullPointerException("name")
        if (params.any { it == null }) return owner.getMethod(name, *params)
        val visited = mutableSetOf<Class<*>>()
        val pending = java.util.ArrayDeque<Class<*>>()
        pending.add(owner)
        while (pending.isNotEmpty()) {
            val type = pending.removeFirst()
            if (!visited.add(type)) continue
            val actual = methodName(type, name, params)
            if (actual != name) return owner.getMethod(actual, *params)
            type.superclass?.let(pending::add)
            type.interfaces.forEach(pending::add)
        }
        return owner.getMethod(name, *params)
    }

    private fun fieldName(owner: Class<*>, name: String): String {
        val data = group(owner.classLoader)?.bindings ?: return name
        val key = "F:${logicalName(owner)}#$name"
        return if (data.containsKey(key))
            data[key] ?: throw NoSuchFieldException("Unproven updated field: $key")
        else name
    }

    fun declaredField(owner: Class<*>, name: String?): Field =
        if (name == null) throw NullPointerException("name")
        else owner.getDeclaredField(fieldName(owner, name))

    fun publicField(owner: Class<*>, name: String?): Field {
        if (name == null) throw NullPointerException("name")
        val visited = mutableSetOf<Class<*>>()
        fun translated(type: Class<*>): String? {
            if (!visited.add(type)) return null
            val actual = fieldName(type, name)
            if (actual != name) return actual
            for (contract in type.interfaces) translated(contract)?.let {
                return it
            }
            return type.superclass?.let(::translated)
        }
        translated(owner)?.let {
            return owner.getField(it)
        }
        return owner.getField(name)
    }

    /** 検証済みメソッド名に変換した上で、呼び出し元のオーバーロード解決ロジックを維持する。 */
    fun invocationName(owner: Class<*>, name: String, parameterCount: Int): String {
        var current: Class<*>? = owner
        while (current != null) {
            val group = group(current.classLoader)
            val names = group?.invocations?.get("M:${logicalName(current)}#$name#$parameterCount")
            if (names != null) {
                check(names.size == 1 && names.single() != null) {
                    "Unproven or ambiguous invocation"
                }
                return names.single()!!
            }
            current = current.superclass
        }
        return name
    }

    fun memberName(member: Member): String {
        val data = group(member.declaringClass.classLoader) ?: return member.name
        val prefix = if (member is Method) "M:" else "F:"
        val suffix =
            if (member is Method) "(${member.parameterTypes.joinToString(",") { symbolType(it) }})"
            else ""
        val legacy = data.members[prefix + member.declaringClass.name + "#" + member.name + suffix]
        check(legacy != "!ambiguous") { "Ambiguous updated member" }
        if (legacy != null) return legacy
        val key = prefix + logicalName(member.declaringClass) + "#" + member.name + suffix
        check(!data.bindings.containsKey(key) || data.bindings[key] != null) {
            "Unproven updated member"
        }
        return member.name
    }
}

fun Class<*>.compatibleDeclaredMethod(name: String?, vararg params: Class<*>?): Method =
    DexSymbols.declaredMethod(this, name, *params)

fun Class<*>.compatibleMethod(name: String?, vararg params: Class<*>?): Method =
    DexSymbols.publicMethod(this, name, *params)

fun Class<*>.compatibleDeclaredField(name: String?): Field = DexSymbols.declaredField(this, name)

fun Class<*>.compatibleField(name: String?): Field = DexSymbols.publicField(this, name)

fun ClassLoader.compatibleClass(name: String?): Class<*> = DexSymbols.findClass(name, false, this)

fun Class<*>.compatibleName(): String = DexSymbols.logicalName(this)

fun File.compatibleName(): String = name

fun java.lang.Thread.compatibleName(): String = name

fun java.lang.Package.compatibleName(): String = name

fun Member.compatibleName(): String = DexSymbols.memberName(this)
