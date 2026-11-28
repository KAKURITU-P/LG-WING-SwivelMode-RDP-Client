# Building WingRDP

Developer setup and build notes. For installation and app usage, see [README.md](README.md) or [README.en.md](README.en.md).

## Toolchain

- JDK 17
- Android SDK platform 34 and build-tools 34.0.0
- Android NDK 26.3.11579264
- CMake 3.22.1 and Ninja
- FreeRDP 2.11.2 Android arm64 libraries, built with OpenSSL 1.1.1w

Set `sdk.dir` in `local.properties`. Set `FREERDP_INSTALL_ROOT` to the FreeRDP install prefix containing `include/` and `lib/`:

```powershell
./gradlew.bat "-PFREERDP_INSTALL_ROOT=H:/path/to/freerdp-install" assembleRelease
```

The equivalent environment variable is also supported. The default is `freerdp-media-install` under the repository root.

Required native libraries in `main-client/src/main/jniLibs/arm64-v8a/`:

```text
libfreerdp-client2.so
libfreerdp2.so
libwinpr2.so
```

The application builds `libwingrdp.so` through CMake. Its FreeRDP CMake targets use the same `FREERDP_INSTALL_ROOT` property.

## Release signing

Both release variants currently use the developer machine's Android debug keystore. Keep that key to publish in-place updates. For a wider distribution, configure and securely back up a dedicated release keystore before publishing.

## Cross-building FreeRDP

FreeRDP is built for `arm64-v8a`, Android API 28, with RDPGFX, RDPSND, MediaCodec, and OpenSL ES enabled. H.264 hardware decoding is used when the server negotiates and sends H.264. Audio uses the OpenSL ES backend. See `TODO.md` for Windows/NDK build pitfalls from this project.
