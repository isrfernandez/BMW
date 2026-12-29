package com.cockpitf30.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.sin

/**
 * La voz de Athoox para dibujar: la mide una sola vez el vídeo ([AthosVideo]) y la leen los rayos y el destello. Callado,
 * todo a cero y sin cambiar: no se repinta nada.
 */
@Stable
internal class AthosVoice {
    /** Nivel suavizado respecto a lo más fuerte de esa voz (0..1). */
    val level = mutableFloatStateOf(0f)
    /** El mismo, con su volumen de verdad. */
    val loud = mutableFloatStateOf(0f)
    val ms = mutableLongStateOf(0L)
    private var shown = 0f
    private var peak = MIN_PEAK

    /** Aún se ve algo de luz (o de lo que queda al callarse). */
    val lit: Boolean get() = shown >= DARK

    /**
     * Un paso (30 por segundo) con el nivel [raw] de la voz. Sube rápido con cada sílaba y cae algo más despacio, como un
     * destello. Ganancia automática: cada voz suena distinta de fuerte, así que se compara con su pico reciente.
     *
     * 1.0.138: el nivel se guarda siempre. Antes, si cambiaba muy poco se dejaba el anterior, y al callarse se quedaba atascado
     * en un resto de luz: los rayos se seguían dibujando 60 veces por segundo hasta cambiar de página, y la radio iba a tirones.
     */
    fun step(now: Long, raw: Float) {
        ms.longValue = now
        peak = maxOf(raw, peak * 0.99f, MIN_PEAK)
        val to = (raw / peak).coerceIn(0f, 1f)
        shown += (to - shown) * (if (to > shown) 0.39f else 0.135f)
        level.floatValue = if (lit) shown else 0f
        loud.floatValue = level.floatValue * peak
    }

    fun quiet() { shown = 0f; level.floatValue = 0f; loud.floatValue = 0f }

    private companion object { const val DARK = 0.02f; const val MIN_PEAK = 0.25f }
}

/** Altura del corazón de Athoox en el panel, como fracción del alto. */
internal const val RING_Y = 0.52f

/**
 * athoox_core.mp4: la franja [CRYSTAL_REGION] de athos_intro.mp4 (lo que se ve en la vista Athoox)
 * a su tamaño original, 1920×480, H.264 Main ~2,8 Mb/s como la presentación. En 1.0.13 se bajó a
 * 1152×288 Baseline a 1 Mb/s para aligerar, pero se veía peor y a tirones; la presentación, con la
 * calidad completa, va fluida en la radio, y esta franja tiene un tercio menos de píxeles que ella.
 * Desde 1.0.34 va 3 veces más lenta (13,8 s por vuelta) sin perder fluidez: los fotogramas
 * intermedios se generan por interpolación de movimiento (ffmpeg minterpolate, mci) sobre tres
 * vueltas seguidas, quedándose con la del medio para que el final siga enlazando con el principio.
 */
internal const val CORE_ASPECT = 1920f / 480f
/** Centro del cristal en athoox_core.mp4 (fracciones): el de [CRYSTAL_FOCUS] pasado a la franja. */
internal val CORE_FOCUS = Offset(0.505f, (0.3633f * 720f - 12f) / 480f)

/** Franja de athos_intro.mp4 con el cristal y sus órbitas, sin el rótulo (fracciones del vídeo). */
internal val CRYSTAL_REGION = androidx.compose.ui.geometry.Rect(0f, 12f / 720f, 1f, 492f / 720f)
/** Centro del cristal en athos_intro.mp4 (fracciones del vídeo): se coloca en el centro del anillo. */
internal val CRYSTAL_FOCUS = Offset(0.505f, 0.3633f)

private val AthosBlue = Color(0xFF59B8FF)

/**
 * Pinta la vista Athoox en [b] (ya recortada a la forma del panel) encima de su vídeo ([AthosVideo], otra capa debajo).
 *
 * 1.0.138: se deja ver a Athoox. Fuera lo que se le pintaba encima (estados GPS/CAN/IMU/MAPA, registro, anillo con marcas y arcos, la
 * línea que lo barría y un velo gris): no contaba nada que no estuviera ya en las fichas y obligaba a repintar el panel entero
 * 30 veces por segundo. Queda la voz: en silencio esta capa no se vuelve a dibujar.
 */
internal fun DrawScope.drawAthos(b: Rect, voice: AthosVoice, /** Oscurecer los lados: los vídeos de fondo claro no dejan leer las cifras. */ veil: Boolean) {
    val lvl = voice.loud.floatValue
    if (lvl > 0.02f) drawCrystalVoice(Offset(b.center.x, b.top + b.height * RING_Y), b.height * 0.80f, lvl, voice.ms.longValue)
    if (veil) drawRect(
        Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = 0.78f), 0.32f to Color.Transparent, 0.68f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f),
            startX = b.left, endX = b.right,
        ),
        b.topLeft, b.size,
    )
}

/** Pasadas del destello (grosor px, opacidad): anchas y tenues por fuera, finas por dentro = difuminado. */
private val FLASH_PASSES = listOf(30f to 0.035f, 18f to 0.06f, 9f to 0.09f, 4f to 0.12f)

/** El destello de las sílabas fuertes y la onda de la voz. El brillo del corazón y los rayos los pinta [drawEnergy]. */
private fun DrawScope.drawCrystalVoice(center: Offset, size: Float, lvl: Float, t: Long) {
    // Destello en las sílabas fuertes: un reflejo difuminado que cruza el cristal (filo horizontal
    // y vertical hechos de varias pasadas anchas y tenues, sin línea dura) y un brillo central.
    // Más suave que en 0.9.117 (el usuario lo vio intenso).
    val flash = ((lvl - 0.45f) / 0.55f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    if (flash > 0f) {
        val streak = size * (0.55f + 0.7f * flash)
        val len = size * (0.22f + 0.30f * flash)
        for ((width, alpha) in FLASH_PASSES) {
            drawLine(
                Brush.horizontalGradient(listOf(Color.Transparent, AthosBlue.copy(alpha = alpha * 0.8f * flash), Color.White.copy(alpha = alpha * flash), AthosBlue.copy(alpha = alpha * 0.8f * flash), Color.Transparent), startX = center.x - streak, endX = center.x + streak),
                Offset(center.x - streak, center.y), Offset(center.x + streak, center.y), width * (0.8f + 0.4f * flash), blendMode = BlendMode.Plus,
            )
            drawLine(
                Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = alpha * 0.7f * flash), Color.Transparent), startY = center.y - len, endY = center.y + len),
                Offset(center.x, center.y - len), Offset(center.x, center.y + len), width * 0.7f, blendMode = BlendMode.Plus,
            )
        }
        val glow = size * (0.14f + 0.06f * flash)
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f * flash), AthosBlue.copy(alpha = 0.09f * flash), Color.Transparent), center, glow),
            glow, center, blendMode = BlendMode.Plus,
        )
    }
    // Línea de «forma de onda» bajo el cristal, como un ecualizador fino.
    val ww = size * 0.9f
    val wy = center.y + size * 0.56f
    val n = 48
    for (i in 0..n) {
        val x = center.x - ww / 2 + ww * i / n
        val env = sin(Math.PI * i / n).toFloat()
        val y = wy - env * lvl * size * 0.08f * sin(i * 0.9f + t / 80f) * (0.6f + 0.4f * sin(i * 0.37f - t / 90f))
        wavePts[2 * i] = x; wavePts[2 * i + 1] = y
    }
    if (!GlowMesh.ok) return
    val a = 0.5f * lvl + 0.15f
    wave.clear()
    wave.line(wavePts, n + 1, WAVE_HALF, intArrayOf(AthosBlue.copy(alpha = 0f).toArgb(), AthosBlue.copy(alpha = 0.16f).toArgb(), GlowMesh.sum(AthosBlue, 0.32f, Color.White, 0f), GlowMesh.sum(AthosBlue, 0.32f, Color.White, a)))
    wave.draw(this, BlendMode.Plus)
}

private val wave = GlowMesh()
private val wavePts = FloatArray(2 * 49)
private val WAVE_HALF = floatArrayOf(6f, 2.5f, 1.4f, 0.4f)
