package net.ryuya_dev.galaxyservicepanel

/** 設定照会とは独立して、監視開始時の世代と画面に適用できる世代を照合する。 */
internal class PanelApplyState {
    enum class Decision { IGNORE, RETRY, BLOCK, APPLY }

    private var applyGeneration = 0L
    private var arming = false
    var armed = false
        private set

    fun invalidate() {
        applyGeneration++
        armed = false
    }

    fun settingsChanged() {
        if (arming) invalidate()
    }

    fun begin(): Long? {
        if (armed || arming) return null
        arming = true
        return applyGeneration
    }

    fun complete(generation: Long, enabled: Boolean, allowed: Boolean): Decision {
        arming = false
        if (!enabled) return Decision.IGNORE
        if (generation != applyGeneration) return Decision.RETRY
        if (!allowed) return Decision.BLOCK
        armed = true
        return Decision.APPLY
    }
}
