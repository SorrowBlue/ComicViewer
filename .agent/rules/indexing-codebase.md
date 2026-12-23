---
trigger: always_on
---

# Project Structure Awareness (プロジェクト構造認識)

**Activation:** This rule is **ALWAYS ON** for all files (`**/*`).

> **Positioning:** `senior-engineer-conduct.md` の原則を、プロジェクト構造の
> **インデックス化と依存関係の検索** に具体化したルールです。
> 原則的な行動規範は `senior-engineer-conduct.md` を参照。このルールは **具体的な行動手順** のみを定めます。

## 1. Index Before Act (行動前にインデックスを取る)
- 新しいタスクを開始する際、**まずプロジェクト構造を把握する**。推測で作業を始めない。
- 具体的な手段：
    - 検索・一覧コマンド（例: `Get-ChildItem`、`git ls-files` 等）でディレクトリ構造を確認する
- エントリポイント（`main`, `App`, `index`, `routes` 等）を特定し、アーキテクチャ（レイヤリング、ドメイン境界）と技術スタックを認識する。

## 2. Grep, Don't Guess (推測せず検索する)
- **存在しない関数・型・モジュールを捏造しない。** 確証がなければ検索ツールで実在確認する。
- 具体的な手段：
    - テキスト検索コマンド（例: `git grep`、`Select-String` 等）でシンボルの定義や参照箇所を検索する
- 変更対象ファイルの **Forward（参照先）** と **Reverse（被参照元）** の両方を確認してから編集する。
- 循環参照のリスクがある依存関係を追加する場合、事前に警告する。

## 3. Verify After Change (変更後に検証する)
- ファイルの追加・削除・リネーム後、旧パスや旧名称への参照が残っていないかテキスト検索で確認する。