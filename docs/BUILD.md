# Build and verification

Use JDK 17, Android SDK Platform 35 and Build Tools 35.0.0 on Linux. The build downloads ZXing Core 3.5.3 from Maven Central and checks its SHA-256. To work offline, set ZXING_JAR to the local jar.

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
# build/PadCast-unsigned.apk
```

Sign with your own keystore outside this repository. Do not commit signing credentials.

```bash
bt="$ANDROID_HOME/build-tools/35.0.0"
"$bt/apksigner" sign --ks "$HOME/padcast.jks" --out build/PadCast.apk build/PadCast-unsigned.apk
"$bt/apksigner" verify --verbose --print-certs build/PadCast.apk
```

## Local integration test

Install FFmpeg with libx264 and ffprobe. Run from the repository root.

```bash
bash tests/test.sh
```

The test starts the Java RTMP receiver on loopback, checks rejection of an incorrect stream name, publishes landscape and portrait test patterns with AAC, then counts frames after converting AVC to Annex B. It also checks SPS cropping and invalid NAL lengths. These tests do not exercise Android MediaCodec or iOS.

## Test with a tablet

Start the receiver, then use the URL shown on your tablet in place of the example. The sample key is illustrative.

```bash
ffmpeg -re -f lavfi -i testsrc2=size=1280x720:rate=30 -f lavfi -i sine=frequency=440 \
  -t 30 -c:v libx264 -preset veryfast -tune zerolatency -pix_fmt yuv420p -g 30 \
  -c:a aac -f flv rtmp://192.168.1.20:1935/live/12345678
```

Check motion, orientation, mute, reconnect and background shutdown. Repeat with 540x960. The displayed fps measures frames released to the display. This is a live, best-effort player without recording or a timed A/V sync buffer.

## Reconnection soak and Android checks

Run `bash tests/soak.sh 125` for a short check or `bash tests/soak.sh 10800` for three hours. For more frequent reconnects, pass the maximum session duration as a second argument. For example, `bash tests/soak.sh 600 10` switches orientation about every ten seconds for ten minutes. The default uses a loopback listener, a 48 MiB Java heap and real-time FFmpeg publishers alternating 640×360 and 360×640 every minute. It checks parsed AVC dimensions and packet counts, not display rendering or audio quality.

- With the companion absent, check the release link. After installing it, return to PadCast and verify that the button opens the receiver. Check discovery, playback and disconnect on an iPhone on the same LAN.
- Add the tile in Quick Settings. Check cold launch and reopening an active stream.
- Select RTMP. Check Fit, Fill, mute, rotation and PiP where supported. Close PiP and check that reception stops.
- Change Wi-Fi addresses during a session. Verify the stale URL disappears and restarting produces a fresh key. Send only audio for 15 seconds and verify the receiver becomes available again.

To reproduce one numbered combination, run `bash tests/matrix.sh 1`. Cases 1–576 vary 12 landscape and portrait dimensions, four frame rates (15, 24, 30 and 60), mono/stereo, 44.1/48 kHz and three x264 profile settings. Cases 577–1152 repeat with a 15-frame maximum keyframe interval, and 1153–1728 with 120. Each invocation validates a wrong key, a valid connection, dimensions, frame count and AAC packet presence. This is a protocol test on the host, not a device performance benchmark.

The default test sends in real time with a 5 Mbps VBV maximum and a 5 Mbit buffer. To stress faster-than-real-time delivery without that cap, run `PAD_BURST=1 bash tests/matrix.sh 95`. Check for a socket reset at sender shutdown as well as video and audio counts. The test reports partial counts on I/O errors and fails on a reset.
