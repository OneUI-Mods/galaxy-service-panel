package net.ryuya_dev.galaxyservicepanel.compat

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import net.ryuya_dev.galaxyservicepanel.BackgroundExecutors

/** キャッシュの読み書きと消去を同じ直列ワーカーに投入する。 */
internal class DiscoveryCache(
    private val worker: Executor,
    private val onFailure: (Throwable) -> Unit,
    private val notifyReady: () -> Unit,
) {
    private data class Key(val epoch: Long, val pkg: String, val generation: String)
    private data class Entry(val key: Key, val result: GenerationStore.Result)

    private val results = ConcurrentHashMap<String, Entry>()
    private val pending = ConcurrentHashMap.newKeySet<Key>()
    @Volatile var epoch = 0L
        private set

    fun lookup(pkg: String, generation: String): GenerationStore.Result? =
        results[pkg]?.takeIf { it.key == Key(epoch, pkg, generation) }?.result

    fun completed() = results.filterValues { it.key.epoch == epoch }.mapValues { it.value.result }
    fun preparing() = pending.any { it.epoch == epoch }

    @Synchronized
    fun request(
        pkg: String,
        generation: String,
        expectedEpoch: Long = epoch,
        load: () -> GenerationStore.Result,
    ) {
        // APK 情報の照会中にリセットされた場合も、古い探索を新世代の後ろに積まない。
        if (expectedEpoch != epoch) return
        val key = Key(epoch, pkg, generation)
        if (results[pkg]?.key == key || !pending.add(key)) return
        try {
            worker.execute {
                try {
                    BackgroundExecutors.recover(onFailure) {
                        if (key.epoch != epoch) return@recover
                        val result = load()
                        if (result.transient || key.epoch != epoch) return@recover
                        results[pkg] = Entry(key, result)
                        notifyReady()
                    }
                } finally {
                    pending.remove(key)
                }
            }
        } catch (error: Throwable) {
            pending.remove(key)
            throw error
        }
    }

    @Synchronized
    fun reset(clearFiles: () -> Unit, refresh: () -> Unit) {
        // 即座に旧世代を参照対象から外し、実際の消去は先行探索の終了後に行う。
        val next = ++epoch
        worker.execute {
            if (epoch != next) return@execute
            results.clear()
            BackgroundExecutors.recover(onFailure, clearFiles)
            BackgroundExecutors.recover(onFailure, notifyReady)
            BackgroundExecutors.recover(onFailure, refresh)
        }
    }
}
