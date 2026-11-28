# LG-WING-SwivelMode-RDP-Client

An RDP client designed for the LG Wing in swivel mode. WingRDP shows the Windows session on the main display and turns the secondary display into a keyboard and touchpad.

Latest release: [v1.0.0](https://github.com/KAKURITU-P/LG-WING-SwivelMode-RDP-Client/releases/tag/v1.0.0)

The app follows the device language: Japanese devices show Japanese; all other languages fall back to English.

## Apps

| Module | Purpose |
| --- | --- |
| `main-client/` | WingRDP Display: FreeRDP client, encrypted connection presets, and local input server at `127.0.0.1:3390` |
| `input-pad/` | WingRDP Input: keyboard and touchpad that sends input to the Display app over local TCP |

When an RDP session connects, the Input app launches on the secondary display. Use its Disconnect, Haptics, and Display Touch controls as needed.

## Requirements

- LG Wing running Android 9 or later; swivel mode and the secondary display are required
- JDK 17, Android SDK platform 34, Android NDK 26.3, CMake 3.22.1, and Ninja
- FreeRDP 2.11.2 Android arm64 libraries; OpenSSL 1.1.1w is used for the FreeRDP build

## Build

Set `sdk.dir` in `local.properties`, then build both release APKs:

```bash
./gradlew -PFREERDP_INSTALL_ROOT=../freerdp-media-install assembleRelease
```

The Display APK uses FreeRDP's RDPGFX pipeline with Android MediaCodec for H.264 hardware decoding when the server negotiates and sends H.264. Remote audio uses FreeRDP rdpsnd with OpenSL ES.

Both APKs are signed with the developer's Android debug key. Keep the same key to publish in-place updates; a different signing key requires uninstalling existing copies first. Use a dedicated release key for public distribution.

## Use

1. Open WingRDP (Display), select a saved preset or enter the host, username, and password, then tap **Connect**.
2. The Input app opens on the secondary display when the RDP session connects.
3. Type with the QWERTY keyboard. Use the Fn and `?123` layers for shortcuts and symbols. Ctrl, Alt, and Win are on the bottom row.
4. Use the center of the touchpad for pointer movement and clicks. The right edge is a one-finger scroll strip; two-finger scrolling also works.

Connection presets are stored in Android Keystore-backed encrypted preferences. Do not commit `conn.json` or any file containing connection credentials.

## Known limitation

Automatic text-cursor (I-beam) changes can fail on some remote environments.

## License

Apache License 2.0. See [LICENSE](LICENSE). FreeRDP and OpenSSL are also licensed under Apache License 2.0.
