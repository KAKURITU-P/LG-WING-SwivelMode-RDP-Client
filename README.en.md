# WingRDP

An RDP client for the LG Wing in swivel mode. It shows your Windows PC on the main display and a keyboard and touchpad on the secondary display.

Latest release: [v1.1.0](https://github.com/KAKURITU-P/LG-WING-SwivelMode-RDP-Client/releases/tag/v1.1.0)

The app follows the device language. Japanese devices show Japanese; other languages fall back to English.

## Install

1. Download **both the Display APK and the Input APK** from [GitHub Releases](https://github.com/KAKURITU-P/LG-WING-SwivelMode-RDP-Client/releases).
2. Install both APKs on your LG Wing. If Android asks, allow the app you used to open the APK to install apps.
3. Open the phone into swivel mode.

This app expects the LG Wing secondary display.

## Connect

1. Open **WingRDP (Display)**.
2. Select a saved connection from **Connection presets**, or enter the host name/IP address, username, and password.
3. To save a connection, enter a preset name and tap **Save connection**. Credentials are stored in encrypted storage on the phone.
4. Tap **Connect**. After the RDP session connects, **WingRDP (Input)** opens on the lower display.

Enable Remote Desktop on the Windows PC and make sure the phone can reach it over the same LAN or a VPN.

## Controls

### Keyboard

- The default layout is QWERTY. Ctrl, Alt, and Win are on the bottom row.
- Tap `?123` for symbols; tap `ABC` to return to letters.
- Tap `Fn` for F1–F12, arrow keys, Home/End, Page Up/Down, and other editing keys.
- Long-press a key to type the faint symbol shown in its upper-left corner.
- The Japanese input key is labeled `JPN` in English.

### Touchpad

- Move one finger in the center: move the pointer
- Tap once: left click
- Tap with two fingers: right click
- Long-press and move: drag
- Move one finger vertically in the right-edge strip: scroll
- Move two fingers: scroll

### Input controls

- **Display touch ON/OFF**: Enable or disable tapping the main display to click the remote PC. This does not affect the Input touchpad.
- **Haptics ON/OFF**: Toggle keyboard and touchpad vibration.
- **Disconnect**: End the RDP session.

## Check for updates

Tap **Check for updates** in the Display app. If a newer release is available, the official GitHub release page opens. Download and install both the Display and Input APKs when updating.

## Troubleshooting

- **Input opens on the main display**: Move it to the lower display, or reopen WingRDP Input from the app list while the phone is in swivel mode.
- **No secondary display is found**: Put the LG Wing in swivel mode, then reopen the Display app.
- **Cannot connect to the PC**: Check Remote Desktop settings, the host/IP, username and password, Windows Firewall, and LAN/VPN connectivity.
- **APK update fails**: Use APKs from the official release and update both apps. Moving to APKs signed with a different key requires uninstalling the existing apps first.

## Notes

- MediaCodec hardware-decodes H.264 when the server negotiates and sends H.264. Audio uses FreeRDP OpenSL ES.
- The negotiated codec depends on the RDP server.
- Developer and build instructions are in [BUILDING.md](BUILDING.md).
- To build a custom Input app, see the [input protocol specification and Kotlin sample](docs/INPUT_PROTOCOL.md). Launch your app separately; it connects to Display directly.

## Open-source licenses

Open the Display app's connection form and tap **Open source licenses** to view the full license texts bundled for FreeRDP and OpenSSL. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for versions and license details.
# WingRDP

An RDP client for the LG Wing in swivel mode. It shows your Windows PC on the main display and a keyboard and touchpad on the secondary display.

Latest release: [v1.1.0](https://github.com/KAKURITU-P/LG-WING-SwivelMode-RDP-Client/releases/tag/v1.1.0)

The app follows the device language. Japanese devices show Japanese; other languages fall back to English.

## Install

1. Download **both the Display APK and the Input APK** from [GitHub Releases](https://github.com/KAKURITU-P/LG-WING-SwivelMode-RDP-Client/releases).
2. Install both APKs on your LG Wing. If Android asks, allow the app you used to open the APK to install apps.
3. Open the phone into swivel mode.

This app expects the LG Wing secondary display.

## Connect

1. Open **WingRDP (Display)**.
2. Select a saved connection from **Connection presets**, or enter the host name/IP address, username, and password.
3. To save a connection, enter a preset name and tap **Save connection**. Credentials are stored in encrypted storage on the phone.
4. Tap **Connect**. The RDP connection starts when the phone is swivelled, then **WingRDP (Input)** opens on the lower display.

Enable Remote Desktop on the Windows PC and make sure the phone can reach it over the same LAN or a VPN.

## Controls

### Keyboard

- The layout follows the device language: JIS for Japanese, US for other languages. Ctrl, Alt, and Win are on the bottom row.
- Tap `?123` for symbols; tap `ABC` to return to letters.
- Tap `Fn` for F1–F12, arrow keys, Home/End, Page Up/Down, and other editing keys.
- Long-press a key to type the faint symbol shown in its upper-left corner.
- The Japanese input key is labeled `JPN` in English.

### Touchpad

- Move one finger in the center: move the pointer
- Tap once: left click
- Tap with two fingers: right click
- Long-press and move: drag
- Move one finger vertically in the right-edge strip: scroll
- Move two fingers: scroll

### Input controls

- **Display touch ON/OFF**: Enable or disable tapping the main display to click the remote PC. This does not affect the Input touchpad.
- **Haptics ON/OFF**: Toggle keyboard and touchpad vibration.
- **Disconnect**: End the RDP session.

## Check for updates

Tap **Check for updates** in the Display app. If a newer release is available, the official GitHub release page opens. Download and install both the Display and Input APKs when updating.

## Troubleshooting

- **Input opens on the main display**: Move it to the lower display, or reopen WingRDP Input from the app list while the phone is in swivel mode.
- **No secondary display is found**: Put the LG Wing in swivel mode, then reopen the Display app.
- **Cannot connect to the PC**: Check Remote Desktop settings, the host/IP, username and password, Windows Firewall, and LAN/VPN connectivity.
- **APK update fails**: Use APKs from the official release and update both apps. Moving to APKs signed with a different key requires uninstalling the existing apps first.

## Notes

- MediaCodec hardware-decodes H.264 when the server negotiates and sends H.264. Audio uses FreeRDP OpenSL ES.
- The negotiated codec depends on the RDP server.
- Developer and build instructions are in [BUILDING.md](BUILDING.md).
- To build a custom Input app, see the [input protocol specification and Kotlin sample](docs/INPUT_PROTOCOL.md). Launch your app separately; it connects to Display directly.

## Open-source licenses

Open the Display app's connection form and tap **Open source licenses** to view the full license texts bundled for FreeRDP and OpenSSL. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for versions and license details.
