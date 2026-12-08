package net.ryuya_dev.galaxyservicepanel

import android.os.Build
import kotlin.jvm.JvmField
import kotlin.jvm.JvmRecord
import kotlin.jvm.JvmStatic

/**
 * 実行中の Android API レベルに応じたサービスモード向けプロファイル。
 *
 * SDK 35 以上を対象とし、SDK 38+ でもハードコード除外せず最寄りプロファイルと
 * 実行時契約照合（`ListView` / `String ArrayAdapter` および DexKit 検証）で動作可否を判断する。
 */
@JvmRecord
data class HookProfile(val name: String?, val sdk: Int) {

    companion object {
        const val MIN_SUPPORTED_SDK: Int = 35
        @JvmField val ANDROID_15: HookProfile = HookProfile("Android 15", 35)
        @JvmField val ANDROID_16: HookProfile = HookProfile("Android 16", 36)
        @JvmField val ANDROID_17: HookProfile = HookProfile("Android 17", 37)

        /** 指定 API レベルに対応するプロファイルを返す純粋関数。 */
        @JvmStatic
        fun forSdk(sdkInt: Int): HookProfile? {
            if (sdkInt < MIN_SUPPORTED_SDK) return null
            return when (sdkInt) {
                35 -> ANDROID_15
                36 -> ANDROID_16
                37 -> ANDROID_17
                else -> HookProfile("Android (API $sdkInt)", sdkInt)
            }
        }

        /** 現在実行中の端末 API レベルに対応するプロファイルを返す。 */
        @JvmStatic
        fun current(): HookProfile? = forSdk(Build.VERSION.SDK_INT)
    }

    override fun toString(): String = "HookProfile[name=$name, sdk=$sdk]"
}
