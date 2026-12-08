package net.ryuya_dev.galaxyservicepanel

import android.app.Activity
import android.content.Context
import android.database.ContentObserver
import android.database.DataSetObserver
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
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
import java.util.List
import java.util.Objects
import java.util.WeakHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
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
    private var snapshot: MutableList<String?>? = List.of()
    private var root: LinearLayout? = null
    private var panel: PanelView? = null
    private var preferences: Preferences? = null
    private var destroyed: Boolean = false
    private var attached: Boolean = false
    private var arming: Boolean = false
    private var pending: Boolean = false
    private var querying: Boolean = false
    private var faulted: Boolean = false
    private var actionBarWasVisible: Boolean = false
    private var observing: Boolean = false
    private var paused: Boolean = false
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
                    if (next == null || !next.enabled) {
                        restore()
                        status(host, "disabled")
                        return@post
                    }
                    if (preferences != null && preferences!!.nonce != next.nonce) {
                        faulted = false
                    }
                    preferences = next
                    if (faulted || paused) return@post
                    if (!attached) {
                        armAndAttach(next)
                    } else {
                        schedule()
                    }
                } catch (error: Throwable) {
                    fail(error)
                }
            }
        }
    }

    /** CrashGuard の `arm()` をバックグラウンドで実行し、許可された場合のみメインスレッドで UI を差し替える。 */
    private fun armAndAttach(target: Preferences) {
        if (arming || attached || destroyed || paused || faulted) return
        arming = true
        guard.armAsync(target.nonce) { allowed ->
            main.post {
                arming = false
                if (destroyed || paused || faulted || attached || preferences != target) {
                    if (allowed && !attached) guard.disarmAsync()
                    return@post
                }
                if (!allowed) {
                    faulted = true
                    status(host, "blocked")
                    return@post
                }
                try {
                    attachUi()
                    schedule()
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
                    if (
                        snapshot!!
                            .stream()
                            .filter { obj: Any? -> Objects.nonNull(obj) }
                            .anyMatch { s: String? ->
                                TextCompatibility.strip(s!!) == "BASIC INFORMATION"
                            }
                    )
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
        status(host, "active")
    }

    private fun nativeMenu(title: String?) {
        val menu = PopupMenu(host, nativeList)
        host.onMenuItemSelected(Window.FEATURE_OPTIONS_PANEL, menu.menu.add(title))
    }

    private fun select(index: Int) {
        try {
            if (!attached || index >= snapshot!!.size || index >= nativeAdapter.count) return
            val current = nativeAdapter.getItem(index)
            if (snapshot!![index] != current) {
                schedule()
                return
            }
            nativeList.performItemClick(null, index, nativeAdapter.getItemId(index))
        } catch (error: Throwable) {
            fail(error)
        }
    }

    private fun schedule() {
        if (destroyed || !attached || pending) return
        pending = true
        // clear/addAll/notify を 1 フレーム分まとめて 1 回の完全なスナップショットへ統合する。
        main.post(render)
    }

    private fun render() {
        pending = false
        if (!attached || destroyed) return
        try {
            val values = ArrayList<String?>()
            for (i in 0 until nativeAdapter.count) {
                val value = nativeAdapter.getItem(i)
                check(!(value != null && value !is String)) { "Unexpected native row type" }
                values.add(if (value == null) "" else value as String?)
            }
            snapshot = List.copyOf(values)
            panel!!.update(snapshot, preferences!!.font)
        } catch (error: Throwable) {
            fail(error)
        }
    }

    private fun restore() {
        main.removeCallbacks(render)
        pending = false
        guard.disarmAsync()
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
        snapshot = List.of()
    }

    private fun fail(error: Throwable) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { fail(error) }
            return
        }
        if (faulted || destroyed) return
        faulted = true
        val currentNonce = preferences?.nonce ?: 0L
        // レイアウト走査中にビュー階層を変更しないよう次ターンで復元し、失敗は CrashWindow (120秒3回) 経由で計上する。
        main.post {
            try {
                restore()
            } catch (_: Throwable) {}
            guard.recordRuntimeFailureAsync(currentNonce) { blocked ->
                status(host, if (blocked) "blocked" else "waiting")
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
        if (!faulted) status(host, "waiting")
    }

    companion object {
        private val ACTIVE: MutableMap<Activity?, WeakReference<PanelController?>?> =
            WeakHashMap()
        private val IO =
            ThreadPoolExecutor(
                1,
                1,
                10,
                TimeUnit.SECONDS,
                LinkedBlockingQueue(),
                ThreadFactory { task -> Thread(task, "ServicePanelConfig").apply { isDaemon = true } },
            ).apply { allowCoreThreadTimeOut(true) }

        internal fun canRetire() =
            ACTIVE.values.none { it?.get() != null } &&
                IO.activeCount == 0 &&
                IO.queue.isEmpty() &&
                PhoneGuard.canRetire()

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
        fun created(activity: Activity) {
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
                    status(activity, "unsupported")
                    return
                }
                val controller =
                    PanelController(activity, candidate, candidate.adapter as ArrayAdapter<*>)
                ACTIVE[activity] = WeakReference(controller)
                controller.refresh()
            } catch (_: Throwable) {
                PhoneGuard(activity).recordRuntimeFailureAsync(0L) { blocked ->
                    status(activity, if (blocked) "blocked" else "waiting")
                }
            }
        }

        @JvmStatic
        fun resumed(activity: Activity) {
            val ref = ACTIVE[activity]
            val controller: PanelController? = ref?.get()
            if (controller != null) {
                controller.paused = false
                try {
                    val currentPrefs = controller.preferences
                    if (controller.attached && currentPrefs != null) {
                        controller.guard.armAsync(currentPrefs.nonce) { allowed ->
                            controller.main.post {
                                if (controller.destroyed || controller.paused) {
                                    if (allowed) controller.guard.disarmAsync()
                                    return@post
                                }
                                if (!allowed) {
                                    controller.restore()
                                    controller.faulted = true
                                    status(activity, "blocked")
                                    return@post
                                }
                                status(activity, "active")
                            }
                        }
                    }
                    controller.refresh()
                } catch (error: Throwable) {
                    controller.fail(error)
                }
            }
        }

        @JvmStatic
        fun paused(activity: Activity) {
            val ref = ACTIVE[activity]
            val controller: PanelController? = ref?.get()
            if (controller != null) {
                controller.paused = true
                controller.guard.disarmAsync()
                if (!controller.faulted) status(activity, "waiting")
            }
        }

        @JvmStatic
        fun destroyed(activity: Activity?) {
            val ref = ACTIVE.remove(activity)
            val controller: PanelController? = ref?.get()
            controller?.close()
        }

        @JvmStatic
        private fun status(context: Context, state: String?) {
            if (IO.isShutdown) return
            runCatching {
                IO.execute {
                    runCatching {
                        val data = Bundle()
                        data.putString("state", state)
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
