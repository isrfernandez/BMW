package com.cockpitf30.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.cockpitf30.ui.components.FrameImageData as D

/**
 * 1.0.87: cuadro de imagen fija (el diseño de Israel). El marco con las barras vacías es una imagen
 * (cuadro_vacio) y el relleno es la misma imagen con las barras de cobre (cuadro_lleno) recortada
 * hasta el nivel: lo único que se anima. Las dos se generan con tools/cuadro desde la imagen del
 * diseño; sus medidas (canal, borde exterior, panel) están en [FrameImageData].
 *
 * Se pinta en tiras: solo los tramos lisos del marco ([FrameImageData.STRETCH]) se estiran a lo ancho;
 * laterales, esquinas y rampas van a su proporción, sin deformarse.
 */
internal class FrameMap(val w: Float, val h: Float, y0: Float, y1: Float) {
    /** Escala de la imagen: el canal de las barras ocupa justo de [y0] a [y1]. */
    val s = (y1 - y0) / (D.CHAN_BOTTOM - D.CHAN_TOP)
    val top = y0 - D.CHAN_TOP * s
    /** Cortes de la imagen (x de origen) y dónde caen en pantalla: solo se estiran los tramos lisos. */
    private val srcX = floatArrayOf(0f, *D.STRETCH, D.W)
    private val dstX: FloatArray = run {
        val flat = D.STRETCH.toList().chunked(2).sumOf { (a, b) -> (b - a).toDouble() }.toFloat()
        val k = 1f + (w - D.W * s) / (flat * s)  // cuánto se estiran los tramos lisos
        val out = FloatArray(srcX.size)
        for (i in 1 until srcX.size) out[i] = out[i - 1] + (srcX[i] - srcX[i - 1]) * s * (if (i % 2 == 0) k else 1f)
        out
    }
    val cuts: Int get() = srcX.size - 1
    fun src(i: Int) = srcX[i]

    fun x(xi: Float): Float {
        var i = 1
        while (i < srcX.size - 1 && xi > srcX[i]) i++
        val f = (xi - srcX[i - 1]) / (srcX[i] - srcX[i - 1])
        return dstX[i - 1] + (dstX[i] - dstX[i - 1]) * f
    }
    fun y(yi: Float) = top + yi * s
    fun yImg(y: Float) = (y - top) / s

    /** Valor de una columna de medidas a la altura [y] de pantalla (interpolado; null sin dato). */
    fun at(arr: FloatArray, y: Float): Float? {
        val f = yImg(y) / D.STEP
        val i = f.toInt().coerceIn(0, arr.size - 1)
        val j = (i + 1).coerceAtMost(arr.size - 1)
        val a = arr[i]; val b = arr[j]
        val v = when {
            a < 0f && b < 0f -> return null
            a < 0f -> b
            b < 0f -> a
            else -> a + (b - a) * (f - i).coerceIn(0f, 1f)
        }
        return x(v)
    }

    /** Borde exterior del marco (para las cifras y rayas de la escala). */
    fun frameEdge(y: Float, right: Boolean): Float? = at(if (right) D.frameRight else D.frameLeft, y)

    /** Hueco del panel por dentro de su marco, con las esquinas que trae la imagen. */
    val panel: Path by lazy(LazyThreadSafetyMode.NONE) {
        Path().apply {
            val rows = D.panelLeft.indices.filter { D.panelLeft[it] >= 0f && D.panelRight[it] >= 0f }
            rows.forEachIndexed { k, i ->
                val p = Offset(x(D.panelLeft[i]), y(i * D.STEP.toFloat()))
                if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
            }
            rows.reversed().forEach { i -> lineTo(x(D.panelRight[i]), y(i * D.STEP.toFloat())) }
            close()
        }
    }
    val panelBox: Rect by lazy(LazyThreadSafetyMode.NONE) { panel.getBounds() }

    /**
     * Altura (0..1) en la barra de la imagen para una altura lógica [f] de la escala: las cifras van en
     * las rayas que trae la imagen ([D.SPEED_TICKS], [D.RPM_TICKS]), así que el relleno se ajusta a ellas.
     */
    fun barFraction(f: Float, marks: List<Float>, ticks: FloatArray): Float {
        if (ticks.isEmpty()) return f // imagen sin rayas: la escala va como siempre
        val span = D.CHAN_BOTTOM - D.CHAN_TOP
        val img = listOf(0f) + ticks.map { (D.CHAN_BOTTOM - it) / span } + 1f
        val log = listOf(0f) + marks.subList(1, ticks.size + 1) + 1f
        val v = f.coerceIn(0f, 1f)
        var i = 1
        while (i < log.size - 1 && v > log[i]) i++
        return img[i - 1] + (img[i] - img[i - 1]) * ((v - log[i - 1]) / (log[i] - log[i - 1]).coerceAtLeast(1e-4f))
    }
}

/**
 * La imagen del cuadro en tres tiras (laterales a su proporción, centro estirado), sin el hueco del
 * panel: ahí se pintan el coche, el mapa o la vista Athoox, que van en una capa por debajo.
 */
internal fun DrawScope.drawFrameImage(m: FrameMap, img: ImageBitmap) = clipPath(m.panel, ClipOp.Difference) { drawFrameStrips(m, img) }

/**
 * [side]: 0 = toda la imagen; −1 / 1 = solo las tiras de la mitad izquierda / derecha (el relleno de
 * una barra no necesita el resto). [quality]: alta para el marco fijo; el relleno, que se repinta en
 * cada fotograma, va con filtrado simple (la escala es casi 1:1 y la GPU de la radio es floja).
 */
private fun DrawScope.drawFrameStrips(
    m: FrameMap, img: ImageBitmap, filter: androidx.compose.ui.graphics.ColorFilter? = null,
    side: Int = 0, quality: FilterQuality = FilterQuality.High,
) {
    val sx = img.width / D.W
    val cx = m.w / 2f
    for (i in 0 until m.cuts) {
        val x0 = m.src(i); val x1 = m.src(i + 1)
        val dx0 = m.x(x0); val dx1 = m.x(x1)
        if ((side < 0 && dx0 >= cx) || (side > 0 && dx1 <= cx)) continue
        drawImage(
            img,
            srcOffset = IntOffset((x0 * sx).toInt(), 0), srcSize = IntSize(((x1 - x0) * sx).toInt(), img.height),
            dstOffset = IntOffset(dx0.toInt(), m.top.toInt()), dstSize = IntSize((dx1 - dx0).toInt() + 1, (D.H * m.s).toInt()),
            filterQuality = quality, colorFilter = filter,
        )
    }
}

/**
 * Relleno de una barra: el canal de la imagen (cuadro_canal, transparente fuera de él) recortado por
 * debajo del frente y con el color del valor ([barTint]). Nada se pinta fuera del canal, así que el
 * marco queda siempre limpio. El frente apunta al centro de la pantalla (punto de fuga) y lleva un
 * filo de luz: la misma tira del canal, en claro.
 */
internal fun DrawScope.drawFrameImageFill(
    m: FrameMap, canal: ImageBitmap, fraction: Float, right: Boolean, y0: Float, y1: Float,
    tint: androidx.compose.ui.graphics.ColorFilter?,
) {
    if (fraction <= 0f) return
    val cx = m.w / 2f; val ym = (y0 + y1) / 2f
    // El frente va inclinado: arriba del todo baja hacia dentro lo que cae en el ancho de la barra,
    // así que el recorrido sube ese poco más para que al máximo la barra quede llena del todo.
    val over = (ym - y0) * 60f * m.s / (cx - 60f * m.s).coerceAtLeast(1f) + 2f * density
    val level = y1 - (y1 - y0 + over) * fraction.coerceIn(0f, 1f)
    val outer = m.at(if (right) D.chanRightOuter else D.chanLeftOuter, level.coerceAtLeast(y0)) ?: return
    fun yAt(x: Float) = if (kotlin.math.abs(cx - outer) < 1f) level else level + (ym - level) * (x - outer) / (cx - outer)
    val edgeX = if (right) m.w else 0f
    fun below(dy: Float) = Path().apply {
        moveTo(edgeX, yAt(edgeX) + dy); lineTo(cx, yAt(cx) + dy); lineTo(cx, m.h + 1f); lineTo(edgeX, m.h + 1f); close()
    }
    val side = if (right) 1 else -1
    clipPath(below(0f)) { drawFrameStrips(m, canal, tint, side, FilterQuality.Low) }
    if (fraction >= 0.999f) return
    // Filo de luz: franja de 2,5 dp justo bajo el frente, solo dentro del canal.
    val band = Path().apply { op(below(0f), below(2.5f * density), androidx.compose.ui.graphics.PathOperation.Difference) }
    clipPath(band) { drawFrameStrips(m, canal, FrontLight, side, FilterQuality.Low) }
}

/** Matriz de color 4x5 (filas R, G, B, A). */
private fun mat(vararg v: Float) = v
private val IDENTITY = mat(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
/** Cobre rosado: el rojo algo más vivo, el verde apagado y el azul sube con el rojo (oro rosa). */
private val ROSE = mat(1.08f, 0.04f, 0f, 0f, 0f, 0f, 0.84f, 0f, 0f, 0f, 0.22f, 0.04f, 0.56f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
/** Rojo metalizado «Iron Man»: el rojo del cobre se refuerza y el verde y el azul se apagan. */
private val RED = mat(1.22f, 0.10f, 0f, 0f, 0f, 0f, 0.26f, 0.02f, 0f, 0f, 0.04f, 0f, 0.30f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
private fun mix(a: FloatArray, b: FloatArray, t: Float) = FloatArray(20) { a[it] + (b[it] - a[it]) * t }
private fun filter(v: FloatArray) = androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(v))

/** Filo del frente del relleno: el canal casi blanco, con un punto cálido. */
private val FrontLight = filter(run {
    fun row(d: Float, b: Float) = floatArrayOf(0.3f * 1.5f * (b - d), 0.59f * 1.5f * (b - d), 0.11f * 1.5f * (b - d), 0f, d * 255f)
    row(0.91f, 1f) + row(0.79f, 0.97f) + row(0.68f, 0.94f) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
})
private const val TINT_STEPS = 48
private val tints = arrayOfNulls<androidx.compose.ui.graphics.ColorFilter>(TINT_STEPS + 1)

/**
 * Color del relleno según el tono del valor (0..1, el de las rpm). 1.0.95 (petición del usuario):
 * siempre cobre, nada de gris: el cobre de la imagen tal cual hasta 0,35, se torna en cobre rosado
 * hasta 0,55, sigue rosado hasta 0,65 y pasa a rojo «Iron Man» hasta 0,85. En el cobre la imagen va
 * sin filtro, con todo su relieve.
 */
internal fun barTint(tone: Float): androidx.compose.ui.graphics.ColorFilter? {
    val i = (tone.coerceIn(0f, 1f) * TINT_STEPS).toInt()
    val f = i.toFloat() / TINT_STEPS
    val v = when {
        f <= 0.35f -> IDENTITY
        f <= 0.55f -> mix(IDENTITY, ROSE, (f - 0.35f) / 0.20f)
        f <= 0.65f -> ROSE
        f <= 0.85f -> mix(ROSE, RED, (f - 0.65f) / 0.20f)
        else -> RED
    }
    if (v === IDENTITY) return null
    return tints[i] ?: filter(v).also { tints[i] = it }
}
