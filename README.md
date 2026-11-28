# LG-WING-SwivelMode-RDP-Client

LG Wing のスイベルモード向け RDP クライアント。
上画面に Windows セッションを表示し、下画面をキーボード＋タッチパッドとして使う
2 アプリ構成のクライアント。FreeRDP ベース。

最新リリース: [v1.0.0](https://github.com/KAKURITU-P/LG-WING-SwivelMode-RDP-Client/releases/tag/v1.0.0)

表示言語は端末の言語設定に従います。日本語設定では日本語、それ以外では英語で表示します。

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
- 接続プロファイルは Android Keystore-backed の暗号化ストレージに保存
- 表示言語は端末設定に追従（日本語、その他は英語）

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
| Gradle property / environment variable | `FREERDP_INSTALL_ROOT`（FreeRDP install prefix。未指定時はプロジェクト直下の `freerdp-media-install`） |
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
  -DWITH_CHANNELS=ON -DWITH_CLIENT_CHANNELS=ON -DBUILTIN_CHANNELS=ON \
  -DCHANNEL_RDPGFX=ON -DCHANNEL_RDPSND=ON -DCHANNEL_DRDYNVC=ON \
  -DWITH_MEDIACODEC=ON -DWITH_OPENSLES=ON -DWITH_FFMPEG=OFF \
  -DWITH_WINPR_TOOLS=OFF

cmake --build freerdp-build-arm64 --target freerdp-client freerdp winpr --parallel 8
cmake --install freerdp-build-arm64
```

GDI はソフトウェア描画のまま、H.264 デコードを Android MediaCodec に渡す RDPGFX
Graphics Pipeline を使います。音声は rdpsnd と OpenSL ES で出力します。Gradle の
`FREERDP_INSTALL_ROOT` は install prefix を指し、次の共有ライブラリを
`main-client/src/main/jniLibs/arm64-v8a/` に配置します:

```
install/lib/libfreerdp-client2.so, libfreerdp2.so, libwinpr2.so
```


### 3. Gradle ビルド

```bash
./gradlew -PFREERDP_INSTALL_ROOT=../freerdp-media-install assembleRelease
adb install -r main-client/build/outputs/apk/release/main-client-release.apk
adb install -r input-pad/build/outputs/apk/release/input-pad-release.apk
```

両 Release APK は開発用 debug keystore で署名されます。更新配布を継続するには、この鍵を安全に保管してください。鍵を失うと既存インストールを更新できなくなるため、公開配布向けには専用の署名鍵を設定してください。

## 使用方法

1. WingRDP (display) を起動し、「接続先を保存」の上にあるプルダウンから登録済み接続先を選択するか、ホスト・ユーザー名・パスワードを入力して「接続」
   - 新しい接続先は名前を入力して「接続先を保存」。選択中の接続先は「選択中を削除」で消去できます。
   - 接続情報は端末内の暗号化ストレージに保存されます。認証情報を含む `conn.json` はリポジトリに置かないでください。
2. RDP 接続が確立すると WingRDP (input) がサブ画面に自動起動する
   - **注意: WingRDP (input) はセカンドスクリーン（下画面）に表示されていないと動作しません。**
     メイン画面に表示されている場合、入力は RDP セッションに届きません。
     （誤ってメイン画面で起動した場合、input 側が自動でセカンド画面へ再配置しますが、
     正しくサブ画面に表示されているか確認してください）
3. 下画面のキーボード＋タッチパッドで操作:
   - QWERTY 配列、最下段に Ctrl・Alt・Win、長押し可能な Fn レイヤーと記号レイヤー
   - パッド中央: 1 本指スライド＝ポインター、タップ＝左クリック、2 本指タップ＝右クリック、長押し＝ドラッグ
   - パッド右端: 1 本指の縦スクロール帯。2 本指スクロールも使用できます。
   - Input の切替で Disp 側の画面タッチを ON/OFF。触覚フィードバックも設定できます。
   - RDP 接続中は Disp の表示を全画面化します。接続を切るとシステムバーを戻します。

## 既知の制限

- H.264 は RDPGFX と Android MediaCodec のハードウェアデコードに対応。実際に使われるかはサーバーとのネゴシエーションと配信コーデックに依存します。
- 音声出力は FreeRDP rdpsnd の OpenSL ES バックエンドを使用します。
- テキストカーソル（I ビーム）への自動切替はキャッシュ再表示のみで正常動作しない場合がある

## ライセンス

Apache License 2.0 — [LICENSE](LICENSE)

- [FreeRDP](https://github.com/FreeRDP/FreeRDP)（Apache License 2.0）
- [OpenSSL](https://github.com/openssl/openssl)（Apache License 2.0）
