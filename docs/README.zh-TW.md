# Galaxy Service Panel

[日本語](../README.md) · [English](../README.en.md) · [한국어](README.ko.md) · [简体中文](README.zh-CN.md) · [**繁體中文**](README.zh-TW.md) · [Русский](README.ru.md) · [Português (Brasil)](README.pt-BR.md) · [Bahasa Indonesia](README.id.md) · [Türkçe](README.tr.md) · [Español](README.es.md)

Galaxy Service Panel 是一款讓 Samsung Service Mode 更易閱讀的 Vector 模組。在 Samsung 電話撥號鍵盤輸入 `*#0011#` 即可開啟 Service Mode。

## 系統需求

- 執行 Android 15–17 的 Galaxy 裝置（`arm64-v8a`，`minSdk = 35`，`targetSdk = 37`）
- 支援 libxposed API 102 的 Vector

已在執行 Android 17 的 Galaxy S26 Ultra 實機驗證。模組僅在 Service Mode 畫面結構及必要類別與方法相符時套用排版，不支援的畫面維持原廠顯示。

## 安裝與使用

1. 從 [OneUI Mods Manager](https://github.com/OneUI-Mods/OneUIModsManager) 或 [Releases](https://github.com/OneUI-Mods/galaxy-service-panel/releases) 安裝已簽署的正式版 APK。
2. 於 Vector 啟用 Galaxy Service Panel，並將作用目標設為 **Service mode RIL**。
3. 初次安裝及每次更新後，將模組載入電話處理程序；未開啟 Service Mode 的閒置狀態下，亦支援 Vector 熱更新。
4. 於 Samsung 電話撥號鍵盤輸入 `*#0011#`。

Service Mode 與電話功能共用同一處理程序。如需重新載入處理程序，請選擇通話或連線短暫中斷無妨的時機操作。

## Service Mode 顯示

- 將診斷數值分為 SIM 與連線、LTE（4G）、NR（5G）區塊呈現，並依螢幕寬度與字體大小自動換行。
- 可於**原文**分頁查看原始行號與文字；長按任一行並選擇**複製**即可複製該行原文。
- 原廠選單操作與即時診斷數值更新維持不變。

### 字串相容性

模組會保留不換行空格等特殊空白字元，避免出現整行消失或文字缺漏。

## 外觀與設定

設定畫面支援 Material 3 淺色／深色主題與全部 10 種語言，可隨時於上方工具列的**語言**選單切換顯示語言。

- **顯示**：開關排版整理、調整字體大小（12–20 sp），並於支援裝置切換跟隨桌布的動態色彩（Material You）；關閉或不支援時使用標準藍色主題。
- **預覽**：以範例資料確認版面配置。
- **關於**：查看模組狀態並開啟**開放原始碼授權**，於全螢幕介面搜尋函式庫並瀏覽或複製授權全文。

## 支援語言

支援以下全部 10 種語言：

- 日本語 / English / 한국어 / 简体中文 / 繁體中文 / Русский / Português (Brasil) / Bahasa Indonesia / Türkçe / Español

除了工具列選單的**應用程式內語言選擇器（全部 10 種語言 + 系統語言）**外，亦支援 Android 13 以上系統的**設定 → 應用程式 → 應用程式語言**（`android:localeConfig`）。

## 開機後首次解鎖

依賴設定或快取探索結果的初始化會於開機後首次解鎖時執行。模組監聽 Android 解鎖事件，無需定期輪詢或常駐服務；再次上鎖不會重複初始化，並維持螢幕關閉時的省電與安全機制。

## 當機保護

排版過程發生錯誤時會立即恢復原廠顯示。基於 `xposed-runtime-kit` 的共用當機保護（`PhoneGuard`）在排版畫面顯示期間若於 **2 分鐘內偵測到 3 次當機**，會自動停用排版；與 Service Mode 無關的背景 ANR、手動重載及未知原因結束不計入次數。

當模組版本、目標應用程式版本或系統建置指紋（`Build.FINGERPRINT`）任一變更時，保護狀態會自動重設；亦可於**關於**分頁點擊**解除保護並啟用**手動恢復。

為避免主執行緒卡頓，`PhoneGuard` 會於專用背景執行緒執行磁碟寫入與狀態查詢，並搭配共用 `InlineDeoptimizer` 降低 ART 方法內嵌導致的 Hook 失效風險。

## 更新後的相容性確認

目標應用程式更新後，請先開啟一次 Galaxy Service Panel，待準備完成後再重新開啟 Service Mode，無需其他 OneUI Mods 應用程式。

DexKit 探索結果快取於應用程式私有空間，並依模組、目標應用程式與系統等組合管理世代；同一世代直接沿用快取而不重掃。無法唯一識別的功能將略過不套用，不保證相容所有系統與應用程式更新。

## 限制事項

模組僅調整畫面呈現，不會變動數據機設定、頻段、SIM 設定或診斷更新週期，不會保存或傳送診斷資料，亦不會自動重新啟動電話處理程序或裝置。

## 正式版 APK 最佳化

正式版建置透過 R8 縮減 DEX 與資源大小，僅收錄 `arm64-v8a` 原生函式庫與支援的 10 種語言資源，減少 APK 體積與電話處理程序中常駐 DEX 的記憶體佔用。

## 開發與授權

建置步驟、內部架構與驗證方法請參閱[開發者指南（日文）](development.md)與[建置環境](build-environment.md)。問題請至 [Issues](https://github.com/OneUI-Mods/galaxy-service-panel/issues) 回報，並附上裝置型號、OS 與目標應用程式版本及重現步驟。

本體授權見 [LICENSE](../LICENSE)，相依函式庫標示請參閱應用程式內或隨附之第三方聲明。並非 Samsung 官方應用程式。

[OneUI Mods 應用程式目錄](https://github.com/OneUI-Mods)

## 支持開發

如果這個專案對你有幫助，歡迎透過 [GitHub Sponsors](https://github.com/sponsors/ryuya0124) 支持我的開發工作。

[![支持開發](https://img.shields.io/badge/Sponsor-EA4AAA?style=for-the-badge&logo=githubsponsors&logoColor=white)](https://github.com/sponsors/ryuya0124)
