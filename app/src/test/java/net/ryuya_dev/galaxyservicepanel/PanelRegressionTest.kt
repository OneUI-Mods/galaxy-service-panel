package net.ryuya_dev.galaxyservicepanel

import android.widget.AdapterView
import net.ryuya_dev.galaxyservicepanel.PanelApplyState.Decision
import org.junit.Assert.*
import org.junit.Test

class PanelRegressionTest {
    @Test
    fun oldLongPressPositionsAreInvalidAfterShrink() {
        val rows = PanelRows()
        rows.update(listOf("Slot 1", "", "[1] SIM1 INFORMATION"), 14)
        assertEquals(2L, rows.getItemId(1))
        assertEquals(2, rows.getItem(1)?.sourceIndex)
        rows.update(listOf("Slot 1"), 14)
        for (position in listOf(-1, 1, Int.MAX_VALUE)) {
            assertNull(rows.getItem(position))
            assertEquals(AdapterView.INVALID_ROW_ID, rows.getItemId(position))
        }
        rows.update(emptyList(), 14)
        assertNull(rows.getItem(0))
        assertEquals(AdapterView.INVALID_ROW_ID, rows.getItemId(0))
    }

    @Test
    fun fontChangesReuseParsedRowsAndSourceMutationsAreObserved() {
        val lines = mutableListOf("Earfcn: 1300, PCI: 12")
        val rows = PanelRows()
        assertTrue(rows.update(lines, 14))
        val previous = rows.items
        assertFalse(rows.update(lines.toList(), 14))
        assertTrue(rows.update(lines, 18))
        assertSame(previous, rows.items)
        assertEquals(18, rows.font)
        lines[0] = "Earfcn: 1800, PCI: 12"
        assertTrue(rows.update(lines, 18))
        assertNotSame(previous, rows.items)
        assertEquals("1800", rows.getItem(0)?.values?.first()?.displayText)
    }

    @Test
    fun separatorCommaIsRemovedOnlyFromDisplayedMetric() {
        val raw = "Earfcn: 1300, PCI: 12"
        val row = DiagnosticDocument.parse(listOf(raw)).single()
        assertEquals("1300,", row.values.first().text)
        assertEquals("1300", row.values.first().displayText)
        assertEquals("1,300", DiagnosticDocument.Value("Earfcn", "1,300,  ").displayText)
        assertEquals(raw, row.raw)
    }

    @Test
    fun disablingWhileArmingNeverReattachesOrBlocks() {
        for (allowed in listOf(true, false)) {
            val state = PanelApplyState()
            val first = checkNotNull(state.begin())
            state.invalidate()
            assertEquals(Decision.IGNORE, state.complete(first, enabled = false, allowed = allowed))
            assertFalse(state.armed)
            val next = checkNotNull(state.begin())
            assertNotEquals(first, next)
            assertEquals(Decision.APPLY, state.complete(next, enabled = true, allowed = true))
        }
    }

    @Test
    fun fontChangeOrResumeWhileArmingReschedulesLatestGenerationOnce() {
        val state = PanelApplyState()
        val old = checkNotNull(state.begin())
        state.settingsChanged()
        assertNull(state.begin())
        assertEquals(Decision.RETRY, state.complete(old, enabled = true, allowed = false))
        val latest = checkNotNull(state.begin())
        assertEquals(Decision.APPLY, state.complete(latest, enabled = true, allowed = true))
        assertNull(state.begin())
        state.invalidate()
        val resumed = checkNotNull(state.begin())
        assertEquals(Decision.BLOCK, state.complete(resumed, enabled = true, allowed = false))
        assertFalse(state.armed)
    }

    @Test
    fun staleBlockedNotificationCannotReapplyProtectionAfterReset() {
        assertTrue(ConfigAccess.acceptsStatus(0L, 0L))
        assertFalse(ConfigAccess.acceptsStatus(0L, null))
        assertFalse(ConfigAccess.acceptsStatus(41L, 0L))
        assertFalse(ConfigAccess.acceptsStatus(42L, 41L))
        assertTrue(ConfigAccess.acceptsStatus(42L, 42L))
    }

    @Test
    fun queryAndCallAllowOnlyOwnAndHostUid() {
        assertTrue(ConfigAccess.allowed(1001, 1001) { error("自アプリの照会にホストは不要") })
        assertTrue(ConfigAccess.allowed(1002, 1001) { 1002 })
        assertFalse(ConfigAccess.allowed(1003, 1001) { 1002 })
        assertFalse(ConfigAccess.allowed(2000, 1001) { 1002 })
    }
}
