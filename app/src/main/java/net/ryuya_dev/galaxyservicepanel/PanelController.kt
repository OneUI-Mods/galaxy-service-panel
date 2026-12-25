package net.ryuya_dev.galaxyservicepanel

import android.app.Activity
import android.content.Context
import android.database.ContentObserver
import android.database.DataSetObserver
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.View.OnApplyWindowInsetsListener
import android.view.View.OnClickListener
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsets.Type
import android.view.WindowInsetsController
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import androidx.appcompat.widget.Toolbar.OnMenuItemClickListener
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.color.MaterialColors
import java.lang.ref.WeakReference
import java.util.ArrayList
import java.util.WeakHashMap
import java.util.function.Consumer
import java.util.function.IntConsumer
import kotlin.jvm.JvmRecord
import kotlin.jvm.JvmStatic
import net.ryuya_dev.galaxyservicepanel.compat.DexRuntimeCache

/**
 * ServiceMode 画面の表示層のみを置き換えるコントローラ。
 * ネイティブの Adapter・Listener・Handler・モデム制御には一切手を加えない。
 */
class PanelController
private constructor(host: Activity, list: ListView, adapter: ArrayAdapter<*>) {
    @JvmRecord
    private data class Preferences(val enabled: Boolean, val font: Int, val nonce: Long) {
        override fun toString(): String = "Preferences[enabled=$enabled, font=$font, nonce=$nonce]"
    }

    @JvmRecord
    private data class Child(val view: View?, val params: ViewGroup.LayoutParams?) {
        override fun toString(): String = "Child[view=$view, params=$params]"
    }

    private val host: Activity
    private val main: Handler = Handler(Looper.getMainLooper())
    private val nativeList: ListView
    private val nativeAdapter: ArrayAdapter<*>
    private val content: ViewGroup
    private val guard: PhoneGuard
    private val data: DataSetObserver
    private val config: ContentObserver
    private val render: Runnable = Runnable { this.render() }
    private val children: MutableList<Child?> = ArrayList()
    private var snapshot: List<String> = emptyList()
    private var renderedFont = -1
    private var root: LinearLayout? = null
    private var panel: PanelView? = null
    private var preferences: Preferences? = null
    private var destroyed: Boolean = false
    private var attached: Boolean = false
    private val applyState = PanelApplyState()
    private var dirty = true
    private var pending: Boolean = false
    private var querying: Boolean = false
    private var faulted: Boolean = false
    private var actionBarWasVisible: Boolean = false
    private var observing: Boolean = false
    private var paused = true
    private var settingsGeneration: Long = 0
    private var originalBackground: Drawable? = null
    private var originalBarAppearance: Int = 0

    init {
        this.host = host
        nativeList = list
        nativeAdapter = adapter
        content =
            checkNotNull(host.findViewById<ViewGroup>(android.R.id.content)) {
                "Service Mode content unavailable"
            }
        guard = PhoneGuard(host)
        data =
            object : DataSetObserver() {
                override fun onChanged() {
                    schedule()
                }

                override fun onInvalidated() {
                    schedule()
                }
            }
        config =
            object : ContentObserver(main) {
                override fun onChange(self: Boolean) {
                    applyState.settingsChanged()
                    settingsGeneration++
                    refresh()
                }
            }
        host.contentResolver.registerContentObserver(ConfigProvider.URI!!, false, config)
    }

    private fun refresh() {
        if (destroyed || querying) return
        querying = true
        val generation: Long = settingsGeneration
        IO.execute {
            val next = queryPreferences(host)
            main.post {
                querying = false
                if (destroyed) return@post
                if (generation != settingsGeneration) {
                    refresh()
                    return@post
                }
                try {
                    val previous = preferences
                    preferences = next
                    if (next != null && previous?.nonce != next.nonce) {
                        faulted = false
                        applyState.invalidate()
                    }
                    if (next == null || !next.enabled) {
                        restore()
                        if (next != null) status(host, "disabled", next.nonce)
                        return@post
                    }
                    if (previous?.font != next.font) dirty = true
                    applyPreferences()
                } catch (error: Throwable) {
                    fail(error)
                }
            }
        }
    }

    private fun canApply() = !destroyed && !paused && !faulted && !querying && preferences?.enabled == true

    /** 初回表示と復帰時の監視開始を同じ経路に集約する。 */
    private fun applyPreferences() {
        if (!canApply()) return
        val current = preferences ?: return
        if (applyState.armed) {
            if (dirty) schedule()
            return
        }
        val generation = applyState.begin() ?: return
        guard.armAsync(current.nonce) { allowed ->
            main.post {
                try {
                    when (applyState.complete(generation, canApply(), allowed)) {
                        PanelApplyState.Decision.IGNORE -> {
                            // 設定照会中の再適用は、照会完了時に最新の設定で行う。
                            if (allowed && querying && !destroyed && !paused) guard.disarmAsync()
                        }
                        PanelApplyState.Decision.RETRY -> {
                            if (allowed) guard.disarmAsync()
                            applyPreferences()
                        }
                        PanelApplyState.Decision.BLOCK -> {
                            faulted = true
                            restore()
                            status(host, "blocked", current.nonce)
                        }
                        PanelApplyState.Decision.APPLY -> {
                            if (!attached) attachUi()
                            status(host, "active", current.nonce)
                            schedule()
                        }
                    }
                } catch (error: Throwable) {
                    fail(error)
                }
            }
        }
    }

    @Throws(Exception::class)
    private fun attachUi() {
        val context = ModuleUiContext(host)
        val nextRoot = LinearLayout(context)
        nextRoot.orientation = LinearLayout.VERTICAL
        val surface =
            MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorSurface,
                "ServicePanel",
            )
        nextRoot.setBackgroundColor(surface)
        val toolbar = MaterialToolbar(context)
        toolbar.setTitle(R.string.preview_title)
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        toolbar.setNavigationContentDescription(R.string.back)
        toolbar.setNavigationOnClickListener(
            OnClickListener {
                try {
                    if (snapshot.any { TextCompatibility.strip(it) == "BASIC INFORMATION" })
                        host.finish()
                    else nativeMenu("Back")
                } catch (error: Throwable) {
                    fail(error)
                }
            },
        )
        // Samsung 側のメニュー振り分けはタイトル一致で行うためネイティブメニュー項目をそのまま保持する。
        host.onCreateOptionsMenu(toolbar.menu)
        toolbar.menu.add(Menu.NONE, 0x47535001, 100, R.string.show_stock)
        toolbar.setOnMenuItemClickListener(
            OnMenuItemClickListener { item: MenuItem? ->
                try {
                    if (item!!.itemId == 0x47535001) {
                        IO.execute {
                            runCatching {
                                DexRuntimeCache.callUnstable(
                                    host,
                                    ConfigProvider.URI!!,
                                    "disable",
                                    null,
                                    null,
                                )
                            }
                        }
                    } else host.onMenuItemSelected(Window.FEATURE_OPTIONS_PANEL, item)
                } catch (error: Throwable) {
                    fail(error)
                }
                true
            },
        )
        nextRoot.addView(toolbar, LinearLayout.LayoutParams(-1, -2))
        val nextPanel =
            PanelView(
                context,
                IntConsumer { index: Int -> this.select(index) },
                Consumer { error: Throwable -> this.fail(error) },
            )
        nextRoot.addView(nextPanel, LinearLayout.LayoutParams(-1, 0, 1f))
        nextRoot.setOnApplyWindowInsetsListener(
            OnApplyWindowInsetsListener { view: View?, insets: WindowInsets? ->
                val bars = insets!!.getInsets(Type.systemBars() or Type.displayCutout())
                view!!.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            },
        )
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            children.add(Child(child, child.layoutParams))
        }
        root = nextRoot
        panel = nextPanel
        attached = true
        val bar = host.actionBar
        actionBarWasVisible = bar != null && bar.isShowing
        if (actionBarWasVisible) bar!!.hide()
        originalBackground = host.window.decorView.background
        host.window.setBackgroundDrawable(ColorDrawable(surface))
        val controller = host.window.insetsController
        if (controller != null) {
            originalBarAppearance = controller.systemBarsAppearance
            val mask: Int =
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            controller.setSystemBarsAppearance(
                if (MaterialColors.isColorLight(surface)) mask else 0,
                mask,
            )
        }
        content.removeAllViews()
        content.addView(root, ViewGroup.LayoutParams(-1, -1))
        nativeAdapter.registerDataSetObserver(data)
        observing = true
        root!!.requestApplyInsets()
    }

    private fun nativeMenu(title: String?) {
        val menu = PopupMenu(host, nativeList)
        host.onMenuItemSelected(Window.FEATURE_OPTIONS_PANEL, menu.menu.add(title))
    }

    private fun select(index: Int) {
        try {
            if (!attached || !canApply() || !applyState.armed) return
            val expected = snapshot.getOrNull(index) ?: return
            val itemId = try {
                if (index >= nativeAdapter.count || expected != nativeAdapter.getItem(index)) {
                    schedule()
                    return
                }
                nativeAdapter.getItemId(index)
            } catch (_: IndexOutOfBoundsException) {
                // 純正側で件数の確認直後に行が削除された場合も選択を破棄する。
                schedule()
                return
            }
            nativeList.performItemClick(null, index, itemId)
        } catch (error: Throwable) {
            fail(error)
        }
    }

    private fun schedule() {
        if (destroyed || !attached) return
        dirty = true
        if (paused || faulted || !applyState.armed || pending) return
        pending = true
        // 連続通知をまとめ、最後の状態だけを画面へ反映する。
        main.post(render)
    }

    private fun render() {
        pending = false
        if (!attached || destroyed || paused || faulted || !applyState.armed) return
        try {
            val font = preferences?.font ?: return
            val count = nativeAdapter.count
            // 同一内容ならコピーも省略し、最初の差分から新しい一覧を構築する。
            var values = if (count != snapshot.size) ArrayList<String>(count) else null
            for (index in 0 until count) {
                val value = nativeAdapter.getItem(index) ?: ""
                check(value is String) { "Unexpected native row type" }
                if (values == null && snapshot.getOrNull(index) != value) {
                    values = ArrayList<String>(count).apply { addAll(snapshot.subList(0, index)) }
                }
                values?.add(value)
            }
            dirty = false
            if (values == null && renderedFont == font) return
            if (values != null) snapshot = values
            panel?.update(snapshot, font)
            renderedFont = font
        } catch (error: Throwable) {
            fail(error)
        }
    }

    private fun suspendRendering() {
        applyState.invalidate()
        main.removeCallbacks(render)
        pending = false
        dirty = true
        guard.disarmAsync()
    }

    private fun restore() {
        suspendRendering()
        panel?.dismissDialog()
        if (!attached) return
        if (observing) {
            nativeAdapter.unregisterDataSetObserver(data)
            observing = false
        }
        content.removeView(root)
        for (child in children) content.addView(child!!.view, child.params)
        children.clear()
        host.window.setBackgroundDrawable(originalBackground)
        val controller = host.window.insetsController
        if (controller != null) {
            val mask: Int =
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            controller.setSystemBarsAppearance(originalBarAppearance, mask)
        }
        if (actionBarWasVisible && host.actionBar != null) host.actionBar!!.show()
        attached = false
        panel = null
        root = null
        snapshot = emptyList()
        renderedFont = -1
    }

    private fun fail(error: Throwable) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { fail(error) }
            return
        }
        if (faulted || destroyed) return
        faulted = true
        applyState.invalidate()
        val currentNonce = preferences?.nonce ?: return
        // レイアウト走査中にビュー階層を変更しないよう次ターンで復元し、失敗は CrashWindow (120秒3回) 経由で計上する。
        guard.recordRuntimeFailureAsync(currentNonce) { blocked ->
            status(host, if (blocked) "blocked" else "waiting", currentNonce)
        }
        main.post {
            if (!destroyed && faulted && preferences?.nonce == currentNonce) {
                runCatching { restore() }
            }
        }
        Log.e(
            "GalaxyServicePanel",
            "Formatting disabled: " + error.javaClass.simpleName,
        )
    }

    private fun close() {
        if (destroyed) return
        destroyed = true
        try {
            host.contentResolver.unregisterContentObserver(config)
        } catch (_: RuntimeException) {}
        try {
            restore()
        } catch (_: Throwable) {}
        if (!faulted) preferences?.let { status(host, "waiting", it.nonce) }
    }

    companion object {
        private val ACTIVE: MutableMap<Activity?, WeakReference<PanelController?>?> =
            WeakHashMap()
        private val IO = BackgroundExecutors.serial("ServicePanelConfig", daemon = true, idleMillis = 10_000L)

        internal fun canRetire() = ACTIVE.values.none { it?.get() != null } &&
            IO.canRetire() && PhoneGuard.canRetire()

        internal fun retire() {
            IO.shutdown()
            PhoneGuard.retire()
        }

        private fun queryPreferences(context: Context): Preferences? =
            runCatching {
                val uri = ConfigProvider.URI ?: return null
                val client =
                    context.contentResolver.acquireUnstableContentProviderClient(uri)
                        ?: return null
                try {
                    client.query(uri, null, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            Preferences(
                                cursor.getInt(0) != 0,
                                cursor.getInt(1),
                                cursor.getLong(2),
                            )
                        } else {
                            null
                        }
                    }
                } finally {
                    runCatching { client.close() }
                }
            }.getOrNull()

        @JvmStatic
        fun created(activity: Activity, resetEpoch: Long) {
            if ("0011" != activity.intent.getStringExtra("keyString")) return
            try {
                val profile = HookProfile.current()
                val listId =
                    activity.resources.getIdentifier("list", "id", ConfigProvider.TARGET)
                val candidate = activity.findViewById<View?>(listId)
                if (
                    profile == null ||
                        candidate !is ListView ||
                        candidate.adapter !is ArrayAdapter<*>
                ) {
                    status(activity, "unsupported", resetEpoch)
                    return
                }
                val controller =
                    PanelController(activity, candidate, candidate.adapter as ArrayAdapter<*>)
                ACTIVE[activity] = WeakReference(controller)
            } catch (_: Throwable) {
                PhoneGuard(activity).recordRuntimeFailureAsync(resetEpoch) { blocked ->
                    status(activity, if (blocked) "blocked" else "waiting", resetEpoch)
                }
            }
        }

        @JvmStatic
        fun resumed(activity: Activity) {
            val controller = ACTIVE[activity]?.get() ?: return
            controller.paused = false
            controller.settingsGeneration++
            controller.refresh()
        }

        @JvmStatic
        fun paused(activity: Activity) {
            val controller = ACTIVE[activity]?.get() ?: return
            controller.paused = true
            controller.suspendRendering()
            if (!controller.faulted) controller.preferences?.let { status(activity, "waiting", it.nonce) }
        }

        @JvmStatic
        fun destroyed(activity: Activity?) {
            val ref = ACTIVE.remove(activity)
            val controller: PanelController? = ref?.get()
            controller?.close()
        }

        @JvmStatic
        private fun status(context: Context, state: String, nonce: Long) {
            if (IO.isShutdown) return
            runCatching {
                IO.execute {
                    runCatching {
                        val data = ConfigProvider.statusData(state, nonce)
                        DexRuntimeCache.callUnstable(
                            context,
                            ConfigProvider.URI!!,
                            "status",
                            null,
                            data,
                        )
                    }
                }
            }
        }
    }
}
