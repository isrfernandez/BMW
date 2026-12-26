#!/bin/sh
# encode.sh <ffmpeg> <master.mp4> <sonido.wav> <salida.mp4>: H.264 Main sin B, dos pasadas.
V="-c:v libx264 -preset slower -profile:v main -level 4.0 -bf 0 -aq-mode 3 -aq-strength 1.1 -g 30 -b:v 3000k -maxrate 7500k -bufsize 7500k -pix_fmt yuv420p -color_primaries bt709 -color_trc bt709 -colorspace bt709"
"$1" -v error -y -i "$2" $V -pass 1 -an -f null - && "$1" -v error -y -i "$2" -i "$3" $V -pass 2 -c:a aac -b:a 160k -shortest -movflags +faststart "$4"
rm -f ffmpeg2pass-0.log*
