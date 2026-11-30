# リリース告知テンプレート / Release announcement template

## 日本語

### v1.1.1（橋渡しリリース / 旧 debug 鍵で署名）

- Display に「詳細設定」（表示言語 / キーボード配列 / 自動起動する入力アプリ）を追加しました
- 接続先プリセットと詳細設定を JSON ファイルへ書き出し・読み込みできる「バックアップ」を追加しました
- 既存ユーザーはこれまでどおり**上書き更新**できます

**次の正規鍵リリース（v1.2.0）への移行手順**

1. v1.1.1 に更新します
2. Display の「詳細設定」→「バックアップを書き出す」で設定ファイルを保存します
   - パスワード込みを選べば、再入力なしで復元できます（平文 JSON なので保管場所に注意）
3. **WingRDP（表示）と WingRDP（入力）の両方をアンインストール**します
4. 正規鍵で署名された v1.2.0 の Display APK / Input APK をインストールします
5. Display の「詳細設定」→「バックアップを読み込む」で手順 2 のファイルを選択します

- パスワードなしで書き出した場合は、読み込み後に接続フォームでパスワードを再入力してください
- v1.1.1 を飛ばして更新した場合、旧バージョンのプリセットと設定は復元できません

### v1.2.0（正規鍵で署名）

- 署名鍵を専用のリリース鍵に変更しました。既存アプリとは上書き更新できないため、必ず上記の移行手順をお願いします
- バックアップファイルがあれば、インストール後に「詳細設定」の「バックアップを読み込む」で復元できます

### v1.2.1（v1.2.0 から上書き更新可）

- Win+D / Alt+Tab など一回きりのシステムキー操作の後も修飾キーが固定されたままになる問題を修正しました（Shift / Alt / Win は次のキー入力後に自動解除。Ctrl は固定維持）
- US 配列の改善: O/P に残っていた JIS 用の `{` / `}` ヒントを削除し、`[` / `]` / `\` に正しいシフト記号（`{` / `}` / `|`）を追加。`:` `"` `<` `>` `?` を長押しで入力可能にし、記号レイヤーの重複を解消しました

### v1.2.2（v1.2.1 から上書き更新可）

- 縦画面の「詳細設定」で、項目の下に白い空白が表示される問題を修正しました（ScrollView の背景を暗色に統一）
- 「設定を保存」ボタンを「設定を保存して戻る」に変更し、保存時にトーストを表示するようにしました

## English

### v1.1.1 (bridge release / signed with the old debug key)

- Added **Settings** to Display (UI language, keyboard layout, auto-launched input app)
- Added backup export/import for connection presets and Display settings
- Existing users can update in place as before

**How to migrate to the next release (v1.2.0, signed with the release key)**

1. Update to v1.1.1.
2. Use **Settings → Export backup** in Display and save the JSON file. Choose "Include passwords" to restore them automatically (the file is plain text; store it safely).
3. **Uninstall both WingRDP (Display) and WingRDP (Input)**.
4. Install the v1.2.0 Display and Input APKs signed with the release key.
5. Use **Settings → Import backup** in Display and select the file from step 2.

- If you exported without passwords, re-enter them in the connection form after import.
- If you skip v1.1.1, presets and settings from the old version cannot be recovered.

### v1.2.0 (signed with the release key)

- The app is now signed with a dedicated release key. In-place updates from older APKs are not possible; follow the steps above.
- If you have a backup file, restore it with **Settings → Import backup** after installing.

### v1.2.1 (in-place update from v1.2.0)

- Fixed one-shot system key combos (e.g. Win+D / Alt+Tab) leaving modifiers latched: Shift / Alt / Win now unlatch after the next key, while Ctrl stays latched.
- US layout improvements: removed JIS-specific `{` / `}` hints from O/P, added correct shifted symbols to `[` / `]` / `\` (`{` / `}` / `|`), enabled long-press for `:` `"` `<` `>` `?`, and removed duplicate symbols from the symbol layer.

### v1.2.2 (in-place update from v1.2.1)

- Fixed a white blank area below the settings items in portrait mode by giving the ScrollView the same dark background and filling the viewport.
- Renamed **Save settings** to **Save settings & return** and added a save confirmation toast.
