package net.ryuya_dev.galaxyservicepanel.startup

import dev.ryuya.xposedkit.CancelHandle
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstUnlockGateTest {
    @Test
    fun unlockedStartupIsSynchronousUntilCancelled() {
        var calls = 0
        val gate = FirstUnlockGate(
            isUnlocked = { true },
            subscribe = { _, _ -> error("登録は不要です") },
            onError = { throw it },
        )
        gate.run(null) { calls++ }
        assertEquals(1, calls)
        gate.cancel()
        gate.run(null) { calls++ }
        assertEquals(1, calls)
    }

    @Test
    fun cancellationFromAnotherThreadCanFinishWhileReadyRuns() {
        val worker = Executors.newSingleThreadExecutor()
        fun checkDelivery(unlocked: Boolean, notifyDuringRegistration: Boolean = false) {
            var calls = 0
            var notifyUnlock: (() -> Unit)? = null
            val gate = FirstUnlockGate(
                isUnlocked = { unlocked },
                subscribe = { _, callback ->
                    notifyUnlock = callback
                    if (notifyDuringRegistration) callback()
                    CancelHandle.NO_OP
                },
                onError = { throw it },
            )
            gate.run(null) {
                calls++
                worker.submit { gate.cancel() }.get(5, TimeUnit.SECONDS)
            }
            notifyUnlock?.invoke()
            notifyUnlock?.invoke()
            assertEquals(1, calls)
        }
        try {
            checkDelivery(unlocked = true)
            checkDelivery(unlocked = false, notifyDuringRegistration = true)
            checkDelivery(unlocked = false)
        } finally {
            worker.shutdownNow()
        }
    }

    @Test
    fun repeatedRequestsShareOneReceiverAndCancellationIsFinal() {
        var registrations = 0
        var cancellations = 0
        var calls = 0
        lateinit var notifyUnlock: () -> Unit
        val gate = FirstUnlockGate(
            isUnlocked = { false },
            subscribe = { _, callback ->
                registrations++
                notifyUnlock = callback
                CancelHandle { cancellations++ }
            },
            onError = { throw it },
        )
        repeat(2) { gate.run(null) { calls++ } }
        gate.cancel()
        gate.cancel()
        notifyUnlock()
        gate.run(null) { calls++ }
        assertEquals(1, registrations)
        assertEquals(1, cancellations)
        assertEquals(0, calls)
    }

    @Test
    fun synchronousUnlockDuringRegistrationIsDeliveredOnce() {
        var calls = 0
        val gate = FirstUnlockGate(
            isUnlocked = { false },
            subscribe = { _, callback ->
                callback()
                callback()
                CancelHandle.NO_OP
            },
            onError = { throw it },
        )
        gate.run(null) { calls++ }
        assertEquals(1, calls)
    }

    @Test
    fun cancellationDuringRegistrationReleasesTheReturnedHandleImmediately() {
        val registering = CountDownLatch(1)
        val release = CountDownLatch(1)
        val worker = Executors.newSingleThreadExecutor()
        var cancellations = 0
        var calls = 0
        lateinit var notifyUnlock: () -> Unit
        val gate = FirstUnlockGate(
            isUnlocked = { false },
            subscribe = { _, callback ->
                notifyUnlock = callback
                callback()
                registering.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                callback()
                CancelHandle { cancellations++ }
            },
            onError = { throw it },
        )
        try {
            val registration = worker.submit { gate.run(null) { calls++ } }
            assertTrue(registering.await(5, TimeUnit.SECONDS))
            gate.cancel()
            release.countDown()
            registration.get(5, TimeUnit.SECONDS)
            assertEquals(1, cancellations)
            notifyUnlock()
            gate.cancel()
            assertEquals(1, cancellations)
            assertEquals(0, calls)
        } finally {
            release.countDown()
            worker.shutdownNow()
        }
    }

    @Test
    fun deferredFailureIsReportedOnceWithoutEscapingTheCallback() {
        val failure = LinkageError("初期化失敗")
        val errors = mutableListOf<Throwable>()
        lateinit var notifyUnlock: () -> Unit
        val gate = FirstUnlockGate(
            isUnlocked = { false },
            subscribe = { _, callback ->
                notifyUnlock = callback
                CancelHandle.NO_OP
            },
            onError = { errors.add(it) },
        )
        gate.run(null) { throw failure }
        notifyUnlock()
        notifyUnlock()
        assertSame(failure, errors.single())
    }
}
