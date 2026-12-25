# ==============================================================================
# galaxy-service-panel R8 Full Mode 最適化ルール
# ==============================================================================

# 積極的なインライン化・アクセス最適化・内部パッケージ集約を有効化
-allowaccessmodification
# 自パッケージ配下へ集約する
-repackageclasses 'net.ryuya_dev.galaxyservicepanel.o'

# Vector (libxposed API 102) のエントリーポイントとライフサイクルメソッドを保持
-keep class net.ryuya_dev.galaxyservicepanel.HookEntry {
    public <init>();
    public void onModuleLoaded(io.github.libxposed.api.XposedModuleInterface$ModuleLoadedParam);
    public void onPackageReady(io.github.libxposed.api.XposedModuleInterface$PackageReadyParam);
    public boolean onHotReloading(io.github.libxposed.api.XposedModuleInterface$HotReloadingParam);
    public void onHotReloaded(io.github.libxposed.api.XposedModuleInterface$HotReloadedParam);
}

# AndroidManifest 登録コンポーネント
-keep class net.ryuya_dev.galaxyservicepanel.ModuleApplication {
    public <init>();
    public void onCreate();
}
-keep class net.ryuya_dev.galaxyservicepanel.ConfigProvider {
    public <init>();
    public boolean onCreate();
    public android.os.Bundle call(...);
    public android.database.Cursor query(...);
}
-keep class net.ryuya_dev.galaxyservicepanel.compat.DexKitProvider {
    public <init>();
    public boolean onCreate();
    public android.os.Bundle call(...);
}

# libxposed service の Binder / AIDL / Parcelable 境界のみ保持
-keep class io.github.libxposed.service.XposedProvider { *; }
-keep class io.github.libxposed.service.XposedServiceHelper {
    static void onBinderReceived(android.os.IBinder);
}
-keep interface io.github.libxposed.service.I* { *; }
-keep class io.github.libxposed.service.I*$Stub { *; }
-keep class io.github.libxposed.service.I*$Stub$Proxy { *; }
-keep class io.github.libxposed.service.* implements android.os.Parcelable {
    public static final ** CREATOR;
}

# DexKit JNI (libdexkit.so) から直接参照される native メソッドのみ保持
-keepclasseswithmembers,includedescriptorclasses class org.luckypray.dexkit.** {
    native <methods>;
}

# compileOnly 依存に対する警告抑止
-dontwarn io.github.libxposed.**
-dontwarn org.luckypray.dexkit.**
