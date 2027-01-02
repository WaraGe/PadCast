<div align="center">

**한국어** | [English](docs/README.en.md) | [简体中文](docs/README.zh-CN.md) | [繁體中文](docs/README.zh-TW.md) | [日本語](docs/README.ja.md) | [ไทย](docs/README.th.md)

<img src="res/drawable-nodpi/orbit.webp" width="128" alt="PadCast">

# PadCast

**아이폰 화면을 같은 Wi-Fi의 안드로이드 태블릿에서 보는 RTMP 화면 미러링 앱입니다.**

Android 9+ · v0.1.0

[![APK 내려받기](https://img.shields.io/badge/APK_%EB%82%B4%EB%A0%A4%EB%B0%9B%EA%B8%B0-0.1.0-111827?style=for-the-badge&logo=android&logoColor=white)](https://github.com/WaraGe/PadCast/raw/main/dist/PadCast-0.1.0.apk)　[![SHA-256](https://img.shields.io/badge/SHA--256_%ED%99%95%EC%9D%B8-1ac9c454-087B76?style=for-the-badge&logo=gnubash&logoColor=white)](dist/PadCast-0.1.0.apk.sha256)

[화면](#앱-화면) · [설치](#install) · [사용법](#usage) · [주요 기능](#features) · [연결이 안 될 때](#help) · [변경 기록](https://github.com/WaraGe/PadCast/commits/main)

</div>

PadCast는 안드로이드 태블릿을 RTMP 수신기로 만듭니다. 태블릿의 1935 포트로 들어온 H.264·AAC 스트림을 화면에 바로 재생하고, 아이폰에서는 RTMP로 화면을 보내는 앱(Larix Screencaster 등)으로 송신합니다. 같은 Wi-Fi 안에서만 동작하며 영상을 저장하거나 외부로 재전송하지 않습니다.

## 앱 화면

<div align="center">

<table align="center">
  <tr>
    <td align="center"><img src="docs/screenshots/padcast-01-idle.png" width="230" alt="수신 탭 (수신 꺼짐)"><br><sub>수신 대기</sub></td>
    <td align="center"><img src="docs/screenshots/padcast-02-stream-key.png" width="230" alt="수신 중 스트림 키와 RTMP 주소"><br><sub>스트림 키 · RTMP 주소</sub></td>
    <td align="center"><img src="docs/screenshots/padcast-03-qr.png" width="230" alt="RTMP 주소 QR 코드"><br><sub>RTMP 주소 QR</sub></td>
  </tr>
</table>

<table align="center">
  <tr>
    <td align="center"><img src="docs/screenshots/padcast-04-guide.png" width="230" alt="사용법 탭"><br><sub>사용법</sub></td>
    <td align="center"><img src="docs/screenshots/padcast-05-settings.png" width="230" alt="설정 탭"><br><sub>설정</sub></td>
    <td align="center"><img src="docs/screenshots/padcast-tour.gif" width="230" alt="수신 시작부터 QR까지 시연 GIF"><br><sub>수신 시작 → QR (GIF)</sub></td>
  </tr>
</table>

<sub>실제 Android 에뮬레이터(태블릿 1080×1728)에서 v0.1.0 APK를 실행해 캡처한 화면입니다.</sub>

</div>

<a id="features"></a>

## 주요 기능

| 기능 | 설명 |
| --- | --- |
| **RTMP 수신** | 태블릿의 1935 포트로 들어온 RTMP 스트림을 화면에 바로 재생합니다. 한 번에 한 송신 기기만 받습니다. |
| **H.264 · AAC 재생** | Android MediaCodec으로 영상과 소리를 디코딩합니다. |
| **스트림 키** | 수신을 켤 때마다 8자리 키가 새로 만들어지고, 키가 맞는 송신만 받습니다. |
| **주소 복사 · QR** | RTMP 주소(`rtmp://...:1935/live/12345678`)를 복사하거나 QR로 보여 줍니다. |
| **재생 정보** | 화면을 탭하면 해상도, 프레임 속도, 수신 속도(Mbps)를 확인하고 음소거를 바꿉니다. |
| **가벼운 권한** | 인터넷과 네트워크 상태 확인 두 가지 권한만 요청하며 저장소·마이크·연락처에는 접근하지 않습니다. |

## 지원 환경

| 항목 | 내용 |
| --- | --- |
| 수신 기기 | Android 9(API 28) 이상 안드로이드 기기(태블릿 권장), 일반 Wi-Fi(사설 IPv4) |
| 송신 기기 | 아이폰 + RTMP로 화면을 보내는 앱(Larix Screencaster 등) |
| 스트림 형식 | 영상 H.264, 소리 AAC (HEVC 미지원) |
| 네트워크 | 같은 Wi-Fi 안, 1935 포트 사용, 게스트 격리 없는 공유기 |

<a id="install"></a>

## 설치

1. 위 **APK 내려받기**에서 `PadCast-0.1.0.apk`를 받습니다. ([SHA-256](dist/PadCast-0.1.0.apk.sha256) `1ac9c45405452639f16ce427c435c3aad3bb3c1c821ba9a7a23ba72afd78e828`)
2. 태블릿에서 이 파일을 열고, 필요하면 출처를 알 수 없는 앱 설치를 허용한 뒤 설치합니다.
3. 홈 화면에서 PadCast를 엽니다.

<a id="usage"></a>

## 사용법

1. 아이폰과 태블릿을 **같은 Wi-Fi**에 연결하고, 태블릿에서 PadCast를 열어 **수신 시작**을 누릅니다. 화면에 RTMP 주소(`rtmp://...:1935/live/12345678`)와 8자리 스트림 키가 나옵니다.
2. 아이폰에서 RTMP 송신 앱을 열고 새 연결에 주소를 마지막 숫자까지 입력합니다. 서버와 키가 나뉜 칸이면 PadCast의 **사용법** 탭을 확인하세요.
3. 송신 영상은 **H.264**, 소리는 **AAC**로 설정합니다. 처음에는 720p · 30 fps · 3–5 Mbps를 권장합니다. 아이폰에서 로컬 네트워크 접근과 화면 방송을 승인합니다.
4. 영상이 나오면 화면을 탭해 음소거, 해상도, 프레임 속도, 수신 속도를 확인합니다.
5. 끝낼 때는 아이폰에서 방송을 멈추고 태블릿에서 **수신 종료**를 누릅니다.

<a id="help"></a>

## 연결이 안 될 때

<details>
<summary><b>증상별 확인 사항</b></summary>

| 증상 | 확인할 내용 |
| --- | --- |
| 수신을 켤 수 없음 | 일반 Wi-Fi에 연결하고 1935 포트를 쓰는 다른 수신 앱을 닫습니다. |
| 키 오류 | 키는 수신을 다시 켤 때마다 바뀝니다. 앞자리 0도 그대로 입력합니다. |
| 연결 대기 중 | 공유기의 게스트 격리 여부와 아이폰의 로컬 네트워크 권한을 확인합니다. |
| 검은 화면 또는 무음 | HEVC 대신 H.264를 선택합니다. 보호 콘텐츠와 앱 오디오 공유는 제한될 수 있습니다. |

</details>

<details>
<summary><b>권한과 주의사항</b></summary>

- **권한**: 인터넷, 네트워크 상태 확인 두 가지뿐입니다. 저장소·마이크·연락처에는 접근하지 않습니다.
- 한 번에 한 송신 기기만 받고 사설 IPv4 네트워크 안에서만 동작합니다. 다른 앱으로 전환해 PadCast 화면이 중지되면 수신을 종료합니다.
- 일반 RTMP는 암호화되지 않습니다. 신뢰하는 네트워크에서만 사용하고 1935 포트를 인터넷에 공개하지 마세요. 알림과 개인정보가 화면에 나타날 수 있습니다.
- 영상을 파일로 저장하거나 외부 서버로 재전송하지 않습니다. 기기에 저장하는 설정은 소리 끄기뿐입니다.
- 아이폰 제어 센터의 AirPlay ‘화면 미러링’ 목록에는 나오지 않습니다. RTMP로 화면을 보내는 아이폰 앱이 필요하며, 송신 앱의 무료 사용 시간과 요금은 해당 앱 정책을 따릅니다.
- QR은 RTMP 주소를 담은 텍스트이며 송신 앱을 자동으로 설정하지 않습니다.
- 이 APK는 개발용 인증서로 서명했습니다. 서명이 다른 빌드로 바꿀 때는 기존 버전을 삭제한 뒤 설치하세요.
- 아이폰 + OPPO Pad Mini 조합은 아직 실기기 검증 전입니다.

</details>

## 개발과 빌드

- 소스는 `src/`의 Java, 리소스는 `res/`, 매니페스트는 루트의 `AndroidManifest.xml`입니다.
- 패키지: `dev.warage.padcast` · 버전 0.1.0 (versionCode 1)
- JDK 17, Android SDK Platform 35, Build Tools 35.0.0과 Linux 환경에서 `bash build.sh`로 빌드합니다. ZXing Core 3.5.3을 Maven Central에서 받아 SHA-256을 검증합니다.

<details>
<summary><b>빌드 · 서명 · 로컬 테스트 명령</b></summary>

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
# build/PadCast-unsigned.apk

bt="$ANDROID_HOME/build-tools/35.0.0"
"$bt/apksigner" sign --ks "$HOME/padcast.jks" --out build/PadCast.apk build/PadCast-unsigned.apk
"$bt/apksigner" verify --verbose --print-certs build/PadCast.apk
```

FFmpeg(libx264·ffprobe)가 있으면 `bash tests/test.sh`로 루프백 RTMP 수신을 시험할 수 있습니다. 자세한 절차와 태블릿 테스트 방법은 [빌드와 검증](docs/BUILD.md)을 참고하세요.

</details>

QR 생성에 [ZXing Core 3.5.3](https://github.com/zxing/zxing)을 사용합니다. [Apache 2.0](docs/ZXING-LICENSE.txt)
