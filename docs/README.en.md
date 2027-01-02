<div align="center">

<img src="../res/drawable-nodpi/orbit.webp" width="112" alt="PadCast">

# PadCast

[한국어](../README.md) | **English** | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md) | [日本語](README.ja.md) | [ไทย](README.th.md)

View your iPhone screen on an Android tablet connected to the same Wi-Fi.

[Download APK](https://github.com/WaraGe/PadCast/raw/main/dist/PadCast-0.1.0.apk) · [SHA-256](../dist/PadCast-0.1.0.apk.sha256)

Android 9 or later · Korean / English · v0.1.0

</div>

## Features

- **RTMP receiver** — plays an RTMP stream received on port 1935 of the tablet right on screen.
- **H.264 · AAC playback** — decodes video and audio with Android MediaCodec.
- **Stream key** — a new 8-digit key is created each time the receiver starts; only senders with the right key are accepted.
- **Copy URL · QR** — copy the RTMP URL or show it as a QR code.
- **Playback info** — tap the video to see resolution, frame rate and receiving bitrate (Mbps) and to toggle mute.

## Requirements

- Android 9 (API 28) or later device (tablet recommended), regular Wi-Fi (private IPv4)
- iPhone with an RTMP broadcasting app installed (such as Larix Screencaster)
- Video H.264, audio AAC

## Install

1. Download `PadCast-0.1.0.apk` from the **Download APK** link above.
2. Open the file on the tablet, allow installs from this source if asked, and install it.
3. Open PadCast from the Home screen.

## How to use

1. Connect the iPhone and tablet to the **same Wi-Fi**, open PadCast on the tablet and tap **Start receiver**. The screen shows the RTMP URL (`rtmp://...:1935/live/12345678`) and an 8-digit stream key.
2. Open an RTMP broadcasting app on the iPhone and enter the full URL, through the last digits, as a new connection. With separate server and key fields, see the **Guide** tab in PadCast.
3. Set video to **H.264** and audio to **AAC**. To start, 720p · 30 fps · 3–5 Mbps is recommended. Allow Local Network access and screen broadcasting on the iPhone.
4. When video appears, tap the screen to check mute, resolution, frame rate and receiving bitrate.
5. To finish, stop broadcasting on the iPhone and tap **Stop receiver** on the tablet.

See the [commit history](https://github.com/WaraGe/PadCast/commits/main) for changes.

<details>
<summary>Troubleshooting</summary>

| Symptom | Check |
| --- | --- |
| Receiver won't start | Connect to a regular Wi-Fi and close other receiver apps using port 1935. |
| Wrong key | The key changes each time the receiver restarts. Enter leading zeros as well. |
| Waiting for a connection | Check the router's guest isolation and the iPhone's Local Network permission. |
| Black screen or no sound | Select H.264 instead of HEVC. Protected content and app audio sharing may be restricted. |

</details>

<details>
<summary>Permissions and notes</summary>

- **Permissions**: only internet and network state. No access to storage, microphone or contacts.
- Accepts one sender at a time on a private IPv4 network. If PadCast goes to the background and its screen stops, the receiver ends.
- Plain RTMP is not encrypted. Use it only on a trusted network and do not expose port 1935 to the internet. Notifications and private information may appear on screen.
- Does not record video to a file or relay it to any server. The only setting stored on the device is mute.
- It does not appear in the iPhone Control Center AirPlay Screen Mirroring list. An iPhone app that sends the screen over RTMP is required; free time and pricing follow that app's policy.
- The QR code holds the RTMP URL as text and does not configure the sender app.
- This APK is signed with a development certificate. To switch to a build with a different signature, uninstall the existing version first.
- The iPhone + OPPO Pad Mini combination has not been tested on physical devices yet.

</details>

<details>
<summary>Development and build</summary>

- Source is Java under `src/`, resources under `res/`, and the manifest is `AndroidManifest.xml` at the root.
- Build with `bash build.sh` on Linux with JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. See [Build and verification](BUILD.md) for details.

</details>

QR codes are generated with [ZXing Core 3.5.3](https://github.com/zxing/zxing). [Apache 2.0](ZXING-LICENSE.txt)
