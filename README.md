# Galaxy Service Panel

[**日本語**](README.md) · [English](README.en.md) · [한국어](docs/README.ko.md) · [简体中文](docs/README.zh-CN.md) · [繁體中文](docs/README.zh-TW.md) · [Русский](docs/README.ru.md) · [Português (Brasil)](docs/README.pt-BR.md) · [Bahasa Indonesia](docs/README.id.md) · [Türkçe](docs/README.tr.md) · [Español](docs/README.es.md)

Galaxy Service Panel は、Samsung の Service Mode を読みやすく整える Vector モジュールです。Service Mode は、電話アプリのキーパッドで `*#0011#` を入力すると開きます。

## 対応環境

- Android 15〜17 の Galaxy（`arm64-v8a`、`minSdk = 35`、`targetSdk = 37`）
- libxposed API 102 に対応した Vector

Android 17 の Galaxy S26 Ultra で実機動作を確認しました。Service Mode の画面構成と必要なクラス・メソッドが一致する場合だけ整形し、未対応の画面では純正表示を維持します。

## 導入・使い方

1. [OneUI Mods Manager](https://github.com/OneUI-Mods/OneUIModsManager) または [Releases](https://github.com/OneUI-Mods/galaxy-service-panel/releases) から署名済みの release APK をインストールします。
2. Vector で Galaxy Service Panel を有効にし、適用対象に「Service mode RIL」を選びます。
3. 初回導入時と更新後は、電話プロセスにモジュールを読み込ませます。Service Mode を開いていない待機中は、Vector のホット更新も利用できます。
4. Samsung の電話アプリのキーパッドで `*#0011#` を入力します。

Service Mode は電話機能と同じプロセスで動作します。プロセスの再読み込みが必要な場合は、通話や通信が一時的に途切れても支障のないときに行ってください。

## Service Mode の表示

- SIM・接続、LTE（4G）、NR（5G）に分けて診断値を表示し、画面幅と文字サイズに合わせて項目名や値を折り返します。
- 「原文」タブで元の行番号と文字列を確認できます。行を長押しして「コピー」を選ぶと、その行の原文をコピーできます。
- 純正メニューの操作と診断値の更新はそのまま使えます。

### 文字列の互換性

行が消えたり項目の文字が欠けたりしないよう、ノーブレークスペースなどの特殊な空白文字を保持します。

## 外観と設定

Galaxy Service Panel の設定画面は、Material 3 のライト／ダークテーマと全 10 言語の表示に対応しています。ツールバーの「言語」メニューから表示言語をいつでも切り替えられます。

- **表示** — 整形のオン／オフと文字サイズ（12〜20 sp）を設定できます。対応端末では壁紙に連動するダイナミックカラー（Material You）も切り替えられます。オフのときや非対応端末では標準のブルーテーマを使います。
- **プレビュー** — サンプルデータで表示を確認できます。
- **情報** — モジュールの状態を確認できます。「オープンソースライセンス」を開くと、一覧と本文を統一した全画面表示で閲覧でき、ライブラリの検索やライセンス本文のコピーができます。

## 対応言語

以下の全 10 言語に対応しています。

- 日本語 / English / 한국어 / 简体中文 / 繁體中文 / Русский / Português (Brasil) / Bahasa Indonesia / Türkçe / Español

ツールバーの **アプリ内言語ピッカー（全 10 言語＋システム言語）** に加え、Android 13 以降の OS の **「設定」→「アプリ」→「アプリの言語」** からも表示言語を切り替えられます（`android:localeConfig` 対応）。

## 起動後の初回ロック解除

設定や保存済みの探索結果を使う機能は、端末起動後の初回ロック解除時に初期化します。Android のロック解除イベントを利用するため、定期的な確認や常駐サービスは不要です。再ロックしても初期化を繰り返さず、消灯時の省電力・セキュリティ動作も維持します。

## クラッシュ保護

整形中にエラーが起きると純正表示に戻ります。`xposed-runtime-kit` による共通のクラッシュ保護（`PhoneGuard`）は、整形画面の表示中に起きたクラッシュを **2 分以内に 3 回** 検知すると、整形を自動停止します。Service Mode と無関係なバックグラウンド ANR（応答なし）、手動での再読み込み、理由不明の終了は数えません。

モジュールのバージョン、対象アプリのバージョン、OS のビルド識別子（`Build.FINGERPRINT`）のいずれかが変わると、保護状態は自動でリセットされます。「情報」タブの「保護を解除して有効にする」から手動で再開することもできます。

メインスレッドの応答停止を防ぐため、`PhoneGuard` はディスクへの書き込みと状態の参照を専用のバックグラウンドスレッドで行います。また、ART のインライン最適化によってフックが効かなくなるケースを抑えるため、共有のインライン展開解除（InlineDeoptimizer）も利用しています。

## 更新後の互換性確認

対象アプリの更新後は、Galaxy Service Panel を一度開き、準備が完了してから Service Mode を開き直してください。他の OneUI Mods アプリは不要です。

DexKit の探索結果はアプリ内に保存し、モジュール・対象アプリ・OS などの組み合わせごとに世代を管理します。同じ世代ではキャッシュを再利用し、再探索しません。対応先を一意に特定できない機能は適用しません。すべての OS・アプリ更新への対応は保証していません。

## 制限事項

変更するのは表示だけです。モデム設定、周波数、SIM 設定、診断値の更新間隔は変更しません。診断値は保存・送信せず、利用者が操作したときだけコピーします。電話プロセスや端末を自動で再起動することはありません。

## リリース APK の最適化

R8 で DEX とリソースを縮小し、同梱するネイティブライブラリは `arm64-v8a`、言語リソースは対応 10 ロケールに絞っています。これにより、APK サイズと電話プロセスで DEX が常時使用するメモリを削減しています。

## 開発・ライセンス

ビルド手順、内部構造、検証方法は[開発者向けガイド](docs/development.md)と[ビルド環境](docs/build-environment.md)を参照してください。不具合は端末名、OS と対象アプリのバージョン、再現手順を添えて [Issues](https://github.com/OneUI-Mods/galaxy-service-panel/issues) にお寄せください。

本体のライセンスは [LICENSE](LICENSE)、依存ライブラリの表記はアプリ内または同梱の第三者ライセンスを参照してください。Samsung の公式アプリではありません。

[OneUI Mods のアプリ一覧](https://github.com/OneUI-Mods)

## 開発を応援する

このプロジェクトが役に立ったら、[GitHub Sponsors](https://github.com/sponsors/ryuya0124) で開発を応援していただけるとうれしいです。

[![開発を応援する](https://img.shields.io/badge/Sponsor-EA4AAA?style=for-the-badge&logo=githubsponsors&logoColor=white)](https://github.com/sponsors/ryuya0124)
