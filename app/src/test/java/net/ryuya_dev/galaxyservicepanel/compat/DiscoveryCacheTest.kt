package net.ryuya_dev.galaxyservicepanel.compat

import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import net.ryuya_dev.galaxyservicepanel.BackgroundExecutors
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiscoveryCacheTest {
    @get:Rule val temp = TemporaryFolder()
    private val ready = GenerationStore.Result("ready", mapOf("C:a" to "resolved"))
    private val failures = mutableListOf<Throwable>()
    private val direct = Executor { it.run() }

    @Test
    fun transientErrorsAndThrownWorkerFailuresNeverCompleteDiscovery() {
        var notifications = 0
        val cache = DiscoveryCache(direct, { failures.add(it) }) { notifications++ }
        val store = GenerationStore(temp.root)
        for (failure in listOf(IOException(), UnsatisfiedLinkError())) {
            cache.request("pkg", "key") { throw failure }
            assertFalse(cache.preparing())
            assertNull(cache.lookup("pkg", "key"))
            cache.request("pkg", "key") { store.readOrExplore("key") { throw failure } }
            assertNull(store.readExisting("key"))
            assertNull(cache.lookup("pkg", "key"))
            assertFalse(cache.preparing())
        }
        assertEquals(2, failures.size)
        assertEquals(0, notifications)
        cache.request("pkg", "key") { store.readOrExplore("key") { ready.bindings } }
        assertEquals(ready, cache.lookup("pkg", "key"))
        assertEquals(1, notifications)
    }

    @Test
    fun directoryAndFinalSaveFailureAllowFreshExploration() {
        val invalid = temp.newFile("unavailable")
        assertEquals("io-unavailable", GenerationStore(invalid).readOrExplore("key") { error("実行不可") }.state)
        val store = GenerationStore(temp.root)
        val pending = File(temp.root, GenerationStore.digest("key") + ".bin.tmp")
        repeat(GenerationStore.MAX_RETRY_ATTEMPTS + 1) {
            val failed = store.readOrExplore("key") {
                check(pending.mkdir())
                ready.bindings
            }
            assertEquals("io-unavailable", failed.state)
            assertNull(store.readExisting("key"))
            check(pending.delete())
        }
        assertEquals(ready, store.readOrExplore("key") { ready.bindings })
    }

    @Test
    fun notificationFailureAlwaysReleasesPendingAndKeepsSuccessfulResult() {
        val cache = DiscoveryCache(direct, { failures.add(it) }) { throw IOException() }
        cache.request("pkg", "key") { ready }
        assertFalse(cache.preparing())
        assertEquals(ready, cache.lookup("pkg", "key"))
        assertEquals(1, failures.size)
        assertThrows(OutOfMemoryError::class.java) {
            cache.request("pkg", "fatal") { throw OutOfMemoryError() }
        }
        assertFalse(cache.preparing())
    }

    @Test
    fun resetDuringDiscoverySuppressesOldResultAndClearsBeforeRetry() {
        val worker = BackgroundExecutors.serial("DiscoveryResetTest")
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val events = mutableListOf<String>()
        val cache = DiscoveryCache(worker, { failures.add(it) }) { events += "notify" }
        try {
            cache.request("pkg", "key") {
                started.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                events += "old"
                GenerationStore.Result("failed")
            }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            assertFalse(worker.canRetire())
            assertFalse(worker.whileIdle { error("実行中のワーカーを停止しました") })
            cache.reset({ events += "clear" }, {})
            cache.request("pkg", "key") {
                events += "new"
                ready
            }
            assertNull(cache.lookup("pkg", "key"))
            release.countDown()
            worker.shutdown()
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS))
            assertTrue(worker.canRetire())
            assertTrue(failures.isEmpty())
            assertEquals(listOf("old", "clear", "notify", "new", "notify"), events)
            assertEquals(ready, cache.lookup("pkg", "key"))
        } finally {
            release.countDown()
            worker.shutdownNow()
        }
    }

    @Test
    fun allActivitySymbolsAreRequiredEvenIfTheRemainingValuesAreNonNull() {
        val pkg = DexKitConfig.TARGETS.single()
        val owner = "$pkg.ServiceModeApp"
        val bindings = mapOf(
            "C:$owner" to owner,
            "M:$owner#onCreate(android.os.Bundle)" to "onCreate",
            "M:$owner#onResume()" to "onResume",
            "M:$owner#onPause()" to "onPause",
            "M:$owner#onDestroy()" to "onDestroy",
        )
        assertTrue(DexKitConfig.resolved(pkg, bindings))
        assertFalse(DexKitConfig.resolved(pkg, emptyMap()))
        for (key in bindings.keys) {
            assertFalse(DexKitConfig.resolved(pkg, bindings - key))
            assertFalse(DexKitConfig.resolved(pkg, bindings + (key to null)))
        }
    }

    @Test
    fun identityLookupStartedBeforeResetCannotReplaceTheNewEntry() {
        val cache = DiscoveryCache(direct, { throw it }) {}
        val started = cache.epoch
        cache.request("pkg", "before", started) { GenerationStore.Result("failed") }
        cache.reset({}, {})
        assertNull(cache.lookup("pkg", "before"))
        cache.request("pkg", "after") { ready }
        cache.request("pkg", "before", started) { error("リセット前の照会が再投入されました") }
        assertEquals(ready, cache.lookup("pkg", "after"))
        assertFalse(cache.preparing())
    }

    @Test
    fun readFailureIsNotStoredAsCorruption() {
        val cacheFile = File(temp.root, GenerationStore.digest("key") + ".bin")
        check(cacheFile.mkdir())
        val store = GenerationStore(temp.root)
        assertEquals("io-unavailable", store.readOrExplore("key") { error("読み出し中です") }.state)
        assertNull(store.readExisting("key"))
        check(cacheFile.delete())
        assertEquals(ready, store.readOrExplore("key") { ready.bindings })
    }
}
