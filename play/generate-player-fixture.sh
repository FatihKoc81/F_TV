set -euo pipefail
mkdir -p "$1/src/androidTest/assets"
cat > /tmp/ftv382-fixture.srt <<'SRT'
1
00:00:00,000 --> 00:00:45,000
Synthetic subtitle test

2
00:00:45,000 --> 00:02:04,000
Synthetic subtitle test 2
SRT
command -v ffmpeg >/dev/null || { sudo apt-get update -qq && sudo apt-get install -y -qq ffmpeg; }
ffmpeg -hide_banner -loglevel error -f lavfi -i testsrc2=size=320x180:rate=10 -f lavfi -i anullsrc=channel_layout=stereo:sample_rate=44100 -f lavfi -i anullsrc=channel_layout=stereo:sample_rate=44100 -i /tmp/ftv382-fixture.srt -map 0:v -map 1:a -map 2:a -map 3:s -t 125 -c:v libx264 -pix_fmt yuv420p -c:a aac -c:s mov_text -metadata:s:a:0 language=eng -metadata:s:a:1 language=tur -metadata:s:s:0 language=tur -movflags +faststart "$1/src/androidTest/assets/fixture-silent.mp4"
