#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
if [[ -n ${ECJ:-} ]]; then compiler=(java -jar "$ECJ" -1.8 -proc:none); else compiler=(javac --release 8); fi
"${compiler[@]}" -d "$d" src/dev/warage/padcast/{Rtmp,Avc,VideoLayout}.java tests/LayoutTest.java tests/Receive.java tests/AvcTest.java
java -cp "$d" dev.warage.padcast.LayoutTest
java -cp "$d" AvcTest FwAAAAABQsAe/+EAGWdCwB7ZAKAv+XARAAADAAEAAAMAMg8WLkgBAAVoy4PLIA==
for size in 1280x720 540x960; do
 : >"$d/log"
 java -cp "$d" Receive "$d/out.h264" >"$d/log" &
 pid=$!
 for i in {1..100}; do grep -q PORT "$d/log" && break; sleep .05; done
 port=$(awk '/PORT/{print $2}' "$d/log")
 cast(){ ffmpeg -nostdin -v error -f lavfi -i testsrc2=size="$size":rate=15 -f lavfi -i sine=frequency=440 -t 2 -c:v libx264 -threads 2 -pix_fmt yuv420p -preset veryfast -tune zerolatency -c:a aac -f flv "rtmp://127.0.0.1:$port/live/$1"; }
 if cast wrong 2>/dev/null; then exit 1; fi
 cast 82197413
 wait "$pid"
 cat "$d/log"
 grep -q "$size" "$d/log"
 test "$(ffprobe -v error -count_frames -select_streams v:0 -show_entries stream=nb_read_frames -of csv=p=0 "$d/out.h264")" = 30
done
