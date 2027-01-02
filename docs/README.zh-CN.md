<div align="center">

<img src="../res/drawable-nodpi/orbit.webp" width="112" alt="PadCast">

# PadCast

[한국어](../README.md) | [English](README.en.md) | **简体中文** | [繁體中文](README.zh-TW.md) | [日本語](README.ja.md) | [ไทย](README.th.md)

在连接同一 Wi-Fi 的安卓平板上查看 iPhone 屏幕的 RTMP 屏幕镜像应用。

[下载 APK](https://github.com/WaraGe/PadCast/raw/main/dist/PadCast-0.1.0.apk) · [SHA-256](../dist/PadCast-0.1.0.apk.sha256)

Android 9 及以上 · 韩语 / English · v0.1.0

</div>

## 主要功能

- **RTMP 接收** — 通过平板的 1935 端口接收 RTMP 流并实时播放。
- **H.264 · AAC 播放** — 使用 Android MediaCodec 解码视频和音频。
- **串流密钥** — 每次开启接收都会生成新的 8 位密钥，只接收密钥正确的发送端。
- **复制地址 · 二维码** — 可复制 RTMP 地址或显示为二维码。
- **播放信息** — 点击画面可查看分辨率、帧率和接收码率（Mbps），并可切换静音。

## 支持环境

- Android 9（API 28）及以上设备（建议平板），普通 Wi-Fi（私有 IPv4）
- iPhone 需另装 RTMP 屏幕发送应用（如 Larix Screencaster）
- 视频 H.264，音频 AAC

## 安装

1. 点击上方**下载 APK** 获取 `PadCast-0.1.0.apk`。
2. 在平板上打开该文件，如提示则允许安装未知来源应用，然后安装。
3. 在主屏幕打开 PadCast。

## 使用方法

1. 将 iPhone 和平板连接到**同一 Wi-Fi**，在平板打开 PadCast 并点击**开始接收**。画面上会显示 RTMP 地址（`rtmp://...:1935/live/12345678`）和 8 位串流密钥。
2. 在 iPhone 打开 RTMP 发送应用，新建连接并输入完整地址，直到最后的数字。如需分开填写服务器和密钥，请查看 PadCast 的**使用说明**标签。
3. 视频选择 **H.264**，音频选择 **AAC**，开始时建议 720p · 30 fps · 3–5 Mbps。在 iPhone 上允许本地网络访问和屏幕广播。
4. 出现画面后点击屏幕，可查看静音、分辨率、帧率和接收码率。
5. 结束时先在 iPhone 停止广播，再在平板点击**停止接收**。

更新内容见[提交记录](https://github.com/WaraGe/PadCast/commits/main)。

<details>
<summary>连接不上时</summary>

| 症状 | 检查内容 |
| --- | --- |
| 无法开启接收 | 连接普通 Wi-Fi，并关闭其他占用 1935 端口的接收应用。 |
| 密钥错误 | 每次重新开启接收密钥都会变化，开头的 0 也要输入。 |
| 等待连接 | 检查路由器是否开启访客隔离，以及 iPhone 的本地网络权限。 |
| 黑屏或无声 | 改用 H.264 而不是 HEVC。受保护内容和应用音频共享可能受限。 |

</details>

<details>
<summary>权限与注意事项</summary>

- **权限**：只需网络和网络状态两项，不访问存储、麦克风或联系人。
- 每次只接收一台发送设备，且仅在私有 IPv4 网络内工作。切换到其他应用导致 PadCast 画面停止时，接收也会结束。
- 普通 RTMP 不加密。请只在信任的网络中使用，不要把 1935 端口公开到互联网。通知和个人信息也可能出现在画面上。
- 不会把视频保存为文件或转发到服务器。设备上只保存静音设置。
- 不会出现在 iPhone 控制中心的 AirPlay“屏幕镜像”列表中，需要能通过 RTMP 发送屏幕的 iPhone 应用；其免费时长和费用按该应用的政策。
- 二维码只是包含 RTMP 地址的文本，不会自动设置发送应用。
- 此 APK 使用开发证书签名。更换为签名不同的版本时，请先卸载旧版本。
- iPhone + OPPO Pad Mini 组合尚未经过真机验证。

</details>

<details>
<summary>开发与构建</summary>

- 源代码是 `src/` 下的 Java，资源在 `res/`，清单文件为根目录的 `AndroidManifest.xml`。
- 在装有 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0 的 Linux 环境中运行 `bash build.sh` 构建。详细步骤见[构建与验证](BUILD.md)。

</details>

二维码使用 [ZXing Core 3.5.3](https://github.com/zxing/zxing) 生成。[Apache 2.0](ZXING-LICENSE.txt)
