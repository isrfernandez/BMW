#!/bin/sh
set -e
# loop.sh <ffmpeg> <bucle.mkv> <carpeta>: los dos vídeos del cuadro, H.264 Main sin B, dos pasadas.
# athoox_core_adv.mp4 (1280x320 a 30 fps) y athoox_core60_adv.mp4 (960x240 a 60 fps).
enc(){
  V="-c:v libx264 -preset slower -profile:v main -level 3.1 -bf 0 -aq-mode 3 -aq-strength 1.1 -g $4 -b:v $5 -maxrate 2500k -bufsize 2500k -pix_fmt yuv420p -color_primaries bt709 -color_trc bt709 -colorspace bt709 -color_range tv -an -passlogfile $6"
  # El cristal del cuadro oscurece lo que tiene debajo: se aclaran los medios sin tocar el negro ni quemar el núcleo.
  P="curves=all='0/0 0.02/0.025 0.25/0.35 0.5/0.64 0.75/0.86 1/1',$3,scale=out_color_matrix=bt709:out_range=tv"
  "$1" -v error -y -i "$2" -vf "$P" $V -pass 1 -f null - && "$1" -v error -y -i "$2" -vf "$P" $V -pass 2 -movflags +faststart "$7"
  rm -f "$6"-0.log*
}
enc "$1" "$2" "fps=30" 30 620k pase30 "$3/athoox_core_adv.mp4" &
enc "$1" "$2" "scale=960:240:flags=area" 60 700k pase60 "$3/athoox_core60_adv.mp4" &
wait
