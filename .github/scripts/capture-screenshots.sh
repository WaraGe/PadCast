#!/usr/bin/env bash
# Runs inside reactivecircus/android-emulator-runner (a booted Android emulator is attached).
# Captures real emulator pixels of dist/PadCast-0.1.0.apk on a tablet-sized canvas:
#   docs/screenshots/padcast-01-idle.png ... padcast-05-settings.png
#   docs/screenshots/padcast-tour.gif   (receive start -> key -> QR -> tabs, screenrecord or crossfade)
# Everything else (UI dumps, logs, raw mp4) goes to capture-debug/ for troubleshooting.
set -uo pipefail

PKG=dev.warage.padcast
MAIN="$PKG/.MainActivity"
OUT=docs/screenshots
DBG=capture-debug
APK="${APK_PATH:-dist/PadCast-0.1.0.apk}"

# Tablet canvas (10:16, 800dp wide) so the app's wide two-column layout is used.
TABLET_SIZE="1080x1728"
TABLET_DENSITY=216

mkdir -p "$OUT" "$DBG"
rm -f "$OUT"/padcast-*.png "$OUT"/padcast-tour.gif "$DBG"/ui-*.xml "$DBG"/tour.mp4

log() { printf '[capture] %s\n' "$*"; }
warn() { printf '[capture] WARN: %s\n' "$*" >&2; }

# The runner image may not ship ffmpeg; the GIF step needs ffmpeg + ffprobe.
ensure_ffmpeg() {
  if command -v ffmpeg >/dev/null 2>&1 && command -v ffprobe >/dev/null 2>&1; then return 0; fi
  log "ffmpeg not found - installing it with apt-get"
  sudo apt-get update -qq > "$DBG/apt-update.log" 2>&1 || true
  sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -qq ffmpeg > "$DBG/apt-ffmpeg.log" 2>&1 || true
  if command -v ffmpeg >/dev/null 2>&1 && command -v ffprobe >/dev/null 2>&1; then
    log "ffmpeg installed: $(ffmpeg -version 2>/dev/null | head -1)"
    return 0
  fi
  warn "ffmpeg is still unavailable after apt-get"
  return 1
}

# ---------------------------------------------------------------- emulator ready
adb wait-for-device
for _ in $(seq 1 150); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] || { warn "emulator did not finish booting"; exit 1; }
log "boot completed"
sleep 6
adb shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb shell input keyevent 82 >/dev/null 2>&1 || true
sleep 2

ensure_ffmpeg || true

# ---------------------------------------------------------------- UI helpers
dump_ui() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb exec-out cat /sdcard/ui.xml > "$DBG/ui.xml" 2>/dev/null || true
  [ -s "$DBG/ui.xml" ] || return 1
  grep -q '<hierarchy' "$DBG/ui.xml"
}

ui_has() { grep -qF -- "$1" "$DBG/ui.xml" 2>/dev/null; }

# find_center <exact text or content-desc> -> "x y"
find_center() {
  python3 - "$1" "$DBG/ui.xml" <<'PY'
import re, sys, xml.etree.ElementTree as ET
want, path = sys.argv[1], sys.argv[2]
try:
    root = ET.parse(path).getroot()
except Exception:
    sys.exit(1)
for n in root.iter('node'):
    if (n.get('text') or '') == want or (n.get('content-desc') or '') == want:
        b = [int(v) for v in re.findall(r'-?\d+', n.get('bounds', ''))]
        if len(b) == 4:
            print((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
            sys.exit(0)
sys.exit(1)
PY
}

# tab_centers <label>... -> writes "<label> <x> <y>" lines into $DBG/tabs.txt
tab_centers() {
  python3 - "$DBG/ui.xml" "$@" <<'PY' > "$DBG/tabs.txt"
import re, sys, xml.etree.ElementTree as ET
path, wants = sys.argv[1], sys.argv[2:]
try:
    root = ET.parse(path).getroot()
except Exception:
    sys.exit(1)
found = {}
for n in root.iter('node'):
    t = n.get('text') or ''
    d = n.get('content-desc') or ''
    for w in wants:
        if w not in found and w in (t, d):
            b = [int(v) for v in re.findall(r'-?\d+', n.get('bounds', ''))]
            if len(b) == 4:
                found[w] = ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
for w in wants:
    if w in found:
        print(w, found[w][0], found[w][1])
PY
  cat "$DBG/tabs.txt"
}

center_of() { # center_of <label> ; reads $DBG/tabs.txt
  grep -m1 "^$1 " "$DBG/tabs.txt" 2>/dev/null | awk '{print $2, $3}'
}

tap_xy() { # tap_xy "x y"
  [ -n "${1:-}" ] || return 1
  adb shell input tap $1
}

tap_label() { # tap_label <label> [tries] -> taps and stores "x y" in LAST_XY
  local want="$1" tries="${2:-6}" xy
  LAST_XY=""
  for _ in $(seq 1 "$tries"); do
    dump_ui || true
    if xy=$(find_center "$want"); then
      LAST_XY="$xy"
      adb shell input tap $xy
      return 0
    fi
    sleep 1
  done
  warn "could not find on screen: $want"
  return 1
}

shot() { # shot <name> -> docs/screenshots/<name>.png
  local name="$1"
  for _ in 1 2 3; do
    adb shell screencap -p /sdcard/shot.png >/dev/null 2>&1 || true
    adb pull /sdcard/shot.png "$OUT/$name.png" >/dev/null 2>&1 || true
    if [ -s "$OUT/$name.png" ] && [ "$(file -b --mime-type "$OUT/$name.png" 2>/dev/null)" = "image/png" ]; then
      log "saved $name.png ($(stat -c%s "$OUT/$name.png") bytes)"
      return 0
    fi
    sleep 1
  done
  warn "failed to save $name.png"
  rm -f "$OUT/$name.png"
  return 1
}

# ---------------------------------------------------------------- tablet canvas + install
log "setting tablet canvas $TABLET_SIZE @ ${TABLET_DENSITY}dpi"
adb shell wm size "$TABLET_SIZE" >/dev/null 2>&1 || true
adb shell wm density "$TABLET_DENSITY" >/dev/null 2>&1 || true
sleep 2

if [ ! -f "$APK" ]; then
  mkdir -p apk
  log "$APK is not in the checkout - downloading it from raw.githubusercontent.com"
  APK="apk/PadCast-0.1.0.apk"
  curl -fsSL --retry 3 -o "$APK" "https://raw.githubusercontent.com/WaraGe/PadCast/main/dist/PadCast-0.1.0.apk" || { warn "APK not found: $APK"; exit 1; }
fi
want=1ac9c45405452639f16ce427c435c3aad3bb3c1c821ba9a7a23ba72afd78e828
got=$(sha256sum "$APK" | awk '{print $1}')
if [ "$got" != "$want" ]; then warn "APK sha256 mismatch: $got != $want"; exit 1; fi
log "APK sha256 verified: $got"
log "installing $APK"
adb install --no-incremental -r "$APK" 2>&1 | tee "$DBG/install.log"
# Read the package list into a file first: grepping a live adb pipe with -q can
# close the pipe early and fail under `set -o pipefail`.
adb shell pm list packages 2>&1 | tr -d '\r' > "$DBG/packages.txt" || true
pkg_found=0
for _ in 1 2 3 4 5; do
  if grep -qx "package:$PKG" "$DBG/packages.txt"; then pkg_found=1; break; fi
  sleep 2
  adb shell pm list packages 2>&1 | tr -d '\r' > "$DBG/packages.txt" || true
done
if [ "$pkg_found" != 1 ]; then
  if grep -q 'Success' "$DBG/install.log"; then
    warn "install reported Success but $PKG was not listed by pm - continuing and logging"
    grep -i 'warage\|padcast' "$DBG/packages.txt" > "$DBG/packages-match.txt" || true
  else
    warn "package $PKG is not installed"
    exit 1
  fi
else
  log "package $PKG is installed"
fi

# ---------------------------------------------------------------- Korean UI
# PadCast follows the system language; set a per-app Korean locale (API 33+).
log "setting app locale to ko-KR"
adb shell cmd locale set-app-locales "$PKG" --locales ko-KR > "$DBG/locale.log" 2>&1 || true
cat "$DBG/locale.log" || true
sleep 1

launch() {
  adb shell am start -W -n "$MAIN" > "$DBG/start.log" 2>&1 || true
  sleep 4
}

dismiss_obstruction() {
  if ui_has "isn't responding" || ui_has "응답하지 않음"; then
    log "dismissing a system dialog"
    adb shell am force-stop com.google.android.apps.nexuslauncher >/dev/null 2>&1 || true
    adb shell am force-stop com.android.launcher3 >/dev/null 2>&1 || true
    adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true
    sleep 2
  fi
}

wait_home() { # wait_home <label> ; returns 0 when the label is on screen
  for attempt in 1 2 3; do
    dump_ui || true
    dismiss_obstruction
    dump_ui || true
    ui_has "$1" && return 0
    launch
    sleep 2
  done
  return 1
}

launch
KO=0
if wait_home "수신 시작"; then
  KO=1
elif wait_home "Start receiver"; then
  KO=0
else
  warn "PadCast main screen did not come to the foreground"
  cp "$DBG/ui.xml" "$DBG/ui-failed-home.xml" 2>/dev/null || true
  adb shell dumpsys window windows 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' > "$DBG/focus.txt" || true
  exit 1
fi

if [ "$KO" != 1 ]; then
  # Fallback: switch the emulator itself to Korean (google_apis images allow adb root).
  log "app UI is not Korean yet - switching the emulator locale and restarting the framework"
  if adb root >/dev/null 2>&1; then
    sleep 3; adb wait-for-device
    adb shell 'setprop persist.sys.locale ko-KR; setprop ctl.restart zygote' >/dev/null 2>&1 || true
    sleep 10; adb wait-for-device
    for _ in $(seq 1 90); do
      adb shell pm path android 2>/dev/null | tr -d '\r' > "$DBG/pm-path.txt" || true
      grep -q '^package:' "$DBG/pm-path.txt" && break
      sleep 2
    done
    sleep 12
    adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
    adb shell input keyevent 82 >/dev/null 2>&1 || true
    adb shell wm size "$TABLET_SIZE" >/dev/null 2>&1 || true
    adb shell wm density "$TABLET_DENSITY" >/dev/null 2>&1 || true
    sleep 2
    adb shell cmd locale set-app-locales "$PKG" --locales ko-KR >/dev/null 2>&1 || true
    launch
    if wait_home "수신 시작"; then KO=1; fi
  fi
fi

if [ "$KO" = 1 ]; then
  log "Korean UI confirmed"
  L_START="수신 시작"; L_KEY="스트림 키"; L_QR="QR 보기"; L_STOP="수신 종료"; L_OK="확인"
  T1="수신"; T2="사용법"; T3="설정"
else
  warn "capturing the English UI"
  L_START="Start receiver"; L_KEY="STREAM KEY"; L_QR="Show QR"; L_STOP="Stop receiver"; L_OK="OK"
  T1="Cast"; T2="Guide"; T3="Settings"
fi

cp "$DBG/ui.xml" "$DBG/ui-idle.xml" 2>/dev/null || true
tab_centers "$T1" "$T2" "$T3"
if [ "$(wc -l < "$DBG/tabs.txt")" -lt 3 ]; then
  warn "tab bar labels were not all found in the UI dump"
fi

# ---------------------------------------------------------------- still captures
START_XY=""; QR_XY=""; OK_XY=""
START_XY=$(find_center "$L_START" || true)
log "start button: ${START_XY:-not found}"
shot padcast-01-idle

receiver_up=0
for attempt in 1 2 3; do
  [ -n "$START_XY" ] || START_XY=$(find_center "$L_START" || true)
  [ -n "$START_XY" ] || break
  tap_xy "$START_XY"
  sleep 3
  dump_ui || true
  if ui_has "$L_KEY"; then receiver_up=1; break; fi
  if ui_has "Wi-Fi" || ui_has "Connect to Wi-Fi"; then
    warn "no LAN address yet - enabling Wi-Fi and retrying (attempt $attempt)"
    adb shell svc wifi enable >/dev/null 2>&1 || true
    sleep 5
    adb shell am force-stop "$PKG" >/dev/null 2>&1 || true
    sleep 1
    launch
    dump_ui || true
    START_XY=$(find_center "$L_START" || true)
  fi
done

if [ "$receiver_up" = 1 ]; then
  log "receiver is waiting for a stream"
  cp "$DBG/ui.xml" "$DBG/ui-key.xml" 2>/dev/null || true
  QR_XY=$(find_center "$L_QR" || true)
  shot padcast-02-stream-key
  if [ -n "$QR_XY" ]; then
    tap_xy "$QR_XY"
    sleep 1.4
    dump_ui || true
    cp "$DBG/ui.xml" "$DBG/ui-qr.xml" 2>/dev/null || true
    OK_XY=$(find_center "$L_OK" || true)
    shot padcast-03-qr
    if [ -n "$OK_XY" ]; then tap_xy "$OK_XY"; else adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true; fi
    sleep 1.2
  else
    warn "QR button not found on the receiver screen"
  fi
else
  warn "receiver did not reach the waiting state - keeping what was captured"
  cp "$DBG/ui.xml" "$DBG/ui-key-failed.xml" 2>/dev/null || true
  adb shell dumpsys connectivity 2>/dev/null | grep -i -E 'NetworkAgentInfo|LinkAddress' | head -20 > "$DBG/connectivity.txt" || true
  adb logcat -d 2>/dev/null | grep -i -E 'padcast|Receiver|Rtmp' | tail -40 > "$DBG/logcat.txt" || true
fi

xy=$(center_of "$T2"); [ -n "$xy" ] && tap_xy "$xy" && sleep 1.4
dump_ui || true; cp "$DBG/ui.xml" "$DBG/ui-guide.xml" 2>/dev/null || true
shot padcast-04-guide

xy=$(center_of "$T3"); [ -n "$xy" ] && tap_xy "$xy" && sleep 1.4
dump_ui || true; cp "$DBG/ui.xml" "$DBG/ui-settings.xml" 2>/dev/null || true
shot padcast-05-settings

# Back to the receive tab; stop the receiver so the tour GIF starts from the idle screen.
xy=$(center_of "$T1"); [ -n "$xy" ] && tap_xy "$xy" && sleep 1.4
dump_ui || true
STOP_XY=""
if [ "$receiver_up" = 1 ]; then
  STOP_XY=$(find_center "$L_STOP" || true)
  if [ -n "$STOP_XY" ]; then
    tap_xy "$STOP_XY"
    sleep 1.8
    dump_ui || true
    cp "$DBG/ui.xml" "$DBG/ui-idle2.xml" 2>/dev/null || true
    START_XY=$(find_center "$L_START" || true)
  fi
fi
log "tour coordinates: start=${START_XY:-?} qr=${QR_XY:-?} ok=${OK_XY:-?}"

# ---------------------------------------------------------------- tour GIF
# Primary source: real screen recording while the app is driven through its flow.
# Fallback: crossfade between the captured PNGs (still real emulator pixels).
record_tour() {
  command -v ffmpeg >/dev/null 2>&1 && command -v ffprobe >/dev/null 2>&1 || { warn "ffmpeg/ffprobe missing"; return 1; }
  [ -n "${START_XY:-}" ] && [ -n "${QR_XY:-}" ] || { warn "missing tour coordinates"; return 1; }
  local xy
  adb shell rm -f /sdcard/tour.mp4 >/dev/null 2>&1 || true
  adb shell screenrecord --bit-rate 4000000 --time-limit 10 /sdcard/tour.mp4 >/dev/null 2>&1 &
  local rec=$!
  sleep 0.8
  tap_xy "$START_XY"; sleep 2.4
  tap_xy "$QR_XY"; sleep 1.6
  if [ -n "${OK_XY:-}" ]; then tap_xy "$OK_XY"; else adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true; fi
  sleep 0.5
  xy=$(center_of "$T2"); [ -n "$xy" ] && tap_xy "$xy"; sleep 1.5
  xy=$(center_of "$T3"); [ -n "$xy" ] && tap_xy "$xy"; sleep 1.5
  xy=$(center_of "$T1"); [ -n "$xy" ] && tap_xy "$xy"
  wait "$rec" 2>/dev/null || true
  sleep 1
  adb pull /sdcard/tour.mp4 "$DBG/tour.mp4" >/dev/null 2>&1 || true
  local dur
  dur=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$DBG/tour.mp4" 2>/dev/null | cut -d. -f1)
  log "screenrecord duration: ${dur:-none}s"
  [ -n "$dur" ] && [ "$dur" -ge 4 ] || return 1
  ffmpeg -y -v error -t 9.2 -i "$DBG/tour.mp4" \
    -vf "fps=10,scale=360:-2:flags=lanczos,split[a][b];[a]palettegen=max_colors=128:stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle" \
    -loop 0 "$OUT/padcast-tour.gif" || return 1
  [ -s "$OUT/padcast-tour.gif" ]
}

crossfade_tour() {
  local imgs=() f
  for f in padcast-01-idle padcast-02-stream-key padcast-03-qr padcast-04-guide padcast-05-settings; do
    [ -s "$OUT/$f.png" ] && imgs+=("$OUT/$f.png")
  done
  [ "${#imgs[@]}" -ge 2 ] || { warn "not enough PNGs for a GIF"; return 1; }
  local args=() i n=${#imgs[@]}
  for i in "${!imgs[@]}"; do args+=(-loop 1 -t 2.0 -i "${imgs[$i]}"); done
  local fc=""
  for ((i = 0; i < n; i++)); do
    fc+="[$i:v]scale=360:-2:flags=lanczos,fps=12,format=yuv420p,settb=AVTB[v$i];"
  done
  local prev="v0" off last
  for ((i = 1; i < n; i++)); do
    # each clip is 2.0s and every fade is 0.4s: fade starts at 1.6 + (i-1)*1.6s
    off=$(awk -v k="$i" 'BEGIN{printf "%.2f", k * 1.6}')
    if [ "$i" -eq $((n - 1)) ]; then last="out"; else last="x$i"; fi
    fc+="[$prev][v$i]xfade=transition=fade:duration=0.4:offset=$off[$last];"
    prev="x$i"
  done
  fc+="[out]split[s0][s1];[s0]palettegen=max_colors=128[p];[s1][p]paletteuse=dither=bayer:bayer_scale=3"
  ffmpeg -y -v error "${args[@]}" -filter_complex "$fc" -loop 0 "$OUT/padcast-tour.gif" || return 1
  [ -s "$OUT/padcast-tour.gif" ]
}

gif_source="screenrecord"
if ! record_tour; then
  warn "screenrecord clip unusable - building the tour GIF from the captured PNGs"
  gif_source="crossfade"
  crossfade_tour || warn "failed to build the tour GIF"
fi

if [ -s "$OUT/padcast-tour.gif" ]; then
  size=$(stat -c%s "$OUT/padcast-tour.gif")
  log "padcast-tour.gif ($size bytes, source: $gif_source)"
  if [ "$size" -gt 6000000 ]; then
    log "GIF is $size bytes - re-encoding at 320px / 8 fps"
    if [ "$gif_source" = "screenrecord" ]; then
      ffmpeg -y -v error -t 9.2 -i "$DBG/tour.mp4" \
        -vf "fps=8,scale=320:-2:flags=lanczos,split[a][b];[a]palettegen=max_colors=96:stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle" \
        -loop 0 "$OUT/padcast-tour.gif" || true
    fi
  fi
fi

# ---------------------------------------------------------------- report
log "captured files:"
ls -la "$OUT" | tee "$DBG/files.txt"
adb shell dumpsys window windows 2>/dev/null | grep -E 'mCurrentFocus' > "$DBG/focus.txt" || true
echo "=== capture finished (gif source: $gif_source) ==="
