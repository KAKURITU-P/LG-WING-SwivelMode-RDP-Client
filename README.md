# LG-WING-SwivelMode-RDP-Client

LG Wing のスイベルモード向け RDP クライアント。
上画面に Windows セッションを表示し、下画面をキーボード＋タッチパッドとして使う
2 アプリ構成のクライアント。FreeRDP ベース。

```
上画面（6.8"）: RDP セッション表示（WingRDP (display)）
下画面（3.9"）: JIS キーボード + タッチパッド（WingRDP (input)）
```

## 構成

| モジュール | 役割 |
|---|---|
| `main-client/` | **WingRDP (display)** — FreeRDP 統合 RDP クライアント。接続先プロファイル管理、入力サーバー（127.0.0.1:3390） |
| `input-pad/` | **WingRDP (input)** — キーボード＋タッチパッド。ローカル TCP でメインアプリへ入力転送 |

- 2 アプリは `127.0.0.1:3390` のローカル TCP（行区切り JSON）で入力イベントを転送
- RDP 接続確立時にパッドを自動起動（サブ画面 / Display 4）
- 入力側の「切断」ボタンでメインに切断要求を送信

## 必要なもの

- JDK 17（Temurin 等）
- Android SDK（platform 34、build-tools 34.0.0、platform-tools）
- NDK r26c（26.3.11579264）
- CMake 3.22.1 + Ninja（sdkmanager のもの）
- OpenSSL 1.1.1w ソース（arm64 向けクロスビルド用）
- FreeRDP 2.11.2 ソース
- （OpenSSL ビルド時のみ）Windows 用 perl — Git Bash の MSYS perl は perl モジュールが
  足りないため、[Strawberry Perl portable](https://strawberryperl.com/) を推奨

## パス設定箇所（フォーク時に変更）

| 場所 | 内容 |
|---|---|
| `local.properties` | `sdk.dir`（Android SDK パス） |
| `main-client/build.gradle.kts` | `FREERDP_INSTALL_ROOT`（FreeRDP install prefix） |
| `main-client/build.gradle.kts` | `ndkVersion` |
| `main-client/src/main/cpp/CMakeLists.txt` | 事前ビルド FreeRDP の IMPORTED パス（変数で渡す） |

ビルド済み `.so`（libfreerdp2.so / libwinpr2.so）は
`main-client/src/main/jniLibs/arm64-v8a/` に配置する。

## ビルド手順

### 1. OpenSSL 1.1.1w を arm64 向けにクロスビルド

```bash
# Git Bash (MSYS) を使用。perl は Strawberry Perl portable を推奨
export ANDROID_NDK_ROOT=<NDK パス>
export PERL5LIB=<補填モジュール配置>（MSYS perl を使う場合）
export PATH="<NDK>/toolchains/llvm/prebuilt/windows-x86_64/bin:$PATH"

# NDK には aarch64-linux-android-gcc ラッパーが無いため clang をコピーして補う
cp aarch64-linux-android28-clang{,.cmd} → aarch64-linux-android-gcc{,.cmd}

cd openssl-src-111
perl Configure android-arm64 no-shared no-tests -D__ANDROID_API__=28 --prefix=<prefix>
make -j8 libcrypto.a libssl.a   # apps は不要。ar はコマンドライン長制限対策で response file 推奨
```

生成された `libcrypto.a` / `libssl.a` は `<root>/lib/` にコピー（標準レイアウト）。

### 2. FreeRDP 2.11 を arm64 向けにクロスビルド

```bash
cmake -S freerdp -B freerdp-build-arm64 -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_INSTALL_PREFIX=<prefix> \
  -DOPENSSL_ROOT_DIR=<OpenSSL root> \
  -DWITH_CLIENT=OFF -DWITH_SERVER=OFF -DWITH_SAMPLE=OFF -DWITH_TESTING=OFF \
  -DWITH_CHANNELS=OFF -DWITH_DYNAMIC_CHANNELS=OFF -DWITH_WINPR_TOOLS=OFF

ninja libfreerdp/libfreerdp2.so winpr/libwinpr/libwinpr2.so
```

client/common は WITH_CLIENT=OFF でもビルドされるため、全体ビルドではなく
core の 2 つの .so をターゲット指定してビルドし、手動で install 構成を作る:

```
install/lib/libfreerdp2.so, libwinpr2.so
install/include/  ← freerdp/include, winpr/include, 生成ヘッダ（winpr/include/winpr/wtypes.h 等）
```

注意: 生成ヘッダ（wtypes.h、opensslconf.h、bn_conf.h、dso_conf.h など）が
0 バイトのまま残ることがある（dofile 失敗時に空ファイルが残る）。
ビルド失敗時は空の生成ヘッダを削除してから make し直すこと。

### 3. Gradle ビルド

```bash
./gradlew assembleDebug
adb install -r main-client/build/outputs/apk/debug/main-client-debug.apk
adb install -r input-pad/build/outputs/apk/debug/input-pad-debug.apk
```

## 使用方法

1. WingRDP (display) を起動し、接続先（ホスト/ユーザー/パスワード）を設定 → 「接続」
   - 接続先は「接続先を保存」でプロファイル化できる（Spinner から選択）
2. RDP 接続が確立すると WingRDP (input) がサブ画面に自動起動する
   - **注意: WingRDP (input) はセカンドスクリーン（下画面）に表示されていないと動作しません。**
     メイン画面に表示されている場合、入力は RDP セッションに届きません。
     （誤ってメイン画面で起動した場合、input 側が自動でセカンド画面へ再配置しますが、
     正しくサブ画面に表示されているか確認してください）
3. 下画面のキーボード＋タッチパッドで操作:
   - 左端縦列: 半/全・Tab・Ctrl・Shift
   - 下段: Alt・Win・Space・Ent
   - キー長押しで記号入力（キー左上の副ラベル表示）
   - パッド: 1 本指スライド＝移動、タップ＝左クリック、2 本指タップ＝右クリック、
     2 本指スライド＝スクロール、長押し＝ドラッグ
   - status 行: Fn（レイヤー切替）、切断（メインに切断要求）

## 既知の制限

- 描画はソフトウェア GDI のフレームバッファ blit（RemoteFX/H.264 未対応）
- 接続先パスワードは平文で SharedPreferences に保存（端末内のみ。暗号化は未実装）
- `=` は JIS キーボードに物理キーが無いため長押し記号から省略
- テキストカーソル（I ビーム）への自動切替はキャッシュ再表示のみで正常動作しない場合がある

## ライセンス

Apache License 2.0 — [LICENSE](LICENSE)

- [FreeRDP](https://github.com/FreeRDP/FreeRDP)（Apache License 2.0）
- [OpenSSL](https://github.com/openssl/openssl)（Apache License 2.0）
