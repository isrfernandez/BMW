---
name: bmw-ui
description: Reglas del estilo «iDrive limpio» de Athoox (inspirado en My BMW / iDrive) para pantallas Jetpack Compose de la ZQ9109 1920x720. Úsala al crear o retocar pantallas, tarjetas, botones o iconos cuando el estilo visual iDrive limpio esté en juego.
---

# Estilo iDrive limpio (Athoox)

Skill propia del repo. Toma como punto de partida unas directrices genéricas «estilo BMW»
(paleta grafito, azul eléctrico, tarjetas de 12–16 px con borde fino, títulos ligeros) y las adapta a
Compose y a un cuadro de coche. La skill comunitaria `bmw-design` (anubhavg-icpl/vibe, licencia
CC-BY-NC-SA) se leyó solo como referencia y no se copia: describe la web bmw.com (fondos blancos,
esquinas a 0, tipografía propietaria), no un HMI.

Convive con la guía general `DESIGN.md` (Impeccable). Donde choquen, manda DESIGN.md para
legibilidad conduciendo; esta skill solo cambia el acabado de superficies y la jerarquía tipográfica.

## Cómo se activa

- Ajustes › Pantalla e iluminación › Legibilidad › **Estilo visual**: Athoox (metal y cristal) o
  iDrive limpio. Se guarda en `cockpit` / `ui_style`.
- Código: `DriveModes.uiStyle` / `DriveModes.idriveStyle` (estado de Compose; cambiarlo rehace la
  paleta y toda la interfaz).
- Nunca pintes un componente nuevo con colores fijos: usa `Cockpit.*`, `glassPanel()`,
  `FocusTile`, `PanelTitle` y `MaterialTheme.typography`, que ya cambian con el estilo.

## 1. Color

| Token | Noche (cockpit) | Día (app) | Uso |
|---|---|---|---|
| `Cockpit.Background` | `#0A0A0C` | `#F4F5F7` gris humo | Fondo de pantalla |
| `Cockpit.Surface` | `#16181D` antracita | `#FFFFFF` | Tarjetas |
| `Cockpit.SurfaceHigh` | `#1E2128` | `#FFFFFF` | Tarjeta elevada / enfocada |
| Borde | blanco 8–10 % | `#E2E4E8` | Borde de 1 dp de tarjetas y botones |
| `Cockpit.Blue` | `#1C69D8` | `#0B5CD5` | Botón principal, estado activo, foco, progreso |
| `Cockpit.Alert` | `#E10600` | igual | Solo alertas (equivale al rojo M) |

- El azul es acento, nunca fondo grande ni decoración.
- Sport (rojo) y Night (ámbar) conservan sus acentos: el estilo solo cambia superficies.
- El modo Night manda de noche: nada de blancos grandes.
- Glassmorphism: **sin blur**. `backdrop-filter`/`Modifier.blur` es caro en la GPU de la radio
  (PowerVR GE8320) y no existe en API 29. El «cristal» se imita con antracita al 60–90 % de opacidad
  encima de un fondo muy apagado.
- El fondo de triángulos se oscurece un 55 % más: negro profundo con mucho espacio vacío.

## 2. Tipografía

Fuentes del proyecto, sin BMW Type Next ni logos: **Inter** para texto, **Saira** para cifras.

| Rol | iDrive limpio | Athoox |
|---|---|---|
| `headlineLarge/Medium` | Inter Light 300, +0,6 sp | SemiBold |
| `headlineSmall`, `titleLarge`, `titleMedium` | Inter Regular 400, +0,4–0,5 sp (≈0,02 em) | SemiBold/Bold |
| `display*` (cifras grandes) | Saira SemiBold 600, `tnum` | Saira Light |
| `label*` (rótulos en versalitas) | Inter Medium, espaciado amplio | SemiBold |
| Cuerpo | Inter Regular | igual |

- Ningún texto por debajo de 15 sp (regla de DESIGN.md).
- Toda cifra que cambia lleva `fontFeatureSettings = "tnum"` (usa `numeric()`).

## 3. Componentes

- **Tarjetas** (`glassPanel`): esquina 12–16 dp (se recorta a 16 como máximo), relleno plano, borde
  de 1 dp de baja opacidad, sin sombras, sin brillo superior ni bisel.
- **Botones** (`FocusTile`): 12 dp, borde de 1 dp; de día, blanco sobre gris humo. El foco de la
  ruleta sigue siendo el filo azul ancho con halo: es lo que se ve con sol, no se quita.
- **Tarjetas del Inicio**: superficie plana con el color de la función apenas insinuado (16 %), sin
  reflejo diagonal (`glassBackground`) ni placa de cristal (`glassOverlay` plano).
- **PanelTitle**: barrita de acento de 2 dp lisa (en Athoox, 4 dp en degradado).
- **Iconos**: lineales, trazo uniforme de 1,5 dp, extremos redondeados. Para iconos nuevos usa
  Canvas con `Stroke(1.5.dp.toPx(), cap = StrokeCap.Round)` o `Icons.Outlined`, no los Filled.
- **Layout**: dashboard modular, tarjetas de estado rápido (autonomía, depósito, ubicación),
  separación de 12–16 dp, espacio negativo generoso. Objetivos táctiles de 48 dp como mínimo.
- **Micro-interacciones**: 150–380 ms con `FastOutSlowInEasing`; nada en bucle que redibuje la
  pantalla entera.

## 4. Lo que no cambia

- Barras metálicas de velocidad y rpm (acero → cobre → rojo) y el cuadro central: son la firma de
  Athoox y se mantienen en ambos estilos.
- Ilustraciones de la barra lateral.
- Contraste mínimo 4,5:1 para texto y 3:1 para bordes de controles activos.

## 5. Comprobar

Capturas Robolectric (GraphicsMode NATIVE, 1920x720 mdpi) de Inicio, Ajustes, Mantenimiento,
Viaje, Gasolineras, Apps y Conexiones en los cuatro casos (Athoox/iDrive × noche/día). Antes de dar un
cambio por bueno, mira las cuatro: el tema diurno es donde más se pierden bordes.
