# fiido

fiidoは、ブログやニュース、YouTubeの更新をまとめて読めるAndroid向けのRSSフィードリーダーです。KotlinとJetpack Composeで開発しています。

## 入手方法

Android 7.0以降に対応しています。[GitHub Releases](https://github.com/yamato3010/fiido/releases) に公開されたAPKをダウンロードしてインストールできます。

配布版は起動時に更新を確認して通知します。特定のバージョンをスキップしたり、「設定 → アプリの更新」で自動確認をオフにしたりできます。同じ画面から手動で確認・ダウンロードし、Androidの確認画面でインストールできます。

## 主な機能

- RSS・AtomフィードやYouTubeチャンネルの購読
- 保存済み記事の表示、条件付き取得による通信量削減、最大4件の並列更新
- フォルダによる整理、既読管理、記事の保存
- アプリ内リーダーでの閲覧と、文字サイズ・フォント・背景の変更
- OPMLファイルからの購読先のインポート
- ライト・ダークテーマに対応し、Material 3 Expressiveを取り入れたデザイン


起動時の自動更新は、配信元ごとの前回成功から15分以上経っている場合に行い、画面を引っ張る手動更新では間隔を待たずに確認します。配信元が対応していれば、ETag／Last-Modifiedで変更を確認し、変更のないフィードの本文取得を省きます。更新できなかった場合も保存済みの記事は残ります。

リーダーで取得した記事全文は、最大10 MiB・7日間の端末キャッシュに保存します。再度「全文を読み込む」を押した際に再利用し、配信元が `no-store` を指定している場合は保存しません。既読・保存済み状態とフィードの更新日時は本文とは別ファイルに保存し、操作ごとの本文全体の書き直しを避けています。

## ビルド

JDK 25、Android SDK 37、Build Tools 36.0.0を用意し、リポジトリのルートで実行します。Android StudioのGradle JDKもJDK 25に設定してください。

```sh
./gradlew :app:assembleDebug
```

APKは `app/build/outputs/apk/debug/app-debug.apk` に生成されます。
Debug版は「Fiido Debug」という別アプリになり、配布版と同時にインストールできます。保存データも配布版とは別に管理されます。

テストとLintは `./gradlew :app:testDebugUnitTest :app:lintDebug` で実行できます。
