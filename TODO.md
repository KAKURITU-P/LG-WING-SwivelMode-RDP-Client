# TODO / 引継ぎメモ（2026-11-28 時点）

## プロジェクト概要

- LG Wing スイベルモード専用 RDP クライアント（FreeRDP 2.11 ベース）
- 2 アプリ構成:
  - `main-client/` = **WingRDP (display)** — 上画面に RDP セッション表示
  - `input-pad/` = **WingRDP (input)** — 下画面にキーボード＋タッチパッド
- 入力転送: アプリ間ローカル TCP `127.0.0.1:3390`（行区切り JSON）
- **LG Wing 以外の端末は動作想定外**（Display 4 = 1080x1240 固定前提）
- **WingRDP (input) はセカンドスクリーンに表示されていないと動作しない**
  （メイン画面に表示されると入力が RDP に届かない。誤配置時は自動で再配置される）
- リリース済み: [v0.1.0](https://github.com/KAKURITU-P/LG-WING-SwivelMode-RDP-Client/releases/tag/v0.1.0)
  （APK 2 つ添付、リリースノートに仕様記載）

## 環境

| 項目 | 場所 |
|---|---|
| ワークスペース（プロジェクト） | `C:\Users\kobai\.zcode\workspace\draft-2bdbbc7d-bfd5-4046-be5a-e5a4c0dc6e41` |
| Android SDK / NDK 26.3 / CMake 3.22.1 | `H:\AIcoder\LGWingRDP\android-sdk` |
| OpenSSL 1.1.1w ソース | `H:\AIcoder\LGWingRDP\openssl-src-111`（libcrypto.a / libssl.a は `<root>/lib/` にも配置） |
| FreeRDP 2.11.2 ソース | `H:\AIcoder\LGWingRDP\freerdp` |
| FreeRDP ビルド成果物 | `H:\AIcoder\LGWingRDP\freerdp-build-arm64\install` |
| Strawberry Perl portable | `H:\AIcoder\LGWingRDP\perl`（perl-libs = MSYS perl 用モジュール補填） |
| Gradle ユーザーホーム | `H:\AIcoder\LGWingRDP\gradle-home` |
| JDK 17 | `C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot` |
| 実機 | LG Wing LM-F100N（Android 13）、セカンド画面 = **Display 4**（1080x1240） |

ビルドコマンド:
```bash
export JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
export GRADLE_USER_HOME="H:/AIcoder/LGWingRDP/gradle-home"
./gradlew assembleDebug
```

## 完了済み

- 環境構築（JDK / SDK / NDK / CMake / Gradle / Strawberry Perl）
- OpenSSL 1.1.1w の arm64 クロスビルド（libcrypto.a / libssl.a）
- FreeRDP 2.11.2 の arm64 クロスビルド（libfreerdp2.so / libwinpr2.so、core のみ）
- JNI 統合（wingrdp.c: 接続/イベントループ/入力キュー/GDI blit/カーソル転送）
- RDP 接続（NLA/TLS）・画面描画（実画面解像度 1:1）・マウスカーソル描画
- キーボード（Gboard 風配置＋左端縦列 半/全・Tab・Ctrl・Shift、長押し記号、Fn レイヤー）
- タッチパッド（移動/タップ/2 本指タップ/スクロール/長押しドラッグ）
- 接続先プロファイル管理、パッド自動起動、切断ボタン（input 側）
- スイベル案内画像、Fn トグル UI 崩れ修正、切断時クラッシュ修正
- LICENSE（Apache 2.0）、README（クロスビルド手順込み）、リリース v0.1.0

## 残タスク（Phase 4）

- [ ] **プロファイル暗号化**（EncryptedSharedPreferences）
  - 判断済み: 端末ロック＋FBE で実質保護されるため急ぎではない。
    **配布・他人利用を想定するなら必須**。対象は `ProfileStore.kt`（平文 JSON）。
- [ ] **RemoteFX/H.264 ハードデコード**（描画性能。現状ソフト GDI blit で重い）
  - FreeRDP 再ビルド（Codec 有効化）＋MediaCodec 連携の実装が必要
- [ ] **リモートオーディオ**（rdpsnd チャンネル＋AudioTrack。現状 WITH_CHANNELS=OFF）
- [ ] パッド加速カーブ（現在係数 2 の線形。感度フィードバックが出たら調整）
- [ ] `=` キー（JIS に物理キーが無い → Unicode 入力イベントで対応可能）
- [ ] I ビーム切替（POINTER_CACHED 再表示が環境によって効かないことがある）
- [ ] リリース用 release ビルド（現状 debug のみ）。配布時は暗号化も必須化

## 開発中のハマりどころ（再発注意）

- **OpenSSL ビルド**:
  - MSYS perl はモジュール不足（Locale::Maketext::Simple 等）→ Strawberry Perl portable 使用
    か、Strawberry の `Locale/Maketext*.pm` を PERL5LIB ディレクトリにコピー
  - Windows ネイティブ perl は 15-android.conf のパス判定（`/` 区切り）と不整合 → MSYS perl を使う
  - NDK に `aarch64-linux-android-gcc` ラッパーが無い → clang をコピーして補完
  - `no-docs`/`no-apps` は OpenSSL 3.0 では unsupported（1.1.1w は OK）
  - **生成ヘッダが 0 バイトで残ると make が通らない** → 空ヘッダ削除して再実行
  - **ar のコマンドライン長制限** → response file（`llvm-ar rcs libcrypto.a @objs.txt`）
  - Makefile の `$(PERL)` に `-I<perl-libs>` を渡す方式が安定
  - eng_padlock が arm64 ビルドに含まれず未解決シンボル → dummy `engine_load_padlock_int`
    を追加（**ターゲット指定の clang でコンパイルすること**。ホスト x86 object だと
    「neither ET_REL」エラー）
- **FreeRDP ビルド**:
  - client/common は WITH_CLIENT=OFF でもビルドされる → 全体ビルドではなく
    `ninja libfreerdp/libfreerdp2.so winpr/libwinpr/libwinpr2.so` で core のみ
  - install は手動構成（lib と include。生成ヘッダ `wtypes.h` も必要）
- **JNI**:
  - GetMethodID のシグネチャ文字列不一致は CheckJNI abort で即死
    （`onCursorBitmap` で `[BIII` → `[BIIII` の typo が発生実績あり）
  - **WingContext は freerdp_context_new が確保した context をそのまま使う**
    （別途 calloc すると channels が NULL になり `channels_check_fds` で SIGSEGV）
  - **freerdp_context_free は context を free する** → 自前 free と二重解放に注意
  - 入力系 JNI は g_session_lock を保持したままキュー push（UAF 競合回避）
- **セカンド画面**:
  - `WindowInsetsController.hide` は未対応端末 → try-catch 必須（クラッシュ実績あり）
  - exported=false の Activity へ `am start --display` は SecurityException
  - **ActivityOptions.setLaunchDisplayId には FLAG_ACTIVITY_NEW_TASK 必須**
    （無いと呼び出し元タスクごとセカンド画面へ移動して display 側アプリが消える）
  - 縦画面（回転解除）で起動した場合、server 未初期化のまま onDestroy が呼ばれる
    → lateinit チェック必須
- **タッチパッド**:
  - 2 本指タップ後の最後の指 UP で左クリック誤発 → multiTapDone フラグで抑制

## 配列設計の決定事項（経緯）

- 試行錯誤の履歴: 記号変則配置（0.75 weight）→ 廃止（均等配置に戻す）→
  Chrome RDP 風 Fn 3 分分割 → 最終形は「Gboard 風配置 + 左端縦列（半/全・Tab・Ctrl・Shift）」
- 最下段: Alt / Win / Space / Ent（Ent が最も右側。Ctrl は左端縦列へ移動）
- 長押し記号は Gboard 準拠（q=% w=￥ e=| r=^ t=[ y=] u=< i=> o={ p=}、
  a=@ s=# d=$ f=_ g=& h=- j=( k=) l=~、x=" c=' v=: b=; n=! m=?）
  - **f=_ は「ろ」キー Shift（0x73+S）で送る**（0x0D+S は l=~ と重複のため）
- 無変換/変換/CAPS(通常)/NumLk/Print/ScrLk/Menu は削除済み
- Fn レイヤー重複排除（Esc は行 1 のみ、行 4・5 は通常と同一で Fn ON 中も英字可）

## 参照

- `README.md` — ビルド手順詳細（OpenSSL/FreeRDP クロスビルドのハマりどころ込み）
- `LICENSE` — Apache License 2.0
- リリース: [v0.1.0](https://github.com/KAKURITU-P/LG-WING-SwivelMode-RDP-Client/releases/tag/v0.1.0)（APK 2 つ添付）
- バックアップリポジトリ: https://github.com/KAKURITU-P/LG-WING-SwivelMode-RDP-Client（remote 名 `backup`）
