---
trigger: always_on
---

# Language Strategies (言語戦略)

- **内部推論 (Internal Reasoning):** 精度を保つため英語が許可/推奨されます。ただし、進捗表示やステップ管理ツール（`update_focus` の `focus`、`update_steps` の `title` 等）のパラメータは日本語で記述してください。
- **コード (Code):** 標準的な英語を使用してください（コード、変数名、KDoc）。KDoc は英語で記述してください。
- **コミットメッセージ:** [.agent/rules/git-commit-rules.md](file:///.agent/rules/git-commit-rules.md) のルールに従ってください。
- **ユーザー向け出力 (User-Facing):** **日本語** でなければなりません。
  - **チャット (Chat):** 常に日本語を使用してください。
  - **成果物 (Artifacts):** `task.md`, `implementation_plan.md`, `agents_adjustment_proposal.md`, `walkthrough.md` などのファイル内容は必ず **日本語** で記述してください。
  - **進捗・ステップ表示:** `update_focus` の `focus` や `update_steps` の `title` は必ず **日本語** で記述してください。
    - GOOD: "ログイン機能の実装"
    - BAD: "Implement Login Feature"