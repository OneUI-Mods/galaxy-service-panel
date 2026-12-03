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
    val KNOWN_VERSIONS = mapOf("com.sec.android.RilServiceModeApp" to setOf(35L, 37L))
    val PROFILE_PACKAGES =
        mapOf(
            35 to setOf("com.sec.android.RilServiceModeApp"),
            36 to setOf("com.sec.android.RilServiceModeApp"),
            37 to setOf("com.sec.android.RilServiceModeApp"),
        )
}
