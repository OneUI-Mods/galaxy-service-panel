package net.ryuya_dev.galaxyservicepanel

import org.junit.Assert.*
import org.junit.Test

class ExitEvidenceTest {
    @Test
    fun requiresCorrectPidProcessAndArmedInterval() {
        assertTrue(
            ExitEvidence(42, "com.android.phone", 2000, ExitEvidence.Reason.CRASH, 0)
                .countable(42, 1000, 3000, "com.android.phone")
        )
        assertFalse(
            ExitEvidence(43, "com.android.phone", 2000, ExitEvidence.Reason.CRASH, 0)
                .countable(42, 1000, 3000, "com.android.phone")
        )
        assertFalse(
            ExitEvidence(42, "another.phone", 2000, ExitEvidence.Reason.CRASH, 0)
                .countable(42, 1000, 3000, "com.android.phone")
        )
        // ハードコードせず、実際に動作しているプロセス名と一致する場合に計上する。
        assertTrue(
            ExitEvidence(42, "com.sec.android.RilServiceModeApp", 2000, ExitEvidence.Reason.CRASH, 0)
                .countable(42, 1000, 3000, "com.sec.android.RilServiceModeApp")
        )
        assertFalse(
            ExitEvidence(42, "com.android.phone", 900, ExitEvidence.Reason.CRASH, 0)
                .countable(42, 1000, 3000, "com.android.phone")
        )
        assertFalse(
            ExitEvidence(42, "com.android.phone", 4000, ExitEvidence.Reason.CRASH, 0)
                .countable(42, 1000, 3000, "com.android.phone")
        )
    }

    @Test
    fun normalUnknownTermAndKillNeverCount() {
        assertFalse(
            ExitEvidence(42, "com.android.phone", 2000, ExitEvidence.Reason.OTHER, 0)
                .countable(42, 1000, 3000)
        )
        for (signal in intArrayOf(0, 9, 15)) assertFalse(
            ExitEvidence(42, "com.android.phone", 2000, ExitEvidence.Reason.SIGNAL, signal)
                .countable(42, 1000, 3000)
        )
    }

    @Test
    fun fatalNativeSignalsCountOnlyInForeground() {
        for (signal in intArrayOf(6, 7, 11)) {
            assertTrue(
                ExitEvidence(42, "com.android.phone", 2000, ExitEvidence.Reason.SIGNAL, signal, 100)
                    .countable(42, 1000, 3000)
            )
            assertFalse(
                ExitEvidence(42, "com.android.phone", 2000, ExitEvidence.Reason.SIGNAL, signal, 300)
                    .countable(42, 1000, 3000)
            )
        }
        assertTrue(
            ExitEvidence(42, "com.android.phone", 2000, ExitEvidence.Reason.NATIVE_CRASH, 11, 100)
                .countable(42, 1000, 3000)
        )
        assertFalse(
            ExitEvidence(42, "com.android.phone", 2000, ExitEvidence.Reason.NATIVE_CRASH, 11, 300)
                .countable(42, 1000, 3000)
        )
    }

    @Test
    fun unrelatedTelephonyJavaCrashTraceIsExcludedWhileRelevantTraceCounts() {
        val unrelatedTrace =
            """
            java.lang.NullPointerException: Attempt to invoke virtual method
                at com.android.internal.telephony.RIL.processResponse(RIL.java:420)
                at com.android.internal.telephony.ServiceStateTracker.handleMessage(ServiceStateTracker.java:812)
            """.trimIndent()
        assertFalse(
            ExitEvidence(
                pid = 42,
                process = "com.android.phone",
                timestamp = 2000,
                reason = ExitEvidence.Reason.CRASH,
                signal = 0,
                importance = 100,
                trace = unrelatedTrace,
            ).countable(42, 1000, 3000, "com.android.phone")
        )

        val moduleTrace =
            """
            java.lang.IllegalStateException: Panel render failed
                at net.ryuya_dev.galaxyservicepanel.PanelView.update(PanelView.kt:120)
            """.trimIndent()
        assertTrue(
            ExitEvidence(
                pid = 42,
                process = "com.android.phone",
                timestamp = 2000,
                reason = ExitEvidence.Reason.CRASH,
                signal = 0,
                importance = 100,
                trace = moduleTrace,
            ).countable(42, 1000, 3000, "com.android.phone")
        )

        val serviceModeTrace =
            """
            java.lang.RuntimeException: Unable to start activity
                at com.sec.android.RilServiceModeApp.ServiceModeApp.onCreate(ServiceModeApp.java:88)
            """.trimIndent()
        assertTrue(
            ExitEvidence(
                pid = 42,
                process = "com.android.phone",
                timestamp = 2000,
                reason = ExitEvidence.Reason.CRASH,
                signal = 0,
                importance = 100,
                trace = serviceModeTrace,
            ).countable(42, 1000, 3000, "com.android.phone")
        )
    }

    @Test
    fun backgroundAnrIsExcludedWhileForegroundAnrCounts() {
        assertFalse(
            ExitEvidence(
                42,
                "com.android.phone",
                2000,
                ExitEvidence.Reason.ANR,
                0,
                125,
                "bg anr: Broadcast of Intent",
            ).countable(42, 1000, 3000)
        )
        assertFalse(
            ExitEvidence(
                42,
                "com.android.phone",
                2000,
                ExitEvidence.Reason.ANR,
                0,
                230,
                "Broadcast of Intent",
            ).countable(42, 1000, 3000)
        )
        assertTrue(
            ExitEvidence(
                42,
                "com.android.phone",
                2000,
                ExitEvidence.Reason.ANR,
                0,
                100,
                "Input dispatching timed out",
            ).countable(42, 1000, 3000)
        )
    }
}
