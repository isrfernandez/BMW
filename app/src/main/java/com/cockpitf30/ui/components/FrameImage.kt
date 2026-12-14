package com.cockpitf30.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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
 * Se pinta en tres tiras: los dos laterales con su proporción y el centro (panel liso) estirado a lo
 * ancho, para que encaje en cualquier ancho sin deformar las barras.
 */
internal class FrameMap(val w: Float, val h: Float, y0: Float, y1: Float) {
    /** Escala de la imagen: el canal de las barras ocupa justo de [y0] a [y1]. */
    val s = (y1 - y0) / (D.CHAN_BOTTOM - D.CHAN_TOP)
    val top = y0 - D.CHAN_TOP * s
    private val leftW = XS1 * s
    private val rightW = (D.W - XS2) * s
    private val mid = (w - leftW - rightW) / (XS2 - XS1)

    fun x(xi: Float) = when {
        xi <= XS1 -> xi * s
        xi >= XS2 -> w - (D.W - xi) * s
        else -> leftW + (xi - XS1) * mid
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

    companion object {
        /** Columnas de corte: a la izquierda y derecha de ellas la imagen va sin estirar. */
        const val XS1 = 330f
        val XS2 = D.W - 330f
    }
}

/**
 * La imagen del cuadro en tres tiras (laterales a su proporción, centro estirado), sin el hueco del
 * panel: ahí se pintan el coche, el mapa o la vista Athoox, que van en una capa por debajo.
 */
internal fun DrawScope.drawFrameImage(m: FrameMap, img: ImageBitmap) = clipPath(m.panel, ClipOp.Difference) { drawFrameStrips(m, img) }

private fun DrawScope.drawFrameStrips(m: FrameMap, img: ImageBitmap) {
    val sx = img.width / D.W; val sy = img.height / D.H
    fun part(x0: Float, x1: Float) {
        val dx0 = m.x(x0); val dx1 = m.x(x1)
        drawImage(
            img,
            srcOffset = IntOffset((x0 * sx).toInt(), 0), srcSize = IntSize(((x1 - x0) * sx).toInt(), img.height),
            dstOffset = IntOffset(dx0.toInt(), m.top.toInt()), dstSize = IntSize((dx1 - dx0).toInt() + 1, (D.H * m.s).toInt()),
            filterQuality = FilterQuality.High,
        )
    }
    part(0f, FrameMap.XS1)
    part(FrameMap.XS1, FrameMap.XS2)
    part(FrameMap.XS2, D.W)
}

/**
 * Relleno de una barra: la imagen con cobre, recortada por debajo del frente. El frente no es
 * horizontal: apunta al centro de la pantalla (punto de fuga), y lleva un filo de luz cálida.
 */
internal fun DrawScope.drawFrameImageFill(m: FrameMap, full: ImageBitmap, fraction: Float, right: Boolean, y0: Float, y1: Float) {
    if (fraction <= 0f) return
    val level = y1 - (y1 - y0) * fraction.coerceIn(0f, 1f)
    val cx = m.w / 2f; val ym = (y0 + y1) / 2f
    val outer = m.at(if (right) D.chanRightOuter else D.chanLeftOuter, level) ?: return
    val innerArr = if (right) D.chanRightInner else D.chanLeftInner
    fun yAt(x: Float) = if (kotlin.math.abs(cx - outer) < 1f) level else level + (ym - level) * (x - outer) / (cx - outer)
    val edgeX = if (right) m.w else 0f
    val clip = Path().apply {
        moveTo(edgeX, yAt(edgeX)); lineTo(cx, yAt(cx)); lineTo(cx, m.h + 1f); lineTo(edgeX, m.h + 1f); close()
    }
    clipPath(clip) { drawFrameImage(m, full) }
    // Filo de luz en el frente, del canto de fuera al de dentro.
    val inner = m.at(innerArr, yAt(m.at(innerArr, level) ?: outer)) ?: return
    val a = Offset(outer, level); val b = Offset(inner, yAt(inner))
    val c = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
    val r = kotlin.math.abs(b.x - a.x) * 1.6f + 1f
    drawCircle(
        Brush.radialGradient(0f to Color(0xFFFFE2BF).copy(alpha = 0.55f), 0.4f to Color(0xFFFF9E57).copy(alpha = 0.18f), 1f to Color.Transparent, center = c, radius = r),
        radius = r, center = c, blendMode = BlendMode.Plus,
    )
    drawLine(Color(0xFFFFF1DE), a, b, 2.5f * density, StrokeCap.Round)
}
