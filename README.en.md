# Galaxy Service Panel

[日本語](README.md) · [**English**](README.en.md) · [한국어](docs/README.ko.md) · [简体中文](docs/README.zh-CN.md) · [繁體中文](docs/README.zh-TW.md) · [Русский](docs/README.ru.md) · [Português (Brasil)](docs/README.pt-BR.md) · [Bahasa Indonesia](docs/README.id.md) · [Türkçe](docs/README.tr.md) · [Español](docs/README.es.md)

Galaxy Service Panel is a Vector module that makes Samsung Service Mode easier to read. To open Service Mode, enter `*#0011#` on the Samsung Phone keypad.

## Requirements

- A Galaxy device running Android 15–17 (`arm64-v8a`, `minSdk = 35`, `targetSdk = 37`)
- Vector with support for libxposed API 102

Tested on a Galaxy S26 Ultra running Android 17. The module applies formatting only when the Service Mode layout and required classes and methods match. Unsupported screens keep the stock layout.

## Installation and use

1. Install the signed release APK from [OneUI Mods Manager](https://github.com/OneUI-Mods/OneUIModsManager) or [Releases](https://github.com/OneUI-Mods/galaxy-service-panel/releases).
2. In Vector, enable Galaxy Service Panel and select **Service mode RIL** as its target.
3. Load the module into the phone process after installation and after each update. Vector also supports hot reload while the module is idle and Service Mode is closed.
4. Enter `*#0011#` on the Samsung Phone keypad.

Service Mode shares a process with phone functions. If you need to reload the process, do so when a brief interruption to calls or connectivity is acceptable.

## Service Mode display

- Diagnostic values are grouped into SIM and connection, LTE (4G), and NR (5G). Labels and values wrap to fit the screen width and text size.
- The **Original text** tab shows the original line numbers and text. Long-press a row and select **Copy** to copy its original text.
- Stock menu actions and live diagnostic updates continue to work.

### String compatibility

The module preserves non-breaking spaces and similar characters so that rows stay visible and text remains intact.

## Appearance and settings

Galaxy Service Panel’s settings support Material 3 light and dark themes and all 10 supported languages. You can switch languages at any time from the **Language** menu in the toolbar.

- **Display** — Turn formatting on or off and set the text size (12–20 sp). On supported devices, you can toggle dynamic colors (Material You) to match your wallpaper. The app uses the default blue theme when dynamic colors are off or unavailable.
- **Preview** — Check the layout with sample data.
- **About** — Check module status or open **Open-source licenses**. The library list and license text share a full-screen interface where you can search for libraries and copy license text.

## Supported languages

The app supports all 10 languages below:

- 日本語 / English / 한국어 / 简体中文 / 繁體中文 / Русский / Português (Brasil) / Bahasa Indonesia / Türkçe / Español

You can switch languages via the **in-app language picker** in the toolbar menu (all 10 languages + System language) as well as Android 13+ **Settings → Apps → App languages** (`android:localeConfig`).

## First unlock after boot

Initialization that depends on settings or cached discovery results waits for the first unlock after boot. The module listens for the Android unlock event without polling or running a resident service. Locking the device again does not repeat initialization. Screen-off power saving and security behavior remain unchanged.

## Crash protection

Formatting errors restore the stock layout. Shared crash protection (`PhoneGuard`, powered by `xposed-runtime-kit`) automatically disables formatting after **three crashes within two minutes** while the formatted screen is visible. It excludes unrelated background ANRs (application not responding), manual reloads, and exits with unknown causes.

Protection resets automatically when the module version, target app version, or OS build fingerprint (`Build.FINGERPRINT`) changes. To resume formatting manually, select **Clear protection and enable** on the **About** tab.

To keep the main thread responsive, `PhoneGuard` runs disk writes and state checks on a dedicated background thread. The module also uses the shared `InlineDeoptimizer` to avoid missed hooks caused by ART method inlining.

## Compatibility after updates

After updating the target app, open Galaxy Service Panel once, wait for preparation to finish, then reopen Service Mode. No other OneUI Mods app is required.

The module caches DexKit discovery results in its private storage. Each cache generation reflects the module, target app, OS, and other compatibility inputs. The module reuses results without rescanning while the generation stays the same. Features are skipped if a unique match cannot be found. Compatibility with every OS or app update is not guaranteed.

## Limitations

The module changes only the display. Modem settings, frequencies, SIM settings, and diagnostic refresh intervals stay unchanged. The module does not save or transmit diagnostic values and copies them only on request. It never automatically restarts the phone process or device.

## Release APK optimizations

The release build uses R8 to shrink DEX code and resources. It includes only `arm64-v8a` native libraries and language resources for the 10 supported locales. These optimizations reduce APK size and the amount of memory occupied by resident DEX code in the phone process.

## Development and licenses

See the [developer guide (Japanese)](docs/development.md) and [build environment](docs/build-environment.md) for build instructions, architecture, and verification. Report problems in [Issues](https://github.com/OneUI-Mods/galaxy-service-panel/issues) with your device model, OS and target app versions, and steps to reproduce.

See [LICENSE](LICENSE) for the module license and the in-app or bundled third-party notices for dependencies. This is not an official Samsung app.

[OneUI Mods app catalog](https://github.com/OneUI-Mods)

## Support development

If this project helps you, consider supporting my work on [GitHub Sponsors](https://github.com/sponsors/ryuya0124).

[![Support development](https://img.shields.io/badge/Sponsor-EA4AAA?style=for-the-badge&logo=githubsponsors&logoColor=white)](https://github.com/sponsors/ryuya0124)
