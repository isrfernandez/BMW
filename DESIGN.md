---
name: Athoox
description: Cuadro y lanzador para la ZQ9109 de un BMW F30, con aire de Live Cockpit en metal y cristal.
colors:
  graphite-night: "#0B0C10"
  graphite-surface: "#121212"
  graphite-raised: "#1C1F26"
  track-slate: "#262B33"
  smoke-panel: "#050B14"
  ink-white: "#FFFFFF"
  silver-dim: "#A7AFBA"
  idrive-blue: "#1C69D8"
  idrive-blue-light: "#4FA3FF"
  focus-ice: "#A8DCFF"
  copper: "#C0764A"
  copper-light: "#F2BC96"
  copper-dark: "#4A2412"
  steel-blue: "#6D90B5"
  steel-blue-light: "#C3D7EC"
  steel-blue-dark: "#16263A"
  m-red-alert: "#E10600"
  ok-green: "#3DDC97"
  soon-amber: "#FFC94D"
  due-red: "#FF5A46"
  sport-red: "#D0160C"
  sport-red-light: "#FF5A46"
  night-amber: "#D9820A"
  night-amber-light: "#FFB238"
  night-text: "#FFF1DC"
  day-paper: "#E9EDF2"
  day-surface: "#FFFFFF"
  day-ink: "#070B12"
  day-dim: "#3A4352"
  day-blue: "#0B5CD5"
  day-track: "#C9D0DA"
typography:
  display-large:
    fontFamily: "Saira"
    fontSize: "96sp"
    fontWeight: 300
    letterSpacing: "-1sp"
    fontFeature: "tnum"
  display-medium:
    fontFamily: "Saira"
    fontSize: "64sp"
    fontWeight: 300
    fontFeature: "tnum"
  display-small:
    fontFamily: "Saira"
    fontSize: "44sp"
    fontWeight: 300
    fontFeature: "tnum"
  headline:
    fontFamily: "Inter"
    fontSize: "26sp"
    fontWeight: 600
    letterSpacing: "0.2sp"
  title-large:
    fontFamily: "Inter"
    fontSize: "24sp"
    fontWeight: 700
  title:
    fontFamily: "Inter"
    fontSize: "20sp"
    fontWeight: 600
    letterSpacing: "0.3sp"
  body-large:
    fontFamily: "Inter"
    fontSize: "18sp"
    fontWeight: 400
  body:
    fontFamily: "Inter"
    fontSize: "17sp"
    fontWeight: 400
  label-large:
    fontFamily: "Inter"
    fontSize: "16sp"
    fontWeight: 600
    letterSpacing: "1.2sp"
  label:
    fontFamily: "Inter"
    fontSize: "15sp"
    fontWeight: 600
    letterSpacing: "0.4sp"
  numeric:
    fontFamily: "Saira"
    fontWeight: 400
    fontFeature: "tnum"
rounded:
  hairline: "2dp"
  chip: "5dp"
  tile: "12dp"
  card: "14dp"
  panel: "18dp"
  hero: "20dp"
  pill: "50%"
spacing:
  xs: "4dp"
  sm: "8dp"
  md: "12dp"
  lg: "16dp"
  xl: "18dp"
  xxl: "20dp"
  section: "24dp"
  gutter: "32dp"
components:
  glass-panel:
    backgroundColor: "{colors.smoke-panel}"
    textColor: "{colors.ink-white}"
    rounded: "{rounded.panel}"
    padding: "18dp"
  glass-panel-day:
    backgroundColor: "{colors.day-surface}"
    textColor: "{colors.day-ink}"
    rounded: "{rounded.panel}"
    padding: "18dp"
  focus-tile:
    backgroundColor: "{colors.graphite-night}"
    textColor: "{colors.ink-white}"
    rounded: "{rounded.tile}"
    padding: "12dp 14dp"
  focus-tile-focused:
    backgroundColor: "{colors.idrive-blue}"
    textColor: "{colors.ink-white}"
    rounded: "{rounded.tile}"
  choice-selected:
    backgroundColor: "{colors.graphite-night}"
    textColor: "{colors.ink-white}"
    rounded: "{rounded.tile}"
    padding: "10dp 14dp"
  sidebar-plate:
    backgroundColor: "{colors.graphite-raised}"
    rounded: "{rounded.card}"
    width: "110dp"
    height: "110dp"
  home-card:
    backgroundColor: "{colors.smoke-panel}"
    textColor: "{colors.ink-white}"
    rounded: "{rounded.card}"
    height: "160dp"
  status-chip:
    backgroundColor: "{colors.smoke-panel}"
    textColor: "{colors.ink-white}"
    rounded: "{rounded.chip}"
    padding: "4dp 10dp"
---

# Design System: Athoox

## Overview

**Creative North Star: "El cuadro de metal y cristal"**

Athoox es el cuadro de instrumentos y el lanzador de una radio Android de 12,3" (1920×720) en un BMW F30. Se lee de reojo, conduciendo, a 60–80 cm, con sol directo o de noche, y se maneja con la ruleta del iDrive tanto como con el dedo. La referencia es el BMW Live Cockpit: fondo grafito casi negro, cifras grandes y finas, barras de velocidad y revoluciones en metal pulido que cambian de tono con el valor, y paneles de cristal ahumado con un filo de luz arriba. La marca vive en el material (metal, cristal, luz) y en la precisión de las cifras, no en adornos.

La densidad es alta pero ordenada: una pantalla horizontal muy ancha y baja, con la barra lateral de seis placas ilustradas a la izquierda y el contenido en paneles. Todo está dibujado en un lienzo fijo de 1920×720 dp que se escala entero a la pantalla real (`DesignScale`); el tamaño de letra del usuario multiplica solo los textos.

La paleta cambia con el modo de conducción (Normal azul, Sport rojo con titanio, Night ámbar con bronce) y con el modo diurno (fondos claros y paneles blancos opacos para leer al sol). Los colores de estado (verde OK, ámbar pronto, rojo vencido o alerta) no cambian nunca.

**Key Characteristics:**
- Grafito oscuro por defecto, modo diurno de verdad (no una inversión) para pleno sol.
- Cifras en Saira con dígitos tabulares; textos en Inter.
- Metal pulido (acero, cobre, rojo) en las barras del cuadro, con color por valor.
- Paneles de cristal ahumado con borde biselado y filo de luz.
- Foco visible y grande para manejar con la ruleta del iDrive.

## Colors

Grafito casi negro con un único acento por modo y metales cálidos y fríos como segunda voz.

### Primary
- **Azul iDrive** (idrive-blue / idrive-blue-light): acento del modo Normal. Foco, selección, iconos activos, la línea de las barras de título y el degradado del fondo. En modo diurno pasa a azul profundo (day-blue) para contrastar sobre blanco.
- **Hielo de foco** (focus-ice): borde y halo del elemento que tiene el foco de la ruleta. Solo para foco.

### Secondary
- **Cobre** (copper, copper-light, copper-dark): metal cálido de las placas de la barra lateral, de los marcadores y del tramo medio de las barras del cuadro.
- **Acero azulado** (steel-blue, steel-blue-light, steel-blue-dark): metal frío; tramo bajo de las barras y contrapunto del cobre en la barra lateral.

### Tertiary
- **Rojo Sport** (sport-red / sport-red-light) y **Ámbar Night** (night-amber / night-amber-light, con night-text crema): sustituyen al azul cuando el modo es Sport o Night. En Sport el cobre pasa a titanio; en Night todo se apaga un 18 %.

### Neutral
- **Grafito noche** (graphite-night): fondo de la app y de los botones.
- **Grafito superficie / elevado** (graphite-surface, graphite-raised): superficies Material y placas.
- **Pizarra** (track-slate): carril vacío de barras y sliders.
- **Humo** (smoke-panel): veladura de los paneles de cristal (48–58 % de opacidad) para separar el texto de la foto de fondo.
- **Blanco** (ink-white) y **plata** (silver-dim): texto principal y secundario en oscuro.
- **Papel, tinta y gris diurnos** (day-paper, day-surface, day-ink, day-dim, day-track): el modo diurno.

### Named Rules
**The Status Never Changes Rule.** Verde OK (#3DDC97), ámbar pronto (#FFC94D) y rojo vencido (#FF5A46) / alerta (#E10600) son iguales en todos los modos y temas. Un acento de modo nunca se usa para comunicar estado.

**The One Accent Rule.** Cada modo tiene un solo acento (azul, rojo o ámbar). Se usa para foco, selección y el detalle de los títulos; no para rellenar paneles.

**The Tokens Not Hex Rule.** En pantallas se usan los colores de `Cockpit` (`Theme.kt`), que siguen al modo y al tema. Un `Color(0x…)` fijo solo se acepta dentro del dibujo de un material (metal, cristal, ilustración) o de un estado fijo.

## Typography

**Display Font:** Saira (OFL, en `res/font`)
**Body Font:** Inter (OFL, en `res/font`)

**Character:** Saira da el aire de cuadro digital a todas las cifras, siempre con `tnum` para que no bailen al cambiar. Inter, más neutra, lleva títulos, rótulos y textos.

### Hierarchy
- **Display** (Saira Light 300, 96 / 64 / 44 sp, `tnum`): cifras grandes del cuadro (velocidad, marcha) y de las tarjetas.
- **Headline** (Inter SemiBold 600, 26 sp): valor principal de una tarjeta o panel.
- **Title** (Inter Bold 700, 24 sp / SemiBold 600, 20 sp): título de pantalla y de panel, botones.
- **Body** (Inter Regular 400, 18 / 17 sp): textos y descripciones de ajustes.
- **Label** (Inter SemiBold 600, 16 sp con 1,2 sp de espaciado / 15 sp con 0,4 sp): rótulos en mayúsculas de panel y de tarjeta.
- **Numeric** (`numeric(size, weight)`, Saira con `tnum`): cualquier cifra suelta fuera de los estilos display.

### Named Rules
**The Digits Are Saira Rule.** Toda cifra que cambia en vivo (velocidad, rpm, km, litros, hora, porcentajes) va en Saira con `tnum`. Inter nunca muestra datos que se actualizan.

**The Defined Roles Rule.** Todo rol de Material que se use tiene que estar definido en `Theme.kt` con Inter o Saira. Un rol sin definir cae en Roboto con los tamaños por defecto de Material (11–14 sp). Desde la v1.0.36 están definidos también headlineLarge/Medium (32/28 sp), titleSmall (17 sp), bodySmall y labelSmall (15 sp).

**The Glance Size Rule.** Nada que haya que leer conduciendo baja de 15 sp. Lo más pequeño son los rótulos.

## Layout

Lienzo fijo de 1920×720 dp, escalado entero a la pantalla con bandas del color de fondo si la proporción no es 8:3. Barra lateral de 132 dp con seis placas de 110 dp; el resto es contenido.

- **Inicio:** cuadro de 540 dp de alto arriba (barras metálicas a los lados, centro con vista Athoox, coche, mapa o telemetría) y una fila de tarjetas de 160 dp debajo, con desplazamiento horizontal.
- **Pantallas de detalle:** cabecera de 40–50 dp (rótulo de pantalla a la izquierda, estado y hora a la derecha) y paneles en rejilla sin desplazamiento vertical siempre que quepan. Patrón maestro-detalle (lista a la izquierda, panel a la derecha) en Ajustes y Conexiones.
- **Ritmo:** los rellenos más usados son 16, 18 y 20 dp; 24 dp entre secciones; 12 dp entre paneles vecinos.

**The No Scroll Rule.** Una pantalla de uso durante la marcha cabe sin desplazamiento vertical en 720 dp. Si no cabe, se compacta o se divide (como Mantenimiento en 3+2 tarjetas), no se desplaza.

## Elevation & Depth

La profundidad es de material, no de sombras: cristal ahumado sobre una foto de fondo de triángulos y circuitos, con borde biselado (claro arriba a la izquierda, teñido del acento abajo a la derecha) y un filo de luz de 1 dp bajo el borde superior. Las sombras solo aparecen como halo del foco. En el modo diurno los paneles son blancos y opacos, con sombra corta, borde gris y una barrita del acento arriba: sin transparencias, porque al sol es lo que mejor se lee.

### Named Rules
**The Glass Over Photo Rule.** Un panel sobre la foto de fondo siempre lleva la veladura de humo (`glassPanel`, smoke 0,48 o más). Texto directamente sobre la foto, nunca.

**The Focus Is The Only Glow Rule.** El único halo de color es el del foco de la ruleta (focus-ice, 28 dp). Nada más brilla en reposo, salvo el cuadro cuando habla Athoox.

## Shapes

Esquinas suaves y consistentes por tamaño: 12 dp en botones y teselas, 14 dp en tarjetas del Inicio y placas, 18 dp en paneles de cristal, 20 dp en paneles grandes. Las barras del cuadro son la excepción: cuña metálica con bisel exterior de luz, extremos oscurecidos y líneas base simétricas. Píldora solo para chips de estado pequeños.

## Components

### Buttons (FocusTile)
- **Shape:** esquinas de 12 dp.
- **Default:** grafito al 55 % con borde fino de cristal.
- **Focus (ruleta):** escala 1,03, borde focus-ice, halo de 28 dp y degradado del acento de arriba abajo.
- **Selected:** borde del acento y marca ✓ delante del texto en los grupos de opciones.

### Choice rows (Ajustes)
- **Style:** título en body, descripción en label tenue, debajo una fila de botones de ancho justo. La opción activa lleva ✓ y borde del acento.

### Cards / Containers (glassPanel)
- **Corner Style:** 18 dp por defecto.
- **Background:** humo al 48 % con brillo vertical sutil (oscuro) o blanco opaco (diurno).
- **Shadow Strategy:** ninguna en oscuro; corta en diurno.
- **Border:** bisel de 1,2 dp, claro arriba a la izquierda y teñido del acento abajo a la derecha.
- **Internal Padding:** 16–20 dp.

### Navigation (Sidebar)
- **Style:** seis placas ilustradas de 110 dp (Home, Navegación, Rendimiento, Música, Apps, Ajustes), con ilustración dibujada en código en cobre y acero. La activa lleva el borde del acento; el orden se puede cambiar con pulsación larga.

### Home cards
- **Style:** tarjetas de 160 dp con arte de fondo propio (`CardArt`), rótulo en mayúsculas arriba, valor en headline y subtítulo tenue abajo. Se reordenan con pulsación larga.

### Cluster (signature)
- **Style:** dos barras en cuña de metal pulido (velocidad a la izquierda, rpm a la derecha) con color por valor: acero, cobre y rojo. Marcas y números en metal que cambia de tono por tramos, no en cada fotograma. Centro con páginas (Athoox, coche, mapa, telemetría) e indicador de página abajo. Cuando habla el asistente, un brillo central con rayos de energía sigue al nivel de voz.

## Do's and Don'ts

### Do:
- **Do** usar `Cockpit.*` para todo color de pantalla, para que funcione en los tres modos y en el diurno.
- **Do** poner las cifras en Saira con `tnum` (`numeric()` o los estilos display).
- **Do** probar cada pantalla en oscuro y en diurno, y con letra Grande (1,15) y Muy grande (1,3).
- **Do** dar a cada control un foco visible y alcanzable con la ruleta (`FocusTile`).
- **Do** mantener las pantallas de uso en marcha sin desplazamiento vertical.

### Don't:
- **Don't** usar shaders ni efectos de GPU pesados: la radio es un Helio P22 con PowerVR GE8320 y Android 10 (sin `RuntimeShader`). Brillos con degradados cacheados (`drawWithCache`), no con desenfoques.
- **Don't** poner texto directamente sobre la foto de fondo sin veladura.
- **Don't** usar BMW Type Next ni logotipos de BMW.
- **Don't** usar roles de tipografía que `Theme.kt` no define; si hace falta uno nuevo, se define primero allí.
- **Don't** usar el acento del modo para estados; los estados tienen sus colores fijos.
