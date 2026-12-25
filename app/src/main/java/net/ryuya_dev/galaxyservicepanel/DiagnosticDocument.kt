package net.ryuya_dev.galaxyservicepanel

import java.util.regex.Pattern

/** 表示用に解析しても、元の行番号と原文はそのまま保持する。 */
object DiagnosticDocument {
    private val MENU = Pattern.compile("^\\s*\\[([0-9]{1,2})]\\s*(.+)$")
    private val METRIC = Pattern.compile(
        "(?i)(?<![A-Za-z0-9_])((?:LTE[ -])?RRC|(?:NR[ -])?RSRP|RSRQ|SINR|SNR|BAND|BW|Earfcn|PCI)\\s*:"
    )
    private val SLOT = Regex("(?i)Slot\\s+[0-9]+")

    fun parse(nativeRows: List<String?>): List<Row> {
        val selection = nativeRows.any { it != null && TextCompatibility.strip(it) == "BASIC INFORMATION" }
        var section = Section.CONNECTION
        return buildList {
            for ((index, raw) in nativeRows.withIndex()) {
                if (raw == null || TextCompatibility.isBlank(raw)) continue
                val text = TextCompatibility.strip(raw)
                val upper = text.uppercase()
                section = when {
                    selection -> Section.SELECTION
                    upper.startsWith("LTE RRC") || upper.startsWith("LTE INFORMATION") -> Section.LTE
                    upper.startsWith("NR-") || upper.startsWith("NR_") || upper.startsWith("NR ") -> Section.NR
                    else -> section
                }
                val menu = MENU.matcher(text)
                if (menu.matches()) {
                    add(Row(index, raw, menu.group(2)!!, menu.group(1)!!, section, emptyList()))
                } else {
                    add(Row(index, raw, text, "", section, values(text)))
                }
            }
        }
    }

    fun values(raw: String): List<Value> {
        val matcher = METRIC.matcher(raw)
        // 既知の項目が複数並ぶ場合だけ分割し、未知の書式は一つの値として残す。
        if (matcher.find()) {
            var start = 0
            var end = matcher.end()
            if (matcher.find()) {
                return buildList {
                    do {
                        add(metric(raw, start, end, matcher.start()))
                        start = matcher.start()
                        end = matcher.end()
                    } while (matcher.find())
                    add(metric(raw, start, end, raw.length))
                }
            }
        }
        val colon = raw.indexOf(':')
        return if (colon > 0 && colon < raw.lastIndex) listOf(metric(raw, 0, colon + 1, raw.length))
        else emptyList()
    }

    private fun metric(raw: String, start: Int, end: Int, next: Int) = Value(
        TextCompatibility.strip(raw.substring(start, end - 1)),
        TextCompatibility.strip(raw.substring(end, next)),
    )

    fun summary(rows: List<Row>): String {
        var slot = ""
        var technology = ""
        for (row in rows) {
            val text = row.text
            if (SLOT.matches(text)) slot = text
            if (text.startsWith("Serving PLMN") && '-' in text) {
                technology = TextCompatibility.strip(text.substringAfterLast('-'))
            }
        }
        return if (slot.isEmpty()) technology
        else if (technology.isEmpty()) slot else "$slot · $technology"
    }

    enum class Section { SELECTION, CONNECTION, LTE, NR, DETAILS }

    data class Value(val label: String, val text: String) {
        /** 診断値の区切り記号だけを表示から除き、コピーする原文は保持する。 */
        val displayText: String get() = text.trimEnd().removeSuffix(",")
    }

    data class Row(
        val sourceIndex: Int,
        val raw: String,
        val text: String,
        val menuKey: String,
        val section: Section,
        val values: List<Value>,
    )
}
