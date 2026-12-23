---
layout: single
---
# リリース自動化

GitHub Actions を使った ComicViewer の自動リリース構成と運用手順をまとめる。

## 概要

リリースまわりは次のワークフロー群で動いている。

- **Release Drafter**（`release-drafter.yml`）: `main` の CI 成功後に stable / beta のドラフトリリースを更新する。PR 側のラベル同期と検証は `labeler.yml` と `check-pr.yml` が担う。
- **Release**（`release.yml`）: GitHub リリースの公開時に事前 CI を確認したうえで、Android・Windows・Linux / macOS のビルド・公開と GitHub Pages デプロイを実行する。
- **Internal Release**（`internal-release.yml`）: 内部テスト向けに Google Play Internal App Sharing と Microsoft Store Test Flight へ配布する。

Android と JVM のバージョン情報は Git タグから自動算出される。

## ワークフロー

### Release Drafter と PR 補助ワークフロー

`.github/workflows/release-drafter.yml` は `main` ブランチで `Lint, Test, and Build` が成功したタイミング（`workflow_run`）に起動する。マージ済み Pull Request と直接コミットの両方を収集し、stable / beta のドラフトリリースと次バージョンを更新する。

Pull Request 側の自動化は2つに分かれている。`.github/workflows/labeler.yml` は PR の作成・更新・タイトル編集時にブランチ名、タイトル、変更ファイルからラベルを同期し、`.github/workflows/check-pr.yml` は `.github/release-drafter.yml` の構文とカテゴリ分類ルールに対して PR を検証する。

### Release ワークフロー

`.github/workflows/release.yml` は次の2パターンで実行される。

1. **自動**: GitHub でリリースが公開されたとき（`release.types: [published]`）
2. **手動**: GitHub Actions タブの「Run workflow」（`workflow_dispatch`）

先頭の `verify-ci` ジョブで対象コミットの `lint-test-build.yml` 実行結果を確認する。実行中なら完了を待ち、未実行または失敗ならリリースをドラフトに戻してタグを削除し、公開処理を止める。

### Internal Release ワークフロー

`.github/workflows/internal-release.yml` は次の条件で起動する。

1. **自動**: `main` ブランチへの push で `Lint, Test, and Build` が成功し、コミットメッセージに `Internal-release: true` が含まれるとき
2. **手動**: GitHub Actions タブの「Run workflow」で対象プラットフォーム（`all` / `android` / `windows`）を選んで実行したとき

## バージョン管理

### Android（`comicviewer.primitive.android-version-name-code`）

`debug` ビルドは `versionName = "0.0.0-debug"`、`versionCode = 1` に固定されている。それ以外のビルドタイプは Git から自動取得する。

- **versionName**: `GitPlaneTagValueSource` が `git describe --tags --abbrev=1` を実行して取得する（失敗時は `v0.0.0`）。
- **versionCode**: `AndroidVersionCodeValueSource` が `2000100 + git tag の総数` を計算する（失敗時は `2000100`）。

### JVM（`comicviewer.primitive.jvm-app-version`）

`GitTagValueSource` が beta を除く `v[0-9]*.[0-9]*.0` 形式の直近タグを取得し、`VersionUtils.extractPackageVersion` が `MAJOR.MINOR.BUILD` 形式のパッケージバージョンに変換する。

- タグ上のコミット（距離 0）: そのまま `MAJOR.MINOR.PATCH`
- タグからコミットが進んでいる場合: `MAJOR.MINOR.(1000 + コミット距離)`
- 取得失敗・`v0.0.0` の場合: `0.0.0`

## プロセスフロー

### Release（`release.yml`）

1. **`verify-ci`**: 対象コミットの `lint-test-build.yml` が成功していることを確認する。未実行・失敗ならドラフト戻しとタグ削除で中断する。
2. **`android-publish`**（`.github/workflows/android-publish.yml`）: `bundleRelease`（`-PgenerateBaselineProfile=true`）で署名済み AAB・mapping ファイル・debug symbols を生成し、Google Play の `beta`（タグに `beta` を含む場合）または `production` トラックへ `draft` 状態でアップロードする。
3. **`windows-publish`**（`.github/workflows/windows-publish.yml`）: Conveyor で `windows.amd64` の MSIX をビルドし、Microsoft Store の Test Flight へ公開する。`production` チャネル時は Production にも公開する。
4. **`jvm-publish`**（`.github/workflows/jvm-publish.yml`）: Conveyor で Linux / macOS 向けインストーラとダウンロードサイト（`download-site.zip`）を生成し、GitHub Release のアセットとしてアップロードする。
5. **`trigger-pages`**（`.github/workflows/gh-pages.yml`）: `jvm-publish` 完了後に起動し、Dokka・Jekyll ドキュメント・ダウンロードサイトを GitHub Pages にデプロイする。
6. **`notify-release`**: 処理の成否と各リンク（GitHub Release、Google Play Console）を Discord に通知する。

### Internal Release（`internal-release.yml`）

- **Android**: `bundleInternal` をビルドし、Google Play の `internalsharing` トラックへ `completed` 状態でアップロードしてダウンロード URL を Discord に通知する。
- **Windows**: Conveyor で MSIX をビルドし、Microsoft Store Test Flight へ公開して結果を Discord に通知する。

## 必要なシークレット

GitHub リポジトリまたは `android` 環境に次のシークレットを設定する。

### Android 署名

- `ANDROID_STORE_FILE_BASE64`: Base64 エンコードされた Android キーストアファイル
- `ANDROID_STORE_PASSWORD`: キーストアファイルのパスワード
- `ANDROID_KEY_ALIAS`: キーストア内のキーエイリアス
- `ANDROID_KEY_PASSWORD`: 署名キーのパスワード

### Google Play Console

- `GOOGLE_WORKLOAD_IDENTITY_PROVIDER`: Google Cloud ワークロードアイデンティティプロバイダー
- `GOOGLE_SERVICE_ACCOUNT`: Play Console アクセス用の Google サービスアカウント
- `PLAY_CONSOLE_DEVELOPER_ID`: Play Console 開発者 ID（通知リンク生成用）
- `PLAY_CONSOLE_APP_ID`: Play Console アプリ ID（通知リンク生成用）

### Conveyor

- `CONVEYOR_SIGNING_KEY`: Conveyor パッケージ署名キー

### Microsoft Store

- `MS_STORE_TENANT_ID`: Microsoft Entra テナント ID
- `MS_STORE_CLIENT_ID`: Microsoft Store API 用クライアント ID
- `MS_STORE_CLIENT_SECRET`: Microsoft Store API 用クライアントシークレット
- `MS_STORE_APP_ID`: Microsoft Store アプリ ID
- `MS_STORE_IDENTITY_NAME`: MSIX アイデンティティ名
- `MS_STORE_PUBLISHER`: MSIX パブリッシャー
- `MS_STORE_PUBLISHER_DISPLAY_NAME`: MSIX パブリッシャー表示名
- `MS_STORE_TEST_FLIGHT_ID`: Test Flight ID

### Discord 通知

- `DISCORD_WEBHOOK`: 通知用の Discord webhook URL

## 環境要件

`android-publish.yml` の `build` / `publish` ジョブは `android` 環境を使用する。Android 署名と Google Play Console 関連のシークレットを登録し、必要に応じて保護ルールを設定する。

## リリース手順

1. 機能開発やバグ修正の Pull Request を作成し、`main` へマージする。
2. `main` 上の `Lint, Test, and Build` 成功後、Release Drafter が stable / beta のドラフトリリースを自動更新する。
3. ドラフトリリースの内容とタグ（例: `v0.1.0-beta.1`、`v0.1.0`）を確認・編集する。
4. GitHub でドラフトリリースを「Publish」すると、`release.yml` が `verify-ci` を経て各プラットフォームの公開と GitHub Pages デプロイまで自動実行する。

内部テスト配布を行う場合は、コミットメッセージに `Internal-release: true` を含めて `main` に反映するか、Actions タブから `Internal Release` を手動実行する。

## 監視とトラブルシューティング

進行状況は GitHub Actions タブで確認でき、成功・失敗の通知は Discord に届く。公開時は GitHub Release ページに Linux / macOS 向けアセットが追加され、Android は Play Console の対象トラックにドラフト作成される。

失敗した場合は以下を確認する。

1. Actions タブ（または Discord 通知のログリンク）で失敗したジョブを確認する。
2. `verify-ci` で落ちた場合、対象コミットの `Lint, Test, and Build` が成功しているか確認する（ドラフト戻しとタグ削除が走っている可能性がある）。
3. 対象プラットフォームに必要なシークレットが揃っており、`android` 環境から参照できることを確認する。
