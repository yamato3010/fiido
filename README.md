# fiido

Kotlin / Jetpack Compose 製の Android フィードリーダー。

## 開発

JDK 25、Android SDK `platforms;android-37.0`、Build Tools `36.0.0` を用意します。
Android Studio の Gradle JDK も JDK 25 に設定してください。

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`

## アプリの更新

GitHub Releases の配布版は、起動時に新しいバージョンを自動確認します。「設定 → アプリの更新」から確認・ダウンロードし、Android の確認画面でインストールできます。Debug 版は対象外です。

## GitHub と CI/CD

[初回接続、署名鍵、Secrets 登録、リリースの手順](docs/github-setup.md) を参照してください。

- ブランチへの push / PR: ユニットテスト、Android Lint、Debug APK のビルド。Actions の Artifacts に APK とレポートを保存。
- `v1.0.0` などのタグの push: テストと Lint、署名付き Release APK のビルド・署名検証後、GitHub Releases に APK と SHA-256 を公開。
- 通常の CI は Secrets 不要。配布には署名用の Secrets 4 項目が必要。

CI はエミュレーターによる `androidTest` を実行しません。UI テストは端末またはエミュレーターを接続して `./gradlew :app:connectedDebugAndroidTest` で実行できます。
