package com.cockpitf30.ui.components

import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cockpitf30.ui.theme.DriveModes
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

// Geometría del cuadro: medidas en dp y px, forma del panel central y su dibujo.

internal val PANEL_TOP = 16.dp
internal val PANEL_BOTTOM = 10.dp

/** Medidas del cuadro en dp, compartidas entre el dibujo y los textos. */
internal class Geometry(val width: Dp, val height: Dp, val lux: Boolean = false) {
    /** Margen de arriba: sin los rótulos «km/h» y «1/min x 1000» (1.0) basta un respiro hasta el borde. */
    // Con la imagen fija del cuadro, su marco sobresale del canal por arriba y por abajo: más margen.
    val frameTop = 24.dp
    val statusHeight = 62.dp
    val frameBottom = height - statusHeight
    /** Margen exterior: las cifras van ya dentro de la franja, así que basta un respiro. */
    /** Cuadro anguloso: las cifras van fuera de la franja, así que hace falta sitio por fuera. */
    val scaleWidth = if (lux) 66.dp else 18.dp
    /** Ancho de las barras laterales (antes 64 dp). En el cuadro anguloso, franja fina de canal. */
    val band = if (lux) 66.dp else 100.dp
    /** iDrive Lux: vértice más hundido (ángulo más pronunciado, como la imagen de referencia). */
    val cut = (frameBottom - frameTop) * if (lux) LUX_CUT else 0.24f
    val contentInset = scaleWidth + cut + band + 20.dp
    /** Alto del panel central (y de la imagen del coche): ver [drawPanel]. */
    val carHeight = frameBottom - frameTop - PANEL_TOP - PANEL_BOTTOM

    fun px(scope: DrawScope) = with(scope) {
        GeoPx(
            w = size.width, h = size.height, y0 = frameTop.toPx(), y1 = frameBottom.toPx(),
            xv = (scaleWidth + 6.dp).toPx(), cut = cut.toPx(), band = band.toPx(), density = density,
            soft = softness(),
        )
    }
}

/**
 * iDrive Lux: chevron suave (vértice en curva amplia, como la imagen de referencia). En Athoox,
 * vértice vivo de siempre. Es la fracción de media altura que ocupa la curva del vértice.
 */
internal fun softness() = LUX_SOFT

/** Pantalla interior del marco de imagen en dp (izquierda, arriba, ancho, alto); null sin imagen fija. */
@Composable
internal fun imagePanel(g: Geometry, width: Dp): List<Dp>? {
    val density = androidx.compose.ui.platform.LocalDensity.current
    return remember(width, density, g) {
        with(density) { FrameMap(width.toPx(), 0f, g.frameTop.toPx(), g.frameBottom.toPx()).panelBox.let { r -> listOf(r.left.toDp(), r.top.toDp(), r.width.toDp(), r.height.toDp()) } }
    }
}

/** Altura en la barra de la imagen para una altura de la escala (las cifras van en las rayas de la imagen). */
internal fun speedBar(g: GeoPx, f: Float) = g.fm.barFraction(f, SPEED_FRACTIONS, FrameImageData.SPEED_TICKS)
internal fun rpmBar(g: GeoPx, f: Float) = g.fm.barFraction(f, RPM_FRACTIONS, FrameImageData.RPM_TICKS)
private const val LUX_SOFT = 0.035f
private const val LUX_CUT = 0.26f
/** iDrive Lux: la franja se ensancha en el vértice y se afina hacia las puntas, como la imagen. */
private const val LUX_BAND_MID = 1.12f
private const val LUX_BAND_END = 0.82f
/** iDrive Lux: franja algo más fina que la de Athoox. */
private const val LUX_BAND_SCALE = 1f

internal class GeoPx(
    val w: Float, val h: Float, val y0: Float, val y1: Float, val xv: Float, val cut: Float, val band: Float, val density: Float,
    val soft: Float = 0f,
) {
    val ym = (y0 + y1) / 2
    /** Bisel metálico claro por fuera de la franja: ancho en el lado y alto en las puntas. */
    val rimSide = 16f * density
    /**
     * Cuadro anguloso: el borde interior de la franja es más corto que el exterior, así que las
     * puntas se cortan en bisel hacia el centro (fuga de perspectiva: la franja parece en relieve).
     */
    // 1.0.87: puntas horizontales (paralelas), como la referencia: la profundidad la da el marco que
    // envuelve la franja, no el corte en bisel hacia el centro de antes.
    val bevel = 0f
    /**
     * Ancho de la franja a la altura [y]: más estrecha abajo y más ancha arriba (como el cuadro del
     * iDrive 8.5). A media altura mide [band], así que el panel central queda donde estaba.
     */
    fun bandAt(y: Float) =
        if (soft > 0f) band * LUX_BAND_SCALE * (LUX_BAND_MID - (LUX_BAND_MID - LUX_BAND_END) * bend(y).coerceAtMost(1.2f))
        else band * (1f + BAND_TAPER * (ym - y) / half)
    /** Ancho máximo de la franja (para el grosor de los trazos del perfil metálico). */
    val bandMax get() = if (soft > 0f) band * LUX_BAND_SCALE * LUX_BAND_MID else bandAt(y0 - band)
    /** x a la altura [y] de la línea que va a la fracción [t] del ancho de la franja (0 = fuera, 1 = dentro), más [extra]. */
    fun edgeX(y: Float, t: Float, extra: Float = 0f) = chevronX(y, bandAt(y) * t + extra)
    val half = (y1 - y0) / 2
    fun dp(v: Float) = v * density
    /** Colocación de la imagen fija del cuadro (1.0.87). */
    val fm: FrameMap by lazy(LazyThreadSafetyMode.NONE) { FrameMap(w, h, y0, y1) }

    /**
     * 1.0.86: cuánto baja (o sube) el borde interior de un corte de la franja hecho a la altura [y]
     * para que apunte al centro de la pantalla (punto de fuga), en vez de ser horizontal. Es el mismo
     * corte que el de las puntas ([bevel]), a cualquier altura: el frente del llenado sigue la perspectiva.
     */
    fun slantAt(y: Float, t: Float = 1f): Float {
        val xo = chevronX(y, 0f); val xi = edgeX(y, t)
        val run = w / 2f - xo
        return if (run <= 1f) 0f else (xi - xo) * (ym - y) / run
    }

    private val softR = soft * half
    private val softNorm = if (soft > 0f) kotlin.math.sqrt(half * half + softR * softR) - softR else half

    /**
     * Distancia en horizontal del chevron a su vértice a la altura [y]: |y − ym| (vértice vivo) o,
     * con [soft], una hipérbola que redondea el vértice y llega igual a [cut] arriba y abajo.
     */
    fun bend(y: Float): Float {
        val d = y - ym
        return if (soft > 0f) (kotlin.math.sqrt(d * d + softR * softR) - softR) / softNorm else abs(d) / half
    }

    /** x del chevron izquierdo desplazado [inset] hacia dentro, a la altura [y]. */
    fun chevronX(y: Float, inset: Float) = xv + inset + cut * bend(y)

    /**
     * Añade a [path] el borde de [yFrom] a [yTo] con x = [x](y): recto si el vértice es vivo (con
     * un punto en el vértice si lo cruza) o en tramos cortos si es suave.
     */
    fun trace(path: Path, yFrom: Float, yTo: Float, start: Boolean, x: (Float) -> Float, map: (Float, Float) -> Offset) {
        fun add(y: Float) { val p = map(x(y), y); if (start && y == yFrom) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
        add(yFrom)
        if (soft > 0f) {
            val n = maxOf(2, (abs(yTo - yFrom) / dp(6f)).toInt())
            for (i in 1 until n) add(yFrom + (yTo - yFrom) * i / n)
        } else if ((yFrom - ym) * (yTo - ym) < 0f) add(ym)
        add(yTo)
    }
    fun mirror(x: Float, mirrored: Boolean) = if (mirrored) w - x else x

}

/** Polígono con las esquinas redondeadas. */
private fun roundedPolygon(points: List<Offset>, radius: Float) = Path().apply {
    val n = points.size
    for (i in 0 until n) {
        val prev = points[(i - 1 + n) % n]; val cur = points[i]; val next = points[(i + 1) % n]
        fun toward(from: Offset, to: Offset): Offset {
            val d = hypot(to.x - from.x, to.y - from.y)
            val r = minOf(radius, d / 2) / d
            return Offset(from.x + (to.x - from.x) * r, from.y + (to.y - from.y) * r)
        }
        val a = toward(cur, prev); val b = toward(cur, next)
        if (i == 0) moveTo(a.x, a.y) else lineTo(a.x, a.y)
        quadraticBezierTo(cur.x, cur.y, b.x, b.y)
    }
    close()
}

/** Estilos de los indicadores que van encima de la imagen del coche. */
/** Centro del coche en home_car_scene: el recorte del panel se centra aquí. */
internal val CAR_CENTER = Offset(705f, 365f)

internal class Overlay(val value: TextStyle, val unit: TextStyle, val caption: TextStyle, val alert: TextStyle)

/**
 * Panel central: la escena del coche visto desde atrás, ajustada a la altura del panel y fundida
 * con una viñeta oscura hacia los chevrons. Encima, presiones de las ruedas y testigos de
 * puertas, maletero y capó abiertos.
 */
/** Vista 3/4 del coche: cerrado y con puertas, capó y maletero abiertos (mismo encuadre). */
/** Escena del Inicio (coche 3/4 ya posado sobre el fondo de triángulos, 1394x768) y el fondo solo. */
internal class CarScene(val home: ImageBitmap, val triangles: ImageBitmap)

internal fun DrawScope.drawPanel(
    g: GeoPx, scene: CarScene, rangeKm: Int?, service: ServiceMark?, tm: TextMeasurer, st: Overlay,
    page: Float, map: MapFrame, mapText: MapText, focused: Boolean,
) {
    val inset = g.band + g.dp(PANEL_GAP)
    val top = g.y0 + g.dp(PANEL_TOP.value)
    val bottom = g.y1 - g.dp(PANEL_BOTTOM.value)
    val (panel, pts) = panelOutline(g, top, bottom, inset)

    val pw = g.w - 2 * (g.xv + inset)
    val bounds = Rect(g.xv + inset, top, g.w - g.xv - inset, bottom)

    clipPath(panel) {
        // La escena del coche ya trae su fondo: el de triángulos solo hace falta bajo el mapa.
        if (page > 0f) drawFacets(g, pts, scene.triangles, bounds)
        // Página del mapa, entrando por la derecha.
        if (page > 0f) translate(left = (1f - page) * pw) { clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) { drawMap(bounds, map, tm, mapText) } }
        // El coche sale hacia la derecha cuando entra la vista Athos (que pinta su propia capa).
        if (page < 1f && page > -1f) translate(left = -page * pw) { clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) { drawCar(g, scene, rangeKm, service, tm, st, bounds) } }
    }
    // Sport y Night tiñen la escena (coche y mapa) del color del modo, manteniendo luces y sombras.
    DriveModes.palette.tint?.let { tint ->
        drawPath(panel, tint, alpha = 0.55f, blendMode = BlendMode.Hue)
        if (DriveModes.palette.dim > 0f) drawPath(panel, Color.Black.copy(alpha = DriveModes.palette.dim))
    }
    val edge = if (focused) Cyan.copy(alpha = 0.9f) else Color.Transparent
    if (focused) drawPath(panel, Cyan.copy(alpha = 0.25f), style = Stroke(g.dp(8f)), blendMode = BlendMode.Plus)
    drawPath(panel, edge, style = Stroke(g.dp(if (focused) 2f else 1.2f)))
    drawPageDots(g, bottom, page)
}

/**
 * Fondo del hexágono en facetas: se unen los vértices con el centro y cada triángulo lleva su
 * degradado, más claro hacia el borde y con un tono distinto según mire a la luz (arriba a la
 * izquierda), como una pieza tallada. Las aristas brillan cerca de los vértices.
 */
private fun DrawScope.drawFacets(g: GeoPx, pts: List<Offset>, triangles: ImageBitmap, bounds: Rect) {
    val c = Offset(g.w / 2, g.ym)
    // Mismo fondo de triángulos que las pantallas secundarias, recortado para cubrir el panel.
    val scale = maxOf(bounds.width / triangles.width, bounds.height / triangles.height)
    val sw = (bounds.width / scale).roundToInt()
    val sh = (bounds.height / scale).roundToInt()
    drawImage(
        triangles,
        srcOffset = IntOffset((triangles.width - sw) / 2, (triangles.height - sh) / 2), srcSize = IntSize(sw, sh),
        dstOffset = IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()), dstSize = IntSize(bounds.width.roundToInt(), bounds.height.roundToInt()),
        filterQuality = FilterQuality.High,
    )
    // Velo hacia los bordes del hexágono para que el coche y los marcadores destaquen.
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)), center = c, radius = bounds.width * 0.55f), bounds.topLeft, bounds.size)
    // Aristas: del centro a cada vértice, invisibles en el centro y con brillo hacia el vértice.
    pts.forEach { v ->
        val brush = Brush.linearGradient(listOf(Color.Transparent, Color(0xFF9CC7FF).copy(alpha = 0.10f), Color(0xFFDDEBFF).copy(alpha = 0.55f)), start = c, end = v)
        drawLine(brush, c, v, g.dp(1.2f))
        drawLine(Brush.linearGradient(listOf(Color.Transparent, Cyan.copy(alpha = 0.22f)), start = c, end = v), c, v, g.dp(5f), blendMode = BlendMode.Plus)
    }
}

/**
 * Contorno del panel central: sigue el borde interior de las franjas, que se estrechan hacia abajo.
 * Devuelve también los seis vértices (para las aristas de las facetas). Con el chevron suave, los
 * lados son curvos como las franjas y solo se redondean las cuatro esquinas.
 */
private fun panelOutline(g: GeoPx, top: Float, bottom: Float, inset: Float): Pair<Path, List<Offset>> {
    val xt = g.edgeX(top, 1f, g.dp(PANEL_GAP)); val xb = g.edgeX(bottom, 1f, g.dp(PANEL_GAP))
    val pts = listOf(
        Offset(xt, top), Offset(g.w - xt, top),
        Offset(g.w - g.xv - inset, g.ym), Offset(g.w - xb, bottom),
        Offset(xb, bottom), Offset(g.xv + inset, g.ym),
    )
    return g.fm.panel to pts
    val corner = g.dp(12f)
    val left = { y: Float -> g.edgeX(y, 1f, g.dp(PANEL_GAP)) }
    // Lados curvos en tramos cortos; las esquinas se redondean con una curva de [corner].
    val poly = ArrayList<Offset>(); val radii = ArrayList<Float>()
    fun side(from: Float, to: Float, x: (Float) -> Float) {
        val n = maxOf(2, (abs(to - from) / g.dp(6f)).toInt())
        for (i in 1 until n) {
            val y = from + (to - from) * i / n
            // Fuera del tramo que se come la curva de la esquina.
            if (abs(y - from) < corner * 1.5f || abs(y - to) < corner * 1.5f) continue
            poly += Offset(x(y), y); radii += 0f
        }
    }
    poly += Offset(xt, top); radii += corner
    poly += Offset(g.w - xt, top); radii += corner
    side(top, bottom) { y -> g.w - left(y) }
    poly += Offset(g.w - xb, bottom); radii += corner
    poly += Offset(xb, bottom); radii += corner
    side(bottom, top, left)
    return roundedPolygonR(poly, radii) to pts
}

/** Como [roundedPolygon], con un radio por vértice (0 = sin redondear). */
private fun roundedPolygonR(points: List<Offset>, radii: List<Float>) = Path().apply {
    val n = points.size
    for (i in 0 until n) {
        val cur = points[i]
        val r = radii[i]
        if (r <= 0f) { if (i == 0) moveTo(cur.x, cur.y) else lineTo(cur.x, cur.y); continue }
        // En las esquinas, el radio se mide a lo largo del lado (los vecinos curvos están muy cerca).
        fun toward(dir: Int): Offset {
            var j = i; var acc = 0f; var last = cur
            while (true) {
                j = (j + dir + n) % n
                val p = points[j]
                val d = hypot(p.x - last.x, p.y - last.y)
                if (acc + d >= r || radii[j] > 0f) { val k = ((r - acc) / d).coerceIn(0f, 0.5f); return Offset(last.x + (p.x - last.x) * k, last.y + (p.y - last.y) * k) }
                acc += d; last = p
            }
        }
        val a = toward(-1); val b = toward(1)
        if (i == 0) moveTo(a.x, a.y) else lineTo(a.x, a.y)
        quadraticBezierTo(cur.x, cur.y, b.x, b.y)
    }
    close()
}

/** Dos marcas abajo en el centro: cuál de las dos vistas del panel se está viendo. */
/** Forma y rectángulo del panel central (compartido por el coche/mapa y la vista Athos). */
internal fun panelShape(g: GeoPx): Triple<Path, Rect, Float> {
    val inset = g.band + g.dp(PANEL_GAP)
    val top = g.y0 + g.dp(PANEL_TOP.value)
    val bottom = g.y1 - g.dp(PANEL_BOTTOM.value)
    val panel = panelOutline(g, top, bottom, inset).first
    val b = g.fm.panelBox
    return Triple(panel, b, b.width)
}
