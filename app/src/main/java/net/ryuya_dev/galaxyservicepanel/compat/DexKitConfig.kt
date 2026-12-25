package net.ryuya_dev.galaxyservicepanel.compat

internal object DexKitConfig {
    const val SCHEMA = 2
    const val MODULE_ID = "net.ryuya_dev.galaxyservicepanel"
    val MODULE_VERSION
        get() = net.ryuya_dev.galaxyservicepanel.BuildConfig.VERSION_CODE

    const val PROFILE_HASH = "47ef295f60b3a7b7ebb039a8bf49ddec47deab4a37df8d82c5080a7dfe2a110f"
    val FEATURE_PREFIXES = setOf<String>()
    val TARGETS = setOf("com.sec.android.RilServiceModeApp")
    val HOSTS = setOf("com.sec.android.RilServiceModeApp")
    val CLASSES_BY_TARGET =
        mapOf(
            "com.sec.android.RilServiceModeApp" to
                listOf("com.sec.android.RilServiceModeApp.ServiceModeApp")
        )

    /** 表示層のフックに必要なクラスと全ライフサイクルメソッドを照合する。 */
    fun resolved(pkg: String, bindings: Map<String, String?>): Boolean {
        val classes = CLASSES_BY_TARGET[pkg] ?: return false
        return classes.isNotEmpty() && classes.all { owner ->
            !bindings["C:$owner"].isNullOrBlank() &&
                !bindings["M:$owner#onCreate(android.os.Bundle)"].isNullOrBlank() &&
                !bindings["M:$owner#onResume()"].isNullOrBlank() &&
                !bindings["M:$owner#onPause()"].isNullOrBlank() &&
                !bindings["M:$owner#onDestroy()"].isNullOrBlank()
        } && bindings.values.none { it.isNullOrBlank() }
    }

    const val MIN_SUPPORTED_SDK = 35
    val KNOWN_VERSIONS = mapOf("com.sec.android.RilServiceModeApp" to setOf(35L, 36L, 37L))
    val PROFILE_PACKAGES =
        mapOf(
            35 to setOf("com.sec.android.RilServiceModeApp"),
            36 to setOf("com.sec.android.RilServiceModeApp"),
            37 to setOf("com.sec.android.RilServiceModeApp"),
        )

    /**
     * 実行中の API レベルに対応する探索プロファイルの SDK 番号を返す。
     *
     * SDK 38+ でもハードコード除外せず最寄りプロファイル（37）を用いて
     * クラス・メソッド契約を DexKit で検証する。
     */
    fun resolveProfileSdk(pkg: String, sdkInt: Int): Int? {
        if (sdkInt < MIN_SUPPORTED_SDK) return null
        val available =
            PROFILE_PACKAGES.entries
                .filter { (_, packages) -> pkg in packages }
                .map { it.key }
        if (available.isEmpty()) return null
        if (sdkInt in available) return sdkInt
        return available.minWithOrNull(
            compareBy<Int> { kotlin.math.abs(it - sdkInt) }.thenByDescending { it },
        )
    }

    /** 指定パッケージに対して対象 SDK で探索すべきプロファイルが存在するか判定する。 */
    fun hasTargetProfile(pkg: String, sdkInt: Int): Boolean = resolveProfileSdk(pkg, sdkInt) != null
}
