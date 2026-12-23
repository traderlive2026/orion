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
