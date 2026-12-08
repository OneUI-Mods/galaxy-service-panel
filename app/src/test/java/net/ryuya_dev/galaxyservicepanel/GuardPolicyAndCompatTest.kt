package net.ryuya_dev.galaxyservicepanel

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import net.ryuya_dev.galaxyservicepanel.compat.DexKitConfig
import net.ryuya_dev.galaxyservicepanel.compat.DexKitNative
import net.ryuya_dev.galaxyservicepanel.compat.DexKitProvider
import org.junit.Assert.*
import org.junit.Test

/** ConfigProvider 自動解除・PhoneGuard 失敗計上・HookProfile/DexKit 互換性のユニットテスト。 */
class GuardPolicyAndCompatTest {
    @Test
    fun configProviderAutoReleasesBlockedStateOnModuleHostOrFingerprintUpdate() {
        assertFalse(
            GuardReleasePolicy.shouldAutoRelease(
                blocked = false,
                savedModuleVersion = 20,
                savedHostVersion = 36L,
                savedFingerprint = "fp-1",
                currentModuleVersion = 21,
                currentHostVersion = 37L,
                currentFingerprint = "fp-2",
            ),
        )
        assertFalse(
            GuardReleasePolicy.shouldAutoRelease(
                blocked = true,
                savedModuleVersion = 20,
                savedHostVersion = 36L,
                savedFingerprint = "fp-1",
                currentModuleVersion = 20,
                currentHostVersion = 36L,
                currentFingerprint = "fp-1",
            ),
        )
        // 旧バージョンで blocked=true のみ保存されていた（savedModuleVersion == 0）場合も更新時に自動解除される。
        assertTrue(
            GuardReleasePolicy.shouldAutoRelease(
                blocked = true,
                savedModuleVersion = 0,
                savedHostVersion = 0L,
                savedFingerprint = "",
                currentModuleVersion = 20,
                currentHostVersion = 36L,
                currentFingerprint = "fp-1",
            ),
        )
        // モジュール更新
        assertTrue(
            GuardReleasePolicy.shouldAutoRelease(
                blocked = true,
                savedModuleVersion = 20,
                savedHostVersion = 36L,
                savedFingerprint = "fp-1",
                currentModuleVersion = 21,
                currentHostVersion = 36L,
                currentFingerprint = "fp-1",
            ),
        )
        // ホスト更新
        assertTrue(
            GuardReleasePolicy.shouldAutoRelease(
                blocked = true,
                savedModuleVersion = 20,
                savedHostVersion = 36L,
                savedFingerprint = "fp-1",
                currentModuleVersion = 20,
                currentHostVersion = 37L,
                currentFingerprint = "fp-1",
            ),
        )
        // OS (Build.FINGERPRINT) 更新
        assertTrue(
            GuardReleasePolicy.shouldAutoRelease(
                blocked = true,
                savedModuleVersion = 20,
                savedHostVersion = 36L,
                savedFingerprint = "fp-1",
                currentModuleVersion = 20,
                currentHostVersion = 36L,
                currentFingerprint = "fp-2",
            ),
        )
    }

    @Test
    fun phoneGuardResetChecksFingerprintAndRuntimeFailuresUseCrashWindow() {
        assertFalse(PhoneGuard.shouldResetForUpdate(20, 36L, "fp-a", 20, 36L, "fp-a"))
        assertTrue(PhoneGuard.shouldResetForUpdate(20, 36L, "fp-a", 21, 36L, "fp-a"))
        assertTrue(PhoneGuard.shouldResetForUpdate(20, 36L, "fp-a", 20, 37L, "fp-a"))
        assertTrue(PhoneGuard.shouldResetForUpdate(20, 36L, "fp-a", 20, 36L, "fp-b"))

        // fail() 1 回・2 回ではブロックせず、120 秒以内に 3 回達したときのみブロックする。
        var times = mutableListOf<Long?>()
        times = PhoneGuard.recordFailureIntoWindow(times, 10_000L)
        assertFalse(CrashWindow.blocked(times))
        times = PhoneGuard.recordFailureIntoWindow(times, 10_000L)
        assertFalse(CrashWindow.blocked(times))
        times = PhoneGuard.recordFailureIntoWindow(times, 50_000L)
        assertTrue(CrashWindow.blocked(times))

        // 120 秒以上空けば失効しブロックされない。
        var spaced = mutableListOf<Long?>()
        spaced = PhoneGuard.recordFailureIntoWindow(spaced, 10_000L)
        spaced = PhoneGuard.recordFailureIntoWindow(spaced, 200_000L)
        spaced = PhoneGuard.recordFailureIntoWindow(spaced, 400_000L)
        assertFalse(CrashWindow.blocked(spaced))
        assertEquals(1, spaced.size)
    }

    @Test
    fun hookProfileAndDexKitConfigSupportSdk35Through38Plus() {
        assertNull(HookProfile.forSdk(34))
        assertEquals(HookProfile.ANDROID_15, HookProfile.forSdk(35))
        assertEquals(HookProfile.ANDROID_16, HookProfile.forSdk(36))
        assertEquals(HookProfile.ANDROID_17, HookProfile.forSdk(37))
        assertEquals(HookProfile("Android (API 38)", 38), HookProfile.forSdk(38))

        val known = DexKitConfig.KNOWN_VERSIONS["com.sec.android.RilServiceModeApp"]!!
        assertTrue(35L in known)
        assertTrue(36L in known)
        assertTrue(37L in known)

        assertNull(DexKitConfig.resolveProfileSdk("com.sec.android.RilServiceModeApp", 34))
        assertEquals(35, DexKitConfig.resolveProfileSdk("com.sec.android.RilServiceModeApp", 35))
        assertEquals(36, DexKitConfig.resolveProfileSdk("com.sec.android.RilServiceModeApp", 36))
        assertEquals(37, DexKitConfig.resolveProfileSdk("com.sec.android.RilServiceModeApp", 37))
        assertEquals(37, DexKitConfig.resolveProfileSdk("com.sec.android.RilServiceModeApp", 38))
        assertEquals(37, DexKitConfig.resolveProfileSdk("com.sec.android.RilServiceModeApp", 40))
    }

    @Test
    fun identityKeyAndNativeLoaderWorkAsExpected() {
        val key =
            DexKitProvider.buildIdentityKey(
                schema = 2,
                moduleVersion = 20L,
                profileHash = "hash",
                sdkInt = 36,
                fingerprint = "fp",
                packageName = "com.sec.android.RilServiceModeApp",
                hostVersionCode = 36L,
                lastUpdateTime = 987654321L,
                apkEntries = listOf("/system/app/ServiceMode.apk:10:20"),
            )
        val parts = key.split("|")
        assertEquals(9, parts.size)
        assertEquals("987654321", parts[7])
        assertEquals("/system/app/ServiceMode.apk:10:20", parts[8])

        val dir = Files.createTempDirectory("gsp-native-test").toFile()
        try {
            val nativeDir = File(dir, "lib").apply { mkdirs() }
            val extracted = File(nativeDir, "libdexkit.so").apply { writeBytes(byteArrayOf(1)) }
            val apk = File(dir, "module.apk")
            ZipOutputStream(FileOutputStream(apk)).use { zip ->
                val payload = byteArrayOf(2, 3)
                val stored = ZipEntry("lib/arm64-v8a/libdexkit.so").apply {
                    method = ZipEntry.STORED
                    size = payload.size.toLong()
                    compressedSize = payload.size.toLong()
                    crc = CRC32().apply { update(payload) }.value
                }
                zip.putNextEntry(stored)
                zip.write(payload)
                zip.closeEntry()
            }
            val candidates = DexKitNative.resolveCandidates(nativeDir, apk, arrayOf("arm64-v8a"))
            assertEquals(
                listOf(
                    DexKitNative.LoadCandidate.AbsolutePath(extracted.absolutePath),
                    DexKitNative.LoadCandidate.AbsolutePath("${apk.absolutePath}!/lib/arm64-v8a/libdexkit.so"),
                    DexKitNative.LoadCandidate.LibraryName("dexkit"),
                ),
                candidates,
            )
        } finally {
            dir.deleteRecursively()
        }
    }
}
