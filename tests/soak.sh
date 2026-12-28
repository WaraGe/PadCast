#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
if [[ -n ${ECJ:-} ]]; then compiler=(java -jar "$ECJ" -1.8 -proc:none); else compiler=(javac --release 8); fi
"${compiler[@]}" -d "$d" src/dev/warage/padcast/{Rtmp,Avc}.java tests/Soak.java
for size in 640x360 360x640; do
  ffmpeg -nostdin -loglevel error -f lavfi -i testsrc2=size="$size":rate=10 -f lavfi -i sine=frequency=440 -t 10 -c:v libx264 -threads 2 -pix_fmt yuv420p -preset veryfast -tune zerolatency -g 20 -c:a aac -f flv "$d/$size.flv"
done
java -Xmx48m -cp "$d" Soak "${1:-125}" "$d" "${2:-60}"
