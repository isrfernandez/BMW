package com.cockpitf30.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import kotlinx.coroutines.delay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import com.cockpitf30.R
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cockpitf30.ui.theme.DriveModes
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Vídeo de la vista Athoox y sus efectos dibujados (energía, plasma, matrices de color día/noche).

/**
 * Vídeo de la vista Athoox: res/raw/athoox_core.mp4, la franja del cristal y sus órbitas del vídeo
 * de la presentación (sin el rótulo) a 1920×480, H.264 Main con la calidad de la presentación, 3 veces más lento (13,8 s, con fotogramas intermedios). Tiene su propio reproductor: se
 * prepara detrás de la presentación (primer fotograma listo, parado) y arranca al acabar, con la
 * pantalla en negro. Cubre el panel, recortado a su forma y desplazado con la página igual que
 * las lecturas que se pintan encima. Solo corre mientras se ve y con la app delante.
 */
@Composable
internal fun AthosVideo(g: Geometry, width: Dp, geoCache: GeoCache, page: () -> Float) {
    val splashDone by Startup.splashDone.collectAsState()
    val replaying by Startup.replaying.collectAsState()
    val visible by remember { derivedStateOf { page() < 0f } }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val lifeState by lifecycle.currentStateFlow.collectAsState()
    val resumed = lifeState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    // Con la imagen fija, el vídeo ocupa justo la pantalla interior del marco (se recorta a su forma).
    val imageBox = imagePanel(g, width)
    val left = imageBox?.get(0) ?: (g.scaleWidth + 6.dp + g.band + PANEL_GAP.dp)
    val top = imageBox?.get(1) ?: (g.frameTop + PANEL_TOP)
    val panelW = imageBox?.get(2) ?: (width - left * 2)
    val panelH = imageBox?.get(3) ?: (g.frameBottom - PANEL_BOTTOM - top)
    // Cuando habla el asistente, el propio cristal se ilumina con la voz: el vídeo se pinta con un
    // filtro de color (más brillo y un punto de azul) que sigue el nivel de la voz, fotograma a
    // fotograma. Callado o fuera de la vista, sin filtro (coste cero).
    val texture = remember { arrayOfNulls<android.view.TextureView>(1) }
    // El fundido del negro al Inicio espera a que el vídeo esté pintado aquí (también tras «Ver la intro»).
    val firstFrame = remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(firstFrame.value, replaying) { if (firstFrame.value && !replaying) Startup.clusterVideo.value = true }
    // Brillo del centro y rayos de energía al hablar (1.0.35): nivel de la voz ya suavizado y el
    // reloj de fotogramas. Solo se leen al dibujar, así que no recomponen nada.
    val glow = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val glowClock = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    // Modo día: el vídeo (cristal de luz sobre negro) se pinta en negativo con el tono girado 180°
    // (lo de los modos oscuros de las webs): el negro pasa a ser el fondo claro de la pantalla y el
    // cristal se ve como un dibujo azul oscuro, con su mismo matiz.
    val light = DriveModes.palette.light
    // 1.0.64: el vídeo viene ya «horneado» con el fondo (gris carbón de noche, negativo sobre el gris
    // claro de día). Antes se le aplicaba un filtro de color en cada fotograma, y la GPU de la radio
    // (PowerVR GE8320) no daba abasto: en la tablet iba suave y en la radio a tirones. Callado, sin
    // filtro ninguno; solo al hablar se aplica el destello.
    val videoBg = if (light) VIDEO_DAY_BG else VIDEO_NIGHT_BG
    // 1.0.84: en el estilo iDrive Lux, el vídeo del poliedro de Israel (oscuro, de día y de noche).
    val lux = DriveModes.videoScene == com.cockpitf30.ui.theme.VideoScene.IDRIVE
    // 1.0.101: estilo Athoox con vídeos «Avanzado»: el emblema 3D de la intro (oscuro, de día y de noche).
    val advanced = DriveModes.videoScene == com.cockpitf30.ui.theme.VideoScene.ADVANCED
    val lightVideo = light && !lux && !advanced
    // 1.0.133: fondo del propio vídeo. De día, los oscuros dejaban ver el gris claro del tema al deslizar y al aparecer.
    val ownBg = when { lux -> VIDEO_LUX_BG; advanced -> VIDEO_ADV_BG; else -> videoBg }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // «Vídeo de Athoox ligero» (Ajustes › Pantalla): directo a la pantalla, como la presentación.
    val lightSetting = AthooxVideoMode.light.value ?: remember { com.cockpitf30.system.AppSettings(ctx).athooxVideoLight }.also { AthooxVideoMode.light.value = it }
    // Con ajuste de color (Ajustes › Pantalla) la ventana va en una capa con la matriz y un
    // SurfaceView no se ve a través de ella: entonces el vídeo va en TextureView, como sin «ligero».
    val look by com.cockpitf30.system.PanelTuning.look.collectAsState()
    val surface = lightSetting && look.neutral
    // Directo a la pantalla, a 60 fps y 960×240 (1.0.113): la mitad de píxeles por segundo que el antiguo
    // 1920×480 a 30, que es lo que la radio mueve con holgura. Si aun así pierde fotogramas, se pasa solo al de
    // reserva, que es también el de la tablet: 1280×320 a 30 (igual de ligero).
    val bad60 = AthooxVideoMode.bad60.value ?: remember { com.cockpitf30.system.AppSettings(ctx).video60Bad }.also { AthooxVideoMode.bad60.value = it }
    val fast = surface && !bad60
    LaunchedEffect(visible, resumed, lightVideo, surface) {
        val tv = texture[0]
        val base: android.graphics.Paint? = null
        tv?.isOpaque = true
        if (!visible || !resumed || (!surface && tv == null)) { tv?.setLayerPaint(base); glow.floatValue = 0f; return@LaunchedEffect }
        tv?.setLayerPaint(base)
        val paint = android.graphics.Paint()
        val cm = android.graphics.ColorMatrix()
        var shown = 0f
        var peak = 0.25f
        try {
            while (true) {
                val speaking = com.cockpitf30.assistant.VoiceAssistant.state.value.phase == com.cockpitf30.assistant.AssistantPhase.ANSWERING
                // Callado y ya apagado: se mira 5 veces por segundo, sin pedir fotogramas.
                if (!speaking && shown < 0.02f) { glow.floatValue = 0f; delay(200); continue }
                glowClock.longValue = androidx.compose.runtime.withFrameMillis { it }
                val raw = if (speaking) com.cockpitf30.assistant.SpeechPulse.level(System.currentTimeMillis()) else 0f
                // Ganancia automática: cada voz suena distinta de fuerte (la de la nube, la TARS…);
                // se compara con el pico reciente para que el destello se vea con cualquiera.
                peak = maxOf(raw, peak * 0.995f, 0.25f)
                val lvl = (raw / peak).coerceIn(0f, 1f)
                // Sube rápido con cada sílaba y cae algo más despacio, como un destello.
                val next = if (lvl > shown) shown + (lvl - shown) * 0.22f else shown + (lvl - shown) * 0.07f
                glow.floatValue = if (next < 0.02f) 0f else next
                if (kotlin.math.abs(next - shown) < 0.01f && !(next < 0.02f && shown >= 0.02f)) continue
                shown = next
                // Vídeo ligero: no hay capa a la que aplicar filtro; el destello son solo los rayos.
                if (surface || tv == null) continue
                if (shown < 0.02f) { tv.setLayerPaint(base); continue }
                if (lightVideo) {
                    // De día el destello es más contraste alrededor del fondo (el dibujo se oscurece con la voz).
                    val k = 1f + 0.6f * shown
                    val b = floatArrayOf(videoBg.red * 255f, videoBg.green * 255f, videoBg.blue * 255f)
                    cm.set(floatArrayOf(
                        k, 0f, 0f, 0f, b[0] * (1 - k),
                        0f, k, 0f, 0f, b[1] * (1 - k),
                        0f, 0f, k, 0f, b[2] * (1 - k),
                        0f, 0f, 0f, 1f, 0f,
                    ))
                    paint.colorFilter = android.graphics.ColorMatrixColorFilter(cm)
                    tv.setLayerPaint(paint)
                    continue
                }
                // 1.0.33: más visible que en 0.9.119-1.0.32 (el usuario ya casi no lo notaba), sin
                // llegar a lo de 0.9.117-0.9.118, que vio demasiado intenso.
                val k = 1f + 0.55f * shown
                cm.set(floatArrayOf(
                    k, 0f, 0f, 0f, 8f * shown,
                    0f, k, 0f, 0f, 22f * shown,
                    0f, 0f, k * 1.08f, 0f, 44f * shown,
                    0f, 0f, 0f, 1f, 0f,
                ))
                paint.colorFilter = android.graphics.ColorMatrixColorFilter(cm)
                tv.setLayerPaint(paint)
            }
        } finally { tv?.setLayerPaint(base); glow.floatValue = 0f }
    }
    // Vídeo ligero (1.0.67): el SurfaceView no se puede deslizar ni fundir, así que aparece al pararse
    // la página. Para que no salga de golpe, se tapa con el color de fondo (casi negro de noche) y la
    // tapa se desvanece. Es un solo rectángulo que se pinta encima: coste casi nulo para la GPU.
    val settled by remember { derivedStateOf { page() <= -0.999f } }
    val cover = remember { Animatable(1f) }
    LaunchedEffect(settled, surface, resumed) {
        if (!surface) return@LaunchedEffect
        if (!settled || !resumed) { cover.snapTo(1f); return@LaunchedEffect }
        cover.snapTo(1f)
        delay(90) // el primer fotograma del vídeo, ya colocado
        cover.animateTo(0f, tween(VIDEO_FADE_MS, easing = FastOutSlowInEasing))
    }
    Box(
        Modifier.fillMaxSize().drawWithContent {
            if (page() >= 0f) return@drawWithContent
            val (panel, box, _) = panelShape(geoCache.get(g, this))
            if (surface) {
                // Vídeo ligero: el SurfaceView no se puede recortar con una forma (y recortar cada
                // fotograma es justo lo caro). Se pinta entero y se tapan las esquinas del hexágono con
                // el color de fondo; mientras se desliza la página no se ve (aparece al pararse).
                if (page() > -0.999f) {
                    val dx = (-1f - page()) * panelW.toPx()
                    clipPath(panel) { drawRect(ownBg, Offset(left.toPx() + dx, top.toPx()), androidx.compose.ui.geometry.Size(panelW.toPx(), panelH.toPx())) }
                    return@drawWithContent
                }
                drawContent()
                val mask = androidx.compose.ui.graphics.Path().apply {
                    addRect(Rect(box.left - 2f, box.top - 2f, box.right + 2f, box.bottom + 2f))
                    op(this, panel, androidx.compose.ui.graphics.PathOperation.Difference)
                }
                drawPath(mask, videoBg)
                val a = cover.value
                if (a > 0.004f) drawPath(panel, ownBg.copy(alpha = a))
            } else clipPath(panel) { this@drawWithContent.drawContent() }
        },
    ) {
        Box(
            Modifier.offset(left, top).size(panelW, panelH)
                .graphicsLayer { translationX = (-1f - page()) * panelW.toPx() }
                .background(ownBg),
        ) {
            androidx.compose.runtime.key(surface, lightVideo, lux, advanced, fast) { LoopVideo(
                if (fast) when { lux -> R.raw.athoox_core60_lux; advanced -> R.raw.athoox_core60_adv; light -> R.raw.athoox_core60_day; else -> R.raw.athoox_core60_night }
                else when { lux -> R.raw.athoox_core_lux; advanced -> R.raw.athoox_core_adv; light -> R.raw.athoox_core_day; else -> R.raw.athoox_core_night }, aspect = CORE_ASPECT, playing = visible && splashDone && !replaying && resumed,
                modifier = Modifier.fillMaxSize(), focus = when { lux -> LUX_CORE_FOCUS; advanced -> ADV_CORE_FOCUS; else -> CORE_FOCUS },
                anchor = androidx.compose.ui.geometry.Offset(0.5f, RING_Y),
                onView = { texture[0] = it; it.isOpaque = true },
                surface = surface,
                onFirstFrame = { firstFrame.value = true },
            ) }
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val a = glow.floatValue
                if (a < 0.02f) return@Canvas
                drawEnergy(Offset(size.width * 0.5f, size.height * RING_Y), size.height * 0.45f, a, glowClock.longValue, light)
            }
        }
    }
}

/**
 * Destello de Athoox al hablar (1.0.37), como una esfera de plasma pero triangular: un núcleo de
 * luz que late con la voz, una carcasa triangular de luz muy tenue y rayos que van del núcleo a la
 * carcasa, con bifurcaciones y halo. Los rayos se deslizan despacio por la carcasa (como los dedos
 * de plasma de una esfera Tesla) y su forma chisporrotea cada ~70 ms. Cuántos, cuán ramificados y
 * cuán brillantes, según el nivel [a] (0..1).
 *
 * Coste: solo trazos y degradados radiales con mezcla aditiva (sin desenfoques ni shaders, que la
 * GPU de la radio no aguanta); el halo son tres trazos superpuestos de distinto grosor.
 */
/**
 * Matriz del vídeo de Athoox en modo día: negativo + giro de tono de 180° (conserva el matiz) y
 * escalado para que el negro del vídeo quede exactamente del color de fondo [bg]. [k] > 1 acentúa
 * el dibujo (al hablar).
 */
/** «Vídeo de Athoox ligero» elegido en Ajustes (null = aún sin leer de las preferencias). */
object AthooxVideoMode {
    val light = androidx.compose.runtime.mutableStateOf<Boolean?>(null)
    /** 60 fps descartado en este aparato (null = aún sin leer). */
    val bad60 = androidx.compose.runtime.mutableStateOf<Boolean?>(null)
}

/** Fondos con los que se han horneado los vídeos de la vista Athoox (athoox_core_night/day). */
/** Fundido de entrada del vídeo ligero al pararse la página. */
private const val VIDEO_FADE_MS = 1000
private val VIDEO_NIGHT_BG = Color(0xFF121316)
private val VIDEO_DAY_BG = Color(0xFFE9EDF2)
/**
 * athoox_core_lux.mp4 (iDrive Lux): el poliedro de Israel (poliedro_organico_loop, 1920×720, 5 s;
 * 1.0.85: bucle sin salto, último segundo fundido con el primero → 4 s)
 * reducido a 1280×480 y centrado en una franja de 1920×480 de su color de fondo, con los lados
 * fundidos; así el cristal cabe en el anillo como el de siempre. H.264 Main 3.1, sin B, ~2,1 Mb/s.
 */
private val VIDEO_LUX_BG = Color(0xFF0A111A)
private val LUX_CORE_FOCUS = androidx.compose.ui.geometry.Offset(0.5f, 0.514f)
/**
 * athoox_core_adv.mp4 (1.0.133, Athoox «Avanzado»): el emblema 3D de la intro en reposo, con el ADN
 * ondulando y el núcleo respirando; bucle exacto de 10 s sobre negro, con el núcleo en el centro
 * del anillo. Se genera con tools/intro (make.py --loop y loop.sh). El foco es el centro del núcleo.
 */
private val VIDEO_ADV_BG = Color(0xFF000000)
private val ADV_CORE_FOCUS = androidx.compose.ui.geometry.Offset(0.5f, 0.52f)

/** Sube el negro del vídeo a [bg] sin tocar el blanco: c' = c·(1 − bg) + bg. */
internal fun liftMatrix(bg: Color): android.graphics.ColorMatrix {
    val b = floatArrayOf(bg.red * 255f, bg.green * 255f, bg.blue * 255f)
    return android.graphics.ColorMatrix(floatArrayOf(
        1f - b[0] / 255f, 0f, 0f, 0f, b[0],
        0f, 1f - b[1] / 255f, 0f, 0f, b[1],
        0f, 0f, 1f - b[2] / 255f, 0f, b[2],
        0f, 0f, 0f, 1f, 0f,
    ))
}

internal fun dayVideoMatrix(bg: Color, k: Float): android.graphics.ColorMatrix {
    // Giro de tono de 180° (W3C, cos = -1, sin = 0); cada fila suma 1.
    val h = arrayOf(
        floatArrayOf(-0.574f, 1.430f, 0.144f),
        floatArrayOf(0.426f, 0.430f, 0.144f),
        floatArrayOf(0.426f, 1.430f, -0.856f),
    )
    val b = floatArrayOf(bg.red * 255f, bg.green * 255f, bg.blue * 255f)
    val m = FloatArray(20)
    for (r in 0 until 3) {
        val s = -k * b[r] / 255f
        m[r * 5] = s * h[r][0]; m[r * 5 + 1] = s * h[r][1]; m[r * 5 + 2] = s * h[r][2]
        m[r * 5 + 4] = b[r]
    }
    // Opacidad según el brillo: lo oscuro del vídeo (su fondo azul noche, que en negativo salía más
    // gris que la pantalla) queda transparente y se ve el fondo real; el cristal, opaco.
    m[15] = 2.5f * 0.2126f; m[16] = 2.5f * 0.7152f; m[17] = 2.5f * 0.0722f; m[19] = -60f
    return android.graphics.ColorMatrix(m)
}

internal fun DrawScope.drawEnergy(c: Offset, r: Float, a: Float, now: Long, light: Boolean = false) {
    // De día la luz aditiva no se ve sobre blanco: se tiñe (multiplicar).
    val blend = if (light) BlendMode.Multiply else BlendMode.Plus
    // Núcleo: blanco en el centro, azul alrededor, y se apaga hacia fuera.
    val core = r * (0.30f + 0.42f * a)
    drawCircle(
        Brush.radialGradient(
            0f to Color.White.copy(alpha = 0.85f * a),
            0.22f to PlasmaInner.copy(alpha = 0.6f * a),
            0.6f to PlasmaBlue.copy(alpha = 0.26f * a),
            1f to Color.Transparent,
            center = c, radius = core,
        ),
        core, c, blendMode = blend,
    )
    // Carcasa: triángulo con el vértice arriba que oscila unos grados, apenas visible.
    val shellR = r * (1.0f + 0.08f * a)
    val rot = (-PI / 2 + 0.12 * sin(now / 2600.0)).toFloat()
    val vx = FloatArray(3) { c.x + shellR * cos(rot + it * 2f * PI.toFloat() / 3f) }
    val vy = FloatArray(3) { c.y + shellR * sin(rot + it * 2f * PI.toFloat() / 3f) }
    val shell = Path().apply { moveTo(vx[0], vy[0]); lineTo(vx[1], vy[1]); lineTo(vx[2], vy[2]); close() }
    plasmaStroke(shell, 12.dp.toPx(), 4.dp.toPx(), 1.dp.toPx(), 0.05f * a, 0.11f * a, 0.18f * a, blend)

    val n = 3 + (a * 5).toInt()
    val flick = now / 70
    val pts = FloatArray(2 * 17)
    val bolt = Path()
    val fork = Path()
    for (k in 0 until n) {
        // Ángulo que se desliza despacio, distinto para cada rayo.
        val ang = k * 2f * PI.toFloat() / n + 0.9f * sin(now / 1700f * (0.6f + 0.13f * k) + k * 1.7f)
        val dx = cos(ang); val dy = sin(ang)
        val hit = rayToTriangle(c.x, c.y, dx, dy, vx, vy) ?: continue
        val sx = c.x + dx * core * 0.2f; val sy = c.y + dy * core * 0.2f
        val ex = c.x + dx * hit; val ey = c.y + dy * hit
        val len = hit - core * 0.2f
        val rnd = java.util.Random(flick * 31 + k)
        // Rayo principal: desplazamiento del punto medio en 4 niveles (17 puntos).
        jagged(pts, 16, sx, sy, ex, ey, len * 0.16f, rnd)
        bolt.reset(); bolt.moveTo(pts[0], pts[1])
        for (i in 1..16) bolt.lineTo(pts[2 * i], pts[2 * i + 1])
        val w = 0.7f + 0.5f * a
        plasmaStroke(bolt, 11.dp.toPx() * w, 4.5.dp.toPx() * w, 1.5.dp.toPx(), 0.10f * a, 0.32f * a, 0.9f * a, blend)
        // Bifurcaciones: de un punto del rayo salen ramas más cortas y finas, alguna con su ramita.
        val forks = 1 + (a * 2.5f * rnd.nextFloat()).toInt()
        repeat(forks) {
            val i0 = 4 + rnd.nextInt(9)
            val bx = pts[2 * i0]; val by = pts[2 * i0 + 1]
            val turn = (if (rnd.nextBoolean()) 1f else -1f) * (0.35f + 0.5f * rnd.nextFloat())
            val fa = ang + turn
            val fl = len * (1f - i0 / 16f) * (0.45f + 0.4f * rnd.nextFloat())
            val fx = bx + cos(fa) * fl; val fy = by + sin(fa) * fl
            jagged(pts, 8, bx, by, fx, fy, fl * 0.2f, rnd)
            fork.reset(); fork.moveTo(pts[0], pts[1])
            for (i in 1..8) fork.lineTo(pts[2 * i], pts[2 * i + 1])
            if (a > 0.45f && rnd.nextFloat() < 0.6f) {
                // Ramita de la rama.
                val j = 3 + rnd.nextInt(3)
                val tx = pts[2 * j]; val ty = pts[2 * j + 1]
                val ta = fa - turn * 0.9f
                val tl = fl * 0.4f
                fork.moveTo(tx, ty)
                fork.lineTo(tx + cos(ta) * tl * 0.5f + (rnd.nextFloat() - 0.5f) * tl * 0.2f, ty + sin(ta) * tl * 0.5f + (rnd.nextFloat() - 0.5f) * tl * 0.2f)
                fork.lineTo(tx + cos(ta) * tl, ty + sin(ta) * tl)
            }
            plasmaStroke(fork, 6.dp.toPx() * w, 2.5.dp.toPx() * w, 1.dp.toPx(), 0.07f * a, 0.2f * a, 0.65f * a, blend)
        }
        // Punto de contacto en la carcasa: chispa blanca con un toque de cobre.
        val flare = 9.dp.toPx() * (0.6f + 0.8f * a)
        drawCircle(
            Brush.radialGradient(
                0f to Color.White.copy(alpha = 0.8f * a), 0.35f to PlasmaContact.copy(alpha = 0.35f * a), 1f to Color.Transparent,
                center = Offset(ex, ey), radius = flare,
            ),
            flare, Offset(ex, ey), blendMode = blend,
        )
    }
}

private val PlasmaBlue = Color(0xFF59B8FF)
private val PlasmaInner = Color(0xFFBFE6FF)
private val PlasmaContact = Color(0xFFF2BC96)

/** Halo en tres pasadas (ancha y tenue, media, núcleo casi blanco), todas aditivas. */
private fun DrawScope.plasmaStroke(p: Path, wide: Float, mid: Float, thin: Float, aWide: Float, aMid: Float, aThin: Float, blend: BlendMode = BlendMode.Plus) {
    drawPath(p, PlasmaBlue.copy(alpha = aWide.coerceIn(0f, 1f)), style = Stroke(wide, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = blend)
    drawPath(p, PlasmaBlue.copy(alpha = aMid.coerceIn(0f, 1f)), style = Stroke(mid, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = blend)
    drawPath(p, PlasmaInner.copy(alpha = aThin.coerceIn(0f, 1f)), style = Stroke(thin, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = blend)
}

/**
 * Línea quebrada de [x0],[y0] a [x1],[y1] en [segs] tramos (potencia de 2) por desplazamiento del
 * punto medio: cada nivel mueve los puntos nuevos en perpendicular y la mitad que el anterior.
 * Escribe segs+1 puntos (x, y) en [out].
 */
internal fun jagged(out: FloatArray, segs: Int, x0: Float, y0: Float, x1: Float, y1: Float, amp: Float, rnd: java.util.Random) {
    out[0] = x0; out[1] = y0; out[2 * segs] = x1; out[2 * segs + 1] = y1
    val len = kotlin.math.hypot(x1 - x0, y1 - y0).coerceAtLeast(1f)
    val nx = -(y1 - y0) / len; val ny = (x1 - x0) / len
    var step = segs
    var d = amp
    while (step > 1) {
        val half = step / 2
        var i = 0
        while (i < segs) {
            val m = i + half
            val off = (rnd.nextFloat() - 0.5f) * 2f * d
            out[2 * m] = (out[2 * i] + out[2 * (i + step)]) / 2f + nx * off
            out[2 * m + 1] = (out[2 * i + 1] + out[2 * (i + step) + 1]) / 2f + ny * off
            i += step
        }
        step = half
        d *= 0.5f
    }
}

/** Distancia desde ([cx],[cy]) en la dirección ([dx],[dy]) hasta el borde del triángulo, o null. */
internal fun rayToTriangle(cx: Float, cy: Float, dx: Float, dy: Float, vx: FloatArray, vy: FloatArray): Float? {
    var best: Float? = null
    for (i in 0 until 3) {
        val ax = vx[i]; val ay = vy[i]
        val bx = vx[(i + 1) % 3] - ax; val by = vy[(i + 1) % 3] - ay
        val den = dx * by - dy * bx
        if (kotlin.math.abs(den) < 1e-6f) continue
        val t = ((ax - cx) * by - (ay - cy) * bx) / den
        val u = ((ax - cx) * dy - (ay - cy) * dx) / den
        if (t > 0f && u in 0f..1f && (best == null || t < best)) best = t
    }
    return best
}
