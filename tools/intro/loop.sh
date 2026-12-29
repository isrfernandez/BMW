#!/bin/sh
set -e
# loop.sh <ffmpeg> <bucle.mkv> <carpeta>: el vídeo del cuadro (960x432 a 30 fps), H.264 Main sin B, dos pasadas.
# Sin predicción con pesos y con 3 referencias: con las de «veryslow», el decodificador del emulador pintaba un parche pixelado
# cuando la luz recorre el metal.
V="-c:v libx264 -preset veryslow -profile:v main -level 3.1 -bf 0 -refs 3 -x264-params weightp=0 -aq-mode 3 -aq-strength 1.0 -g 60 -b:v ${4:-1320k} -maxrate 3000k -bufsize 3000k -pix_fmt yuv420p -color_primaries bt709 -color_trc bt709 -colorspace bt709 -color_range tv -an -passlogfile pase30"
P="scale=out_color_matrix=bt709:out_range=tv"
"$1" -v error -y -i "$2" -vf "$P" $V -pass 1 -f null - && "$1" -v error -y -i "$2" -vf "$P" $V -pass 2 -movflags +faststart "$3/athoox_core_adv.mp4"
rm -f pase30-0.log*
