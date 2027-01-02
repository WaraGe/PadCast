#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
if [[ -n ${ECJ:-} ]]; then compiler=(java -jar "$ECJ" -1.8 -proc:none); else compiler=(javac --release 8); fi
"${compiler[@]}" -d "$d" src/dev/warage/padcast/{Rtmp,AacStream,Avc,HomeLayout,TabGesture,VideoLayout,VideoDrain,LanSelection,NetworkChecks,PcmQueue,ReceiverWorker}.java \
  tests/AacStreamTest.java tests/LayoutTest.java tests/Receive.java tests/AvcTest.java tests/StartupTest.java \
  tests/LanSelectionTest.java tests/PcmQueueTest.java tests/ReceiverWorkerTest.java
java -cp "$d" dev.warage.padcast.ReceiverWorkerTest
java -cp "$d" dev.warage.padcast.AacStreamTest
java -cp "$d" dev.warage.padcast.PcmQueueTest
java -cp "$d" dev.warage.padcast.LanSelectionTest
java -cp "$d" dev.warage.padcast.StartupTest
java -cp "$d" dev.warage.padcast.LayoutTest
java -cp "$d" AvcTest FwAAAAABQsAe/+EAGWdCwB7ZAKAv+XARAAADAAEAAAMAMg8WLkgBAAVoy4PLIA==
sizes=(1280x720 540x960)
if [[ -n ${PAD_SIZE:-} ]]; then sizes=("$PAD_SIZE"); fi
rate=${PAD_RATE:-15}
hz=${PAD_HZ:-44100}
channels=${PAD_CHANNELS:-1}
pacing=(-re)
limits=(-maxrate 5M -bufsize 5M)
if [[ ${PAD_BURST:-0} == 1 ]]; then pacing=(); limits=(); fi
for size in "${sizes[@]}"; do
 : >"$d/log"
 java -cp "$d" dev.warage.padcast.Receive "$d/out.h264" "$((rate*2))" "$hz" "$channels" >"$d/log" &
 pid=$!
 for i in {1..100}; do grep -q PORT "$d/log" && break; sleep .05; done
 port=$(awk '/PORT/{print $2}' "$d/log")
 cast(){
   ffmpeg -nostdin -v error "${pacing[@]}" -f lavfi -i "testsrc2=size=$size:rate=$rate" \
     -f lavfi -i sine=frequency=440 -t 2 -c:v libx264 -threads 2 -pix_fmt yuv420p \
     -preset veryfast -tune zerolatency "${limits[@]}" -profile:v "${PAD_PROFILE:-high}" -g "${PAD_GOP:-60}" \
     -c:a aac -ar "$hz" -ac "$channels" \
     -f flv "rtmp://127.0.0.1:$port/live/$1"
 }
 if cast wrong 2>/dev/null; then exit 1; fi
 cast 82197413
 wait "$pid"
 cat "$d/log"
 grep -q "$size" "$d/log"
 test "$(ffprobe -v error -count_frames -select_streams v:0 -show_entries stream=nb_read_frames -of csv=p=0 "$d/out.h264")" = "$((rate*2))"
done
