# WingRDP v1.0.3

## 日本語

- FnレイヤーのCapsLockキーを、Inputから送った切替状態に合わせて色表示するようにしました。
- Enterキーの背景を水色に変更しました。
- ?123キーをFnキーの左隣へ移動しました。
- Dispの接続設定を縦画面でも使えるようにしました。RDP接続後に縦画面の場合だけスイベル案内を表示し、横向きへ切り替えるとInputの起動を試みます。
- セカンド画面が見つからない場合の案内を、接続設定時にスイベルを要求しない表記にしました。

## English

- Added a color indicator for CapsLock toggles sent from WingRDP Input.
- Changed the Enter key background to cyan and moved ?123 next to Fn.
- Display connection setup is now available in portrait orientation. The swivel prompt appears only after an RDP connection is established; switching to landscape then attempts to launch Input.
- Updated missing-secondary-display messages so swivel mode is not implied as a requirement during connection setup.
