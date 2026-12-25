package net.ryuya_dev.galaxyservicepanel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textview.MaterialTextView
import java.util.function.Consumer
import java.util.function.IntConsumer
import java.util.regex.Pattern
import net.ryuya_dev.galaxyservicepanel.DiagnosticDocument.Row

/** データ変更の直前に一覧が保持した古い位置でも、安全に参照できる表示モデル。 */
internal class PanelRows {
    private var sourceLines: List<String?>? = null
    var items: List<Row> = emptyList()
        private set
    var font = 14
        private set

    fun getItem(position: Int): Row? = items.getOrNull(position)

    fun getItemId(position: Int): Long =
        getItem(position)?.sourceIndex?.toLong() ?: AdapterView.INVALID_ROW_ID

    fun update(lines: List<String?>, textSize: Int): Boolean {
        val nextFont = textSize.coerceIn(12, 20)
        if (sourceLines != lines) {
            // 設定画面などから渡された可変リストの後続変更を切り離す。
            val copy = lines.toList()
            items = DiagnosticDocument.parse(copy)
            sourceLines = copy
        } else if (font == nextFont) {
            return false
        }
        font = nextFont
        return true
    }
}

/** 実機表示と設定画面のプレビューで同じ診断行を使う。 */
class PanelView(
    context: Context,
    private val selected: IntConsumer,
    private val failed: Consumer<Throwable?>,
) : LinearLayout(context) {
    private val rows = PanelRows()
    private val adapter = Rows()
    private val list = ListView(context)
    private val primary = color(androidx.appcompat.R.attr.colorPrimary)
    private val foregroundColor = color(com.google.android.material.R.attr.colorOnSurface)
    private val secondary = color(com.google.android.material.R.attr.colorOnSurfaceVariant)
    private val backgroundTint = ColorStateList.valueOf(color(com.google.android.material.R.attr.colorSurfaceContainerLow))
    private val shapes = arrayOfNulls<ShapeAppearanceModel>(4)
    private val summary = text(context.getString(R.string.waiting_data), 20, true)
    private val note = text(context.getString(R.string.live_values), 12, false)
    private var original = false
    private var dialog: AlertDialog? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(color(com.google.android.material.R.attr.colorSurface))
        summary.setPadding(dp(24), dp(18), dp(24), dp(4))
        addView(summary)
        note.setTextColor(secondary)
        note.setPadding(dp(24), 0, dp(24), dp(14))
        addView(note)
        val tabs = TabLayout(context)
        tabs.setTabIndicatorFullWidth(false)
        tabs.addTab(tabs.newTab().setText(R.string.formatted))
        tabs.addTab(tabs.newTab().setText(R.string.original_text))
        tabs.addOnTabSelectedListener(
            object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    list.cancelLongPress()
                    original = tab.position == 1
                    adapter.notifyDataSetChanged()
                }
                override fun onTabUnselected(tab: TabLayout.Tab?) {}
                override fun onTabReselected(tab: TabLayout.Tab?) {}
            },
        )
        addView(tabs, LayoutParams(-1, -2))
        list.id = R.id.panel_list
        list.divider = null
        list.setPadding(dp(16), dp(12), dp(16), dp(24))
        list.clipToPadding = false
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, id ->
            val row = rows.getItem(position) ?: return@setOnItemClickListener
            if (row.sourceIndex.toLong() == id && row.menuKey.isNotEmpty()) selected.accept(row.sourceIndex)
        }
        list.setOnItemLongClickListener { _, _, position, id ->
            val row = rows.getItem(position) ?: return@setOnItemLongClickListener false
            if (row.sourceIndex.toLong() != id || !isAttachedToWindow) return@setOnItemLongClickListener false
            try {
                dismissDialog()
                dialog = MaterialAlertDialogBuilder(context)
                    .setTitle(context.getString(R.string.source_line, row.sourceIndex + 1))
                    .setMessage(row.raw)
                    .setPositiveButton(R.string.copy) { _, _ ->
                        runCatching {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("Service Mode", row.raw))
                        }.onFailure { failed.accept(it) }
                    }
                    .setNegativeButton(R.string.close, null)
                    .setOnDismissListener { if (dialog === it) dialog = null }
                    .show()
            } catch (error: Throwable) {
                failed.accept(error)
            }
            true
        }
        addView(list, LayoutParams(-1, 0, 1f))
    }

    internal fun dismissDialog() {
        list.cancelLongPress()
        val current = dialog ?: return
        dialog = null
        try {
            current.dismiss()
        } catch (_: IllegalArgumentException) {
            // 既にウィンドウが破棄された場合は参照の解放だけで完了する。
        }
    }

    override fun onDetachedFromWindow() {
        dismissDialog()
        super.onDetachedFromWindow()
    }

    fun sampleMode() {
        note.setText(R.string.preview_note)
    }

    fun update(source: List<String?>, textSize: Int) {
        val previous = rows.items
        if (!rows.update(source, textSize)) return
        val next = rows.items
        val shapeChanged = previous !== next && (previous.size != next.size || previous.indices.any {
            val old = previous[it]
            val new = next[it]
            old.sourceIndex != new.sourceIndex || old.section != new.section ||
                old.menuKey != new.menuKey || old.values.size != new.values.size ||
                (old.menuKey.isNotEmpty() && old.raw != new.raw)
        })
        val anchor = previous.getOrNull(list.firstVisiblePosition)?.sourceIndex
        val offset = list.getChildAt(0)?.let { it.top - list.paddingTop } ?: 0
        if (shapeChanged) list.cancelLongPress()
        if (previous !== next) {
            val title = DiagnosticDocument.summary(next).ifEmpty {
                context.getString(when (next.firstOrNull()?.section) {
                    null -> R.string.waiting_data
                    DiagnosticDocument.Section.SELECTION -> R.string.selection
                    else -> R.string.preview_title
                })
            }
            if (title != summary.text) summary.text = title
        }
        adapter.notifyDataSetChanged()
        if (shapeChanged && anchor != null) {
            val index = next.indexOfFirst { it.sourceIndex == anchor }
            if (index >= 0) list.setSelectionFromTop(index, offset)
        }
    }

    private enum class RowType { SOURCE, MENU, TEXT, METRICS, PAIR }

    private fun typeOf(row: Row): RowType = when {
        original -> RowType.SOURCE
        row.menuKey.isNotEmpty() -> RowType.MENU
        row.values.isEmpty() -> RowType.TEXT
        row.values.size > 1 -> RowType.METRICS
        else -> RowType.PAIR
    }

    private inner class Rows : BaseAdapter() {
        override fun getCount() = rows.items.size
        override fun getItem(position: Int) = rows.getItem(position)
        override fun getItemId(position: Int) = rows.getItemId(position)
        override fun hasStableIds() = true
        override fun getViewTypeCount() = RowType.entries.size
        override fun getItemViewType(position: Int) =
            getItem(position)?.let { typeOf(it).ordinal } ?: AdapterView.ITEM_VIEW_TYPE_IGNORE

        override fun getView(position: Int, recycled: View?, parent: ViewGroup?): View {
            val row = getItem(position) ?: return View(context)
            return try {
                val type = typeOf(row)
                val holder = (recycled?.tag as? ViewHolder)?.takeIf { it.type == type } ?: ViewHolder(type)
                holder.bind(row, position)
                holder.root
            } catch (error: Throwable) {
                // 電話プロセスのレイアウト処理へ描画例外を伝播させない。
                failed.accept(error)
                TextView(context).apply { text = row.raw }
            }
        }
    }

    /** 背景の Drawable は各カードが保持し、行の再利用時は角丸の組み合わせだけを切り替える。 */
    private inner class ViewHolder(val type: RowType) {
        val root = vertical()
        private val heading = text("", 12, true)
        private val card = MaterialCardView(context)
        private val body = vertical()
        private val labels = mutableListOf<MaterialTextView>()
        private val amounts = mutableListOf<MaterialTextView>()
        private var shapeIndex = -1

        init {
            root.tag = this
            heading.setTextColor(primary)
            root.addView(heading)
            card.cardElevation = 0f
            card.strokeWidth = 0
            card.setCardBackgroundColor(backgroundTint)
            body.setPadding(dp(20), dp(14), dp(20), dp(14))
            if (type == RowType.MENU || type == RowType.METRICS || type == RowType.PAIR) {
                body.orientation = HORIZONTAL
                body.gravity = Gravity.CENTER_VERTICAL
            }
            when (type) {
                RowType.SOURCE -> {
                    body.addView(label(11))
                    body.addView(amount(false).apply {
                        typeface = Typeface.MONOSPACE
                        setPadding(0, dp(4), 0, 0)
                    })
                }
                RowType.MENU -> {
                    body.minimumHeight = dp(68)
                    body.addView(label(18, true), LayoutParams(dp(40), -2))
                    body.addView(amount(true), LayoutParams(0, -2, 1f))
                    body.addView(text("›", 24, false))
                }
                RowType.TEXT -> body.addView(amount(false))
                RowType.PAIR -> {
                    body.addView(label(13).apply { setPadding(0, 0, dp(12), 0) }, LayoutParams(0, -2, 1f))
                    body.addView(amount(true).apply {
                        fontFeatureSettings = "tnum"
                        gravity = Gravity.END
                    }, LayoutParams(0, -2, 1f))
                }
                RowType.METRICS -> Unit
            }
            card.addView(body, FrameLayout.LayoutParams(-1, -2))
            root.addView(card, LayoutParams(-1, -2).apply {
                bottomMargin = dp(if (type == RowType.SOURCE) 8 else 1)
            })
        }

        private fun label(size: Int, strong: Boolean = false) = text("", size, strong).also {
            it.setTextColor(if (strong) primary else secondary)
            labels.add(it)
        }

        private fun amount(strong: Boolean) = text("", rows.font, strong).also { amounts.add(it) }

        fun bind(row: Row, position: Int) {
            val start = original || rows.getItem(position - 1)?.section != row.section
            val end = original || rows.getItem(position + 1)?.section != row.section
            heading.visibility = if (start && !original) VISIBLE else GONE
            if (heading.visibility == VISIBLE) {
                heading.setText(sectionTitle(row.section))
                heading.setPadding(dp(8), dp(if (position == 0) 4 else 20), dp(8), dp(10))
            }
            val index = (if (start) 1 else 0) + (if (end) 2 else 0)
            if (index != shapeIndex) {
                val top = if (start) dp(20).toFloat() else 0f
                val bottom = if (end) dp(20).toFloat() else 0f
                card.shapeAppearanceModel = shapes[index] ?: card.shapeAppearanceModel.toBuilder()
                    .setTopLeftCornerSize(top).setTopRightCornerSize(top)
                    .setBottomLeftCornerSize(bottom).setBottomRightCornerSize(bottom)
                    .build().also { shapes[index] = it }
                shapeIndex = index
            }
            val font = rows.font
            when (type) {
                RowType.SOURCE -> {
                    labels[0].text = context.getString(R.string.source_line, row.sourceIndex + 1)
                    amounts[0].bindText(row.raw, font)
                }
                RowType.MENU -> {
                    labels[0].text = row.menuKey
                    val matcher = SIM_INFO.matcher(row.text)
                    val title = if (matcher.matches()) context.getString(R.string.sim_info, matcher.group(1))
                        else row.text
                    amounts[0].bindText(title, font + 2)
                }
                RowType.TEXT -> {
                    val title = if (row.text == "BASIC INFORMATION") context.getString(R.string.basic_info)
                        else row.text
                    amounts[0].bindText(title, font)
                }
                RowType.PAIR -> {
                    val value = row.values.single()
                    labels[0].bindText(value.label, font - 1)
                    amounts[0].bindText(value.displayText, font)
                }
                RowType.METRICS -> {
                    while (body.childCount < row.values.size) {
                        val cell = vertical()
                        cell.addView(label(11))
                        cell.addView(amount(true).apply {
                            setPadding(0, dp(3), dp(6), 0)
                            fontFeatureSettings = "tnum"
                        })
                        body.addView(cell, LayoutParams(0, -2, 1f))
                    }
                    for (i in 0 until body.childCount) {
                        val value = row.values.getOrNull(i)
                        body.getChildAt(i).visibility = if (value == null) GONE else VISIBLE
                        if (value != null) {
                            labels[i].text = value.label
                            amounts[i].bindText(value.displayText, font + 2)
                        }
                    }
                }
            }
        }
    }

    private fun MaterialTextView.bindText(value: String, sp: Int) {
        if (text != value) text = value
        textSize = sp.toFloat()
    }

    private fun vertical() = LinearLayout(context).apply { orientation = VERTICAL }

    private fun text(value: String, sp: Int, strong: Boolean) = MaterialTextView(context).apply {
        text = value
        textSize = sp.toFloat()
        setTextColor(foregroundColor)
        if (strong) typeface = MEDIUM
        setLineSpacing(dp(2).toFloat(), 1f)
    }

    private fun color(attr: Int) = MaterialColors.getColor(this, attr)
    private fun dp(value: Int) = Math.round(value * resources.displayMetrics.density)

    companion object {
        private val SIM_INFO = Pattern.compile("SIM([0-9]+) INFORMATION")
        private val MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL)

        private fun sectionTitle(section: DiagnosticDocument.Section) = when (section) {
            DiagnosticDocument.Section.SELECTION -> R.string.selection
            DiagnosticDocument.Section.CONNECTION -> R.string.connection
            DiagnosticDocument.Section.LTE -> R.string.lte
            DiagnosticDocument.Section.NR -> R.string.nr
            DiagnosticDocument.Section.DETAILS -> R.string.details
        }
    }
}
