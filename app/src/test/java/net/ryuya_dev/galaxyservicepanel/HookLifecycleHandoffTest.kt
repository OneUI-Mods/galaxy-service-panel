package net.ryuya_dev.galaxyservicepanel

import dev.ryuya.xposedkit.CancelHandle
import dev.ryuya.xposedkit.HotReloadGate
import net.ryuya_dev.galaxyservicepanel.startup.FirstUnlockGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HookLifecycleHandoffTest {
    private val context = Any()
    private val loader = object : ClassLoader() {}
    private val processName = "com.android.phone"
    private val expected = listOf(context, loader, processName)
    private val gate = HotReloadGate()
    private var cancellations = 0
    private var panelRetirements = 0
    private var saved: Array<out Any>? = null
    private lateinit var notifyUnlock: () -> Unit
    private val firstUnlock = FirstUnlockGate(
        isUnlocked = { false },
        subscribe = { _, callback ->
            notifyUnlock = callback
            CancelHandle { cancellations++ }
        },
        onError = { throw it },
    )
    private val lifecycle = HookLifecycleHandoff<Any>(gate, firstUnlock)

    private fun handOff(canRetire: () -> Boolean = { error("パネルは未起動です") }): Boolean =
        lifecycle.handOff(
            processName = { processName },
            save = { saved = it },
            canRetirePanel = canRetire,
            retirePanel = { panelRetirements++ },
        )

    @Test
    fun directBootHandoffRetainsTargetAndCancelsUnlock() {
        var preparations = 0
        gate.track()
        val target = lifecycle.begin(context, loader, processName)
        firstUnlock.run(null) { preparations++ }

        assertTrue(handOff())
        assertSame(target, saved)
        assertEquals(expected, saved?.toList())
        assertNull(lifecycle.pendingTarget)
        assertTrue(gate.isRetired)
        assertEquals(1, cancellations)
        notifyUnlock()
        assertEquals(0, preparations)
        assertEquals(0, panelRetirements)
    }

    @Test
    fun repeatedHandoffDuringSymbolAndGuardWaitsPreservesThePhoneProcess() {
        var detached = 0
        gate.track()
        gate.addRetireAction { detached++ }
        val target = lifecycle.begin(context, loader, processName)
        assertTrue(handOff())
        assertSame(target, saved)
        assertEquals(1, detached)

        val nextGate = HotReloadGate()
        val nextUnlock = FirstUnlockGate({ true }, { _, _ -> error("解除済みです") }, { throw it })
        val next = HookLifecycleHandoff<Any>(nextGate, nextUnlock)
        nextGate.track()
        nextGate.addRetireAction { detached++ }
        val previous = checkNotNull(saved)
        next.begin(previous[0], previous[1] as ClassLoader, previous[2] as String)
        saved = null
        assertTrue(
            next.handOff(
                processName = { processName },
                save = { saved = it },
                canRetirePanel = { error("保護停止中です") },
                retirePanel = { panelRetirements++ },
            ),
        )
        assertEquals(expected, saved?.toList())
        assertEquals(2, detached)
        assertEquals(0, panelRetirements)
    }

    @Test
    fun onlyUnstartedHostSavesIdleState() {
        assertTrue(handOff())
        assertEquals(listOf("IDLE"), saved?.toList())
        assertTrue(gate.isRetired)
        assertEquals(0, panelRetirements)
    }

    @Test
    fun busyPanelRefusesHandoffAndRetainsItsHostForTheNextRequest() {
        gate.track()
        lifecycle.begin(context, loader, processName)
        lifecycle.installed(context, loader)
        assertNull(lifecycle.pendingTarget)
        assertFalse(handOff { false })
        assertNull(saved)
        assertFalse(gate.isRetired)
        assertEquals(0, panelRetirements)

        assertTrue(handOff { true })
        assertEquals(expected, saved?.toList())
        assertTrue(gate.isRetired)
        assertEquals(1, panelRetirements)
    }

    @Test
    fun activeHookPreventsRetirementEvenWhenThePanelIsIdle() {
        gate.track()
        lifecycle.installed(context, loader)
        gate.runOrBypass(bypass = { error("稼働中です") }) {
            assertFalse(handOff { true })
        }
        assertNull(saved)
        assertEquals(0, panelRetirements)
        assertTrue(handOff { true })
        assertEquals(expected, saved?.toList())
        assertEquals(1, panelRetirements)
    }

    @Test
    fun failedSaveLeavesPendingUnlockIntact() {
        gate.track()
        val target = lifecycle.begin(context, loader, processName)
        firstUnlock.run(null) {}
        assertThrows(IllegalStateException::class.java) {
            lifecycle.handOff(
                processName = { processName },
                save = { error("保存失敗") },
                canRetirePanel = { true },
                retirePanel = { panelRetirements++ },
            )
        }
        assertFalse(gate.isRetired)
        assertSame(target, lifecycle.pendingTarget)
        assertEquals(0, cancellations)
        assertTrue(handOff())
        assertEquals(1, cancellations)
    }

    @Test
    fun reloadBeforeApplicationAttachKeepsBootstrapAlive() {
        gate.track()
        lifecycle.awaitingAttach()
        assertFalse(handOff())
        assertFalse(gate.isRetired)
        assertNull(saved)
        val target = lifecycle.begin(context, loader, processName)
        assertTrue(handOff())
        assertSame(target, saved)
    }
}
