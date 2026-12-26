# Intro «Athoox Avanzado»

Genera `app/src/main/res/raw/athoox_intro_adv.mp4` (1920×720, 30 fps, 11,6 s): vuelo raso, un arco por golpe de música, explosión a los 5,9 s, rótulo y entrada en el núcleo azul.

1. `make.py <ffmpeg> <emblema 60 fps> <intro 1.0.104> master.mp4` renderiza la imagen con OpenGL (`intro.glsl`, `blur.glsl`, `post.glsl`). Con `--still 1.5,6.2 hoja.png` saca solo esos instantes.
2. `sound.py musica.wav sonido.wav` añade a la música el paso de los arcos y el golpe grave.
3. `encode.sh <ffmpeg> master.mp4 sonido.wav salida.mp4` codifica en H.264 Main **sin fotogramas B**, clave cada 30, unos 3 Mb/s y AAC (lo que la radio decodifica con fluidez).

Los vídeos de partida son de Israel (`ATHOOX_Rubi_5s_1920x720_60fps.mp4` y `ATHOOX_Signature_Orbit_Rubi_Plasma_1920x720_30fps.mp4`) y no están en el repositorio.
