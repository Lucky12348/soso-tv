#!/usr/bin/env bash
# Starts a made-up source on this machine, then uses one part of the app with it: a, b, c or d.
set -euo pipefail

here=$(dirname "$0")
part=$1
# The subscription ends soon in one part, to see the warning. Anywhere else it would be in the way.
case $part in
    c) export DAYS=20 ;;
    d) export ENGLISH=1 ;;
esac
streams=$(mktemp -d)
ffmpeg -loglevel error -f lavfi -i testsrc2=size=640x360:rate=25 -f lavfi -i sine=440 -f lavfi -i sine=660 -t 300 \
    -map 0 -map 1 -map 2 -c:v libx264 -preset ultrafast -crf 30 -g 50 -pix_fmt yuv420p -c:a aac -b:a 64k \
    -metadata:s:a:0 language=fra -metadata:s:a:1 language=ara "$streams/film.mp4"
# Every film but the second one is short, to see what happens at the end.
ffmpeg -loglevel error -i "$streams/film.mp4" -t 25 -map 0 -c copy "$streams/court.mp4"
python3 "$here/fake_source.py" app/src/main/res/drawable-nodpi "$streams" > "$SHOTS-source-$part.log" 2>&1 &
source=$!
adb logcat -c
trap 'kill $source; adb logcat -d > "$SHOTS-appli-$part.log" || true' EXIT
python3 "$here/screens.py" "$part"
