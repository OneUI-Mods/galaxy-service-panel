package net.ryuya_dev.galaxyservicepanel

import dev.ryuya.xposedkit.CrashGuardPolicy
import dev.ryuya.xposedkit.CrashGuardStorage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ServicePanelCrashGuardTest {
    @get:Rule val temp = TemporaryFolder()

    private val guard = ServicePanelCrashGuard
    private val file get() = File(temp.root, guard.FILE_NAME)
    private val version = 1
    private val signature = "host-a"
    private val coordinator = GuardedInstallCoordinator()
    private val blockedReports = mutableListOf<Long>()
    private val healthyEpochs = mutableListOf<Long>()

    private fun attempt(nonce: Long, install: () -> Boolean): Boolean =
        coordinator.attempt(
            resetEpoch = nonce,
            beginAttempt = { guard.beginAttempt(file, version, signature, it, nowMs = 2_000L) },
            install = install,
            isBlocked = { guard.isBlocked(file, version, signature, it, nowMs = 2_000L) },
            markHealthy = {
                healthyEpochs.add(it)
                guard.markHealthy(file, version, signature, it)
            },
            onBlocked = { assertTrue(guard.isBlocked(file, version, signature, nonce, nowMs = 2_000L)) },
            reportBlocked = { blockedReports.add(nonce) },
        )

    private fun recordThreeAttempts() {
        repeat(3) { index ->
            assertTrue(guard.beginAttempt(file, version, signature, nowMs = 1_000L + index))
        }
    }

    private fun blockRegistration() {
        recordThreeAttempts()
        assertTrue(guard.isBlocked(file, version, signature, nowMs = 2_000L))
    }

    @Test
    fun fourthUnfinishedAttemptIsBlocked() {
        recordThreeAttempts()
        assertFalse(guard.beginAttempt(file, version, signature, nowMs = 2_000L))
        assertTrue(guard.isBlocked(file, version, signature, nowMs = 2_000L))
        val later = 2_000L + CrashGuardPolicy.DEFAULT_STRIKE_WINDOW_MS
        assertTrue(guard.isBlocked(file, version, signature, nowMs = later))
    }

    @Test
    fun fourthAttemptReportsOnceAndManualResetRestoresRegistration() {
        val nonce = 41L
        repeat(3) { index ->
            assertTrue(guard.beginAttempt(file, version, signature, nonce, nowMs = 1_000L + index))
        }
        assertFalse(attempt(nonce) { error("停止中に登録されました") })
        assertEquals(listOf(nonce), blockedReports)
        assertFalse(attempt(nonce) { error("同じ世代で停止が解除されました") })
        assertEquals(listOf(nonce), blockedReports)
        assertTrue(healthyEpochs.isEmpty())

        val nextNonce = 42L
        assertTrue(attempt(nextNonce) { true })
        assertEquals(listOf(nextNonce), healthyEpochs)
        val saved = CrashGuardStorage.read(file)
        assertEquals(nextNonce, saved.resetEpoch)
        assertEquals(0, saved.strikes)
        assertFalse(saved.disabled)
        assertEquals(listOf(nonce), blockedReports)
    }

    @Test
    fun failedThirdInstallationReportsImmediatelyAndOnlyOncePerBlock() {
        repeat(2) { assertFalse(attempt(0L) { false }) }
        assertTrue(blockedReports.isEmpty())
        assertFalse(attempt(0L) { false })
        assertEquals(listOf(0L), blockedReports)
        assertFalse(attempt(0L) { error("停止中に登録されました") })
        assertEquals(listOf(0L), blockedReports)
        assertTrue(healthyEpochs.isEmpty())

        assertTrue(attempt(55L) { true })
        repeat(3) { assertFalse(attempt(55L) { false }) }
        assertEquals(listOf(0L, 55L), blockedReports)
    }

    @Test
    fun healthyRegistrationClearsAllStrikes() {
        recordThreeAttempts()
        guard.markHealthy(file, version, signature)
        repeat(5) { index ->
            val now = 2_000L + index
            assertFalse(guard.isBlocked(file, version, signature, nowMs = now))
            assertTrue(guard.beginAttempt(file, version, signature, nowMs = now))
            guard.markHealthy(file, version, signature)
        }
    }

    @Test
    fun moduleUpdateUnblocksRegistration() {
        blockRegistration()
        assertTrue(guard.beginAttempt(file, version + 1, signature, nowMs = 3_000L))
        assertFalse(guard.isBlocked(file, version + 1, signature, nowMs = 3_000L))
    }

    @Test
    fun hostSignatureChangeUnblocksRegistration() {
        blockRegistration()
        assertTrue(guard.beginAttempt(file, version, "host-b", nowMs = 3_000L))
        assertFalse(guard.isBlocked(file, version, "host-b", nowMs = 3_000L))
    }

    @Test
    fun newResetEpochUnblocksRegistration() {
        blockRegistration()
        assertTrue(guard.beginAttempt(file, version, signature, resetEpoch = 1L, nowMs = 3_000L))
        assertFalse(guard.isBlocked(file, version, signature, nowMs = 3_000L))
    }

    @Test
    fun syncingSameResetEpochDoesNotClearANewBlock() {
        assertTrue(guard.syncResetEpoch(file, version, signature, resetEpoch = 1L))
        blockRegistration()
        assertFalse(guard.syncResetEpoch(file, version, signature, resetEpoch = 1L))
        assertTrue(guard.isBlocked(file, version, signature, nowMs = 3_000L))
        assertTrue(guard.syncResetEpoch(file, version, signature, resetEpoch = 2L))
        assertFalse(guard.isBlocked(file, version, signature, nowMs = 3_000L))
    }

    @Test
    fun unfinishedAttemptsExpireFromTheStartOfTheWindow() {
        val start = 1_000L
        val end = start + CrashGuardPolicy.DEFAULT_STRIKE_WINDOW_MS
        assertTrue(guard.beginAttempt(file, version, signature, nowMs = start))
        assertTrue(guard.beginAttempt(file, version, signature, nowMs = end))

        // 直前の試行から 1 ミリ秒でも、最初の試行から 10 分を超えれば再び 3 回まで許可される。
        repeat(3) { index ->
            assertTrue(guard.beginAttempt(file, version, signature, nowMs = end + 1L + index))
        }
        assertFalse(guard.beginAttempt(file, version, signature, nowMs = end + 4L))
    }

    @Test
    fun writeFailureDoesNotPreventRegistration() {
        val invalidPath = File(temp.newFile(), guard.FILE_NAME)
        assertTrue(guard.beginAttempt(invalidPath, version, signature, nowMs = 1_000L))
    }
}
