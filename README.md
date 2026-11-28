# fiido

fiidoは、ブログやニュース、YouTubeの更新をまとめて読めるAndroid向けのRSSフィードリーダーです。KotlinとJetpack Composeで開発しています。

## 入手方法

Android 7.0以降に対応しています。[GitHub Releases](https://github.com/yamato3010/fiido/releases) に公開されたAPKをダウンロードしてインストールできます。

配布版は起動時に更新を確認して通知します。特定のバージョンをスキップしたり、「設定 → アプリの更新」で自動確認をオフにしたりできます。同じ画面から手動で確認・ダウンロードし、Androidの確認画面でインストールできます。

## 主な機能

- RSS・AtomフィードやYouTubeチャンネルの購読
- フォルダによる整理、既読管理、記事の保存
- アプリ内リーダーでの閲覧と、文字サイズ・フォント・背景の変更
- OPMLファイルからの購読先のインポート
- ライト・ダークテーマに対応し、Material 3 Expressiveを取り入れたデザイン


## ビルド

JDK 25、Android SDK 37、Build Tools 36.0.0を用意し、リポジトリのルートで実行します。Android StudioのGradle JDKもJDK 25に設定してください。

```sh
./gradlew :app:assembleDebug
```

APKは `app/build/outputs/apk/debug/app-debug.apk` に生成されます。
Debug版は「Fiido Debug」という別アプリになり、配布版と同時にインストールできます。保存データも配布版とは別に管理されます。

テストとLintは `./gradlew :app:testDebugUnitTest :app:lintDebug` で実行できます。
