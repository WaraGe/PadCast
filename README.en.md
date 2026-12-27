<div align="center">

<img src="res/drawable-nodpi/orbit.webp" width="112" alt="PadCast">

# PadCast

[한국어](README.md) · **English**

Watch your iPhone screen on an Android tablet over the same Wi-Fi network.

[Download test APK](https://github.com/WaraGe/PadCast/raw/main/dist/PadCast-0.1.0.apk) · [SHA-256](dist/PadCast-0.1.0.apk.sha256) · [Build and tests](docs/BUILD.md)

Android 9+ · 한국어 / English · v0.1.0

</div>

## Connect

PadCast receives RTMP. It does not appear in the iPhone AirPlay screen mirroring menu.

1. Connect both devices to the same Wi-Fi network. Tap **Start receiver** on the tablet.
2. Open an RTMP screen sender such as [Larix Screencaster](https://apps.apple.com/app/id1477313005) on iPhone. Create a connection with the complete URL shown by PadCast. The **Guide** tab lists the server and key separately if needed.
3. Choose **H.264** video and **AAC** audio. Start with 720p at 30 fps and 3–5 Mbps.
4. Allow local network access and start a screen broadcast on iPhone. Tap the video to mute, stop or check resolution, frame rate and incoming bitrate.
5. End the broadcast on iPhone and tap **Stop receiver** on the tablet.

Third-party senders may impose time limits or fees. The QR contains the RTMP URL as plain text. It does not automatically configure a sender.

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| Cannot start | Use a private Wi-Fi network. Close other apps using port 1935. |
| Key rejected | Enter all eight digits including leading zeros. Restarting reception changes the key. |
| Still waiting | Check guest network isolation and the sender’s Local Network permission. |
| Blank or silent | Choose H.264 instead of HEVC. Some apps restrict protected content or audio. |

## Scope

- One sender per session on private IPv4. Reception stops when the app is stopped in the background.
- Plain RTMP is unencrypted. Use trusted networks and do not expose port 1935 to the internet. Consider hiding notifications before sharing.
- No recording or relaying. Only your mute preference is saved.
- The APK uses a development certificate. Uninstall before switching to a differently signed build. Physical iPhone and OPPO Pad Mini interoperability is unverified.

QR generation uses [ZXing Core 3.5.3](https://github.com/zxing/zxing) under [Apache 2.0](docs/ZXING-LICENSE.txt).
