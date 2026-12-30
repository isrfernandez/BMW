package com.cockpitf30.ui.components

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Líneas de luz (los rayos de Athoox, la onda de la voz) en una sola malla de triángulos: brillo en el centro que se apaga hacia
 * los bordes, todo en una única orden de dibujo.
 *
 * 1.0.140: hasta ahora cada línea eran tres trazos superpuestos, unos 70 por fotograma. La gráfica de la radio no sabe pintar
 * trazos quebrados: el procesador los convierte uno a uno en máscaras y se las manda, 30 veces por segundo. Los triángulos los
 * pinta ella sola.
 */
internal class GlowMesh {
    private var xy = FloatArray(2 * 2048)
    private var colors = IntArray(2048)
    private var index = ShortArray(6 * 2048)
    /** Vértices y vueltas de índice que hay ahora en la malla. */
    var vertices = 0; private set
    var indices = 0; private set
    private val paint by lazy(LazyThreadSafetyMode.NONE) { Paint().apply { color = Color.White } }

    fun clear() { vertices = 0; indices = 0 }

    /**
     * Añade la línea que pasa por los [n] puntos de [p] (x, y seguidos). [half]: a qué distancia del centro cambia el brillo, de
     * fuera adentro; [argb]: el color en cada una. [end]: cuánto brillo le queda al final (las ramas se deshacen).
     */
    fun line(p: FloatArray, n: Int, half: FloatArray, argb: IntArray, closed: Boolean = false, end: Float = 1f) {
        if (n < 2) return
        val rings = half.size
        val across = 2 * rings
        reserve(n * across, (if (closed) n else n - 1) * (across - 1) * 6)
        val base = vertices
        for (i in 0 until n) {
            val a = if (i > 0) i - 1 else if (closed) n - 1 else 0
            val b = if (i < n - 1) i + 1 else if (closed) 0 else n - 1
            // Dirección al entrar y al salir del punto; en la esquina, la de en medio.
            var x1 = p[2 * i] - p[2 * a]; var y1 = p[2 * i + 1] - p[2 * a + 1]
            var x2 = p[2 * b] - p[2 * i]; var y2 = p[2 * b + 1] - p[2 * i + 1]
            val l1 = hypot(x1, y1); val l2 = hypot(x2, y2)
            if (l1 > 1e-4f) { x1 /= l1; y1 /= l1 } else { x1 = 0f; y1 = 0f }
            if (l2 > 1e-4f) { x2 /= l2; y2 /= l2 } else { x2 = 0f; y2 = 0f }
            var tx = x1 + x2; var ty = y1 + y2
            val l = hypot(tx, ty)
            if (l > 1e-3f) { tx /= l; ty /= l } else { tx = x2; ty = y2 }
            // En la esquina la línea se ensancha para no adelgazar, sin sacar picos.
            val cos = if (l1 > 1e-4f && l2 > 1e-4f) (tx * x2 + ty * y2).coerceAtLeast(0.6f) else 1f
            val nx = -ty / cos; val ny = tx / cos
            val fade = 1f - (1f - end) * i / (n - 1)
            for (k in 0 until across) {
                val r = if (k < rings) k else across - 1 - k
                val d = if (k < rings) -half[r] else half[r]
                val v = vertices++
                xy[2 * v] = p[2 * i] + nx * d
                xy[2 * v + 1] = p[2 * i + 1] + ny * d
                colors[v] = faded(argb[r], fade)
            }
        }
        for (i in 0 until if (closed) n else n - 1) {
            val from = base + i * across
            val to = base + (if (i == n - 1) 0 else i + 1) * across
            for (k in 0 until across - 1) {
                index[indices++] = (from + k).toShort(); index[indices++] = (from + k + 1).toShort(); index[indices++] = (to + k).toShort()
                index[indices++] = (from + k + 1).toShort(); index[indices++] = (to + k + 1).toShort(); index[indices++] = (to + k).toShort()
            }
        }
    }

    fun draw(scope: DrawScope, blend: BlendMode = BlendMode.SrcOver) {
        if (indices == 0) return
        paint.blendMode = blend
        scope.drawContext.canvas.nativeCanvas.drawVertices(
            android.graphics.Canvas.VertexMode.TRIANGLES, 2 * vertices, xy, 0, null, 0, colors, 0, index, 0, indices, paint.asFrameworkPaint(),
        )
    }

    private fun reserve(moreVertices: Int, moreIndices: Int) {
        val v = vertices + moreVertices
        if (v > colors.size) { val size = maxOf(v, 2 * colors.size); colors = colors.copyOf(size); xy = xy.copyOf(2 * size) }
        if (indices + moreIndices > index.size) index = index.copyOf(maxOf(indices + moreIndices, 2 * index.size))
    }

    private fun faded(argb: Int, f: Float): Int = if (f >= 1f) argb else (((argb ushr 24) * f).roundToInt() shl 24) or (argb and 0xFFFFFF)

    companion object {
        /** Antes de Android 10 la gráfica no pinta mallas con color. */
        val ok = android.os.Build.VERSION.SDK_INT >= 29

        /** El color de dos luces sumadas: [a] con opacidad [aa] y [b] con [ba]. */
        fun sum(a: Color, aa: Float, b: Color, ba: Float): Int {
            val t = aa + ba
            if (t <= 0f) return 0
            fun mix(x: Float, y: Float) = (x * aa + y * ba) / t
            return Color(mix(a.red, b.red), mix(a.green, b.green), mix(a.blue, b.blue), t.coerceIn(0f, 1f)).toArgb()
        }
    }
}
