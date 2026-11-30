# Product: Athoox

<!-- Escrito a partir del historial del proyecto, sin entrevista: revisar y corregir lo que no encaje. -->

## Qué es

Cuadro de instrumentos, lanzador y copiloto por voz para una radio Android Wondefoo ZQ9109 (12,3", 1920×720) instalada en un BMW F30 diésel con caja CAN Raise. Uso personal del propietario y de los conductores de su casa.

## Para quién y dónde

- Conductor (y a veces acompañante) mirando de reojo durante la marcha, a 60–80 cm, de día con sol directo y de noche.
- Se maneja con la ruleta del iDrive (giro, inclinación, OK, pulsación larga), con el dedo y con la voz («Athoox…»).
- Varios usuarios, reconocidos por la llave del coche; uno es el administrador (rol «Zeus»).

## Qué tiene que hacer bien

1. Mostrar velocidad, revoluciones, marcha, consumo y autonomía de forma legible al instante.
2. Avisar (radares, curvas, viento, mantenimiento) por voz sin distraer.
3. Dar acceso rápido a navegación, música, radio por internet, teléfono y ajustes.

## Restricciones

- Hardware: MediaTek Helio P22, GPU PowerVR GE8320 débil, 8 GB de RAM, Android 10 (API 29) aunque la radio diga Android 13. Sin root.
- Sin APIs de pago, salvo Google Cloud TTS opcional con la clave del propio usuario.
- Sin base de datos: SharedPreferences (JSON), ficheros internos y caché.
- Idioma de la interfaz y de la voz: español.

## Personalidad

Precisa, técnica y con un punto de humor (el asistente habla como TARS). Visualmente, BMW Live Cockpit: metal, cristal y luz, sin logotipos de BMW.

## Platform

android
