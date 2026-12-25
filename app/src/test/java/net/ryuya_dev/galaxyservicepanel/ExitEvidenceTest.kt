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
    fun javaCrashUsesForegroundAndIntervalEvenWithMissingOrStaleAnrTrace() {
        val evidence = ExitEvidence(42, "com.android.phone", 2000, ExitEvidence.Reason.CRASH, 0, 100)
        for (trace in listOf(null, "", "ANR in com.android.phone", "at com.android.internal.telephony.RIL",
                "ANR in RilServiceModeApp\n at net.ryuya_dev.galaxyservicepanel.PanelView.update")) {
            val foreground = evidence.copy(trace = trace)
            assertTrue(foreground.countable(42, 1000, 3000))
            assertFalse(foreground.copy(importance = 300).countable(42, 1000, 3000))
            assertFalse(foreground.countable(42, 2001, 3000))
            assertFalse(foreground.countable(43, 1000, 3000))
        }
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
