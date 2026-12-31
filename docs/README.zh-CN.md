# Galaxy Service Panel

[日本語](../README.md) · [English](../README.en.md) · [한국어](README.ko.md) · [**简体中文**](README.zh-CN.md) · [繁體中文](README.zh-TW.md) · [Русский](README.ru.md) · [Português (Brasil)](README.pt-BR.md) · [Bahasa Indonesia](README.id.md) · [Türkçe](README.tr.md) · [Español](README.es.md)

Galaxy Service Panel 是一款用于优化 Samsung Service Mode 显示排版的 Vector 模块。在 Samsung 电话拨号键盘中输入 `*#0011#` 即可打开 Service Mode。

## 运行环境

- 运行 Android 15–17 的 Galaxy 设备（`arm64-v8a`，`minSdk = 35`，`targetSdk = 37`）
- 支持 libxposed API 102 的 Vector

已在运行 Android 17 的 Galaxy S26 Ultra 真机上完成验证。模块仅在 Service Mode 界面结构及所需类与方法完全匹配时才应用排版；未适配界面保持原厂显示。

## 安装与使用

1. 从 [OneUI Mods Manager](https://github.com/OneUI-Mods/OneUIModsManager) 或 [Releases](https://github.com/OneUI-Mods/galaxy-service-panel/releases) 安装已签名的正式版 APK。
2. 在 Vector 中启用 Galaxy Service Panel，并将作用域选为 **Service mode RIL**。
3. 初次安装及每次更新后，将模块加载至电话进程；未打开 Service Mode 处于空闲状态时，也支持 Vector 热更新。
4. 在 Samsung 电话拨号键盘中输入 `*#0011#`。

Service Mode 与电话功能共享同一进程。如需重新加载进程，请在通话或网络短暂中断无妨时操作。

## Service Mode 显示效果

- 将诊断数据按 SIM 与连接、LTE（4G）、NR（5G）分组展示，并根据屏幕宽度与字号自动换行。
- 可在**原文**标签页查看原始行号与文本；长按某一行并点击**复制**即可复制该行原文。
- 原厂菜单操作与诊断数据实时刷新保持不变。

### 字符兼容性

模块会保留不换行空格（NBSP）等特殊空白字符，避免出现整行消失或字符缺失。

## 外观与设置

设置界面支持 Material 3 浅色/深色主题与全部 10 种语言。您可随时通过顶部工具栏的**语言**菜单切换界面语言。

- **显示**：开关排版优化、调节字体大小（12–20 sp），并在支持设备上切换跟随壁纸的动态取色（Material You）；关闭或不支持时使用标准蓝色主题。
- **预览**：使用示例数据预览排版效果。
- **关于**：查看模块状态并打开**开源许可**，在全屏界面中搜索库名称、浏览或复制许可全文。

## 支持语言

本应用支持以下全部 10 种语言：

- 日本語 / English / 한국어 / 简体中文 / 繁體中文 / Русский / Português (Brasil) / Bahasa Indonesia / Türkçe / Español

除顶部工具栏的**应用内语言选择器（全部 10 种语言 + 跟随系统）**外，还支持 Android 13 及以上系统的**设置 → 应用 → 应用语言**（`android:localeConfig`）。

## 开机后首次解锁初始化

依赖设置或缓存探测结果的初始化会在开机后首次解锁时执行。模块监听 Android 解锁事件，无需轮询或常驻服务；再次锁屏不会重复初始化，也不影响息屏省电与安全机制。

## 崩溃保护

排版过程中发生异常时会自动恢复原厂显示。基于 `xposed-runtime-kit` 的共享崩溃保护（`PhoneGuard`）在排版界面显示期间若 **2 分钟内检测到 3 次崩溃**，会自动暂停排版；与 Service Mode 无关的后台 ANR、手动重载及未知原因退出不计入次数。

模块版本、目标应用版本或系统构建指纹（`Build.FINGERPRINT`）任一发生变化时，保护状态会自动重置；也可在**关于**标签页点击**清除保护并启用**手动恢复。

为避免阻塞主线程，`PhoneGuard` 在专用后台线程中执行磁盘写入和状态检查；同时使用共享的 `InlineDeoptimizer` 以减少 ART 方法内联导致的 Hook 失效问题。

## 更新后的兼容性检查

更新目标应用后，请先打开一次 Galaxy Service Panel，等待准备完成后再重新进入 Service Mode。无需安装其他 OneUI Mods 应用。

DexKit 探测结果缓存在应用私有存储中，并按模块、目标应用和系统等组合管理代次；同一代次直接复用缓存而不再重新扫描。无法唯一匹配的功能会自动跳过。不保证兼容所有系统或应用更新。

## 限制说明

模块仅优化界面显示，不会修改基带设置、频段、SIM 配置或诊断刷新频率，不会保存或上传诊断数据，也绝不会自动重启电话进程或设备。

## 正式版 APK 优化

正式版构建通过 R8 缩减 DEX 与资源体积，仅包含 `arm64-v8a` 原生库与所支持的 10 种语言资源，有效降低 APK 大小以及电话进程中常驻 DEX 的内存占用。

## 开发与许可协议

构建步骤、架构说明与验证方法请参阅[开发者指南（日语）](development.md)和[构建环境](build-environment.md)。反馈问题请前往 [Issues](https://github.com/OneUI-Mods/galaxy-service-panel/issues)，并附上设备型号、系统与目标应用版本及复现步骤。

模块本体许可协议见 [LICENSE](../LICENSE)，依赖库说明可在应用内或随附的第三方声明中查看。本应用并非 Samsung 官方应用。

[OneUI Mods 应用目录](https://github.com/OneUI-Mods)

## 支持开发

如果这个项目对你有帮助，欢迎通过 [GitHub Sponsors](https://github.com/sponsors/ryuya0124) 支持我的开发工作。

[![支持开发](https://img.shields.io/badge/Sponsor-EA4AAA?style=for-the-badge&logo=githubsponsors&logoColor=white)](https://github.com/sponsors/ryuya0124)
