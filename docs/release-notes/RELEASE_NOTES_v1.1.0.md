# WingRDP v1.1.0

## 日本語

- スイベルしていない間はRDP接続を開始せず、接続ボタンを押すとスイベル待ちになります。サブ画面が点灯すると自動でRDP接続を開始します。
- Inputのキー配列を端末の言語に合わせて自動選択します。日本語設定ではJIS配列、それ以外ではUS配列を使います。
- US配列の記号キーと記号レイヤーを追加しました。

## English

- RDP connection now waits for swivel mode: pressing Connect without an active secondary display queues the connection, which starts automatically when the lower display becomes available.
- Input selects its keyboard layout from the device language: JIS for Japanese and US for other languages.
- Added US-layout punctuation keys and symbols.

For US layout, set the remote Windows keyboard layout to US as well.
