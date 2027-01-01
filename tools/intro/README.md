# Intro «Athoox Avanzado»

Genera `app/src/main/res/raw/athoox_intro_adv.mp4` (1920×720, 30 fps, 16,6 s). La luz descubre el emblema, modelado en 3D: dos planos de detalle (el segundo se acerca al ADN dentro del cristal de la pata), el núcleo despierta, la cámara retrocede sin cortes, aparece el rótulo y a los 12,8 s el núcleo lanza una onda que deforma el espacio, sobre un grave limpio que crece poco a poco. Al final la energía recorre la A en dos hilos (cobre por dentro, azul por fuera) y se va por el horizonte mientras el grave se aleja y todo se funde a negro.

Criterio de Israel: **premium es insinuar, no mostrar**. Negros profundos, azul cepillado y cobre, con el rubí solo como acento.

1. `make.py <ffmpeg> master.mp4` renderiza la imagen con OpenGL, sin ningún vídeo de partida. Con `--still 1.5,9.5 hoja.png` saca solo esos instantes y con `--part 0,270`, solo esos fotogramas.
   - `mesh.*`: metal, tejido con la doble hélice y cristal del núcleo. `ray.*`: rayos y puntos de contacto. `post.glsl`: rótulo, onda y fundido.
2. `sound.py sonido.wav [a|b]` sintetiza el sonido entero. `a` (la elegida) monta el emblema con encajes de precisión; `b` lo enciende como un reactor.
3. `encode.sh <ffmpeg> master.mp4 sonido.wav salida.mp4` codifica en H.264 Main **sin fotogramas B**, clave cada 30, unos 3 Mb/s y AAC (lo que la radio decodifica con fluidez).

## El emblema en bucle del cuadro

`make.py <ffmpeg> bucle.mkv --loop` saca el mismo emblema en reposo: 10 s a 30 fps, con el ADN ondulando y el núcleo respirando. Todas las velocidades son vueltas enteras cada 10 s, así que empalma sin fundido. `loop.sh <ffmpeg> bucle.mkv <carpeta>` lo codifica: `athoox_core_adv.mp4`.

Mide 960×432 porque es lo que ocupa el emblema en el panel de la radio (424 líneas, más 4 de margen arriba y abajo): se ve a un píxel por píxel, sin estirar. Los lados del panel son el mismo negro y los pone la app. Si cambia el tamaño, hay que cambiar también `ADV_HEIGHT` y `ADV_FIT` en `ClusterVideo.kt`.

Necesita numpy, scipy, pillow y moderngl. El reloj del guion va de -2,1 a 14,5 s: el cero es donde empezaba la primera versión (12,6 s), y así lo que no se tocó al alargarla conserva sus tiempos. Los tiempos (`T0`, que en `sound.py` es `INI`, `HIT`, `END`, `BEATS`) están repetidos en `make.py` y `sound.py`: si cambian en uno, hay que cambiarlos en el otro.
