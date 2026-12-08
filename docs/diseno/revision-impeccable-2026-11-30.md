# Revisión de diseño de Athoox con Impeccable (30/11/2026)

Revisión de la v1.0.35 con los manuales `critique` y `audit` (variante nativa Android) de Impeccable, sobre capturas Paparazzi de 1920×720 en oscuro y en diurno (Inicio, Ajustes, Mantenimiento, Conexiones, Viaje, Gasolineras, Rendimiento, Apps) y sobre el código de `ui/`. Las capturas no tienen datos reales (sin GPS, sin viajes, sin mantenimiento registrado), así que los estados vacíos salen mucho; eso también es útil porque es lo que ve un conductor nuevo.

Referencia: [DESIGN.md](../../DESIGN.md) (sistema visual) y [PRODUCT.md](../../PRODUCT.md) (contexto de producto).

## Puntuación (audit nativo)

| # | Dimensión | Nota | Hallazgo principal |
|---|-----------|------|--------------------|
| 1 | Accesibilidad | 2 | Botones de 30–40 dp de alto en Mantenimiento y Ajustes; casi sin descripciones para TalkBack |
| 2 | Rendimiento | 3 | Ya auditado en 1.0.27–1.0.30; queda el coste de la foto de fondo detrás de paneles |
| 3 | Apariencia y temas | 3 | Cinco roles de tipografía sin definir caen en Roboto |
| 4 | Conformidad con la plataforma | 3 | Navegación propia (barra lateral) justificada para coche; foco de ruleta muy bien resuelto |
| 5 | Adaptación | 3 | Lienzo fijo 1920×720 escalado: correcto para un solo equipo |
| **Total** | | **14/20** | **Bueno** |

**Veredicto de plataforma:** pasa. No parece una web portada: tiene foco de ruleta, Back del sistema, modo diurno de verdad y un sistema visual propio coherente. Se aparta de Material 3 a propósito (cuadro de coche, no app de móvil) y eso está recogido en DESIGN.md.

## Hallazgos por prioridad

### P1 · Importantes

**1. Cinco roles de tipografía caen en Roboto con tamaños por defecto** (arreglado en v1.0.36)
- **Dónde:** `ui/theme/Theme.kt` solo define display, headlineSmall, titleLarge/Medium, bodyLarge/Medium y labelLarge/Medium. Se usan además `labelSmall` (11 sp), `titleSmall` (14 sp), `bodySmall` (12 sp), `headlineMedium` (28 sp) y `headlineLarge` en 16 sitios: botones de Mantenimiento («Hecho hoy», «Revisados hoy», pasos de plazos), «KILÓMETROS DEL COCHE», «presión, desgaste, rotación», SSID y GPS en Conexiones, valores del Inicio, rótulos de viento en Tiempo, pantalla «Solo Zeus».
- **Impacto:** esos textos salen en otra letra (Roboto) y, los pequeños, a 11–14 sp: por debajo de lo legible conduciendo. Rompe la regla de DESIGN.md de no bajar de 15 sp.
- **Arreglo:** definir esos roles en `Theme.kt` con Inter (y Saira donde sean cifras), sin bajar de 15 sp. Cambio de 5 líneas, revisable con capturas.
- **Comando:** `/impeccable typeset`

**2. Botones pequeños para usar con el dedo en marcha**
- **Dónde:** Mantenimiento: `MiniStep` (− / + de la ITV, unos 32 dp de alto), `StepButton` (unos 30 dp), botones «Hecho hoy» (unos 40 dp). Ajustes: grupos de opciones de unos 40 dp.
- **Impacto:** Material pide 48 dp como mínimo y en un coche lo razonable es 56–64 dp. Con la ruleta no hay problema, pero con el dedo y baches se falla.
- **Arreglo:** alto mínimo de 56 dp en `FocusTile` de acción (con `defaultMinSize`), sin cambiar el aspecto. En Mantenimiento hay sitio de sobra en las tarjetas vacías.
- **Comando:** `/impeccable adapt`

**3. Demasiado texto para leer conduciendo en Ajustes y Conexiones**
- **Dónde:** descripciones de dos líneas bajo cada opción de Ajustes; párrafo de tres líneas en Conexiones > Wi-Fi («Pulsa una red para conectar; mantén pulsado para olvidarla…»).
- **Impacto:** se lee con el coche parado, pero en marcha distrae. El título y las opciones ya se explican casi solos.
- **Arreglo:** descripciones de una línea y lo demás a un «?» o al asistente de voz.
- **Comando:** `/impeccable clarify` y `/impeccable distill`

### P2 · Menores

**4. Estados vacíos que no enseñan qué hacer**
- **Dónde:** Mantenimiento («Sin registrar» con la tarjeta casi vacía y «SIN DATOS ›» repetido en la cabecera), Viaje («--» en todo), Gasolineras («Esperando la ubicación GPS…»).
- **Arreglo:** una frase que diga la acción («Pulsa Hecho hoy cuando cambies el aceite») y ocultar el «SIN DATOS ›» duplicado.
- **Comando:** `/impeccable onboard`

**5. Un botón que parece estado en Viaje**
- **Dónde:** `TripScreen.kt:137`: sin viaje en curso el botón dice «Empezará al mover el coche», pero sigue siendo pulsable y llama a `resetTrip`.
- **Arreglo:** mostrarlo como texto de estado (no botón) hasta que haya viaje, o deshabilitarlo con aspecto de deshabilitado.
- **Comando:** `/impeccable harden`

**6. La foto de fondo compite con los datos de noche**
- **Dónde:** Viaje, Rendimiento, Mantenimiento y Conexiones en oscuro: los triángulos y el circuito se ven con fuerza a través de los paneles (veladura de 0,48).
- **Arreglo:** subir la veladura a 0,60–0,65 en pantallas de datos o apagar la foto detrás de los paneles. También ahorra algo de GPU.
- **Comando:** `/impeccable quieter`

**7. Placas de la barra lateral lavadas en el modo diurno**
- **Dónde:** Navegación, Rendimiento y Apps casi blancas sobre blanco; cuesta distinguirlas de un vistazo.
- **Arreglo:** más contraste en las ilustraciones diurnas (cobre y acero más oscuros) o un fondo de placa gris medio.
- **Comando:** `/impeccable colorize`

### P3 · Pulido

**8. TalkBack:** solo hay una `contentDescription` en toda la interfaz. En un coche importa poco, pero las placas de la barra lateral y los iconos de Conexiones agradecerían su nombre.

**9. Colores fijos en pantallas:** 322 `Color(0x…)` en `ui/`, casi todos dentro de dibujos de metal, cristal e ilustraciones (permitido por DESIGN.md). Los de `ConnectionsScreen` (9) y `PerformanceScreen` (7) podrían pasar a `Cockpit.*`.

## Cosas que Impeccable marca y que se dejan como están

Impeccable trae reglas genéricas pensadas para webs. Estas chocan con el estilo BMW que ya elegiste, así que no se aplican (el propio manual dice que manda el estilo pedido):
- **Rótulos pequeños en mayúsculas encima de títulos** («ASISTENTE DE VOZ» sobre «Athoox»): es el idioma de los cuadros BMW.
- **Barrita de color a la izquierda de los títulos de panel:** forma parte del estilo Live Cockpit.
- **Cristal y biseles:** son el material del sistema, no adorno.

## Lo que funciona bien

- Cifras en Saira con dígitos tabulares en todo el cuadro y las tarjetas: no bailan.
- Colores de estado fijos en todos los modos (verde, ámbar, rojo).
- Modo diurno de verdad, con paneles opacos, no una inversión de colores.
- Foco de ruleta muy claro (escala, borde y halo) y consistente en todas las pantallas.
- Pantallas sin desplazamiento vertical; Mantenimiento en 3+2 tarjetas lo resuelve bien.
- Radios de esquina coherentes por tamaño y barras metálicas del cuadro con mucha personalidad.

## Orden recomendado

1. ~~**[P1] `/impeccable typeset`**: definir los roles que faltan en `Theme.kt`.~~ Hecho en v1.0.36.
2. **[P1] `/impeccable adapt`**: botones de 56 dp mínimo en Mantenimiento y Ajustes.
3. **[P1] `/impeccable clarify`**: recortar textos de Ajustes y Conexiones.
4. **[P2] `/impeccable onboard`**: estados vacíos de Mantenimiento, Viaje y Gasolineras.
5. **[P2] `/impeccable harden`**: botón de Viaje sin viaje.
6. **[P2] `/impeccable quieter`**: veladura de los paneles de datos de noche.
7. **[P2] `/impeccable colorize`**: placas diurnas de la barra lateral.
8. **`/impeccable polish`**: repaso final con capturas.
