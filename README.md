# Athoox

Lanzador, cuadro de instrumentos y asistente de voz para la radio Android **Wondefoo ZQ9109** (12,3", 1920×720) montada en un **BMW F30** con decodificador CAN **Raise**.

La estética se inspira en los cuadros digitales e iDrive, pero sin marcas, logotipos ni tipografías de BMW: todo es propio o con licencia libre.

- Paquete: `com.cockpitf30` · Versión publicada: **v1.0.97** (`main`, tag `v1.0.97`)
- Kotlin + Jetpack Compose, una sola app, sin base de datos ni inyección de dependencias.

---

## Qué hace

**Cuadro (inicio)**
- Velocidad y rpm en barras laterales: el marco es una imagen fija y solo se anima el relleno, que cambia de color con la velocidad (cobre → cobre rosado → rojo por encima de 140 km/h).
- Marcha estimada, combustible, autonomía estable y consejo de cambio de marcha.
- Panel central deslizable: vídeo de Athoox ↔ coche en 3/4 con marcadores (autonomía, mantenimiento) ↔ mapa.
- Barrido de agujas e intro en vídeo con sonido al arrancar (se salta tocando la pantalla o con OK o Atrás), seguidos de un resumen hablado.
- Dos diseños: «Cuadro y tarjetas» o «Pantalla completa». **Mini cockpit** flotante encima de Maps u otras apps.

**Asistente de voz «Athoox»**
- Se despierta diciendo «Athoox» u «Hola Athoox» (Vosk, sin conexión) o con el botón de voz del volante.
- Entiende órdenes con el reconocedor de Google: abrir pantallas, navegar, llamar, tiempo, gasolineras, tráfico, «¿dónde he aparcado?», cambiar de usuario…
- Charla local con personalidad propia (frases, chistes, curiosidades): no gasta datos.
- Solo usa Internet si se le pide («pregúntale a Google/Gemini»): Gemini y SerpApi con las claves del usuario, o Wikipedia sin clave.
- Voz local del sistema por defecto; opcionalmente Google Cloud TTS con tope mensual.
- Aprende de cada conductor («recuerda que…», lo que cuentas charlando, «cuando diga X, pon Y») y se puede ver y borrar en Ajustes › Asistente. Lo de los acompañantes va aparte y se olvida al bajarse. Lo aprendido se envía a Gemini con cada charla.
- «Cállate» lo silencia 30 minutos; los avisos de seguridad siguen sonando.
- Botón del pánico: «¡silencio, Athoox!» (o «Silencio» en su burbuja) lo calla del todo, también los radares, que quedan solo en pantalla. No se acaba solo: «despierta, Athoox» o «ya puedes volver, Athoox».

**Conducción y navegación**
- Datos de viaje (también la cota más alta y más baja: «¿cuál ha sido la cota más alta del viaje?»), resumen al aparcar (con QR para compartir la ubicación), rendimiento (fuerzas G, potencia estimada), ritmo y lectura de la carretera (pendiente, viento).
- Radares y avisos de ruta, curvas y pendientes por delante (OpenStreetMap, con altitudes de Open-Meteo y OpenTopoData de reserva), km que quedan según Maps, tráfico de la DGT, modo túnel con posición estimada, llegada a casa.

**Más pantallas**
- Tiempo (actual, por horas, por tramos, viento náutico, tiempo en destino) · Gasolineras con precios oficiales · Turismo cercano · Radio por Internet (baja el volumen cuando habla Maps o el asistente) · Teléfono · Apps en grupos reordenables.
- Mantenimiento e ITV: aceite, filtro de combustible, ITV, revisión y neumáticos.
- Conexiones: Wi-Fi, Bluetooth de la radio, SIM 4G y GPS.

**Usuarios**
- Un perfil por conductor. Al arrancar sigue el de la última persona, con un botón para cambiar; también en Ajustes › Usuarios o diciendo «soy Luis». (La caja CAN no distingue las llaves del coche.)
- El rol de propietario (con PIN) da acceso a Diagnóstico y al modo demo. Cada usuario tiene sus preferencias.

**Ajustes, Diagnóstico y demo**
- Estilo visual **Athoox** (metal y cristal) o **iDrive Lux**; modos de color Normal / Sport / Night; día y noche automáticos según el sol; brillo, nivel nocturno y contraste de la app; voz; «Aligerar la radio».
- Diagnóstico: datos del coche y tramas CAN, botón de voz, fluidez por pantalla con su causa (qué va lento y por qué, procesador e hilos), vídeo, último cierre inesperado, latencias del asistente e informe para compartir.
- Demo: recorrido guiado por Madrid, con grabación de pantalla opcional.

---

## Hardware

| | |
|---|---|
| Radio | Wondefoo ZQ9109 · MediaTek Helio P22 (MT6762) · GPU PowerVR GE8320 · 8 GB RAM |
| Android | Se anuncia como «Android 13», pero es **API 29 (Android 10)**: todo el código debe funcionar en API 29 |
| Pantalla | 1920×720, densidad 2,0 → **960×360 dp** |
| Coche | BMW F30 diésel, depósito de 57 l, manual de 6 marchas |
| CAN | Decodificador Raise, leído a través del servicio del fabricante (`android.car.server`) |

**Datos del coche disponibles** (trama → dato): `0x12` contacto, cierre centralizado, freno de mano, litros de combustible, cinturón, gong · `0x16` velocidad y rpm (la app los pide cada 150 ms; la caja contesta cada unos 137) · `0x20–0x22` botones del volante · `0x43–0x47` ajustes del coche (no cambian con la llave). El modo de conducción (Sport / Comfort / Eco Pro) no llega a la radio.

**No disponibles** con este decodificador: puertas, presión de neumáticos, temperatura de aceite, modo de conducción y consumo instantáneo. El puerto serie necesita root.

---

## Compilar

Requisitos: **Android Studio** con **JDK 21** (el JBR 25 que trae Studio no funciona con Gradle 8.10.2), SDK 34.

| | |
|---|---|
| Lenguaje | Kotlin 2.0.21, Java 17 |
| Build | AGP 8.7, Gradle 8.10.2 |
| SDK | min 26 · target 34 · compile 34 |
| Librerías | Compose (BOM 2024.09.03), Media3/ExoPlayer 1.4.1, Vosk 0.3.47 + JNA, ZXing core, profileinstaller |

```bash
./gradlew assembleDebug        # depuración (incluye x86_64 para el emulador)
./gradlew assembleRelease      # para la radio: R8, sin depurar, firmada
./gradlew testDebugUnitTest    # tests unitarios (JVM + Robolectric)
```

La APK de release queda en `app/build/outputs/apk/release/`.

### Firma

Las APK que se instalan en la radio se firman con una clave propia:

```
keystore/release.keystore
keystore/release.properties   # storePassword, keyAlias, keyPassword
```

Estos ficheros **no están en el repositorio** (`.gitignore`) y hay que copiarlos a mano. Si faltan, la release se firma con la clave de depuración y Play Protect bloquea la instalación. La clave de depuración (`keystore/debug.keystore`) sí está en el repo, para que todas las APK de depuración se instalen unas encima de otras.

**Firma en GitHub (sin el PC).** `.github/workflows/apk.yml` pasa las pruebas y firma la APK en cada subida a `develop` o `feature/*`; con una etiqueta de versión (`v1.0.146`) la publica además en *Releases*. Antes de entregarla comprueba que lleva la clave propia. Sin etiqueta, la APK se descarga durante 3 días desde la página de la ejecución (*Actions › APK › Artifacts*, con la sesión de GitHub iniciada; es un `.zip` con la APK dentro). Necesita dos secretos en *Settings › Secrets and variables › Actions*, que se guardan una sola vez desde el PC (PowerShell, en la carpeta del proyecto):

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\keystore\release.keystore")) | gh secret set ATHOOX_KEYSTORE_B64 --repo isrfernandez/BMW
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\keystore\release.properties")) | gh secret set ATHOOX_PROPERTIES_B64 --repo isrfernandez/BMW
```

### Notas del entorno

- **Antivirus que inspecciona HTTPS** (p. ej. Avast): configura el almacén de certificados en el `gradle.properties` de tu usuario (`~/.gradle/`), nunca en el del repo.
- **Emulador**: un AVD de 1920×720 en horizontal y densidad mdpi reproduce la pantalla de la radio.
- **Maven Central con error 429** (p. ej. en la nube): usar un mirror con un *init script* de Gradle que redirija `repo.maven.apache.org`, aplicado en `beforeSettings` para que afecte también a los plugins.

---

## Instalar en la radio

1. Activa las opciones de desarrollador de la radio y conecta por USB o ADB por Wi-Fi, o copia la APK con un pendrive.
2. Instala la APK de release.
3. Pulsa Inicio y elige **Athoox** como lanzador.
4. Acepta los permisos: micrófono, ubicación, contactos y teléfono, superposición (para el mini cockpit), modificar ajustes (brillo) y excluir la app de la optimización de batería.
5. En Diagnóstico › Botón de voz, pulsa el botón de voz del volante para que la app lo aprenda.

---

## Estructura del código

Unas 36 000 líneas de Kotlin en `app/src/main/java/com/cockpitf30/`:

```
CockpitApp.kt     arranque de la app
service/          VehicleService (servicio en primer plano que sigue leyendo el coche con Maps delante),
                  arranque automático, grabación de la demo
vehicle/          estado del coche, fuentes (CAN de la radio, demo), tramas Raise, marcha estimada,
                  consejo de cambio, autonomía, viajes, telemetría, mantenimiento
assistant/        asistente de voz: activación (Vosk), órdenes, conversación local, personalidad,
                  copiloto, resumen al arrancar, voz (TTS local / Cloud TTS), respuestas web
nav/              ruta y GPS, radares, avisos, carretera por delante, progreso hacia el destino,
                  aparcamiento, tráfico DGT, puntos de interés, teselas del mapa
drive/            análisis de la conducción, sensación de carretera, ritmo, túneles
radio/            radio por Internet (Media3) y bajada de volumen para la voz
weather/ fuel/    tiempo (Open-Meteo) y gasolineras (precios del Ministerio)
system/           ajustes, perfiles, conectividad, panel, aligerar la radio, registro de fallos
overlay/          mini cockpit flotante
input/            ruleta iDrive y teclas aprendibles
ui/               MainActivity, tema, pantallas y componentes Compose (cuadro, barra lateral…)
```

- **Datos**: SharedPreferences `cockpit` (JSON) y ficheros internos (radares, puntos de interés, gasolineras, modelo de voz).
- **Red**: `HttpURLConnection` + `org.json`. APIs gratuitas (Open-Meteo, OpenTopoData, OSM/Overpass, OSRM, Wikipedia, DGT, Ministerio, Esri) más las claves opcionales del usuario.
- **Claves de API**: se guardan en Ajustes, en el dispositivo. Nunca en el repositorio.
- **`tools/cuadro/`**: scripts de Python que generan las imágenes del marco del cuadro y sus medidas (`FrameImageData.kt`).

Diseño: tokens y reglas en [`DESIGN.md`](DESIGN.md); visión del producto en [`PRODUCT.md`](PRODUCT.md).

---

## Diseño

- Fuentes: **Saira** (cifras), **Inter** (textos), **Plus Jakarta Sans** (estilo Lux). Todas con licencia SIL OFL (`licenses/`, `docs/fonts/`).
- Fondos carbón `#121316` / `#181A1F`, azul `#1C69D8`, cobre `#C0764A`, ámbar nocturno `#FF6B00`.
- La GPU de la radio es débil: nada de desenfoques ni degradados de varias pasadas a pantalla completa, ni redibujar cada fotograma sin necesidad. Los vídeos van pre-renderizados con su fondo.
- Texto de 15 sp como mínimo; si no cabe, encoge en vez de cortarse.

---

## Flujo de trabajo (Git Flow)

- `main`: solo versiones publicadas, con tag `vX.Y.Z`.
- `develop`: integración.
- `feature/<nombre-corto>`: cada trabajo sale de `develop` y vuelve por PR a `develop`.
- Versiones: `versionName` 1.0.N y `versionCode` +1 en cada APK entregada. Commits con título «v1.0.N: …».
