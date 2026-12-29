package com.cockpitf30.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.DriveMode
import com.cockpitf30.ui.theme.DriveModes
import com.cockpitf30.ui.theme.Jakarta
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Estilo iDrive Lux («Dark Lux», propuesta del usuario para la pantalla 21:9): obsidiana con
 * fibra de carbono y resplandores bronce/azul, cristal translúcido con borde metálico en
 * degradado y brillo diagonal, filo de color por función en las tarjetas y un cristal facetado
 * de Athoox.
 *
 * La radio (PowerVR GE8320, API 29) no puede desenfocar lo que hay detrás (backdrop-filter): el
 * cristal se imita con rellenos translúcidos y bordes en degradado, y el fondo entero se pinta una
 * vez en una capa guardada como textura.
 */
object Lux {
    /** Oro / bronce de la propuesta (#E2A855). Sigue la paleta: en Sport es titanio y en Night bronce. */
    val Gold: Color get() = Cockpit.Copper
    /** Azul eléctrico (#0066FF en Normal) y su versión para texto (#66B2FF). */
    val Blue: Color get() = Cockpit.Blue
    val BlueText: Color get() = Cockpit.BlueLight
    val Red = Color(0xFFFF3B30)
    val Purple = Color(0xFFB336FF)
    val Cyan = Color(0xFF00D2FF)
    val Yellow = Color(0xFFFFCC00)
    val Green = Color(0xFF34C759)
    val Muted: Color get() = if (Cockpit.Light) Color(0xFF6A7486) else Color(0xFF6E7A8C)

    /** Relleno del cristal: azul noche translúcido de noche, blanco lechoso de día. */
    val Fill: Color get() = if (Cockpit.Light) Color.White.copy(alpha = 0.80f) else Color(0xFF101622).copy(alpha = 0.58f)
}

/** Color de función de cada tarjeta para su filo izquierdo (los de la propuesta donde existen). */
fun CardTheme.luxEdge(): Color = when (this) {
    CardTheme.ASSIST -> Lux.Blue
    CardTheme.MUSIC, CardTheme.RADIO -> Lux.Purple
    CardTheme.FUEL -> Lux.Gold
    CardTheme.TRIP -> Lux.Cyan
    CardTheme.WEATHER -> Lux.Yellow
    CardTheme.RADAR -> Lux.Red
    CardTheme.MODE -> if (DriveModes.current == DriveMode.NORMAL) Lux.Blue else Cockpit.Blue
    CardTheme.TOURISM -> Lux.Gold
    CardTheme.SERVICE -> Color(0xFF00C2A8)
    CardTheme.PHONE -> Lux.Green
    CardTheme.QUIZ -> Color(0xFFFF5FB0)
    CardTheme.CONNECT -> Color(0xFF7C8CFF)
    CardTheme.DIAG -> Color(0xFFFF8C00)
    CardTheme.NAV -> Color(0xFF00C9A7)
    CardTheme.VEHICLE -> Color(0xFF9AA5B5)
}

// ------------------------------------------------------------------ fondo

/**
 * Trama de fibra de carbono (sarga 2x2) en un mosaico pequeño que se repite con un shader: un
 * solo bitmap de 12x12 px para toda la pantalla, en vez de miles de líneas.
 */
private val carbonTile: androidx.compose.ui.graphics.ImageBitmap by lazy(LazyThreadSafetyMode.NONE) {
    val n = 16
    val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
    for (y in 0 until n) for (x in 0 until n) {
        // Sarga: bloques de 4 px; dentro de cada bloque, un degradado que da el brillo del hilo
        // trenzado (en horizontal o en vertical según el bloque).
        val cell = ((x / 4) + (y / 4)) % 2
        val t = if (cell == 0) (x % 4) / 3f else (y % 4) / 3f
        val a = (if (cell == 0) 12 + (t * 22).toInt() else 4 + (t * 10).toInt())
        bmp.setPixel(x, y, android.graphics.Color.argb(a, 255, 255, 255))
    }
    bmp.asImageBitmap()
}

/**
 * Fondo Dark Lux: obsidiana, resplandor azul arriba en el centro, bronce a la izquierda, azul a la
 * derecha y la fibra de carbono muy tenue. De día, perla con los mismos resplandores muy suaves.
 * Se pinta en una capa propia guardada como textura: solo se redibuja al cambiar de modo.
 */
fun Modifier.luxBackdrop(): Modifier = drawWithCache {
        val w = size.width; val h = size.height
        val light = Cockpit.Light
        val base = Cockpit.Background
        val blue = if (DriveModes.current == DriveMode.NORMAL || light) Color(0xFF0066FF) else Cockpit.Blue
        val gold = if (light) Color(0xFFC98F3A) else Color(0xFFE2A855)
        val k = if (light) 0.55f else 1f
        val glowTop = Brush.radialGradient(listOf(blue.copy(alpha = 0.13f * k), Color.Transparent), Offset(w * 0.5f, h * 0.30f), w * 0.42f)
        val glowLeft = Brush.radialGradient(listOf(gold.copy(alpha = 0.075f * k), Color.Transparent), Offset(w * 0.15f, h * 0.5f), w * 0.30f)
        val glowRight = Brush.radialGradient(listOf(blue.copy(alpha = 0.08f * k), Color.Transparent), Offset(w * 0.85f, h * 0.5f), w * 0.30f)
        val carbon = ShaderBrush(ImageShader(carbonTile, TileMode.Repeated, TileMode.Repeated))
        val vignette = Brush.verticalGradient(
            0f to (if (light) Color.White.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.35f)),
            0.18f to Color.Transparent, 0.82f to Color.Transparent,
            1f to (if (light) Color(0xFFD5DBE4).copy(alpha = 0.6f) else Color.Black.copy(alpha = 0.45f)),
        )
        onDrawWithContent {
            drawRect(base)
            if (!light) drawRect(carbon, alpha = 0.75f)
            drawRect(glowTop)
            drawRect(glowLeft)
            drawRect(glowRight)
            drawRect(vignette)
            drawContent()
        }
    }

/**
 * Fondo Lux en su propia capa, DETRÁS del contenido (hermano, no padre): así un cambio en la
 * interfaz no vuelve a pintar el fondo, que solo se redibuja al cambiar de modo.
 */
@Composable
fun LuxBackdropLayer(modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Spacer(modifier.graphicsLayer().luxBackdrop())
}

// ------------------------------------------------------------------ cristal

/**
 * Panel de cristal Lux: relleno translúcido, degradado metálico a 135° (claro arriba a la
 * izquierda), brillo diagonal suave, borde en degradado (blanco arriba, casi invisible abajo, con
 * un toque de [tint]) y, si se da [edge], un filo de 3 dp de ese color a la izquierda.
 */
fun Modifier.luxPanel(corner: Dp = 16.dp, tint: Color = Cockpit.BlueLight, edge: Color? = null, fill: Float = 1f): Modifier = drawWithCache {
    val r = CornerRadius(corner.toPx())
    val w = size.width; val h = size.height
    val light = Cockpit.Light
    val bg = if (light) Color.White.copy(alpha = 0.80f * fill) else Color(0xFF101622).copy(alpha = (0.58f * fill).coerceAtMost(0.95f))
    val metal = Brush.linearGradient(
        0f to Color.White.copy(alpha = if (light) 0.55f else 0.085f), 0.5f to Color.White.copy(alpha = if (light) 0.10f else 0.015f),
        1f to Color.White.copy(alpha = if (light) 0.30f else 0.045f),
        start = Offset(0f, 0f), end = Offset(w, h),
    )
    val stroke = 1.dp.toPx()
    val border = Brush.linearGradient(
        0f to (if (light) Color.White else Color.White.copy(alpha = 0.22f)),
        0.45f to (if (light) Cockpit.Ink.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.06f)),
        1f to tint.copy(alpha = if (light) 0.30f else 0.26f),
        start = Offset(0f, 0f), end = Offset(w, h),
    )
    val outline = if (light) Cockpit.Ink.copy(alpha = 0.10f) else Color.Transparent
    val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, r)) }
    val edgeW = 3.dp.toPx()
    val shadowOff = 3.dp.toPx()
    onDrawWithContent {
        if (light) drawRoundRect(Color(0xFF0B1320).copy(alpha = 0.06f), Offset(0f, shadowOff), Size(w, h), r)
        drawRoundRect(bg, cornerRadius = r)
        drawRoundRect(metal, cornerRadius = r)
        if (edge != null) clipPath(shape) {
            drawRect(edge, size = Size(edgeW, h))
            // El color de la función se insinúa hacia dentro desde el filo.
            drawRect(Brush.horizontalGradient(listOf(edge.copy(alpha = if (light) 0.10f else 0.14f), Color.Transparent), startX = 0f, endX = w * 0.45f))
        }
        drawContent()
        if (light) drawRoundRect(outline, Offset(stroke / 2, stroke / 2), Size(w - stroke, h - stroke), CornerRadius(r.x - stroke / 2), style = Stroke(stroke))
        drawRoundRect(border, Offset(stroke / 2, stroke / 2), Size(w - stroke, h - stroke), CornerRadius(r.x - stroke / 2), style = Stroke(stroke))
    }
}

/**
 * Capa de cristal Lux que va ENCIMA del contenido de un botón o tarjeta: brillo diagonal (135°,
 * de la propuesta: blanco 5 % a transparente), filo de luz arriba y borde metálico en degradado.
 */
fun DrawScope.luxOverlay(tint: Color, corner: Float, shade: Float) {
    val w = size.width; val h = size.height
    val light = Cockpit.Light
    val rr = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(corner))) }
    clipPath(rr) {
        if (shade > 0f && !light) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = shade * 0.8f)), startY = h * 0.5f, endY = h))
        drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = if (light) 0.25f else 0.05f), Color.Transparent), Offset(0f, 0f), Offset(w * 0.6f, h * 0.6f)))
        drawLine(
            Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = if (light) 0.9f else 0.28f), Color.Transparent)),
            Offset(corner, 1.dp.toPx()), Offset(w - corner, 1.dp.toPx()), 1.dp.toPx(),
        )
    }
    val stroke = 1.dp.toPx()
    drawRoundRect(
        Brush.linearGradient(
            0f to (if (light) Cockpit.Ink.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.20f)),
            0.5f to (if (light) Cockpit.Ink.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.06f)),
            1f to tint.copy(alpha = if (light) 0.35f else 0.30f),
            start = Offset(0f, 0f), end = Offset(w, h),
        ),
        Offset(stroke / 2, stroke / 2), Size(w - stroke, h - stroke), CornerRadius(corner - stroke / 2), style = Stroke(stroke),
    )
}

/**
 * Fondo de las tarjetas del Inicio en Lux: cristal azul noche con el filo de 3 dp del color de su
 * función a la izquierda (azul voz, morado radio, oro gasolinera, cian viaje, amarillo tiempo,
 * rojo radares), su color insinuado hacia dentro y un halo muy leve detrás de la ilustración.
 */
fun DrawScope.luxCard(theme: CardTheme, corner: Float = 12.dp.toPx()) {
    val w = size.width; val h = size.height
    val light = Cockpit.Light
    val edge = theme.luxEdge()
    drawRect(if (light) Color.White.copy(alpha = 0.82f) else Color(0xFF101622).copy(alpha = 0.66f))
    drawRect(
        Brush.linearGradient(
            0f to Color.White.copy(alpha = if (light) 0.5f else 0.07f), 0.5f to Color.Transparent,
            1f to Color.White.copy(alpha = if (light) 0.2f else 0.03f),
            start = Offset(0f, 0f), end = Offset(w, h),
        ),
    )
    drawRect(Brush.horizontalGradient(listOf(edge.copy(alpha = if (light) 0.22f else 0.16f), Color.Transparent), endX = w * 0.55f))
    drawRect(Brush.radialGradient(listOf(theme.from.copy(alpha = if (light) 0.08f else 0.14f), Color.Transparent), Offset(w * 0.78f, h * 0.36f), w * 0.42f))
    if (!light) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.30f)), startY = h * 0.55f, endY = h))
    // Filo de color: 3 dp, recto por dentro y siguiendo la esquina por fuera (lo recorta la tarjeta).
    // De día, un poco más oscuro para que se vea sobre el blanco.
    drawRect(if (light) androidx.compose.ui.graphics.lerp(edge, Color.Black, 0.18f) else edge, size = Size(3.dp.toPx(), h))
    drawRect(Brush.horizontalGradient(listOf(edge.copy(alpha = 0.45f), Color.Transparent), startX = 3.dp.toPx(), endX = 14.dp.toPx()), Offset(3.dp.toPx(), 0f), Size(11.dp.toPx(), h), blendMode = if (light) BlendMode.SrcOver else BlendMode.Plus)
}

// ------------------------------------------------------------------ cristal de Athoox

/** Icosaedro unitario (12 vértices, 20 caras): el cristal facetado de Athoox. */
private object Ico {
    private val p = ((1 + sqrt(5.0)) / 2).toFloat()
    val v: Array<FloatArray> = arrayOf(
        floatArrayOf(-1f, p, 0f), floatArrayOf(1f, p, 0f), floatArrayOf(-1f, -p, 0f), floatArrayOf(1f, -p, 0f),
        floatArrayOf(0f, -1f, p), floatArrayOf(0f, 1f, p), floatArrayOf(0f, -1f, -p), floatArrayOf(0f, 1f, -p),
        floatArrayOf(p, 0f, -1f), floatArrayOf(p, 0f, 1f), floatArrayOf(-p, 0f, -1f), floatArrayOf(-p, 0f, 1f),
    ).map { a -> val l = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]); floatArrayOf(a[0] / l, a[1] / l, a[2] / l) }.toTypedArray()
    val f: Array<IntArray> = arrayOf(
        intArrayOf(0, 11, 5), intArrayOf(0, 5, 1), intArrayOf(0, 1, 7), intArrayOf(0, 7, 10), intArrayOf(0, 10, 11),
        intArrayOf(1, 5, 9), intArrayOf(5, 11, 4), intArrayOf(11, 10, 2), intArrayOf(10, 7, 6), intArrayOf(7, 1, 8),
        intArrayOf(3, 9, 4), intArrayOf(3, 4, 2), intArrayOf(3, 2, 6), intArrayOf(3, 6, 8), intArrayOf(3, 8, 9),
        intArrayOf(4, 9, 5), intArrayOf(2, 4, 11), intArrayOf(6, 2, 10), intArrayOf(8, 6, 7), intArrayOf(9, 8, 1),
    )
}

/**
 * Pinta el cristal facetado girado [angle] radianes sobre el eje vertical (con una inclinación
 * fija): caras traseras tenues y delanteras con degradado oro→azul según miren a la luz (arriba a
 * la izquierda), aristas blancas y halo oro/azul detrás. 20 triángulos: coste mínimo.
 */
fun DrawScope.drawLuxCrystal(center: Offset, radius: Float, angle: Float, glow: Float = 1f) {
    val gold = Color(0xFFFFB45E)
    val blue = Color(0xFF3D8BFF)
    val cyan = Color(0xFF7FE6FF)
    val light = Cockpit.Light
    if (glow > 0f) {
        drawCircle(Brush.radialGradient(listOf(gold.copy(alpha = 0.30f * glow), blue.copy(alpha = 0.16f * glow), Color.Transparent), center, radius * 1.9f), radius * 1.9f, center)
    }
    val ca = cos(angle); val sa = sin(angle)
    val tilt = 0.42f; val ct = cos(tilt); val st = sin(tilt)
    val px = FloatArray(12); val py = FloatArray(12); val pz = FloatArray(12)
    for (i in 0 until 12) {
        val (x0, y0, z0) = Ico.v[i].let { Triple(it[0], it[1], it[2]) }
        val x1 = x0 * ca + z0 * sa; val z1 = -x0 * sa + z0 * ca
        val y2 = y0 * ct - z1 * st; val z2 = y0 * st + z1 * ct
        px[i] = center.x + x1 * radius; py[i] = center.y - y2 * radius; pz[i] = z2
    }
    // Luz desde arriba a la izquierda y por delante.
    val lx = -0.45f; val ly = 0.55f; val lz = 0.70f
    val back = ArrayList<IntArray>(10); val front = ArrayList<Pair<IntArray, Float>>(10)
    for (face in Ico.f) {
        val (a, b, c) = Triple(face[0], face[1], face[2])
        // Normal en pantalla (y hacia abajo): z del producto vectorial decide si mira al frente.
        val cross = (px[b] - px[a]) * (py[c] - py[a]) - (py[b] - py[a]) * (px[c] - px[a])
        val nzMean = (pz[a] + pz[b] + pz[c]) / 3f
        if (cross < 0f) {
            // Normal 3D aproximada por el centro de la cara (el sólido está centrado en el origen).
            val nx = (px[a] + px[b] + px[c]) / 3f - center.x
            val ny = center.y - (py[a] + py[b] + py[c]) / 3f
            val len = sqrt(nx * nx + ny * ny + (nzMean * radius) * (nzMean * radius)).coerceAtLeast(1f)
            val lit = ((nx * lx + ny * ly + nzMean * radius * lz) / len).coerceIn(-1f, 1f)
            front += face to lit
        } else back += face
    }
    val path = Path()
    fun tri(face: IntArray) {
        path.reset(); path.moveTo(px[face[0]], py[face[0]]); path.lineTo(px[face[1]], py[face[1]]); path.lineTo(px[face[2]], py[face[2]]); path.close()
    }
    val edge = if (light) Color(0xFF1B2A44) else Color.White
    for (face in back) {
        tri(face)
        drawPath(path, blue.copy(alpha = 0.10f))
        drawPath(path, edge.copy(alpha = 0.10f), style = Stroke(0.8f))
    }
    for ((face, lit) in front) {
        tri(face)
        val k = (lit + 1f) / 2f
        val a = Offset(px[face[0]], py[face[0]])
        val c = Offset(px[face[2]], py[face[2]])
        // Caras a la luz: oro cálido; a la sombra: azul eléctrico. Todas translúcidas.
        val warm = gold.copy(alpha = 0.18f + 0.55f * k * k)
        val cool = (if (k > 0.5f) cyan else blue).copy(alpha = 0.16f + 0.30f * (1f - k))
        drawPath(path, Brush.linearGradient(listOf(warm, cool), a, c))
        if (k > 0.82f) drawPath(path, Color.White.copy(alpha = (k - 0.82f) * 2.2f))
        drawPath(path, edge.copy(alpha = 0.30f + 0.45f * k), style = Stroke(1.1f, join = StrokeJoin.Round))
    }
    // Destello en el vértice más cercano.
    var top = 0
    for (i in 1 until 12) if (pz[i] > pz[top]) top = i
    val s = Offset(px[top], py[top])
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f), Color.Transparent), s, radius * 0.22f), radius * 0.22f, s)
}

/**
 * Cristal de Athoox animado: gira despacio (16 s por vuelta, como la propuesta) a 30 fps y late
 * suavemente. [spin] = false lo deja quieto (sin coste por fotograma).
 */
@Composable
fun LuxCrystal(modifier: Modifier = Modifier, spin: Boolean = true, glow: Float = 1f) {
    val angle = remember { mutableFloatStateOf(0.6f) }
    // 25 fps con delay (no se despierta en cada vsync) y solo con la app delante.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val life by lifecycle.currentStateFlow.collectAsState()
    val resumed = life.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    if (spin && resumed) LaunchedEffect(Unit) {
        val t0 = android.os.SystemClock.uptimeMillis() - ((angle.floatValue - 0.6f) / (2f * Math.PI.toFloat()) * 16_000f).toLong()
        while (true) {
            kotlinx.coroutines.delay(40)
            val t = android.os.SystemClock.uptimeMillis() - t0
            angle.floatValue = 0.6f + (t % 16_000L) / 16_000f * (2f * Math.PI.toFloat())
        }
    }
    Canvas(modifier.graphicsLayer()) {
        val a = angle.floatValue
        val pulse = 1f + 0.03f * sin(a * 4f)
        drawLuxCrystal(Offset(size.width / 2, size.height / 2), size.minDimension * 0.36f * pulse, a, glow)
    }
}

// ------------------------------------------------------------------ iconos de línea

/** Iconos de trazo fino de la barra lateral Lux (24 dp de diseño), en [color]. */
fun DrawScope.luxIcon(art: SideArt, color: Color) {
    val s = size.minDimension
    val ox = (size.width - s) / 2; val oy = (size.height - s) / 2
    fun p(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
    val st = Stroke(s * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (art) {
        SideArt.HOME -> Unit
        SideArt.NAV -> {
            // Flecha de navegación (punta de flecha con muesca) dentro de un círculo de rumbo.
            val path = Path().apply { moveTo(p(0.5f, 0.12f).x, p(0.5f, 0.12f).y); lineTo(p(0.82f, 0.86f).x, p(0.82f, 0.86f).y); lineTo(p(0.5f, 0.68f).x, p(0.5f, 0.68f).y); lineTo(p(0.18f, 0.86f).x, p(0.18f, 0.86f).y); close() }
            drawPath(path, color, style = st)
            drawPath(path, color.copy(alpha = 0.18f))
        }
        SideArt.PERF -> {
            // Velocímetro: arco con marcas y aguja.
            drawArc(color, 150f, 240f, false, p(0.1f, 0.14f), Size(s * 0.8f, s * 0.8f), style = st)
            for (k in 0..4) {
                val a = Math.toRadians(150.0 + k * 60.0)
                val c = p(0.5f, 0.54f)
                drawLine(color.copy(alpha = 0.7f), Offset(c.x + cos(a).toFloat() * s * 0.30f, c.y + sin(a).toFloat() * s * 0.30f), Offset(c.x + cos(a).toFloat() * s * 0.36f, c.y + sin(a).toFloat() * s * 0.36f), s * 0.05f, StrokeCap.Round)
            }
            drawLine(color, p(0.5f, 0.54f), p(0.72f, 0.34f), s * 0.08f, StrokeCap.Round)
            drawCircle(color, s * 0.07f, p(0.5f, 0.54f))
        }
        SideArt.MUSIC -> {
            // Nota musical doble.
            drawLine(color, p(0.38f, 0.74f), p(0.38f, 0.18f), s * 0.075f, StrokeCap.Round)
            drawLine(color, p(0.80f, 0.64f), p(0.80f, 0.10f), s * 0.075f, StrokeCap.Round)
            drawLine(color, p(0.38f, 0.18f), p(0.80f, 0.10f), s * 0.12f, StrokeCap.Round)
            drawOval(color, p(0.14f, 0.66f), Size(s * 0.26f, s * 0.19f))
            drawOval(color, p(0.56f, 0.56f), Size(s * 0.26f, s * 0.19f))
        }
        SideArt.APPS -> {
            val c = s * 0.26f; val g = s * 0.12f
            for (r in 0..1) for (col in 0..1) {
                drawRoundRect(color, p(0.13f, 0.13f) + Offset(col * (c + g), r * (c + g)), Size(c, c), CornerRadius(c * 0.3f), style = st)
            }
        }
        SideArt.SETTINGS -> {
            // Engranaje de 8 dientes.
            val c = p(0.5f, 0.5f)
            val path = Path()
            val n = 8
            for (i in 0 until n * 4) {
                val a = i / (n * 4f) * 2 * Math.PI - Math.PI / 2
                val r = if (i % 4 == 1 || i % 4 == 2) s * 0.42f else s * 0.32f
                val x = c.x + r * cos(a).toFloat(); val y = c.y + r * sin(a).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, color, style = st)
            drawCircle(color, s * 0.12f, c, style = st)
        }
    }
}

/** Color del filo izquierdo de cada botón lateral Lux (como el de las tarjetas de abajo). */
fun SideArt.luxEdge(): Color = when (this) {
    SideArt.HOME -> Lux.Blue
    SideArt.NAV -> Color(0xFF00C9A7)
    SideArt.PERF -> Lux.Red
    SideArt.MUSIC -> Lux.Purple
    SideArt.APPS -> Color(0xFF7C8CFF)
    SideArt.SETTINGS -> Color(0xFF9AA5B5)
}

/**
 * Contenido de un botón de la barra lateral Lux: placa de grafito mate (1.0.121) con el filo de
 * 3 dp del color de su función a la izquierda, icono de línea y rótulo debajo. El activo lleva el
 * filo más ancho, su color insinuado hacia dentro y borde; con el foco, borde claro. De día la
 * placa es gris perla mate. Home lleva el cristal de Athoox girando.
 */
@Composable
fun LuxSideContent(item: SideItem, lit: Boolean, focused: Boolean, modifier: Modifier = Modifier) {
    val active = item.active
    val color = when {
        active -> if (Cockpit.Light) Cockpit.Blue else Lux.BlueText
        focused -> Cockpit.Text
        else -> Cockpit.TextDim
    }
    Box(
        modifier.drawWithCache {
            val r = CornerRadius(12.dp.toPx())
            val w = size.width; val h = size.height
            val stroke = 1.dp.toPx()
            val light = Cockpit.Light
            val edge = item.art.luxEdge().let { if (light) androidx.compose.ui.graphics.lerp(it, Color.Black, 0.18f) else it }
            // Grafito mate: casi plano, apenas más claro arriba, sin brillos.
            val plate = Brush.verticalGradient(
                if (light) listOf(Color(0xFFE6E8EC), Color(0xFFD9DCE1)) else listOf(Color(0xFF2B2E33), Color(0xFF1E2024)),
            )
            val rim = if (light) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.06f)
            val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, r)) }
            val edgeW = (if (active) 4.dp else 3.dp).toPx()
            onDrawBehind {
                drawRoundRect(plate, cornerRadius = r)
                clipPath(shape) {
                    drawRect(Brush.horizontalGradient(listOf(edge.copy(alpha = if (active) 0.26f else 0.10f), Color.Transparent), endX = w * (if (active) 0.75f else 0.45f)))
                    if (!light) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.22f)), startY = h * 0.55f, endY = h))
                    drawRect(edge, size = Size(edgeW, h))
                    drawRect(Brush.horizontalGradient(listOf(edge.copy(alpha = 0.40f), Color.Transparent), startX = edgeW, endX = edgeW + 10.dp.toPx()), Offset(edgeW, 0f), Size(10.dp.toPx(), h))
                }
                val border = when {
                    active -> edge.copy(alpha = 0.55f)
                    focused -> (if (light) Cockpit.Ink else Color.White).copy(alpha = 0.35f)
                    else -> rim
                }
                drawRoundRect(border, Offset(stroke / 2, stroke / 2), Size(w - stroke, h - stroke), CornerRadius(r.x - stroke / 2), style = Stroke(stroke))
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (item.art == SideArt.HOME) {
                // Logo de Athoox animado solo en el Inicio (activo); en las demás pantallas, quieto.
                SceneLogo(Modifier.size(62.dp), animate = active)
            } else {
                Canvas(Modifier.size(34.dp)) { luxIcon(item.art, color) }
                Spacer(Modifier.height(8.dp))
            }
            // «Rendimiento» es el más largo: cabe entero a 15 sp con el carril a 6 dp de margen; si con la
            // letra «Muy grande» no cupiera, FitText lo encoge hasta 15 sp y solo entonces pone «…».
            FitText(
                if (item.art == SideArt.HOME) "Athoox" else item.label,
                Modifier.padding(horizontal = 2.dp),
                style = androidx.compose.ui.text.TextStyle(fontFamily = Jakarta, fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = (-0.2).sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                color = color, minSp = 15.sp,
            )
        }
    }
}

/**
 * Píldora dorada del centro de la barra de estado Lux («3 RADARES EN ZONA»): degradado oro
 * horizontal, borde oro y texto en versalitas espaciadas.
 */
@Composable
fun LuxPill(text: String, modifier: Modifier = Modifier, color: Color = Lux.Gold, icon: (DrawScope.(Color) -> Unit)? = null) {
    Row(
        modifier.drawWithCache {
            val r = CornerRadius(size.height / 2)
            val fill = Brush.horizontalGradient(listOf(color.copy(alpha = 0.17f), color.copy(alpha = 0.05f), color.copy(alpha = 0.17f)))
            val stroke = 1.dp.toPx()
            onDrawBehind {
                drawRoundRect(color.copy(alpha = 0.07f), Offset(-4.dp.toPx(), -4.dp.toPx()), Size(size.width + 8.dp.toPx(), size.height + 8.dp.toPx()), CornerRadius(r.x + 4.dp.toPx()))
                drawRoundRect(fill, cornerRadius = r)
                drawRoundRect(color.copy(alpha = 0.32f), Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke), CornerRadius(r.x - stroke / 2), style = Stroke(stroke))
            }
        }.padding(horizontal = 22.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Canvas(Modifier.size(18.dp)) { icon(color) }
            Spacer(Modifier.width(9.dp))
        }
        Text(
            text.uppercase(),
            style = androidx.compose.ui.text.TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 1.6.sp),
            color = color, maxLines = 1,
        )
    }
}

/** Icono de radar (ondas) para la píldora. */
fun DrawScope.radarWaves(color: Color) {
    val c = Offset(size.width / 2, size.height / 2)
    val s = size.minDimension
    drawCircle(color, s * 0.12f, c)
    drawArc(color, 200f, 140f, false, Offset(c.x - s * 0.30f, c.y - s * 0.30f), Size(s * 0.6f, s * 0.6f), style = Stroke(s * 0.09f, cap = StrokeCap.Round))
    drawArc(color.copy(alpha = 0.7f), 200f, 140f, false, Offset(c.x - s * 0.48f, c.y - s * 0.48f), Size(s * 0.96f, s * 0.96f), style = Stroke(s * 0.09f, cap = StrokeCap.Round))
}

// ------------------------------------------------------------------ ilustraciones de tarjeta

/**
 * Ilustración de tarjeta del estilo Lux: en vez de las esferas 3D del estilo Athoox, un glifo de
 * línea fina del color de la función dentro de dos anillos con un halo suave, como la propuesta
 * (micrófono en un anillo, surtidor, ondas de radio…). Estático: no cuesta nada por fotograma.
 */
@Composable
fun androidx.compose.foundation.layout.BoxScope.LuxCardArt(theme: CardTheme) {
    val edge = theme.luxEdge()
    val light = Cockpit.Light
    Canvas(Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 20.dp).size(150.dp)) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension / 2
        drawCircle(Brush.radialGradient(listOf(edge.copy(alpha = if (light) 0.16f else 0.26f), Color.Transparent), c, r), r, c)
        drawCircle(edge.copy(alpha = if (light) 0.55f else 0.45f), r * 0.62f, c, style = Stroke(1.5.dp.toPx()))
        drawCircle(Brush.linearGradient(listOf(edge.copy(alpha = 0.22f), Color.Transparent), Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r)), r * 0.60f, c)
        drawCircle(edge.copy(alpha = 0.16f), r * 0.86f, c, style = Stroke(1.dp.toPx()))
        val ink = if (light) androidx.compose.ui.graphics.lerp(edge, Color.Black, 0.25f) else Color.White
        val g = r * 0.62f
        val box = Size(g * 1.1f, g * 1.1f)
        val tl = Offset(c.x - box.width / 2, c.y - box.height / 2)
        translate(tl.x, tl.y) {
            val s = box.width
            fun p(x: Float, y: Float) = Offset(x * s, y * s)
            val st = Stroke(s * 0.07f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            when (theme) {
                CardTheme.ASSIST -> {
                    drawRoundRect(ink, p(0.36f, 0.08f), Size(s * 0.28f, s * 0.48f), CornerRadius(s * 0.14f), style = st)
                    drawArc(ink, 0f, 180f, false, p(0.22f, 0.28f), Size(s * 0.56f, s * 0.48f), style = st)
                    drawLine(ink, p(0.5f, 0.76f), p(0.5f, 0.92f), s * 0.07f, StrokeCap.Round)
                }
                CardTheme.FUEL -> {
                    drawRoundRect(ink, p(0.18f, 0.12f), Size(s * 0.42f, s * 0.78f), CornerRadius(s * 0.06f), style = st)
                    drawRoundRect(ink.copy(alpha = 0.35f), p(0.26f, 0.22f), Size(s * 0.26f, s * 0.18f), CornerRadius(s * 0.03f))
                    val hose = Path().apply { moveTo(p(0.60f, 0.30f).x, p(0.60f, 0.30f).y); lineTo(p(0.78f, 0.42f).x, p(0.78f, 0.42f).y); lineTo(p(0.78f, 0.74f).x, p(0.78f, 0.74f).y); quadraticBezierTo(p(0.78f, 0.84f).x, p(0.78f, 0.84f).y, p(0.68f, 0.80f).x, p(0.68f, 0.80f).y) }
                    drawPath(hose, ink, style = st)
                }
                CardTheme.MUSIC, CardTheme.RADIO -> {
                    listOf(0.35f, 0.7f, 1f, 0.55f, 0.8f).forEachIndexed { i, k ->
                        val x = 0.14f + i * 0.18f
                        drawLine(ink, p(x, 0.5f - 0.38f * k), p(x, 0.5f + 0.38f * k), s * 0.08f, StrokeCap.Round)
                    }
                }
                CardTheme.TRIP -> {
                    val path = Path().apply {
                        moveTo(p(0.05f, 0.72f).x, p(0.05f, 0.72f).y)
                        cubicTo(p(0.25f, 0.30f).x, p(0.25f, 0.30f).y, p(0.40f, 0.85f).x, p(0.40f, 0.85f).y, p(0.58f, 0.50f).x, p(0.58f, 0.50f).y)
                        cubicTo(p(0.70f, 0.28f).x, p(0.70f, 0.28f).y, p(0.82f, 0.40f).x, p(0.82f, 0.40f).y, p(0.95f, 0.22f).x, p(0.95f, 0.22f).y)
                    }
                    drawPath(path, ink, style = st)
                    drawCircle(ink, s * 0.06f, p(0.95f, 0.22f))
                }
                CardTheme.TOURISM, CardTheme.NAV -> {
                    val pin = Path().apply {
                        moveTo(p(0.5f, 0.94f).x, p(0.5f, 0.94f).y)
                        cubicTo(p(0.22f, 0.62f).x, p(0.22f, 0.62f).y, p(0.16f, 0.48f).x, p(0.16f, 0.48f).y, p(0.16f, 0.38f).x, p(0.16f, 0.38f).y)
                        cubicTo(p(0.16f, 0.0f).x, p(0.16f, 0.0f).y, p(0.84f, 0.0f).x, p(0.84f, 0.0f).y, p(0.84f, 0.38f).x, p(0.84f, 0.38f).y)
                        cubicTo(p(0.84f, 0.48f).x, p(0.84f, 0.48f).y, p(0.78f, 0.62f).x, p(0.78f, 0.62f).y, p(0.5f, 0.94f).x, p(0.5f, 0.94f).y)
                        close()
                    }
                    drawPath(pin, ink, style = st)
                    drawCircle(ink, s * 0.11f, p(0.5f, 0.36f), style = st)
                }
                CardTheme.QUIZ -> gamepad(ink, s)
                CardTheme.PHONE -> {
                    drawRoundRect(ink, p(0.28f, 0.06f), Size(s * 0.44f, s * 0.88f), CornerRadius(s * 0.09f), style = st)
                    drawLine(ink, p(0.43f, 0.80f), p(0.57f, 0.80f), s * 0.06f, StrokeCap.Round)
                }
                CardTheme.CONNECT -> {
                    for (k in 1..3) drawArc(ink.copy(alpha = 1f - (k - 1) * 0.2f), 225f, 90f, false, p(0.5f - 0.15f * k, 0.78f - 0.15f * k), Size(s * 0.30f * k, s * 0.30f * k), style = st)
                    drawCircle(ink, s * 0.06f, p(0.5f, 0.78f + 0.0f))
                }
                CardTheme.SERVICE -> {
                    // 1.0.86: llave inglesa dentro del anillo (antes se había colado el velocímetro de
                    // Rendimiento, dibujado al tamaño de todo el lienzo, encima del texto).
                    val head = p(0.30f, 0.30f)
                    drawArc(ink, 20f, 290f, false, Offset(head.x - s * 0.20f, head.y - s * 0.20f), Size(s * 0.40f, s * 0.40f), style = st)
                    drawLine(ink, p(0.44f, 0.44f), p(0.84f, 0.84f), s * 0.13f, StrokeCap.Round)
                    drawCircle(ink.copy(alpha = 0.45f), s * 0.035f, p(0.78f, 0.78f))
                }
                CardTheme.DIAG -> {
                    val path = Path().apply {
                        moveTo(0f, s * 0.55f); lineTo(s * 0.28f, s * 0.55f); lineTo(s * 0.38f, s * 0.22f); lineTo(s * 0.52f, s * 0.85f); lineTo(s * 0.62f, s * 0.45f); lineTo(s, s * 0.45f)
                    }
                    drawPath(path, ink, style = st)
                }
                CardTheme.WEATHER -> {
                    drawCircle(ink, s * 0.18f, p(0.5f, 0.5f), style = st)
                    for (i in 0 until 8) {
                        val a = i * Math.PI / 4
                        drawLine(ink, p(0.5f + 0.30f * cos(a).toFloat(), 0.5f + 0.30f * sin(a).toFloat()), p(0.5f + 0.40f * cos(a).toFloat(), 0.5f + 0.40f * sin(a).toFloat()), s * 0.06f, StrokeCap.Round)
                    }
                }
                else -> Unit
            }
        }
    }
}

/** Mando de juego en un cuadrado de lado [s]: cruceta a la izquierda y dos botones a la derecha. */
internal fun DrawScope.gamepad(ink: Color, s: Float = size.minDimension) {
    val w = s * 0.07f
    drawRoundRect(ink, Offset(s * 0.04f, s * 0.24f), Size(s * 0.92f, s * 0.54f), CornerRadius(s * 0.25f), style = Stroke(w))
    drawLine(ink, Offset(s * 0.20f, s * 0.51f), Offset(s * 0.42f, s * 0.51f), w, StrokeCap.Round)
    drawLine(ink, Offset(s * 0.31f, s * 0.40f), Offset(s * 0.31f, s * 0.62f), w, StrokeCap.Round)
    drawCircle(ink, s * 0.055f, Offset(s * 0.63f, s * 0.58f))
    drawCircle(ink, s * 0.055f, Offset(s * 0.76f, s * 0.44f))
}

// ------------------------------------------------------------------ logo de Athoox animado

/**
 * Logo de Athoox animado para el botón Home del estilo Lux (1.0.84: el nuevo logo de Israel, el
 * poliedro de cristal con las cintas de luz azul y cobre). El cristal es un recorte del propio vídeo
 * (athoox_crystal); encima se anima con poco coste: halo que respira, cintas de luz que fluyen
 * atravesándolo (detrás y, más tenues, delante), un barrido de luz recortado a su silueta y una
 * chispa que lo rodea. Solo se anima si [animate] (Home activo) y con la app delante.
 */
@Composable
fun LuxAthooxLogo(modifier: Modifier = Modifier, animate: Boolean = true) {
    val clock = remember { mutableFloatStateOf(0f) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val life by lifecycle.currentStateFlow.collectAsState()
    val resumed = life.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    if (animate && resumed) LaunchedEffect(Unit) {
        val t0 = android.os.SystemClock.uptimeMillis() - (clock.floatValue * 1000f).toLong()
        while (true) {
            kotlinx.coroutines.delay(40)
            clock.floatValue = ((android.os.SystemClock.uptimeMillis() - t0) % 600_000L) / 1000f
        }
    }
    val light = Cockpit.Light
    val blue = if (light) Color(0xFF2F7FD0) else Color(0xFF7CC4FF)
    val copper = if (light) Color(0xFFD07A35) else Color(0xFFFFB070)
    val crystal = cachedPainter(com.cockpitf30.R.drawable.athoox_crystal)
    val tau = 2f * Math.PI.toFloat()
    fun DrawScope.ribbons(front: Boolean) {
        val t = clock.floatValue
        val w = size.width; val h = size.height
        val cy = h * 0.52f
        // (color, amplitud, longitud de onda, velocidad, desfase, grosor)
        val list = listOf(
            listOf(0f, 0.13f, 0.95f, 0.55f, 0f, 0.030f),
            listOf(1f, 0.10f, 1.25f, -0.40f, 1.7f, 0.026f),
            listOf(0f, 0.07f, 0.70f, 0.75f, 3.1f, 0.018f),
        )
        for ((i, r) in list.withIndex()) {
            if (front && i == 2) continue
            val col = if (r[0] == 0f) blue else copper
            val path = Path()
            val n = 28
            for (k in 0..n) {
                val u = k / n.toFloat()
                val x = -w * 0.08f + u * w * 1.16f
                val y = cy + h * r[1] * sin(tau * (u / r[2]) + t * tau * r[3] + r[4]) * (0.6f + 0.4f * sin(u * Math.PI.toFloat()))
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val a = if (front) 0.45f else 0.85f
            val brush = Brush.horizontalGradient(
                0f to Color.Transparent, 0.2f to col.copy(alpha = a), 0.8f to col.copy(alpha = a), 1f to Color.Transparent,
            )
            val mode = if (light) BlendMode.SrcOver else BlendMode.Plus
            drawPath(path, brush, style = Stroke(w * r[5] * 2.6f, cap = StrokeCap.Round), alpha = 0.18f, blendMode = mode)
            drawPath(path, brush, style = Stroke(w * r[5], cap = StrokeCap.Round), blendMode = mode)
        }
    }
    Box(modifier) {
        // Halo detrás, que respira (3,6 s), entre azul y cobre.
        Canvas(Modifier.matchParentSize()) {
            val t = clock.floatValue
            val breathe = 0.5f + 0.5f * sin(t * (tau / 3.6f))
            val c = Offset(size.width / 2, size.height * 0.52f)
            val r = size.minDimension * (0.52f + 0.05f * breathe)
            drawCircle(Brush.radialGradient(listOf(blue.copy(alpha = 0.20f + 0.16f * breathe), copper.copy(alpha = 0.06f), Color.Transparent), c, r), r, c)
            ribbons(front = false)
        }
        // Cristal con el barrido de luz recortado a su silueta (capa propia, pequeña).
        Box(Modifier.matchParentSize().padding(7.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            androidx.compose.foundation.Image(crystal, null, Modifier.matchParentSize())
            Canvas(Modifier.matchParentSize()) {
                val t = clock.floatValue
                val k = (t % 4.2f) / 1.3f // barrido de 1,3 s y pausa hasta completar el ciclo
                if (k < 1f) {
                    val w = size.width; val h = size.height
                    val x = -w * 0.4f + k * w * 1.8f
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.75f), Color.Transparent),
                            Offset(x - w * 0.18f, 0f), Offset(x + w * 0.18f, h * 0.35f),
                        ),
                        blendMode = BlendMode.SrcAtop,
                    )
                }
            }
        }
        // Cintas por delante (más tenues) y chispa que rodea el cristal (2,8 s por vuelta).
        Canvas(Modifier.matchParentSize()) {
            ribbons(front = true)
            val t = clock.floatValue
            val a = t * (tau / 2.8f)
            val cx = size.width * 0.5f; val cy = size.height * 0.52f
            val rx = size.width * 0.46f; val ry = size.height * 0.13f
            val tilt = Math.toRadians(-12.0)
            val ex = rx * cos(a); val ey = ry * sin(a)
            val x = cx + ex * cos(tilt).toFloat() - ey * sin(tilt).toFloat()
            val y = cy + ex * sin(tilt).toFloat() + ey * cos(tilt).toFloat()
            val alpha = if (sin(a) > 0f) 1f else 0.25f
            val p = Offset(x, y)
            drawCircle(Brush.radialGradient(listOf(copper.copy(alpha = 0.8f * alpha), Color.Transparent), p, size.minDimension * 0.11f), size.minDimension * 0.11f, p, blendMode = if (light) BlendMode.SrcOver else BlendMode.Plus)
            drawCircle(Color.White.copy(alpha = alpha), size.minDimension * 0.02f, p)
        }
    }
}
