<div align="center">

<img src="../res/drawable-nodpi/orbit.webp" width="112" alt="PadCast">

# PadCast

[한국어](../README.md) | [English](README.en.md) | [简体中文](README.zh-CN.md) | **繁體中文** | [日本語](README.ja.md) | [ไทย](README.th.md)

在連接同一 Wi-Fi 的 Android 平板上查看 iPhone 畫面的 RTMP 螢幕鏡像應用程式。

[下載 APK](https://github.com/WaraGe/PadCast/raw/main/dist/PadCast-0.1.0.apk) · [SHA-256](../dist/PadCast-0.1.0.apk.sha256)

Android 9 以上 · 韓文 / English · v0.1.0

</div>

## 主要功能

- **RTMP 接收** — 透過平板的 1935 埠接收 RTMP 串流並即時播放。
- **H.264 · AAC 播放** — 使用 Android MediaCodec 解碼視訊與音訊。
- **串流金鑰** — 每次開啟接收都會產生新的 8 位數金鑰，只接受金鑰正確的傳送端。
- **複製位址 · QR** — 可複製 RTMP 位址或顯示為 QR 碼。
- **播放資訊** — 點選畫面可查看解析度、影格率與接收位元率（Mbps），並可切換靜音。

## 支援環境

- Android 9（API 28）以上裝置（建議平板），一般 Wi-Fi（私有 IPv4）
- iPhone 需另裝 RTMP 螢幕傳送應用程式（如 Larix Screencaster）
- 視訊 H.264，音訊 AAC

## 安裝

1. 點選上方**下載 APK** 取得 `PadCast-0.1.0.apk`。
2. 在平板上開啟該檔案，如有提示則允許安裝不明來源應用程式，然後安裝。
3. 從主畫面開啟 PadCast。

## 使用方式

1. 將 iPhone 與平板連接到**同一 Wi-Fi**，在平板開啟 PadCast 並點選**開始接收**。畫面會顯示 RTMP 位址（`rtmp://...:1935/live/12345678`）與 8 位數串流金鑰。
2. 在 iPhone 開啟 RTMP 傳送應用程式，新增連線並輸入完整位址直到最後的數字。若伺服器與金鑰分開填寫，請查看 PadCast 的**使用說明**分頁。
3. 視訊選擇 **H.264**，音訊選擇 **AAC**，開始時建議 720p · 30 fps · 3–5 Mbps。在 iPhone 上允許區域網路存取與螢幕廣播。
4. 出現畫面後點選螢幕，可查看靜音、解析度、影格率與接收位元率。
5. 結束時先在 iPhone 停止廣播，再於平板點選**停止接收**。

更新內容見[提交紀錄](https://github.com/WaraGe/PadCast/commits/main)。

<details>
<summary>無法連線時</summary>

| 症狀 | 檢查內容 |
| --- | --- |
| 無法開啟接收 | 連接一般 Wi-Fi，並關閉其他使用 1935 埠的接收應用程式。 |
| 金鑰錯誤 | 每次重新開啟接收金鑰都會改變，開頭的 0 也要輸入。 |
| 等待連線 | 檢查路由器是否開啟訪客隔離，以及 iPhone 的區域網路權限。 |
| 黑畫面或無聲 | 改用 H.264 而非 HEVC。受保護內容與應用程式音訊分享可能受限。 |

</details>

<details>
<summary>權限與注意事項</summary>

- **權限**：只需網路與網路狀態兩項，不存取儲存空間、麥克風或聯絡人。
- 一次只接收一台傳送裝置，且僅在私有 IPv4 網路內運作。切換到其他應用程式使 PadCast 畫面停止時，接收也會結束。
- 一般 RTMP 不加密。請只在信任的網路使用，不要把 1935 埠公開到網際網路。通知與個人資訊也可能出現在畫面上。
- 不會把影片儲存為檔案或轉送到伺服器。裝置上只儲存靜音設定。
- 不會出現在 iPhone 控制中心的 AirPlay「螢幕鏡像」清單，需要能透過 RTMP 傳送畫面的 iPhone 應用程式；其免費時長與費用依該應用程式規定。
- QR 碼只是包含 RTMP 位址的文字，不會自動設定傳送應用程式。
- 此 APK 以開發用憑證簽署。換成簽章不同的版本時，請先解除安裝舊版本。
- iPhone + OPPO Pad Mini 組合尚未經過實機驗證。

</details>

<details>
<summary>開發與建置</summary>

- 原始碼為 `src/` 下的 Java，資源在 `res/`，資訊清單為根目錄的 `AndroidManifest.xml`。
- 在具備 JDK 17、Android SDK Platform 35 與 Build Tools 35.0.0 的 Linux 環境執行 `bash build.sh` 建置。詳細步驟見[建置與驗證](BUILD.md)。

</details>

QR 碼使用 [ZXing Core 3.5.3](https://github.com/zxing/zxing) 產生。[Apache 2.0](ZXING-LICENSE.txt)
