#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
# One numbered case per invocation. Group size: 12 x 4 x 2 x 2 x 3.
case_id=${1:?Pass a positive case number}
[[ "$case_id" =~ ^[1-9][0-9]*$ ]] || exit 2
idx=$((case_id-1))
gops=(60 15 120)
sizes=(640x360 360x640 1280x720 720x1280 1920x1080 1080x1920 854x480 480x854 1024x768 768x1024 1170x2532 2532x1170)
profiles=(baseline main high)
fps=(15 24 30 60)
size=${sizes[idx%12]}
rate=${fps[idx/12%4]}
channels=$((1+idx/48%2))
hz=$((44100+3900*(idx/96%2)))
gop=${gops[idx/576%3]}
profile=${profiles[idx/192%3]}
echo "$size $rate fps $channels ch $hz Hz $profile GOP $gop"
PAD_GOP="$gop" PAD_SIZE="$size" PAD_RATE="$rate" PAD_CHANNELS="$channels" PAD_HZ="$hz" PAD_PROFILE="$profile" bash tests/test.sh
