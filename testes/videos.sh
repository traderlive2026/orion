#!/bin/bash
# Cria os vídeos e os canais HLS ao vivo usados nos testes
set -e; D=$1; mkdir -p $D/hls/{h264,h265,fraca,pessima,oscila}; cd $D
F="ffmpeg -v error -y -f lavfi -i testsrc2=size=1280x720:rate=30 -f lavfi -i sine=frequency=440:sample_rate=48000 -t 30"
$F -c:v libx264 -preset veryfast -b:v 1800k -maxrate 1900k -bufsize 1900k -g 60 -pix_fmt yuv420p -c:a aac -b:a 96k h264.ts
$F -c:v libx265 -preset ultrafast -b:v 1500k -g 60 -x265-params log-level=error -pix_fmt yuv420p -c:a aac -b:a 96k h265.ts
ffmpeg -v error -y -f lavfi -i testsrc2=size=600x300 -frames:v 1 logo.png
for c in h264 h265 fraca pessima oscila; do
  o=h264; [ $c = h265 ] && o=h265
  nohup ffmpeg -v error -re -stream_loop -1 -i $o.ts -c copy -f hls -hls_time 4 -hls_list_size 6 -hls_flags delete_segments+temp_file hls/$c/index.m3u8 > hls-$c.log 2>&1 &
done
# Canal com duas qualidades, 720p e 4K
mkdir -p hls/uhd
ffmpeg -v error -y -f lavfi -i testsrc2=size=3840x2160:rate=10 -t 30 -c:v libx264 -preset ultrafast -b:v 6000k -maxrate 6000k -bufsize 6000k -g 20 -pix_fmt yuv420p uhd.ts
ffmpeg -v error -y -f lavfi -i testsrc2=size=1280x720:rate=10 -t 30 -c:v libx264 -preset ultrafast -b:v 1000k -g 20 -pix_fmt yuv420p hd.ts
for q in uhd hd; do ffmpeg -v error -y -i $q.ts -c copy -f hls -hls_time 4 -hls_list_size 0 hls/uhd/$q.m3u8; done
printf '#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1200000,RESOLUTION=1280x720\nhd.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=7000000,RESOLUTION=3840x2160\nuhd.m3u8\n' > hls/uhd/index.m3u8
