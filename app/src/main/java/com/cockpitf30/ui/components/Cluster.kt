package com.cockpitf30.ui.components

import androidx.compose.foundation.border
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import android.graphics.Bitmap
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.nav.GeoPoint
import com.cockpitf30.nav.MapTiles
import com.cockpitf30.nav.RouteState
import com.cockpitf30.nav.RouteTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.cockpitf30.R
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.DriveMode
import com.cockpitf30.ui.theme.DriveModes
import com.cockpitf30.ui.theme.numeric
import com.cockpitf30.vehicle.VehicleRepository
import com.cockpitf30.vehicle.SourceStatus
import com.cockpitf30.vehicle.VehicleState
import com.cockpitf30.vehicle.GearEstimator
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Cyan: Color get() = when (DriveModes.current) {
    DriveMode.NORMAL -> Color(0xFF29B6F6)
    DriveMode.SPORT -> Color(0xFFFF4A3A)
    DriveMode.NIGHT -> Color(0xFFFFB238)
}
/** Cifras de la escala: blanco con un punto de azul hielo; rojo en la zona roja de las rpm. */
private val SpeedLabel = Color(0xFFF4F8FC)
private val RpmLabel = Color(0xFFF4F8FC)
/** Halo de las cifras grandes, del color de su marcador. */
private val SpeedGlow: Color get() = SpeedMetal.light
private val RpmGlow: Color get() = SteelMetal.light
/** Fondo del panel, del mismo azul marino que la escena del coche para que se funda. */
private val SceneTop = Color(0xFF091A2D)

/** Marcas de velocidad. Escala no lineal: 0–150 ocupa más recorrido que 150–250, como en el iDrive. */
private val SPEED_MARKS = listOf(0, 30, 60, 90, 120, 150, 200, 250)
private fun speedFraction(kmh: Int): Float {
    val v = kmh.coerceIn(0, 250)
    return if (v <= 150) v / 150f * 0.625f else 0.625f + (v - 150) / 100f * 0.375f
}

private fun speedFromFraction(f: Float): Int =
    (if (f <= 0.625f) f / 0.625f * 150f else 150f + (f - 0.625f) / 0.375f * 100f).roundToInt()

private const val RPM_MAX = 8000

/** Altura (0..1) de cada cifra de la escala, para grabar las marcas en la franja. */
private val SPEED_FRACTIONS = SPEED_MARKS.map(::speedFraction)
private val RPM_FRACTIONS = (0..8).map { it * 1000f / RPM_MAX }

/**
 * Cuadro de instrumentos estilo iDrive 8: marcos en chevron cian (velocidad) y rojo (rpm) con las
 * cifras por fuera, panel central con la imagen del coche en vista 3/4 (cerrado o con lo abierto en rojo) y sus indicadores,
 * velocidad y marcha en pestañas oscuras, combustible y aceite, y una línea de estado debajo.
 * Lo que no llega se muestra "--".
 */
@Composable
fun ClusterStrip(state: VehicleState, status: SourceStatus, modifier: Modifier = Modifier) {
    // Muelle en vez de tween: los datos llegan cada 50 ms y un tween reiniciado a cada dato va a
    // tirones; el muelle conserva la velocidad de la aguja al cambiar de objetivo.
    val needle = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
    val realSpeed by animateFloatAsState(state.speedKmh?.let(::speedFraction) ?: 0f, needle, label = "speed")
    val realRpm by animateFloatAsState(((state.rpm ?: 0).coerceIn(0, RPM_MAX)).toFloat() / RPM_MAX, needle, label = "rpm")
    // Bienvenida: al arrancar la app, el cuadro se enciende y las dos barras barren hasta arriba y
    // vuelven, como el autotest de las agujas de un BMW. Solo una vez por arranque.
    val sweep = remember { Animatable(0f) }
    val fadeIn = remember { Animatable(if (ClusterIntro.swept) 1f else 0f) }
    suspend fun doSweep() {
        sweep.snapTo(0f)
        sweep.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        delay(300)
        sweep.animateTo(0f, tween(1300, easing = FastOutSlowInEasing))
    }
    // Primera vez: al terminar de irse la imagen de arranque (antes quedaba tapado por su fundido).
    LaunchedEffect(Unit) {
        if (ClusterIntro.swept) return@LaunchedEffect
        Startup.splashDone.first { it }
        // La presentación ya funde desde negro todo el Inicio: el cuadro está desde el principio
        // (antes se fundía él aparte, después, y se notaba como un segundo salto). El barrido
        // espera a que se haya ido el negro.
        fadeIn.snapTo(1f)
        delay(1_500)
        doSweep()
        ClusterIntro.swept = true
    }
    // Y cada vez que se arranca el motor (rpm de parado a encendido), como en el coche.
    LaunchedEffect(Unit) {
        var offSince: Long? = System.currentTimeMillis()
        VehicleRepository.state.collect { st ->
            val now = System.currentTimeMillis()
            val r = st.rpm ?: 0
            if (r < 100) { if (offSince == null) offSince = now }
            else if (r >= 400) {
                val since = offSince
                offSince = null
                if (since != null && now - since >= ClusterIntro.ENGINE_OFF_MS && ClusterIntro.swept) launch { doSweep() }
            }
        }
    }
    // Se leen al pintar las capas: el barrido no recompone el cuadro.
    val speed by remember { derivedStateOf { maxOf(realSpeed, sweep.value) } }
    val rpm by remember { derivedStateOf { maxOf(realRpm, sweep.value) } }

    // Indicador de cambio (caja manual): flecha junto a la marcha.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val shiftOn = remember { com.cockpitf30.system.AppSettings(ctx).shiftIndicator }
    val advisor = remember { com.cockpitf30.vehicle.ShiftAdvisor() }
    val gearText = state.gear ?: GearEstimator.estimate(state.speedKmh, state.rpm)
    val shift = if (!shiftOn) null else advisor.update(
        System.currentTimeMillis(), gearText?.toIntOrNull(), state.rpm, state.speedKmh,
        if (DriveModes.current == DriveMode.SPORT) com.cockpitf30.vehicle.ShiftAdvisor.SPORT else com.cockpitf30.vehicle.ShiftAdvisor.ECO,
    )
    // El halo de las cifras solo necesita unos pocos niveles: así el texto no se recompone en cada fotograma.
    val speedGlow by remember { derivedStateOf { (speed * 10).roundToInt() / 10f } }
    val rpmGlow by remember { derivedStateOf { (rpm * 10).roundToInt() / 10f } }
    // Muchos rótulos se miden en cada fotograma (hay animación continua): caché amplia.
    val measurer = rememberTextMeasurer(cacheSize = 96)
    val scaleStyle = numeric(28, FontWeight.SemiBold)
    val luxScaleStyle = numeric(24, FontWeight.SemiBold)
    val smallStyle = numeric(17, FontWeight.SemiBold)
    val homeRes = cachedBitmap(R.drawable.home_car_scene)
    val trianglesRes = cachedBitmap(R.drawable.bg_triangles)
    // Presiones y autonomía en grande para leerlas de un vistazo conduciendo.
    // Se recuerdan: si fueran objetos nuevos en cada recomposición, las capas del cuadro se repintarían.
    val labelLarge = MaterialTheme.typography.labelLarge
    val overlay = remember(labelLarge) {
        Overlay(
            value = numeric(38, FontWeight.SemiBold),
            unit = numeric(19, FontWeight.Medium),
            caption = labelLarge.copy(fontSize = 16.sp, letterSpacing = 1.sp),
            alert = labelLarge,
        )
    }
    val mapText = remember {
        MapText(
            hud = numeric(20, FontWeight.SemiBold).copy(letterSpacing = 3.sp),
            small = numeric(14, FontWeight.Medium).copy(letterSpacing = 1.sp),
            alert = numeric(20, FontWeight.SemiBold).copy(letterSpacing = 4.sp),
        )
    }

    // Fase de las animaciones de luz (destello de las barras, onda del GPS, barrido del mapa).
    // A 30 fotogramas por segundo, no a 60: es un brillo lento (3,2 s por vuelta) y no se nota,
    // pero con la GPU de la radio (PowerVR GE8320) cada fotograma redibuja la pantalla entera.
    val phaseState = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) androidx.compose.animation.core.withInfiniteAnimationFrameMillis { t ->
            if (t - last >= 33L) { last = t; phaseState.floatValue = (t % 3200L) / 3200f }
        }
    }
    val phase by phaseState

    // Zona central deslizante: −1 = Athos, 0 = coche, 1 = mapa. Al arrancar la app se ve la vista
    // Athos, después el coche y luego el mapa; más tarde el Inicio abre ya en el mapa (p. ej. al
    // volver de otra pantalla). Deslizando u OK se pasa de una a otra y se queda donde se deje.
    // Si se llega con el botón Home, se abre en la vista Athoox.
    var target by remember { mutableIntStateOf(if (!ClusterIntro.done || ClusterIntro.takeAthosRequest()) -1 else 1) }
    val page = remember { Animatable(target.toFloat()) }
    val scope = rememberCoroutineScope()
    fun choose(to: Int) {
        val t = to.coerceIn(-1, 1)
        target = t
        ClusterIntro.done = true
        scope.launch { page.animateTo(t.toFloat(), tween(450, easing = FastOutSlowInEasing)) }
    }
    // Home pulsado con el Inicio ya delante: a la vista Athoox.
    val athosN by ClusterIntro.athosRequest.collectAsState()
    LaunchedEffect(athosN) { if (ClusterIntro.takeAthosRequest()) choose(-1) }
    val replayN by ClusterIntro.replay.collectAsState()
    LaunchedEffect(replayN) {
        if (replayN > ClusterIntro.replayHandled) {
            // «Ver la intro»: otra vez la vista Athoox y después coche y mapa, como al arrancar.
            ClusterIntro.replayHandled = replayN
            ClusterIntro.done = false
            target = -1
            page.snapTo(-1f)
        } else {
            if (ClusterIntro.done) return@LaunchedEffect
            Startup.splashDone.first { it }
        }
        // La vista Athoox cuenta desde que se va la presentación (antes contaba desde que se
        // montaba el Inicio, debajo, y casi no se veía) y se queda mientras habla el asistente
        // (el saludo de arranque), con un mínimo y un máximo.
        val since = System.currentTimeMillis()
        delay(ClusterIntro.ATHOS_MIN_MS)
        var quietSince = 0L
        while (!ClusterIntro.done && System.currentTimeMillis() - since < ClusterIntro.ATHOS_MAX_MS) {
            val now = System.currentTimeMillis()
            val talking = com.cockpitf30.assistant.VoiceAssistant.state.value.phase == com.cockpitf30.assistant.AssistantPhase.ANSWERING
            if (talking) quietSince = 0L else if (quietSince == 0L) quietSince = now
            if (quietSince != 0L && now - quietSince >= ClusterIntro.QUIET_MS) break
            delay(200)
        }
        if (ClusterIntro.done) return@LaunchedEffect
        target = 0
        page.animateTo(0f, tween(900, easing = FastOutSlowInEasing))
        delay(ClusterIntro.CAR_MS)
        if (!ClusterIntro.done) {
            ClusterIntro.done = true
            target = 1
            page.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        }
    }
    // Modo demo: enseña cada vista del centro (sin el sonido de la vista Athos).
    val demoPage = DemoTour.clusterPage
    LaunchedEffect(demoPage) {
        val p = demoPage ?: return@LaunchedEffect
        target = p
        ClusterIntro.done = true
        page.animateTo(p.toFloat(), tween(600, easing = FastOutSlowInEasing))
    }
    val athosFeed = rememberAthosFeed { page.value < 0f }
    val athosText = remember { AthosText() }
    var focused by remember { mutableStateOf(false) }

    val route by RouteTracker.state.collectAsStateWithLifecycle()
    val tileVersion by MapTiles.version.collectAsStateWithLifecycle()
    val smooth = rememberSmoothRoute(route)
    val zoom by animateFloatAsState(
        17f - ((state.speedKmh ?: 0).coerceIn(0, 130) / 130f) * 2f, tween(2500), label = "zoom",
    )

    BoxWithConstraints(
        modifier
            .graphicsLayer {
                alpha = fadeIn.value
                val k = 0.97f + 0.03f * fadeIn.value
                scaleX = k; scaleY = k
            }
            .pointerInput(Unit) {
                // Deslizar a izquierda o derecha en el panel cambia entre coche y mapa.
                var start = 0f
                detectHorizontalDragGestures(
                    onDragStart = { start = page.value },
                    onDragEnd = {
                        val moved = page.value - start
                        val from = start.roundToInt()
                        choose(if (abs(moved) > 0.18f) from + if (moved > 0) 1 else -1 else from)
                    },
                    onDragCancel = { choose(start.roundToInt()) },
                ) { change, dx ->
                    change.consume()
                    val w = size.width * 0.55f
                    scope.launch { page.snapTo((page.value - dx / w).coerceIn(-1f, 1f)) }
                }
            }
            // Ruleta: el panel es un elemento más; OK alterna entre coche y mapa.
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                // OK pasa a la siguiente: Athos → coche → mapa → Athos.
                choose(if (target == 1) -1 else target + 1)
            },
    ) {
        val g = remember(maxWidth, maxHeight) { Geometry(maxWidth, maxHeight) }
        // Cada capa captura solo los datos que pinta: la velocidad cambia 10 veces por segundo y no
        // debe repintar el coche ni las cifras.
        val rangeKm = state.rangeKm
        // Redondeada a medio grado: la capa del coche no se repinta por décimas.
        val outsideTemp = state.outsideTempC?.let { t -> String.format(java.util.Locale.US, "%.1f", (t * 2).roundToInt() / 2f).replace('.', ',') }
        val fuelLevel = state.fuelLevel
        // Mantenimiento más urgente (aceite, neumáticos o ITV), para el marcador bajo el coche.
        // Se recalcula al cambiar la autonomía (más o menos cada pocos km), no en cada fotograma.
        val service = remember(rangeKm) {
            runCatching { com.cockpitf30.vehicle.Maintenance.mostUrgent(com.cockpitf30.ui.screens.serviceStatuses(com.cockpitf30.system.AppSettings(ctx))) }.getOrNull()
                ?.takeIf { it.level != com.cockpitf30.vehicle.ServiceLevel.UNKNOWN }
        }
        val scene = remember(homeRes, trianglesRes) { CarScene(homeRes, trianglesRes) }
        // El cuadro se pinta en capas independientes: cada una solo se vuelve a dibujar cuando cambia
        // lo suyo. Antes un único lienzo repintaba todo (coche, mapa, marcos, cifras) en cada
        // fotograma por el destello de las barras; ahora ese destello es una capa mínima.
        val geoCache = remember { GeoCache() }
        // Qué cifras de la escala quedan ya cubiertas por el relleno (una máscara de bits): la capa
        // de cifras solo se repinta cuando la aguja cruza una marca, no en cada fotograma.
        val speedEngraved by remember { derivedStateOf { engravedMask(SPEED_FRACTIONS, speed) } }
        val rpmEngraved by remember { derivedStateOf { engravedMask(RPM_FRACTIONS, rpm) } }
        // El tono del metal va por escalones (RPM_LOOK_STEPS): la capa de cifras lee el escalón, no la
        // fracción, y así no se vuelve a dibujar (16 rótulos) en cada fotograma mientras sube la aguja.
        val speedTone by remember { derivedStateOf(referentialEqualityPolicy()) { speedLook(speed) } }
        val rpmTone by remember { derivedStateOf(referentialEqualityPolicy()) { rpmLook(rpm) } }
        // 1) Panel central: coche o mapa. Con el coche a la vista no se repinta nunca.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            tileVersion // se vuelve a dibujar cuando llega una tesela
            val geo = geoCache.get(g, this)
            val pg = page.value
            // Posición, zoom y fase solo se leen si el mapa se ve: el mapa se mueve sin recomponer el cuadro.
            val map = if (pg > 0f) smooth.value.let { now -> MapFrame(route, now.position, now.bearing, zoom, phase) }
            else MapFrame(route, route.position, route.bearing, 17f, 0f)
            drawPanel(geo, scene, rangeKm, outsideTemp, measurer, overlay, pg, map, mapText, focused)
        }
        // 1a) Vídeo del cristal de Athos, recortado al panel y deslizándose con la página.
        AthosVideo(g, maxWidth, geoCache) { page.value }
        // 1b) Vista Athos: solo pinta (y anima) mientras se ve, entrando por la izquierda.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val pg = page.value
            if (pg >= 0f) return@Canvas
            val geo = geoCache.get(g, this)
            drawAthosPanel(geo, pg, athosFeed, measurer, athosText, focused)
        }
        // 2) Franjas vacías de acero: fijas.
        val lux = DriveModes.idriveStyle
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val geo = geoCache.get(g, this)
            if (lux) {
                drawLuxGaugeBase(geo, mirrored = false, redFrom = null)
                drawLuxGaugeBase(geo, mirrored = true, redFrom = null)
                return@Canvas
            }
            drawFrameBase(geo, mirrored = false)
            drawFrameBase(geo, mirrored = true)
        }
        // 3) Relleno de velocidad y rpm: solo cuando se mueve la aguja.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val geo = geoCache.get(g, this)
            if (lux) {
                // Como el modelo: cobre/oro en las dos barras, sin cambiar de color con el valor.
                drawLuxGaugeFill(geo, mirrored = false, fraction = speed, look = SpeedMetal)
                drawLuxGaugeFill(geo, mirrored = true, fraction = rpm, look = RpmMetal)
                return@Canvas
            }
            // Velocidad igual que las rpm: el metal cambia de tono con los km/h.
            drawFrameFill(geo, mirrored = false, fraction = speed, look = speedLook(speed))
            // rpm: mismo formato que la velocidad; el tono del metal cambia con el régimen.
            drawFrameFill(geo, mirrored = true, fraction = rpm, look = rpmLook(rpm))
        }
        // 4) Destello que recorre las barras: lo único que se pinta en cada fotograma.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val geo = geoCache.get(g, this)
            // Con las dos barras vacías (parado y motor apagado) no se lee la fase: no se repinta nada.
            if (lux) return@Canvas
            val s = speed; val r = rpm
            if (s > 0f) drawFrameShimmer(geo, mirrored = false, fraction = s, phase = phase)
            if (r > 0f) drawFrameShimmer(geo, mirrored = true, fraction = r, phase = (phase + 0.5f) % 1f)
        }
        // 5) Marcas, bisel cromado, cifras y barras pequeñas: casi fijo.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val geo = geoCache.get(g, this)
            if (lux) {
                drawLuxTicks(geo, mirrored = false, majors = SPEED_FRACTIONS)
                drawLuxTicks(geo, mirrored = true, majors = RPM_FRACTIONS)
                val sMask = speedEngraved
                SPEED_MARKS.forEachIndexed { i, v ->
                    if (i > 0 && i < SPEED_MARKS.lastIndex) drawLuxMark(geo, measurer, "$v", SPEED_FRACTIONS[i], false, luxScaleStyle, sMask and (1 shl i) != 0, false)
                }
                val rMask = rpmEngraved
                (1..7).forEach { k ->
                    drawLuxMark(geo, measurer, "$k", RPM_FRACTIONS[k], true, luxScaleStyle, rMask and (1 shl k) != 0, false)
                }
                drawLuxFuel(geo, measurer, fuelLevel, smallStyle)
                return@Canvas
            }
            drawFrameTop(geo, mirrored = false, look = SpeedMetal, marks = SPEED_FRACTIONS)
            drawFrameTop(geo, mirrored = true, look = RpmMetal, marks = RPM_FRACTIONS)

            // El 0 no se rotula (no cabe colgando bajo la última marca); su marca sí se dibuja.
            val sMask = speedEngraved
            val sLook = speedTone
            // Arriba del todo (250 / 8) no se rotula nada: quedaba muy justo y nunca se llega ahí.
            SPEED_MARKS.forEachIndexed { i, v ->
                if (i > 0 && i < SPEED_MARKS.lastIndex) drawMark(geo, measurer, "$v", SPEED_FRACTIONS[i], false, scaleStyle, SpeedLabel, sMask and (1 shl i) != 0, sLook)
            }
            // Como en la velocidad: la cifra que cubre el relleno pasa a oscuro, grabada en el metal.
            val rMask = rpmEngraved
            val rLook = rpmTone
            (1..7).forEach { k ->
                drawMark(geo, measurer, "$k", RPM_FRACTIONS[k], true, scaleStyle, RpmLabel, rMask and (1 shl k) != 0, rLook)
            }

            // Solo combustible: la temperatura del aceite no llega por ninguna vía (ni CAN ni radio).
            drawMiniBar(geo, measurer, fuelLevel, listOf("1", "1/2", "0"), mirrored = false, smallStyle)
        }

        // Velocidad y marcha en pestañas oscuras sobre el panel, con halo del color de su barra.
        Row(
            Modifier.fillMaxWidth().height(g.frameBottom).padding(top = g.frameTop + 40.dp, bottom = 110.dp)
                .padding(start = g.contentInset, end = g.contentInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Durante el barrido las cifras suben y bajan con las barras. Solo se recompone cuando
            // cambia la cifra (antes, en cada fotograma del barrido).
            val shownSpeed by remember(state.speedKmh) {
                derivedStateOf { val sw = sweep.value; if (sw > 0f) maxOf(state.speedKmh ?: 0, speedFromFraction(sw)) else state.speedKmh }
            }
            val shownRpm by remember(state.rpm) {
                derivedStateOf { val sw = sweep.value; if (sw > 0f) maxOf(state.rpm ?: 0, (sw * RPM_MAX).roundToInt() / 50 * 50) else state.rpm }
            }
            TabValue(shownSpeed?.toString() ?: "--", "km/h", Modifier.weight(1f), alignEnd = false, glow = SpeedGlow, intensity = speedGlow, below = { RoadNote() })
            Spacer(Modifier.weight(1.5f))
            // Junto a la marcha y las rpm, lo más urgente del mantenimiento (solo en la vista del coche
            // y Athos; con el mapa se apaga como las fichas de abajo).
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                service?.let { sv ->
                    val (value, unit) = serviceValue(sv)
                    val color = when (sv.level) {
                        com.cockpitf30.vehicle.ServiceLevel.DUE -> Color(0xFFFF5A46)
                        com.cockpitf30.vehicle.ServiceLevel.SOON -> Color(0xFFFFC94D)
                        else -> Color(0xFF3DDC97)
                    }
                    // Solo en la vista del coche: se apaga tanto hacia el mapa como hacia Athos.
                    Box(Modifier.graphicsLayer { alpha = (1f - abs(page.value) * 1.6f).coerceIn(0f, 1f) }) {
                        InfoChip(serviceCaption(sv.item), value, unit, accentColor = color, valueColor = if (sv.level == com.cockpitf30.vehicle.ServiceLevel.OK) null else color)
                    }
                }
                // Ancho fijo: si no, la ficha de al lado bailaba cada vez que cambiaban las cifras de
                // rpm o aparecía la flecha de cambio (era lo que movía la vista).
                Box(Modifier.width(300.dp), contentAlignment = Alignment.CenterEnd) {
                    TabValue(gearText ?: "--", shownRpm?.let { "$it rpm" } ?: "-- rpm", alignEnd = true, glow = RpmGlow, intensity = rpmGlow, shift = shift)
                }
            }
        }
        // Datos de apoyo bajo las cifras grandes, solo en la vista del coche (se van con el mapa).
        CarInfoChips(
            state.avgConsumption, state.fuelLevel,
            Modifier.fillMaxWidth().height(g.frameBottom)
                .graphicsLayer {
                    val p = page.value
                    // Se quedan quietas al pasar a la vista Athos; con el mapa se apagan.
                    alpha = (1f - p * 1.6f).coerceIn(0f, 1f)
                },
            inset = g.contentInset + 34.dp,
        )
        // Vista Athoox: GPS, altitud, fuerza G y CAN en fichas como las de abajo, encima de ellas.
        AthosChips(
            { page.value < -0.4f },
            Modifier.fillMaxWidth().height(g.frameBottom)
                .graphicsLayer { alpha = (-page.value * 1.6f - 0.6f).coerceIn(0f, 1f) },
            inset = g.contentInset + 34.dp,
            canRate = { athosFeed.canRate },
        )
        StatusLine(
            state, status,
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(g.statusHeight)
                .padding(start = g.scaleWidth - 10.dp, end = g.scaleWidth - 10.dp, top = 8.dp),
        )
    }
}

/** Presentación del Inicio: el coche se ve solo durante los primeros segundos tras arrancar la app. */
object ClusterIntro {
    /** Vista Athos al arrancar y después el coche, antes de pasar al mapa. */
    const val ATHOS_MIN_MS = 10_000L
    const val ATHOS_MAX_MS = 35_000L
    /** Callado al menos esto (tras el mínimo) para pasar al coche. */
    const val QUIET_MS = 1_500L
    const val CAR_MS = 8_000L
    /** Motor parado al menos esto para repetir el barrido al arrancarlo. */
    const val ENGINE_OFF_MS = 5_000L
    @Volatile var done = false
    /** «Ver la intro»: cada vez que sube, el cuadro vuelve a empezar por la vista Athoox. */
    val replay = kotlinx.coroutines.flow.MutableStateFlow(0)
    @Volatile var replayHandled = 0
    /** Ya se hizo el barrido de bienvenida de las agujas. */
    @Volatile var swept = false
    /** Botón Home: cada vez que sube, el cuadro pasa (o abre) en la vista Athoox. */
    val athosRequest = kotlinx.coroutines.flow.MutableStateFlow(0)
    @Volatile var athosHandled = 0

    /** Lo pide el botón Home de la barra lateral. */
    fun showAthos() { athosRequest.value++ }

    /** true (una sola vez) si hay una petición de la vista Athoox sin atender. */
    fun takeAthosRequest(): Boolean {
        val n = athosRequest.value
        if (n <= athosHandled) return false
        athosHandled = n
        return true
    }
}

/** Posición y rumbo suavizados: el GPS da una lectura por segundo y el mapa no debe ir a saltos. */
private class SmoothRoute(val position: GeoPoint?, val bearing: Float)

/**
 * Posición y rumbo suavizados como estado que se lee al dibujar (no en la composición). Cada tramo
 * dura lo que tardó en llegar el último dato: 1 s con GPS real, 50 ms en la demo, así el mapa va
 * a velocidad constante en vez de ir siempre por detrás reiniciando una animación de 1 s.
 */
@Composable
private fun rememberSmoothRoute(route: RouteState): State<SmoothRoute> {
    var from by remember { mutableStateOf(route.position) }
    var to by remember { mutableStateOf(route.position) }
    val progress = remember { Animatable(1f) }
    val bearing = remember { Animatable(route.bearing) }
    val lastUpdate = remember { longArrayOf(0L) }
    LaunchedEffect(route.position) {
        val target = route.position
        val current = from?.let { f -> to?.let { t -> lerp(f, t, progress.value) } } ?: target
        val now = System.currentTimeMillis()
        val interval = (now - lastUpdate[0]).coerceIn(50L, 1000L).toInt()
        lastUpdate[0] = now
        // Un salto grande (primer fijo, cambio de fuente) no se anima.
        if (current == null || target == null || RouteTracker.distance(current, target) > 300) {
            from = target; to = target; progress.snapTo(1f)
            return@LaunchedEffect
        }
        from = current; to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(interval, easing = LinearEasing))
    }
    LaunchedEffect(route.bearing) {
        // Por el camino más corto (de 350° a 10° son 20°, no 340°). Muelle: no frena a cada dato.
        val delta = ((route.bearing - bearing.value) % 360 + 540) % 360 - 180
        bearing.animateTo(bearing.value + delta, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessVeryLow))
    }
    return remember {
        derivedStateOf {
            val f = from; val t = to
            SmoothRoute(if (f != null && t != null) lerp(f, t, progress.value) else t, bearing.value)
        }
    }
}

private fun lerp(a: GeoPoint, b: GeoPoint, f: Float) = GeoPoint(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)

private val PANEL_TOP = 16.dp
private val PANEL_BOTTOM = 10.dp

/** Medidas del cuadro en dp, compartidas entre el dibujo y los textos. */
private class Geometry(val width: Dp, val height: Dp) {
    /** Margen de arriba: sin los rótulos «km/h» y «1/min x 1000» (1.0) basta un respiro hasta el borde. */
    val frameTop = 12.dp
    val statusHeight = 50.dp
    val frameBottom = height - statusHeight
    /** Margen exterior: las cifras van ya dentro de la franja, así que basta un respiro. */
    val scaleWidth = 18.dp
    /** Ancho de las barras laterales (antes 64 dp): caben dentro las cifras de la escala. */
    val band = 100.dp
    val cut = (frameBottom - frameTop) * 0.24f
    /** iDrive Lux: el panel es un rectángulo entre los corchetes, así que las cifras entran un poco más. */
    val contentInset = scaleWidth + cut + band + 20.dp + (if (DriveModes.idriveStyle) 56.dp else 0.dp)
    /** Alto del panel central (y de la imagen del coche): ver [drawPanel]. */
    val carHeight = frameBottom - frameTop - PANEL_TOP - PANEL_BOTTOM

    fun px(scope: DrawScope) = with(scope) {
        GeoPx(
            w = size.width, h = size.height, y0 = frameTop.toPx(), y1 = frameBottom.toPx(),
            xv = (scaleWidth + 6.dp).toPx(), cut = cut.toPx(), band = band.toPx(), density = density,
        )
    }
}

private class GeoPx(val w: Float, val h: Float, val y0: Float, val y1: Float, val xv: Float, val cut: Float, val band: Float, val density: Float) {
    val ym = (y0 + y1) / 2
    /** Bisel metálico claro por fuera de la franja: ancho en el lado y alto en las puntas. */
    val rimSide = 16f * density
    /**
     * Ancho de la franja a la altura [y]: más estrecha abajo y más ancha arriba (como el cuadro del
     * iDrive 8.5). A media altura mide [band], así que el panel central queda donde estaba.
     */
    fun bandAt(y: Float) = band * (1f + BAND_TAPER * (ym - y) / half)
    /** x a la altura [y] de la línea que va a la fracción [t] del ancho de la franja (0 = fuera, 1 = dentro), más [extra]. */
    fun edgeX(y: Float, t: Float, extra: Float = 0f) = chevronX(y, bandAt(y) * t + extra)
    val half = (y1 - y0) / 2
    fun dp(v: Float) = v * density

    /** x del chevron izquierdo desplazado [inset] hacia dentro, a la altura [y]. */
    fun chevronX(y: Float, inset: Float) = xv + inset + cut * abs(y - ym) / half
    fun mirror(x: Float, mirrored: Boolean) = if (mirrored) w - x else x

    private val left by lazy(LazyThreadSafetyMode.NONE) { FramePaths(this, false) }
    private val right by lazy(LazyThreadSafetyMode.NONE) { FramePaths(this, true) }
    fun frame(mirrored: Boolean) = if (mirrored) right else left
    private val luxPaths by lazy(LazyThreadSafetyMode.NONE) { LuxGaugePaths(this) }
    /** Lux: los dos lados comparten trazados (el derecho se pinta reflejado). */
    @Suppress("UNUSED_PARAMETER") fun lux(mirrored: Boolean) = luxPaths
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
private val CAR_CENTER = Offset(705f, 365f)

private class Overlay(val value: TextStyle, val unit: TextStyle, val caption: TextStyle, val alert: TextStyle)

/**
 * Panel central: la escena del coche visto desde atrás, ajustada a la altura del panel y fundida
 * con una viñeta oscura hacia los chevrons. Encima, presiones de las ruedas y testigos de
 * puertas, maletero y capó abiertos.
 */
/** Vista 3/4 del coche: cerrado y con puertas, capó y maletero abiertos (mismo encuadre). */
/** Escena del Inicio (coche 3/4 ya posado sobre el fondo de triángulos, 1394x768) y el fondo solo. */
private class CarScene(val home: ImageBitmap, val triangles: ImageBitmap)

private fun DrawScope.drawPanel(
    g: GeoPx, scene: CarScene, rangeKm: Int?, outsideTemp: String?, tm: TextMeasurer, st: Overlay,
    page: Float, map: MapFrame, mapText: MapText, focused: Boolean,
) {
    val inset = g.band + g.dp(14f)
    val top = g.y0 + g.dp(PANEL_TOP.value)
    val bottom = g.y1 - g.dp(PANEL_BOTTOM.value)
    // El panel sigue el borde interior de las franjas, que se estrechan hacia abajo.
    val xt = g.edgeX(top, 1f, g.dp(14f)); val xb = g.edgeX(bottom, 1f, g.dp(14f))
    val pts = listOf(
        Offset(xt, top), Offset(g.w - xt, top),
        Offset(g.w - g.xv - inset, g.ym), Offset(g.w - xb, bottom),
        Offset(xb, bottom), Offset(g.xv + inset, g.ym),
    )
    val panel = if (DriveModes.idriveStyle) luxPanelPath(g, top, bottom) else roundedPolygon(pts, g.dp(22f))

    val pw = g.w - 2 * (g.xv + inset)
    val bounds = Rect(g.xv + inset, top, g.w - g.xv - inset, bottom)

    clipPath(panel) {
        // La escena del coche ya trae su fondo: el de triángulos solo hace falta bajo el mapa.
        if (page > 0f) {
            if (DriveModes.idriveStyle) drawLuxPanelFill(bounds) else drawFacets(g, pts, scene.triangles, bounds)
        }
        // Página del mapa, entrando por la derecha.
        if (page > 0f) translate(left = (1f - page) * pw) { clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) { drawMap(bounds, map, tm, mapText) } }
        // El coche sale hacia la derecha cuando entra la vista Athos (que pinta su propia capa).
        if (page < 1f && page > -1f) translate(left = -page * pw) { clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) { drawCar(g, scene, rangeKm, outsideTemp, tm, st, bounds) } }
    }
    // Sport y Night tiñen la escena (coche y mapa) del color del modo, manteniendo luces y sombras.
    DriveModes.palette.tint?.let { tint ->
        drawPath(panel, tint, alpha = 0.9f, blendMode = BlendMode.Hue)
        if (DriveModes.palette.dim > 0f) drawPath(panel, Color.Black.copy(alpha = DriveModes.palette.dim))
    }
    drawPanelEdge(g, panel, bounds, focused)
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

/** Dos marcas abajo en el centro: cuál de las dos vistas del panel se está viendo. */
/** Forma y rectángulo del panel central (compartido por el coche/mapa y la vista Athos). */
private fun panelShape(g: GeoPx): Triple<Path, Rect, Float> {
    val inset = g.band + g.dp(14f)
    val top = g.y0 + g.dp(PANEL_TOP.value)
    val bottom = g.y1 - g.dp(PANEL_BOTTOM.value)
    // El panel sigue el borde interior de las franjas, que se estrechan hacia abajo.
    val xt = g.edgeX(top, 1f, g.dp(14f)); val xb = g.edgeX(bottom, 1f, g.dp(14f))
    val pts = listOf(
        Offset(xt, top), Offset(g.w - xt, top),
        Offset(g.w - g.xv - inset, g.ym), Offset(g.w - xb, bottom),
        Offset(xb, bottom), Offset(g.xv + inset, g.ym),
    )
    return Triple(if (DriveModes.idriveStyle) luxPanelPath(g, top, bottom) else roundedPolygon(pts, g.dp(22f)), Rect(g.xv + inset, top, g.w - g.xv - inset, bottom), g.w - 2 * (g.xv + inset))
}

/**
 * Vídeo de la vista Athoox: res/raw/athoox_core.mp4, la franja del cristal y sus órbitas del vídeo
 * de la presentación (sin el rótulo) a 1920×480, H.264 Main con la calidad de la presentación, 3 veces más lento (13,8 s, con fotogramas intermedios). Tiene su propio reproductor: se
 * prepara detrás de la presentación (primer fotograma listo, parado) y arranca al acabar, con la
 * pantalla en negro. Cubre el panel, recortado a su forma y desplazado con la página igual que
 * las lecturas que se pintan encima. Solo corre mientras se ve y con la app delante.
 */
@Composable
private fun AthosVideo(g: Geometry, width: Dp, geoCache: GeoCache, page: () -> Float) {
    val splashDone by Startup.splashDone.collectAsState()
    val replaying by Startup.replaying.collectAsState()
    val visible by remember { derivedStateOf { page() < 0f } }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val lifeState by lifecycle.currentStateFlow.collectAsState()
    val resumed = lifeState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    val left = g.scaleWidth + 6.dp + g.band + 14.dp
    val top = g.frameTop + PANEL_TOP
    val panelW = width - left * 2
    val panelH = g.frameBottom - PANEL_BOTTOM - top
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
    // iDrive Lux: el panel del cuadro es siempre «cristal de instrumento» oscuro, también de día
    // (como un cuadro real); las fichas y cifras están pensadas sobre oscuro.
    val light = DriveModes.palette.light && !DriveModes.idriveStyle
    // 1.0.64: el vídeo viene ya «horneado» con el fondo (gris carbón de noche, negativo sobre el gris
    // claro de día). Antes se le aplicaba un filtro de color en cada fotograma, y la GPU de la radio
    // (PowerVR GE8320) no daba abasto: en la tablet iba suave y en la radio a tirones. Callado, sin
    // filtro ninguno; solo al hablar se aplica el destello.
    val videoBg = if (light) VIDEO_DAY_BG else VIDEO_NIGHT_BG
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // «Vídeo de Athoox ligero» (Ajustes › Pantalla): directo a la pantalla, como la presentación.
    val surface = AthooxVideoMode.light.value ?: remember { com.cockpitf30.system.AppSettings(ctx).athooxVideoLight }.also { AthooxVideoMode.light.value = it }
    LaunchedEffect(visible, resumed, light, surface) {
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
                if (light) {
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
                if (page() > -0.999f) return@drawWithContent
                drawContent()
                val mask = androidx.compose.ui.graphics.Path().apply {
                    addRect(Rect(box.left - 2f, box.top - 2f, box.right + 2f, box.bottom + 2f))
                    op(this, panel, androidx.compose.ui.graphics.PathOperation.Difference)
                }
                // En iDrive Lux el fondo de alrededor es la obsidiana, no el carbón del vídeo.
                drawPath(mask, if (DriveModes.idriveStyle) Cockpit.Background else videoBg)
                val a = cover.value
                if (a > 0.004f) drawPath(panel, videoBg.copy(alpha = a))
            } else clipPath(panel) { this@drawWithContent.drawContent() }
        },
    ) {
        Box(
            Modifier.offset(left, top).size(panelW, panelH)
                .graphicsLayer { translationX = (-1f - page()) * panelW.toPx() }
                .background(videoBg),
        ) {
            androidx.compose.runtime.key(surface) { LoopVideo(
                if (light) R.raw.athoox_core_day else R.raw.athoox_core_night, aspect = CORE_ASPECT, playing = visible && splashDone && !replaying && resumed,
                modifier = Modifier.fillMaxSize(), focus = CORE_FOCUS,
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
object AthooxVideoMode { val light = androidx.compose.runtime.mutableStateOf<Boolean?>(null) }

/** Fondos con los que se han horneado los vídeos de la vista Athoox (athoox_core_night/day). */
/** Fundido de entrada del vídeo ligero al pararse la página. */
private const val VIDEO_FADE_MS = 650
private val VIDEO_NIGHT_BG = Color(0xFF121316)
private val VIDEO_DAY_BG = Color(0xFFE9EDF2)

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

/** Vista Athos dentro del panel: entra por la izquierda (página −1). */
private fun DrawScope.drawAthosPanel(g: GeoPx, page: Float, feed: AthosFeed, tm: TextMeasurer, st: AthosText, focused: Boolean) {
    val (panel, bounds, pw) = panelShape(g)
    clipPath(panel) {
        translate(left = (-1f - page) * pw) {
            // Lo que entra la esquina de arriba (recortada en diagonal) respecto al borde del panel.
            val edgeInset = if (DriveModes.idriveStyle) g.lux(false).xC0 + g.dp(36f + 14f) - bounds.left
            else g.edgeX(bounds.top, 1f, g.dp(14f)) - bounds.left
            clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) { drawAthos(bounds, feed, tm, st, edgeInset) }
        }
    }
    if (DriveModes.idriveStyle) drawPanelEdge(g, panel, bounds, focused)
    else drawPath(panel, if (focused) Cyan.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.10f), style = Stroke(g.dp(if (focused) 2f else 1.2f)))
    drawPageDots(g, bounds.bottom, page)
}

/**
 * Borde del panel central. Athoox: filo blanco tenue. iDrive Lux: borde metálico en degradado (oro
 * arriba a la izquierda, plata, azul abajo a la derecha) con un brillo fino en la arista de arriba.
 */
private fun DrawScope.drawPanelEdge(g: GeoPx, panel: Path, bounds: Rect, focused: Boolean) {
    if (focused) {
        drawPath(panel, Cyan.copy(alpha = 0.25f), style = Stroke(g.dp(8f)), blendMode = BlendMode.Plus)
        drawPath(panel, Cyan.copy(alpha = 0.9f), style = Stroke(g.dp(2f)))
        return
    }
    if (!DriveModes.idriveStyle) {
        drawPath(panel, Color.White.copy(alpha = 0.10f), style = Stroke(g.dp(1.2f)))
        return
    }
    val gold = luxGold()
    drawPath(
        panel,
        Brush.linearGradient(
            0f to gold.copy(alpha = 0.55f), 0.3f to Color.White.copy(alpha = 0.16f), 0.7f to Color.White.copy(alpha = 0.06f), 1f to Color(0xFF3D8BFF).copy(alpha = 0.45f),
            start = bounds.topLeft, end = bounds.bottomRight,
        ),
        style = Stroke(g.dp(1.3f)),
    )
    val y = bounds.top + g.dp(0.8f)
    drawLine(
        Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent), startX = bounds.left + bounds.width * 0.3f, endX = bounds.right - bounds.width * 0.3f),
        Offset(bounds.left + bounds.width * 0.3f, y), Offset(bounds.right - bounds.width * 0.3f, y), g.dp(1f),
    )
}

/** Fondo del panel bajo el mapa en iDrive Lux: obsidiana con el halo elíptico oro→azul del centro. */
private fun DrawScope.drawLuxPanelFill(b: Rect) {
    drawRect(Color(0xFF0A0F1A), b.topLeft, b.size)
    val c = b.center
    drawOval(
        Brush.radialGradient(listOf(Color(0xFFE2A855).copy(alpha = 0.12f), Color(0xFF0066FF).copy(alpha = 0.06f), Color.Transparent), c, b.width * 0.30f),
        Offset(c.x - b.width * 0.30f, c.y - b.height * 0.5f), Size(b.width * 0.60f, b.height),
    )
}

private fun DrawScope.drawPageDots(g: GeoPx, bottom: Float, page: Float) {
    val y = bottom - g.dp(12f)
    val w = g.dp(26f)
    val gap = g.dp(8f)
    // Tres páginas: Athos, coche y mapa.
    listOf((-page).coerceIn(0f, 1f), 1f - abs(page).coerceIn(0f, 1f), page.coerceIn(0f, 1f)).forEachIndexed { i, on ->
        val x = g.w / 2 + (i - 1.5f) * (w + gap) + gap / 2
        drawLine(Color.White.copy(alpha = 0.22f), Offset(x, y), Offset(x + w, y), g.dp(3f), StrokeCap.Round)
        if (on > 0.01f) {
            drawLine(Cyan.copy(alpha = on * 0.35f), Offset(x, y), Offset(x + w, y), g.dp(9f), StrokeCap.Round, blendMode = BlendMode.Plus)
            drawLine(Color.White.copy(alpha = on), Offset(x, y), Offset(x + w, y), g.dp(3f), StrokeCap.Round)
        }
    }
}

/**
 * Coche en vista 3/4 con presiones. Si hay algo abierto se funde con la imagen de puertas, capó y
 * maletero abiertos (brillo rojo) y se rotula arriba qué está abierto.
 */
private fun DrawScope.drawCar(
    g: GeoPx, scene: CarScene, rangeKm: Int?, outsideTemp: String?, tm: TextMeasurer, st: Overlay, bounds: Rect,
) {
    run {
        val top = bounds.top
        val ph = bounds.height
        val bottom = bounds.bottom
        // Escena recortada para cubrir el panel, ampliada un poco alrededor del coche.
        val img = scene.home
        val zoom = 1.22f
        val sc = maxOf(bounds.width / img.width, bounds.height / img.height) * zoom
        val sw = bounds.width / sc
        val sh = bounds.height / sc
        val sl = (CAR_CENTER.x - sw / 2).coerceIn(0f, img.width - sw)
        val st0 = (CAR_CENTER.y - sh / 2).coerceIn(0f, img.height - sh)
        drawImage(
            img,
            srcOffset = IntOffset(sl.roundToInt(), st0.roundToInt()), srcSize = IntSize(sw.roundToInt(), sh.roundToInt()),
            dstOffset = IntOffset(bounds.left.roundToInt(), top.roundToInt()), dstSize = IntSize(bounds.width.roundToInt(), ph.roundToInt()),
            filterQuality = FilterQuality.High,
        )
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent), startY = top, endY = top + ph * 0.18f), Offset(0f, top), Size(size.width, ph * 0.18f))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.30f)), startY = bottom - ph * 0.15f, endY = bottom), Offset(0f, bottom - ph * 0.15f), Size(size.width, ph * 0.15f))

        // Punto de la escena (píxeles de home_car_scene) en pantalla.
        fun at(px: Float, py: Float) = Offset(bounds.left + (px - sl) * sc, top + (py - st0) * sc)
        // Sin presiones de rueda: la caja CAN no las manda (se ven en el iDrive original).
        // Autonomía arriba a la derecha, sin línea.
        val range = at(905f, 250f)
        marker(tm, st, "AUTONOMÍA", rangeKm?.toString() ?: "--", " km", null, range, alignRight = false)
        // Y en simetría, a la izquierda del coche, la temperatura exterior.
        marker(tm, st, "EXTERIOR", outsideTemp ?: "--", " °C", null, Offset(2 * bounds.center.x - range.x, range.y), alignRight = true)
    }
}

/** Rótulo corto para la ficha (cabe en 150 dp). */
private fun serviceCaption(item: com.cockpitf30.vehicle.ServiceItem): String = when (item) {
    com.cockpitf30.vehicle.ServiceItem.OIL -> "ACEITE"
    com.cockpitf30.vehicle.ServiceItem.FUEL_FILTER -> "FILTRO"
    com.cockpitf30.vehicle.ServiceItem.TYRES -> "RUEDAS"
    com.cockpitf30.vehicle.ServiceItem.TYRE_REPLACE -> "NEUMÁT."
    com.cockpitf30.vehicle.ServiceItem.ITV -> "ITV"
}

/** Cifra corta del mantenimiento: km o días que quedan (o «ya» si toca). */
private fun serviceValue(s: com.cockpitf30.vehicle.ServiceStatus): Pair<String, String> = when {
    s.level == com.cockpitf30.vehicle.ServiceLevel.DUE -> "YA" to (if (s.item == com.cockpitf30.vehicle.ServiceItem.ITV) " caducada" else " toca")
    s.kmLeft != null && (s.daysLeft == null || s.kmLeft < s.daysLeft * 40) -> "%,d".format(java.util.Locale("es", "ES"), s.kmLeft).replace(',', '.') to " km"
    s.daysLeft != null -> s.daysLeft.toString() to if (s.daysLeft == 1) " día" else " días"
    else -> "--" to ""
}

/**
 * Marcador de cristal, igual que los de la pantalla Vehículo: panel ahumado con borde biselado del
 * color de estado, punto de estado, rótulo y valor en Saira. Con [wheel], una línea de luz hasta la
 * rueda con un punto brillante encima (solo el aro si la rueda queda oculta).
 */
private fun DrawScope.marker(
    tm: TextMeasurer, st: Overlay, caption: String, value: String, unit: String,
    wheel: Offset?, label: Offset, alignRight: Boolean, hidden: Boolean = false, status: Color = Cockpit.OnDarkAccent,
) {
    val c = tm.measure(caption, st.caption)
    val v = tm.measure(value, st.value)
    val u = tm.measure(unit, st.unit)
    val gap = 8.dp.toPx()
    val padX = 16.dp.toPx()
    val padY = 9.dp.toPx()
    val dot = 12.dp.toPx()
    val width = maxOf(c.size.width + dot + 6.dp.toPx(), (v.size.width + u.size.width).toFloat()) + padX * 2
    val h = c.size.height + v.size.height + padY * 2
    val x = if (alignRight) label.x - gap - width else label.x + gap
    val y = label.y - h / 2f
    if (wheel != null) {
        val edge = Offset(if (alignRight) x + width else x, label.y)
        drawLine(Brush.linearGradient(listOf(status.copy(alpha = 0.85f), status.copy(alpha = 0.2f)), start = wheel, end = edge), wheel, edge, 1.5.dp.toPx())
        drawCircle(status.copy(alpha = if (hidden) 0.12f else 0.25f), 14.dp.toPx(), wheel)
        drawCircle(status.copy(alpha = if (hidden) 0.4f else 0.6f), 8.dp.toPx(), wheel, style = Stroke(1.5.dp.toPx()))
        if (!hidden) drawCircle(Color.White, 3.dp.toPx(), wheel)
    }
    // Panel de cristal.
    val r = CornerRadius(16.dp.toPx())
    val tl = Offset(x, y)
    val sz = Size(width, h)
    drawRoundRect(Color(0xFF050B14).copy(alpha = 0.55f), tl, sz, r)
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.02f), status.copy(alpha = 0.05f)), startY = y, endY = y + h), tl, sz, r)
    val sw = 1.2.dp.toPx()
    drawRoundRect(
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.42f), 0.3f to Color.White.copy(alpha = 0.10f),
            0.75f to Color.White.copy(alpha = 0.04f), 1f to status.copy(alpha = 0.5f),
            start = tl, end = Offset(x + width, y + h),
        ),
        Offset(x + sw / 2, y + sw / 2), Size(width - sw, h - sw), r, style = Stroke(sw),
    )
    drawLine(
        Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent), startX = x, endX = x + width),
        Offset(x + r.x, y + sw * 1.6f), Offset(x + width - r.x, y + sw * 1.6f), 1.dp.toPx(),
    )
    // Contenido: rótulo con punto de estado del lado de la rueda y valor grande.
    val inner = width - padX * 2
    val cy = y + padY
    val dotX: Float
    val capX: Float
    if (alignRight) {
        dotX = x + width - padX - dot / 2
        capX = x + width - padX - dot - 6.dp.toPx() - c.size.width
    } else {
        dotX = x + padX + dot / 2
        capX = x + padX + dot + 6.dp.toPx()
    }
    val dotC = Offset(dotX, cy + c.size.height / 2f)
    drawCircle(status.copy(alpha = 0.3f), dot / 2, dotC)
    drawCircle(status, dot / 4, dotC)
    drawText(c, color = Color.White.copy(alpha = 0.7f), topLeft = Offset(capX, cy))
    val vx = if (alignRight) x + padX + inner - v.size.width - u.size.width else x + padX
    drawText(v, color = Color.White, topLeft = Offset(vx, cy + c.size.height))
    drawText(u, color = Color.White.copy(alpha = 0.7f), topLeft = Offset(vx + v.size.width, cy + c.size.height + v.size.height - u.size.height - 6.dp.toPx()))
}

/**
 * Colores de un marcador en metal: [dark]/[mid]/[bright] forman el brillo cilíndrico del relleno,
 * [tip] la punta encendida y [light] la luz que se derrama hacia el centro del cuadro.
 */
private class MetalLook(val dark: Color, val mid: Color, val bright: Color, val tip: Color, val light: Color) {
    /** Perfil metálico ya calculado para los [METAL_STEPS] chevrons de la franja. */
    val shades: List<Color> by lazy(LazyThreadSafetyMode.NONE) { List(METAL_STEPS) { metalShade(this, (it + 0.5f) / METAL_STEPS) } }
}

/** Relleno de velocidad y rpm en cobre rosado metalizado, como en el cuadro del iDrive 8.5. */
private val CopperRose = MetalLook(Color(0xFF4E2418), Color(0xFFC07A5C), Color(0xFFF5C8AE), Color(0xFFFFF0E4), Color(0xFFE59A78))
/** Franja vacía en azul hielo metalizado suave. */
private val IceSteel = MetalLook(Color(0xFF1F3549), Color(0xFF6489AE), Color(0xFFC0D8EE), Color.White, Color(0xFFA9C8E4))
/** Sport: relleno rojo metalizado sobre titanio. */
private val RedMetal = MetalLook(Color(0xFF4A0A06), Color(0xFFC8261A), Color(0xFFFF8070), Color(0xFFFFE8E2), Color(0xFFFF5A46))
private val Titanium = MetalLook(Color(0xFF26292E), Color(0xFF7C838D), Color(0xFFCDD2D9), Color.White, Color(0xFFB8BEC8))
/** Night: ámbar sobre bronce oscuro. */
private val AmberMetal = MetalLook(Color(0xFF4A2A04), Color(0xFFC8841A), Color(0xFFFFD27A), Color(0xFFFFF4DC), Color(0xFFF0A838))
private val Bronze = MetalLook(Color(0xFF2C2212), Color(0xFF7A6446), Color(0xFFC8B28A), Color(0xFFFFF3DA), Color(0xFFB89E76))

/** iDrive Lux: franja vacía en grafito cromado y relleno en el oro de la propuesta. */
private val Gunmetal = MetalLook(Color(0xFF181C23), Color(0xFF59616D), Color(0xFFBAC2CD), Color.White, Color(0xFF9AA5B5))
private val LuxGoldMetal = MetalLook(Color(0xFF4A2C0C), Color(0xFFC08A3E), Color(0xFFF6D9A8), Color(0xFFFFF4E0), Color(0xFFE2A855))

private val SpeedMetal: MetalLook get() = when (DriveModes.current) {
    DriveMode.NORMAL -> if (DriveModes.idriveStyle) LuxGoldMetal else CopperRose
    DriveMode.SPORT -> RedMetal
    DriveMode.NIGHT -> AmberMetal
}
private val RpmMetal: MetalLook get() = SpeedMetal

/** Acero azulado cepillado: el color de las rpm bajas. */
private val BrushedSteel = MetalLook(Color(0xFF26313D), Color(0xFF6F8296), Color(0xFFCAD6E2), Color(0xFFF4F8FC), Color(0xFF9DB2C8))

/**
 * Metal de la barra de rpm según el régimen: acero azulado cepillado en bajas, cobre rosado en
 * medias y rojo al acercarse al corte. Siempre con el mismo perfil metálico; solo cambia el tono.
 * Se precalcula en [RPM_LOOK_STEPS] pasos para no crear colores en cada fotograma.
 */
private const val RPM_LOOK_STEPS = 32
/** Por modo y estilo (índice modo·2 + Lux): sin crear claves en cada fotograma. */
private val rpmLooks = arrayOfNulls<List<MetalLook>>(DriveMode.entries.size * 2)

/**
 * Lo mismo para la velocidad, por km/h: acero hasta unos 80, cobre hacia 115 y rojo desde unos
 * 135 (por encima del límite de autovía).
 */
private fun speedLook(fraction: Float): MetalLook {
    val kmh = speedFromFraction(fraction.coerceIn(0f, 1f)).toFloat()
    val f = when {
        kmh <= 80f -> kmh / 80f * 0.38f
        kmh <= 115f -> 0.38f + (kmh - 80f) / 35f * 0.24f
        kmh <= 135f -> 0.62f + (kmh - 115f) / 20f * 0.16f
        else -> 0.78f + ((kmh - 135f) / 115f).coerceAtMost(1f) * 0.22f
    }
    return rpmLook(f)
}

private fun rpmLook(fraction: Float): MetalLook {
    val mode = DriveModes.current
    val lux = DriveModes.idriveStyle
    val slot = mode.ordinal * 2 + if (lux) 1 else 0
    val list = rpmLooks[slot] ?: run {
        val low = when (mode) { DriveMode.NORMAL -> BrushedSteel; DriveMode.SPORT -> Titanium; DriveMode.NIGHT -> Bronze }
        val mid = when (mode) { DriveMode.NORMAL -> if (lux) LuxGoldMetal else CopperRose; DriveMode.SPORT -> RedMetal; DriveMode.NIGHT -> AmberMetal }
        List(RPM_LOOK_STEPS + 1) { i ->
            val f = i.toFloat() / RPM_LOOK_STEPS
            // Acero hasta ~3.000 rpm, cobre hacia 5.000 y rojo desde ~6.200.
            val (a, b, t) = when {
                f <= 0.38f -> Triple(low, low, 0f)
                f <= 0.62f -> Triple(low, mid, (f - 0.38f) / 0.24f)
                f <= 0.78f -> Triple(mid, RedMetal, (f - 0.62f) / 0.16f)
                else -> Triple(RedMetal, RedMetal, 0f)
            }
            fun l(x: Color, y: Color) = androidx.compose.ui.graphics.lerp(x, y, t)
            MetalLook(l(a.dark, b.dark), l(a.mid, b.mid), l(a.bright, b.bright), l(a.tip, b.tip), l(a.light, b.light))
        }.also { rpmLooks[slot] = it }
    }
    return list[(fraction.coerceIn(0f, 1f) * RPM_LOOK_STEPS).roundToInt()]
}
private val SteelMetal: MetalLook get() = when (DriveModes.current) {
    DriveMode.NORMAL -> if (DriveModes.idriveStyle) Gunmetal else IceSteel
    DriveMode.SPORT -> Titanium
    DriveMode.NIGHT -> Bronze
}

/**
 * Perfil de brillo a lo ancho de la franja (0 = borde exterior, 1 = interior), como una pieza de
 * metal curvada: filo brillante, banda clara, zona oscura y reflejo suave cerca del interior.
 */
private fun metalShade(look: MetalLook, t: Float): Color {
    val stops = listOf(
        0f to look.bright, 0.07f to look.mid, 0.30f to look.bright, 0.52f to look.dark,
        0.78f to look.mid, 0.92f to look.dark, 1f to look.dark,
    )
    for (i in 1 until stops.size) {
        val (t1, c1) = stops[i]
        if (t <= t1) {
            val (t0, c0) = stops[i - 1]
            return androidx.compose.ui.graphics.lerp(c0, c1, ((t - t0) / (t1 - t0)).coerceIn(0f, 1f))
        }
    }
    return look.dark
}

/** Geometría en píxeles y trazados fijos del cuadro: se calculan una vez por tamaño, no por fotograma. */
private class GeoCache {
    private var geo: GeoPx? = null
    fun get(g: Geometry, scope: DrawScope): GeoPx {
        val cur = geo
        if (cur != null && cur.w == scope.size.width && cur.h == scope.size.height && cur.density == scope.density) return cur
        return g.px(scope).also { geo = it }
    }
}

private const val METAL_STEPS = 56
/** Cuánto más ancha es la franja arriba (y más estrecha abajo) que a media altura. */
private const val BAND_TAPER = 0.16f
private const val RIM_STEPS = 16

/** Trazados de un marco (izquierdo o reflejado) que no dependen del valor. */
private class FramePaths(g: GeoPx, val mirrored: Boolean) {
    private fun o(g: GeoPx, x: Float, y: Float) = Offset(g.mirror(x, mirrored), y)
    private fun chevron(g: GeoPx, inset: Float, top: Float, bottom: Float) = Path().apply {
        val a = o(g, g.chevronX(bottom, inset), bottom); val v = o(g, g.xv + inset, g.ym); val b = o(g, g.chevronX(top, inset), top)
        moveTo(a.x, a.y); lineTo(v.x, v.y); lineTo(b.x, b.y)
    }

    /** Como [chevron], pero a la fracción [t] del ancho de la franja (que cambia con la altura). */
    private fun chevronF(g: GeoPx, t: Float, top: Float, bottom: Float, extra: Float = 0f) = Path().apply {
        val a = o(g, g.edgeX(bottom, t, extra), bottom); val v = o(g, g.edgeX(g.ym, t, extra), g.ym); val b = o(g, g.edgeX(top, t, extra), top)
        moveTo(a.x, a.y); lineTo(v.x, v.y); lineTo(b.x, b.y)
    }

    /** Chevrons concéntricos con los que se pinta el perfil metálico de la franja. */
    val metal: List<Path> = List(METAL_STEPS) { i -> chevronF(g, (i + 0.5f) / METAL_STEPS, g.y0 - g.band, g.y1 + g.band) }
    val metalStroke = Stroke(g.bandAt(g.y0 - g.band) / METAL_STEPS + 1f)
    val full = Path().also { band(g, it, g.y0, g.y1) }
    val outer = chevron(g, 0f, g.y0, g.y1)
    /** Bisel exterior: solo por fuera de la franja; arriba y abajo lo cierran las líneas horizontales. */
    val rim: Path = run {
        val r = g.rimSide
        roundedPolygon(
            listOf(
                o(g, g.chevronX(g.y1, -r), g.y1), o(g, g.xv - r, g.ym), o(g, g.chevronX(g.y0, -r), g.y0),
                o(g, g.chevronX(g.y0, 0f), g.y0), o(g, g.xv, g.ym), o(g, g.chevronX(g.y1, 0f), g.y1),
            ),
            g.dp(2f),
        )
    }
    /** Chevrons concéntricos del bisel (de fuera hacia dentro) para su perfil de luz. */
    val rimSteps: List<Path> = List(RIM_STEPS) { i ->
        val inset = -g.rimSide + g.rimSide * (i + 0.5f) / RIM_STEPS
        chevron(g, inset, g.y0 - g.rimSide, g.y1 + g.rimSide)
    }
    val rimStroke = Stroke(g.rimSide / RIM_STEPS + 1f)
    /** Filo de luz a lo largo del borde exterior del bisel. */
    val rimEdge = chevron(g, -g.rimSide + g.dp(2.5f), g.y0, g.y1)
    val inner = chevronF(g, 1f, g.y0, g.y1)
    /** Trazado del relleno: se reutiliza en cada fotograma. */
    val filled = Path()
    val shimmer = Path()

    /** Franja entre el borde exterior y el interior, de la altura [yTop] a [yBottom]. */
    fun band(g: GeoPx, into: Path, yTop: Float, yBottom: Float, width: Float = g.band): Path {
        into.rewind()
        val crosses = yTop < g.ym && yBottom > g.ym
        var first = true
        fun add(p: Offset) { if (first) { into.moveTo(p.x, p.y); first = false } else into.lineTo(p.x, p.y) }
        add(o(g, g.chevronX(yBottom, 0f), yBottom))
        if (crosses) add(o(g, g.xv, g.ym))
        add(o(g, g.chevronX(yTop, 0f), yTop))
        val t = width / g.band
        add(o(g, g.edgeX(yTop, t), yTop))
        if (crosses) add(o(g, g.edgeX(g.ym, t), g.ym))
        add(o(g, g.edgeX(yBottom, t), yBottom))
        into.close()
        return into
    }
}

/** Pinta la franja con el perfil metálico de [m] mediante chevrons concéntricos. */
private fun DrawScope.metal(f: FramePaths, m: MetalLook, alpha: Float) {
    val shades = m.shades
    for (i in 0 until METAL_STEPS) drawPath(f.metal[i], shades[i], alpha = alpha, style = f.metalStroke)
}

/** Máscara de bits con las marcas de [fractions] que el relleno ([level], 0..1) ya ha cubierto. */
private fun engravedMask(fractions: List<Float>, level: Float): Int {
    var mask = 0
    for (i in fractions.indices) if (fractions[i] <= level) mask = mask or (1 shl i)
    return mask
}

/**
 * Marco en chevron con aspecto metálico, por capas. Base: líneas de plata y franja vacía de acero
 * oscuro con reflejo claro arriba (la luz viene de arriba, como en el iDrive).
 */
private fun DrawScope.drawFrameBase(g: GeoPx, mirrored: Boolean) {
    val f = g.frame(mirrored)
    fun o(x: Float, y: Float) = Offset(g.mirror(x, mirrored), y)
    drawRim(g, f)
    drawPath(f.full, Color(0xFF111A24))
    clipPath(f.full) {
        metal(f, SteelMetal, 0.72f)
        // Placa interior: un brillo suave y cálido en la parte baja, como luz sobre metal satinado.
        val glowY = g.ym + g.half * 0.38f
        val glowC = o(g.edgeX(glowY, 0.42f), glowY)
        val glowR = g.band * 1.35f
        drawCircle(
            Brush.radialGradient(0f to Color(0xFFFFF1E4).copy(alpha = 0.30f), 0.45f to SteelMetal.light.copy(alpha = 0.10f), 1f to Color.Transparent, center = glowC, radius = glowR),
            radius = glowR, center = glowC, blendMode = BlendMode.Screen,
        )
        drawRect(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.16f), 0.35f to Color.Transparent, 0.75f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f),
                startY = g.y0, endY = g.y1,
            ),
            Offset(0f, g.y0), Size(size.width, g.y1 - g.y0),
        )
    }
}

/**
 * Bisel metálico claro alrededor de la franja (por fuera y en las puntas): plata satinada con la
 * luz arriba, un reflejo a media altura, filo brillante por fuera y una ranura oscura contra la franja.
 */
private fun DrawScope.drawRim(g: GeoPx, f: FramePaths) {
    fun tint(c: Color, k: Float = 0.18f) = androidx.compose.ui.graphics.lerp(c, SteelMetal.light, k)
    drawPath(f.rim, Color.Black.copy(alpha = 0.5f), style = Stroke(g.dp(3f), join = StrokeJoin.Round))
    drawPath(
        f.rim,
        Brush.verticalGradient(
            0f to tint(Color(0xFFF7F9FB)), 0.16f to tint(Color(0xFFC3CCD6)), 0.38f to tint(Color(0xFFE6EBF0)),
            0.5f to Color(0xFFFFFFFF), 0.6f to tint(Color(0xFFB4BEC9)), 0.84f to tint(Color(0xFFD9DFE6)), 1f to tint(Color(0xFF9AA5B1)),
            startY = g.y0, endY = g.y1,
        ),
    )
    // Bisel: de un filo casi blanco por fuera a acero más oscuro contra la franja, suavizado.
    clipPath(f.rim) {
        for (i in 0 until RIM_STEPS) {
            val t = (i + 0.5f) / RIM_STEPS
            val c = when {
                t < 0.25f -> androidx.compose.ui.graphics.lerp(Color.White, Color(0xFFE4E9EF), t / 0.25f)
                t < 0.7f -> androidx.compose.ui.graphics.lerp(Color(0xFFE4E9EF), Color(0xFFB9C3CE), (t - 0.25f) / 0.45f)
                else -> androidx.compose.ui.graphics.lerp(Color(0xFFB9C3CE), Color(0xFF7F8B98), (t - 0.7f) / 0.3f)
            }
            drawPath(f.rimSteps[i], tint(c, 0.12f), alpha = 0.55f, style = f.rimStroke)
        }
    }
    // Volumen: más claro por fuera y algo de sombra hacia la franja.
    drawPath(f.rimEdge, Color.White.copy(alpha = 0.75f), style = Stroke(g.dp(1.6f), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(f.outer, Color.Black.copy(alpha = 0.18f), style = Stroke(g.dp(7f), join = StrokeJoin.Round))
}

/** Relleno del valor, de abajo arriba, en metal pulido ([look]) con la punta encendida. */
private fun DrawScope.drawFrameFill(g: GeoPx, mirrored: Boolean, fraction: Float, look: MetalLook, width: Float = g.band, brushed: Boolean = false) {
    if (fraction <= 0f) return
    val f = g.frame(mirrored)
    fun o(x: Float, y: Float) = Offset(g.mirror(x, mirrored), y)
    val level = g.y1 - (g.y1 - g.y0) * fraction
    val span = g.y1 - level
    clipPath(f.band(g, f.filled, level, g.y1, width)) {
        metal(f, look, 1f)
        if (brushed) {
            // Cepillado: rayas finas horizontales de luz y sombra sobre el metal.
            val step = g.dp(2.2f)
            var y = level
            var k = 0
            while (y < g.y1) {
                drawLine(if (k % 3 == 0) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f), Offset(0f, y), Offset(size.width, y), g.dp(0.8f))
                y += step; k++
            }
        }
        // Calor hacia la punta y algo más de sombra abajo: da volumen a la barra.
        drawRect(
            Brush.verticalGradient(
                0f to look.tip.copy(alpha = 0.55f), 0.18f to look.bright.copy(alpha = 0.18f), 0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.30f),
                startY = level, endY = level + maxOf(span, g.dp(60f)),
            ),
            Offset(0f, level), Size(size.width, span),
        )
    }
    // Luz que sale de la barra hacia el centro del indicador, más intensa cuanto más alto el valor.
    val innerX = g.edgeX(level, 1f)
    val clipLeft = if (mirrored) g.w / 2 else 0f
    val clipRight = if (mirrored) g.w else g.w / 2
    val pool = g.band * (3.2f + 2.8f * fraction)
    clipRect(clipLeft, g.y0, clipRight, g.y1) {
        drawCircle(
            Brush.radialGradient(
                0f to look.light.copy(alpha = 0.10f + 0.20f * fraction), 0.5f to look.mid.copy(alpha = 0.05f + 0.08f * fraction), 1f to Color.Transparent,
                center = o(innerX, level), radius = pool,
            ),
            radius = pool, center = o(innerX, level), blendMode = BlendMode.Screen,
        )
    }
    // Punta: filo blanco cálido y un foco suave.
    val tip = o(g.edgeX(level, width / g.band * 0.45f), level)
    val bloom = g.band * 1.3f
    drawCircle(
        Brush.radialGradient(
            0f to look.tip.copy(alpha = 0.55f), 0.25f to look.light.copy(alpha = 0.25f), 1f to Color.Transparent,
            center = tip, radius = bloom,
        ),
        radius = bloom, center = tip, blendMode = BlendMode.Plus,
    )
    drawLine(look.tip, o(g.chevronX(level, 0f), level), o(g.edgeX(level, width / g.band), level), g.dp(3f), StrokeCap.Round)
}

/** Reflejo que recorre la barra hasta el nivel, una y otra vez. */
private fun DrawScope.drawFrameShimmer(g: GeoPx, mirrored: Boolean, fraction: Float, phase: Float, width: Float = g.band) {
    if (fraction <= 0f) return
    val f = g.frame(mirrored)
    val level = g.y1 - (g.y1 - g.y0) * fraction
    val span = g.y1 - level
    clipPath(f.band(g, f.shimmer, level, g.y1, width)) {
        val sy = g.y1 - (span + g.band) * phase
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.22f), Color.Transparent), startY = sy - g.band, endY = sy + g.band),
            Offset(0f, sy - g.band), Size(size.width, g.band * 2), blendMode = BlendMode.Plus,
        )
    }
}

/** Marcas de escala grabadas en la franja y bisel cromado por fuera. */
private fun DrawScope.drawFrameTop(g: GeoPx, mirrored: Boolean, look: MetalLook, marks: List<Float>) {
    val f = g.frame(mirrored)
    // Las puntas de arriba y abajo se oscurecen un poco (barra y bisel), como metal que se aleja de la luz.
    val ends = Brush.verticalGradient(
        0f to Color.Black.copy(alpha = 0.42f), 0.09f to Color.Transparent, 0.91f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.42f),
        startY = g.y0, endY = g.y1,
    )
    drawPath(f.full, ends)
    drawPath(f.rim, ends)
    fun o(x: Float, y: Float) = Offset(g.mirror(x, mirrored), y)
    // Marcas de escala grabadas en la franja: largas en cada cifra, cortas a mitad de camino.
    val ticks = marks + marks.zipWithNext { a, b -> (a + b) / 2 }
    ticks.forEach { fr ->
        val y = g.y1 - (g.y1 - g.y0) * fr
        val major = fr in marks
        val len = g.bandAt(y) * if (major) 0.26f else 0.14f
        val a = o(g.chevronX(y, g.dp(3f)), y); val b = o(g.chevronX(y, len), y)
        drawLine(Color.Black.copy(alpha = 0.45f), a + Offset(0f, g.dp(1.5f)), b + Offset(0f, g.dp(1.5f)), g.dp(2f))
        drawLine(Color.White.copy(alpha = if (major) 0.85f else 0.5f), a, b, g.dp(if (major) 2f else 1.4f))
    }

    // Líneas horizontales arriba y abajo, en plata, que se pierden hacia el centro.
    // Las líneas arrancan del borde de fuera del bisel: son el principio y el fin de la barra.
    val x0 = g.chevronX(g.y0, -g.rimSide)
    val topEnd = x0 + g.w * 0.17f
    val bottomEnd = g.w * 0.5f - g.dp(40f)
    val silver = Color(0xFFC9D6E4)
    // Brillante junto a la barra y apagándose hacia el centro, igual a los dos lados (el degradado
    // empieza en la barra también en el lado reflejado).
    val fade = listOf(silver, Color.Transparent)
    drawLine(Brush.horizontalGradient(fade, o(x0, 0f).x, o(topEnd, 0f).x), o(x0, g.y0), o(topEnd, g.y0), g.dp(2f))
    drawLine(Brush.horizontalGradient(fade, o(x0, 0f).x, o(bottomEnd, 0f).x), o(g.chevronX(g.y1, -g.rimSide), g.y1), o(bottomEnd, g.y1), g.dp(2.5f))

    // Bisel cromado: sombra exterior, cuerpo de plata con reflejos y filo de luz; borde interior de acero.
    val outer = f.outer
    drawPath(outer, Color.Black.copy(alpha = 0.35f), style = Stroke(g.dp(4f), join = StrokeJoin.Round))
    // Cromo con un punto de azul hielo, como el bisel de la franja.
    fun chrome(c: Color, k: Float = 0.25f) = androidx.compose.ui.graphics.lerp(c, SteelMetal.light, k)
    drawPath(
        outer,
        Brush.verticalGradient(
            0f to chrome(Color(0xFFF2F7FC), 0.25f), 0.2f to chrome(Color(0xFF7D91A8)), 0.42f to chrome(Color(0xFFE3ECF5), 0.25f), 0.5f to Color(0xFFFFFFFF),
            0.62f to chrome(Color(0xFF5E6F84)), 0.85f to chrome(Color(0xFFC3D2E2), 0.3f), 1f to chrome(Color(0xFF6A7C92)),
            startY = g.y0, endY = g.y1,
        ),
        style = Stroke(g.dp(2f), join = StrokeJoin.Round),
    )
    val inner = f.inner
    drawPath(inner, Color.Black.copy(alpha = 0.5f), style = Stroke(g.dp(4f)))
    drawPath(
        inner,
        Brush.verticalGradient(listOf(chrome(Color(0xFFB8C7D8)), chrome(Color(0xFF4A5A6E)), chrome(Color(0xFF9AAAC0))), startY = g.y0, endY = g.y1),
        style = Stroke(g.dp(1.6f)),
    )
}

private val EngraveLight = Shadow(Color.White.copy(alpha = 0.45f), Offset(0f, 1.5f), 1.5f)
private val LabelShadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 2f), 8f)

/**
 * Cifra de escala dentro de la franja, junto a su marca, como en el cuadro del iDrive 8. Sobre la
 * parte ya rellena (por debajo de [level]) la cifra queda grabada en el metal, en oscuro con un
 * filo de luz; por encima, en su color con sombra.
 */
private fun DrawScope.drawMark(
    g: GeoPx, tm: TextMeasurer, text: String, fraction: Float, mirrored: Boolean, style: TextStyle, color: Color,
    engraved: Boolean, look: MetalLook,
) {
    val label = tm.measure(text, style)
    val y = g.y1 - (g.y1 - g.y0) * fraction
    // La cifra va centrada en la altura de su marca (el 1 en la raya de 1000 rpm), a la derecha
    // de la raya. Solo la de arriba del todo baja lo justo para no salirse de la franja.
    val cy = y.coerceAtLeast(g.y0 + g.dp(3f) + label.size.height / 2f)
    val cx = g.edgeX(cy, 0.60f)
    val center = g.mirror(cx, mirrored)
    val topLeft = Offset(center - label.size.width / 2f, cy - label.size.height / 2f)
    if (engraved) drawText(label, color = look.dark.copy(alpha = 0.92f), topLeft = topLeft, shadow = EngraveLight)
    else drawText(label, color = color, topLeft = topLeft, shadow = LabelShadow)
}

/** Barra inclinada de segmentos blancos (combustible o aceite) junto al tramo inferior del chevron. */
private fun DrawScope.drawMiniBar(g: GeoPx, tm: TextMeasurer, fraction: Float?, labels: List<String>, mirrored: Boolean, style: TextStyle) {
    val pad = g.dp(34f)
    val yTop = g.ym + g.dp(26f)
    val yBottom = g.y1 - g.dp(22f)
    val bw = g.dp(10f)
    // Franja continua inclinada como el marco; se llena de forma progresiva hasta [fraction].
    fun strip(from: Float, to: Float) = Path().apply {
        val xa = g.edgeX(from, 1f, pad); val xb = g.edgeX(to, 1f, pad)
        moveTo(g.mirror(xa, mirrored), from); lineTo(g.mirror(xa + bw, mirrored), from)
        lineTo(g.mirror(xb + bw, mirrored), to); lineTo(g.mirror(xb, mirrored), to); close()
    }
    drawPath(strip(yBottom, yTop), Color.White.copy(alpha = 0.16f))
    if (fraction != null && fraction > 0f) {
        val yFill = yBottom - (yBottom - yTop) * fraction.coerceIn(0f, 1f)
        val low = fraction < 0.15f
        drawPath(
            strip(yBottom, yFill),
            Brush.verticalGradient(
                if (low) listOf(Color(0xFFFFB347), Color(0xFFE5533D)) else listOf(Color.White, Color(0xFFBFD6EE)),
                startY = yFill, endY = yBottom,
            ),
        )
        // Filo de luz en el nivel.
        val xl = g.edgeX(yFill, 1f, pad)
        drawLine(Color.White, Offset(g.mirror(xl - g.dp(3f), mirrored), yFill), Offset(g.mirror(xl + bw + g.dp(3f), mirrored), yFill), g.dp(2f))
    }
    // Rayas de 1/4 y 3/4 entre las cifras.
    listOf(0.25f, 0.75f).forEach { q ->
        val y = yBottom - (yBottom - yTop) * q
        val x = g.edgeX(y, 1f, pad)
        drawLine(Color.Black.copy(alpha = 0.5f), Offset(g.mirror(x, mirrored), y), Offset(g.mirror(x + bw, mirrored), y), g.dp(1.5f))
    }
    labels.forEachIndexed { i, text ->
        val y = yTop + (yBottom - yTop) * i / (labels.size - 1)
        val label = tm.measure(text, style)
        val x = g.edgeX(y, 1f, pad) + bw + g.dp(10f)
        val left = if (mirrored) g.w - x - label.size.width else x
        drawText(label, color = Color.White, topLeft = Offset(left, y - label.size.height / 2f))
    }
}

@Composable
private fun TabValue(
    value: String, caption: String, modifier: Modifier = Modifier, alignEnd: Boolean, glow: Color, intensity: Float,
    shift: com.cockpitf30.vehicle.Shift? = null,
    below: (@Composable () -> Unit)? = null,
) {
    Column(modifier, horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        Row(verticalAlignment = Alignment.CenterVertically) {
        // Flecha de cambio a la izquierda de la marcha (solo en la pestaña de la marcha).
        if (alignEnd) ShiftArrow(shift, Modifier.size(width = 46.dp, height = 70.dp))
        // Cifra sobre la imagen: sombra oscura para que se lea y, encima, halo del color de su barra.
        Box(Modifier.padding(horizontal = 20.dp)) {
            // iDrive Lux: Plus Jakarta Sans seminegrita, como el «120» del modelo.
            val big = com.cockpitf30.ui.theme.display(if (DriveModes.idriveStyle) 74 else 80, FontWeight.Bold)
            Text(value, style = big.copy(shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 3f), 18f)), color = Cockpit.OnDark, maxLines = 1)
            Text(
                value,
                style = big.copy(shadow = Shadow(glow.copy(alpha = 0.55f + 0.4f * intensity), Offset.Zero, 26f + 20f * intensity)),
                color = Cockpit.OnDark, maxLines = 1,
            )
        }
        }
        Text(
            caption,
            style = if (DriveModes.idriveStyle) androidx.compose.ui.text.TextStyle(fontFamily = com.cockpitf30.ui.theme.Jakarta, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = 1.5.sp)
            else numeric(20, FontWeight.Medium),
            // iDrive Lux: «km/h» y «rpm» en gris plata, como el modelo.
            color = if (!DriveModes.idriveStyle) glow else Cockpit.OnDarkDim,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        // Lo de debajo no ocupa sitio: si no, al aparecer subiría la cifra de la velocidad.
        if (below != null) Box(
            Modifier.layout { m, c ->
                val pl = m.measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
                layout(pl.width, 0) { pl.place(0, 0) }
            },
        ) { below() }
    }
}

/**
 * Lectura de carretera bajo la velocidad: una línea discreta («Subida 6 % · +45 % esfuerzo») que
 * solo aparece cuando la cuesta o el viento se notan y se va con un fundido. Lee su propio estado
 * para no recomponer el cuadro entero cada segundo.
 */
@Composable
private fun RoadNote() {
    val drive by com.cockpitf30.drive.DriveCoach.state.collectAsStateWithLifecycle()
    val label = drive.road?.label
    var last by remember { mutableStateOf("") }
    if (label != null) last = label
    androidx.compose.animation.AnimatedVisibility(
        label != null,
        enter = androidx.compose.animation.fadeIn(tween(700)),
        exit = androidx.compose.animation.fadeOut(tween(1200)),
    ) {
        val up = drive.road?.load?.let { it.slopePct >= 0f } ?: true
        Row(Modifier.padding(start = 24.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(width = 18.dp, height = 12.dp)) {
                // Rampa pequeña: hacia arriba en subida o con más esfuerzo, hacia abajo en bajada.
                val path = Path().apply {
                    if (up) { moveTo(0f, size.height); lineTo(size.width, 0f); lineTo(size.width, size.height) }
                    else { moveTo(0f, 0f); lineTo(size.width, size.height); lineTo(0f, size.height) }
                    close()
                }
                drawPath(path, RoadNoteColor.copy(alpha = 0.85f))
            }
            Spacer(Modifier.width(8.dp))
            Text(last, style = numeric(18, FontWeight.Medium).copy(letterSpacing = 0.5.sp), color = RoadNoteColor, maxLines = 1)
        }
    }
}

/** Cobre apagado: se ve sin competir con la velocidad. */
private val RoadNoteColor = Color(0xFFD9A36B)

private val ShiftUp = Color(0xFF3DDC97)
private val ShiftDown = Color(0xFFFFB238)

/**
 * Flecha de cambio de marcha: doble chevron verde hacia arriba (subir) o ámbar hacia abajo
 * (bajar), con halo y un latido suave. Aparece y se va con un fundido.
 */
@Composable
internal fun ShiftArrow(shift: com.cockpitf30.vehicle.Shift?, modifier: Modifier) {
    var last by remember { mutableStateOf(com.cockpitf30.vehicle.Shift.UP) }
    if (shift != null) last = shift
    androidx.compose.animation.AnimatedVisibility(
        shift != null, modifier,
        enter = androidx.compose.animation.fadeIn(tween(160)) + androidx.compose.animation.scaleIn(tween(160), initialScale = 0.7f),
        exit = androidx.compose.animation.fadeOut(tween(220)),
    ) {
        val up = last == com.cockpitf30.vehicle.Shift.UP
        val color = if (up) ShiftUp else ShiftDown
        val beat by rememberInfiniteTransition(label = "shift").animateFloat(
            0.55f, 1f, infiniteRepeatable(tween(520, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "beat",
        )
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val w = size.width; val h = size.height
            val k = beat
            fun chevron(cy: Float, a: Float) {
                val dy = h * 0.13f * (if (up) -1 else 1)
                val p = Path().apply { moveTo(w * 0.12f, cy - dy); lineTo(w * 0.5f, cy + dy); lineTo(w * 0.88f, cy - dy) }
                drawPath(p, color.copy(alpha = 0.30f * a), style = Stroke(w * 0.30f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round), blendMode = BlendMode.Plus)
                drawPath(p, color.copy(alpha = a), style = Stroke(w * 0.13f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
            // El chevron delantero (en el sentido del cambio) late; el otro queda más tenue.
            val lead = if (up) h * 0.36f else h * 0.64f
            val tail = if (up) h * 0.64f else h * 0.36f
            chevron(tail, 0.45f)
            chevron(lead, k)
        }
    }
}

/**
 * Línea inferior: filo de luz de Athos y hora, surtidor y autonomía a la izquierda; estado y temperatura
 * exterior a la derecha.
 */
@Composable
private fun StatusLine(state: VehicleState, status: SourceStatus, modifier: Modifier = Modifier) {
    if (DriveModes.idriveStyle) { LuxStatusLine(state, status, modifier); return }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AthosStripe(segment = 14.dp)
        Spacer(Modifier.width(18.dp))
        ClockText(style = numeric(28, FontWeight.SemiBold))
        Spacer(Modifier.width(36.dp))
        FuelPump(Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(state.rangeKm?.let { "$it" } ?: "--", style = numeric(28, FontWeight.SemiBold), color = Cockpit.Text)
        Text(" km", style = numeric(18), color = Cockpit.TextDim)
        // Sin coche rojo en el centro: con una puerta abierta ya se abre la pantalla Vehículo.
        Spacer(Modifier.weight(1f))
        Text(
            if (status.connected) "READY" else "SIN DATOS",
            style = MaterialTheme.typography.labelLarge,
            color = if (status.connected) Cockpit.Text else Cockpit.Alert,
        )
        Spacer(Modifier.width(32.dp))
        // La caja CAN del F30 no da la temperatura exterior: si no llega, la del tiempo de la zona.
        val weather by com.cockpitf30.weather.WeatherRepository.state.collectAsStateWithLifecycle()
        val outside = state.outsideTempC ?: weather.forecast?.tempC?.toFloat()
        Text(
            outside?.let { if (state.outsideTempC != null) "%+.1f".format(it) else "%+.0f".format(it) } ?: "--",
            style = numeric(28, FontWeight.SemiBold),
            color = Cockpit.Text,
        )
        Text(" °C", style = numeric(18), color = Cockpit.TextDim)
    }
}

/**
 * Barra de estado del estilo iDrive Lux: hora y autonomía a la izquierda; en el centro la píldora
 * dorada con los radares de la zona (roja si hay uno delante); a la derecha el estado de la caja
 * CAN con su punto (verde CAN OK, rojo SIN DATOS) y la temperatura exterior. Solo datos reales.
 */
@Composable
private fun LuxStatusLine(state: VehicleState, status: SourceStatus, modifier: Modifier = Modifier) {
    val label = androidx.compose.ui.text.TextStyle(fontFamily = com.cockpitf30.ui.theme.Jakarta, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = 1.2.sp)
    val value = androidx.compose.ui.text.TextStyle(fontFamily = com.cockpitf30.ui.theme.Jakarta, fontWeight = FontWeight.Bold, fontSize = 26.sp, fontFeatureSettings = "tnum")
    val unit = androidx.compose.ui.text.TextStyle(fontFamily = com.cockpitf30.ui.theme.Jakarta, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
    val cams by com.cockpitf30.nav.SpeedCameras.state.collectAsStateWithLifecycle()
    Box(modifier) {
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            ClockText(style = value)
            Box(Modifier.padding(horizontal = 18.dp).size(width = 1.dp, height = 20.dp).background(Cockpit.Ink.copy(alpha = 0.18f)))
            FuelPump(Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(state.rangeKm?.let { "$it" } ?: "--", style = value, color = Cockpit.Text)
            Text(" km", style = unit, color = Cockpit.TextDim)
        }
        val ahead = cams.ahead
        val n = cams.near.size
        LuxPill(
            when {
                ahead != null -> "Radar a ${radarDistance(ahead.meters)}"
                n == 1 -> "1 radar en zona"
                n > 1 -> "$n radares en zona"
                else -> "Sin radares cerca"
            },
            Modifier.align(Alignment.Center),
            color = if (ahead != null) Lux.Red else Lux.Gold,
            icon = { radarWaves(it) },
        )
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(if (status.connected) Lux.Green else Lux.Red, androidx.compose.foundation.shape.CircleShape))
            Spacer(Modifier.width(8.dp))
            // «CAN OK» y no «READY»: solo dice que llega la caja CAN, no que el coche esté listo.
            Text(if (status.connected) "CAN OK" else "SIN DATOS", style = label, color = if (status.connected) Cockpit.Text else Lux.Red)
            Box(Modifier.padding(horizontal = 18.dp).size(width = 1.dp, height = 20.dp).background(Cockpit.Ink.copy(alpha = 0.18f)))
            val weather by com.cockpitf30.weather.WeatherRepository.state.collectAsStateWithLifecycle()
            val outside = state.outsideTempC ?: weather.forecast?.tempC?.toFloat()
            Text(outside?.let { if (state.outsideTempC != null) "%+.1f".format(it) else "%+.0f".format(it) } ?: "--", style = value, color = Cockpit.Text)
            Text(" °C", style = unit, color = Cockpit.TextDim)
        }
    }
}

/** Icono de surtidor dibujado con formas simples. */
@Composable
private fun FuelPump(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRoundRect(Cockpit.TextDim, Offset(w * 0.1f, h * 0.1f), Size(w * 0.5f, h * 0.85f), CornerRadius(w * 0.08f))
        drawRect(Cockpit.Background, Offset(w * 0.2f, h * 0.2f), Size(w * 0.3f, h * 0.22f))
        drawLine(Cockpit.TextDim, Offset(w * 0.6f, h * 0.3f), Offset(w * 0.85f, h * 0.45f), w * 0.08f)
        drawLine(Cockpit.TextDim, Offset(w * 0.85f, h * 0.45f), Offset(w * 0.85f, h * 0.8f), w * 0.08f)
    }
}


/**
 * Fichas de cristal bajo la velocidad (consumo y depósito) y bajo la marcha (viaje en curso:
 * distancia y tiempo). Redundan con otras pantallas, pero llenan la vista del coche con datos
 * útiles. El viaje se lee aquí para que sus cambios solo recompongan las fichas.
 */
@Composable
private fun CarInfoChips(avgConsumption: Float?, fuelLevel: Float?, modifier: Modifier, inset: Dp) {
    val trips by com.cockpitf30.vehicle.trip.TripComputer.state.collectAsStateWithLifecycle()
    val trip = trips.current ?: trips.last
    val consumption = avgConsumption ?: trip?.avgConsumption(trips.tankLiters)
    val liters = fuelLevel?.let { (it * trips.tankLiters).roundToInt() }
    val km = trip?.distanceKm
    val minutes = trip?.let { (it.durationMillis / 60_000L).toInt() }
    Box(modifier) {
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = inset, bottom = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InfoChip("CONSUMO", consumption?.let { String.format(java.util.Locale.US, "%.1f", it).replace('.', ',') } ?: "--", "l/100")
            InfoChip("DEPÓSITO", liters?.toString() ?: "--", "l", warn = fuelLevel != null && fuelLevel < 0.15f)
        }
        Row(
            Modifier.align(Alignment.BottomEnd).padding(end = inset, bottom = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InfoChip("VIAJE", km?.let { if (it < 100) String.format(java.util.Locale.US, "%.1f", it).replace('.', ',') else "${it.roundToInt()}" } ?: "--", "km")
            InfoChip("TIEMPO", minutes?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" } ?: "--", "h")
        }
    }
}

/**
 * Fichas de la vista Athoox (antes eran etiquetas unidas al anillo con una línea, de otro estilo):
 * GPS y altitud a la izquierda, fuerza G y CAN a la derecha, justo encima de consumo/depósito y
 * viaje/tiempo, para no tapar el vídeo. Se refrescan dos veces por segundo y solo mientras se ven.
 */
@Composable
private fun AthosChips(visible: () -> Boolean, modifier: Modifier, inset: Dp, canRate: () -> Float) {
    val shown by remember { derivedStateOf(visible) }
    if (!shown) return
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(500); tick++ } }
    // Leer tick aquí hace que las fichas se recompongan con cada refresco y vuelvan a leer los datos.
    if (tick < 0) return
    val route = RouteTracker.state.value
    val tel = com.cockpitf30.vehicle.telemetry.Telemetry.state.value
    val g = kotlin.math.sqrt(tel.longG * tel.longG + tel.latG * tel.latG)
    // Alto de una ficha (rótulo + cifra) más el hueco entre filas.
    val above = 22.dp + 72.dp + 12.dp
    Box(modifier) {
        Row(Modifier.align(Alignment.BottomStart).padding(start = inset, bottom = above), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val acc = route.fix?.accuracyM?.roundToInt()
            InfoChip("GPS", if (route.position != null && acc != null) "±$acc" else "--", if (route.position != null) "m" else "sin señal")
            InfoChip("ALTITUD", tel.altitudeM?.roundToInt()?.toString() ?: "--", "m", accentColor = DriveModes.darkPalette.copper)
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(end = inset, bottom = above), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoChip("FUERZA G", String.format(java.util.Locale.US, "%.2f", g).replace('.', ','), "g")
            InfoChip("CAN", canRate().roundToInt().toString(), "tramas/s", accentColor = DriveModes.darkPalette.copper)
        }
    }
}

private val ChipShape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)

@Composable
private fun InfoChip(caption: String, value: String, unit: String, warn: Boolean = false, accentColor: Color? = null, valueColor: Color? = null) {
    if (DriveModes.idriveStyle) { LuxChip(caption, value, unit, warn, accentColor, valueColor); return }
    val accent = accentColor ?: if (warn) Color(0xFFFFB347) else Cockpit.OnDarkAccent
    Column(
        Modifier
            .width(150.dp)
            .background(Color(0xFF050B14).copy(alpha = 0.58f), ChipShape)
            .border(
                1.dp,
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0.06f), accent.copy(alpha = 0.45f))),
                ChipShape,
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(accent, androidx.compose.foundation.shape.CircleShape))
            Spacer(Modifier.width(7.dp))
            Text(caption, style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp, letterSpacing = 1.sp), color = Color.White.copy(alpha = 0.7f), maxLines = 1)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = numeric(30, FontWeight.SemiBold), color = valueColor ?: if (warn) accent else Cockpit.OnDark, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Text(unit, style = numeric(15, FontWeight.Medium), color = Cockpit.OnDarkDim, maxLines = 1, modifier = Modifier.padding(bottom = 5.dp))
        }
    }
}

private val LuxChipShape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)

/**
 * Ficha de telemetría del estilo iDrive Lux: cristal casi transparente (blanco 3 %), borde fino en
 * degradado, rótulo centrado en versalitas y cifra blanca; las de acento (altitud, CAN…) en oro.
 * Va siempre sobre el panel oscuro del cuadro, también de día.
 */
@Composable
private fun LuxChip(caption: String, value: String, unit: String, warn: Boolean, accentColor: Color?, valueColor: Color?) {
    // Las fichas van siempre sobre cristal oscuro: el oro de noche también de día.
    val gold = if (DriveModes.current == com.cockpitf30.ui.theme.DriveMode.NORMAL) Color(0xFFE2A855) else DriveModes.darkPalette.copperLight
    val tone = valueColor ?: when {
        warn -> Color(0xFFFFB347)
        accentColor != null -> gold
        else -> Color(0xFFF5F7FA)
    }
    Column(
        Modifier
            .width(150.dp)
            .background(Color(0xFF0A0F1A).copy(alpha = 0.62f), LuxChipShape)
            .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.015f))), LuxChipShape)
            .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.05f), tone.copy(alpha = 0.22f))), LuxChipShape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            caption, maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(fontFamily = com.cockpitf30.ui.theme.Jakarta, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.1.sp),
            color = Color(0xFF9AA5B5),
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = numeric(30, FontWeight.SemiBold), color = tone, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Text(unit, style = numeric(15, FontWeight.Medium), color = Color(0xFF9AA5B5), maxLines = 1, modifier = Modifier.padding(bottom = 5.dp))
        }
    }
}

/** Oro de la propuesta en Normal; en Sport/Night, el metal de su paleta (titanio / bronce). */
// Sin rama de día: el panel del cuadro es oscuro siempre en Lux.
private fun luxGold(): Color = when {
    DriveModes.current == com.cockpitf30.ui.theme.DriveMode.NORMAL -> Color(0xFFE2A855)
    else -> DriveModes.darkPalette.copperLight
}


// ------------------------------------------------------------------ cuadro iDrive Lux

/*
 * Marcadores del estilo iDrive Lux, como la imagen del usuario: un corchete curvo «(» con los
 * brazos horizontales arriba y abajo. Por fuera, un filo cromado grueso con las rayas y las cifras;
 * por dentro, la pista grafito que se rellena en oro/cobre desde abajo (con un halo) y un filete
 * fino. Los brazos se prolongan hacia el centro en una línea cromada que se desvanece. Las rpm son
 * el espejo. Se construye en coordenadas del lado izquierdo y el derecho
 * se pinta reflejado (las cifras se colocan aparte para no salir del revés).
 */
private const val LUX_TRACK_W = 24f
private const val LUX_RIM_W = 7f

/**
 * Panel central en iDrive Lux: rectángulo de esquinas redondeadas entre los dos corchetes (como el
 * área del cuadro del modelo), en vez del hexágono que seguía a los chevrons.
 */
private fun luxPanelPath(g: GeoPx, top: Float, bottom: Float): Path {
    val l = g.lux(false).xC0 + g.dp(36f)
    return Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(l, top, g.w - l, bottom, CornerRadius(g.dp(24f)))) }
}

private class LuxGaugePaths(val g: GeoPx) {
    val yT0 = g.y0 + g.dp(32f)
    val yB0 = g.y1 - g.dp(28f)
    val xV0 = g.xv + g.dp(58f)
    val xC0 = g.xv + g.cut + g.dp(112f)

    /**
     * Corchete (solo la curva, de arriba abajo) desplazado [inset] hacia dentro: brazo que gira
     * desde la horizontal, tramo diagonal casi recto y vértice muy redondeado, como la imagen.
     */
    fun bracket(inset: Float): Path {
        val yT = yT0 + inset; val yB = yB0 - inset; val xv = xV0 + inset
        val pts = listOf(
            Offset(xC0, yT), Offset(xC0 - g.dp(40f), yT), Offset(xv, g.ym), Offset(xC0 - g.dp(40f), yB), Offset(xC0, yB),
        )
        val radii = listOf(0f, g.dp(55f), g.dp(75f), g.dp(55f), 0f)
        return Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.lastIndex) {
                val prev = pts[i - 1]; val cur = pts[i]; val next = pts[i + 1]
                fun toward(to: Offset, r: Float): Offset {
                    val d = hypot(to.x - cur.x, to.y - cur.y)
                    val k = minOf(r, d * 0.48f) / d
                    return Offset(cur.x + (to.x - cur.x) * k, cur.y + (to.y - cur.y) * k)
                }
                val a = toward(prev, radii[i]); val b = toward(next, radii[i])
                lineTo(a.x, a.y)
                quadraticBezierTo(cur.x, cur.y, b.x, b.y)
            }
            lineTo(pts.last().x, pts.last().y)
        }
    }

    val center = bracket(0f)
    val rim = bracket(-(LUX_TRACK_W / 2f + LUX_RIM_W / 2f + 2f) * g.density)
    val inner = bracket((LUX_TRACK_W / 2f + 4f) * g.density)
    val fuel = bracket((LUX_TRACK_W / 2f + 22f) * g.density)
    val fuelMeasure = androidx.compose.ui.graphics.PathMeasure().apply { setPath(fuel, false) }
    val measure = androidx.compose.ui.graphics.PathMeasure().apply { setPath(center, false) }
    val rimMeasure = androidx.compose.ui.graphics.PathMeasure().apply { setPath(rim, false) }
    val length = measure.length
    val fill = Path()
    val red = Path()
    val rimY = yT0 - (LUX_TRACK_W / 2f + LUX_RIM_W / 2f + 2f) * g.density
    val rimYB = yB0 + (LUX_TRACK_W / 2f + LUX_RIM_W / 2f + 2f) * g.density

    /** Punto de la curva central para la fracción [f] (0 abajo, 1 arriba) y su normal hacia fuera. */
    fun at(f: Float): Pair<Offset, Offset> {
        val d = length * (1f - f.coerceIn(0f, 1f))
        val p = measure.getPosition(d)
        val t = measure.getTangent(d)
        return p to Offset(t.y, -t.x).let { n -> if (n.x > 0f) Offset(-n.x, -n.y) else n }
    }
}

private inline fun DrawScope.luxSide(g: GeoPx, mirrored: Boolean, block: DrawScope.() -> Unit) {
    if (!mirrored) block() else withTransform({ scale(-1f, 1f, Offset(g.w / 2f, 0f)) }) { block() }
}

/** Pista vacía, filo cromado, brazos y zona roja: fijo (solo cambia con el modo). */
private fun DrawScope.drawLuxGaugeBase(g: GeoPx, mirrored: Boolean, redFrom: Float?) {
    val p = g.lux(mirrored)
    val light = Cockpit.Light
    luxSide(g, mirrored) {
        // Pista grafito.
        drawPath(p.center, Brush.verticalGradient(listOf(Color(0xFF1C2433), Color(0xFF0B0F17), Color(0xFF151B27)), startY = p.yT0, endY = p.yB0), style = Stroke(g.dp(LUX_TRACK_W)))
        drawPath(p.inner, (if (light) Color(0xFF2A3240) else Color.White).copy(alpha = 0.22f), style = Stroke(g.dp(1.3f)))
        // Filo cromado: plata con reflejos, más claro arriba y en el vértice.
        val chrome = if (light) Brush.verticalGradient(
            0f to Color(0xFF9AA4B2), 0.3f to Color(0xFF454D5A), 0.5f to Color(0xFF9AA4B2), 0.7f to Color(0xFF3A414C), 1f to Color(0xFF7D8796),
            startY = p.rimY, endY = p.rimYB,
        ) else Brush.verticalGradient(
            0f to Color(0xFFF4F7FA), 0.28f to Color(0xFF9DA7B4), 0.5f to Color(0xFFEDF1F5), 0.72f to Color(0xFF6E7884), 1f to Color(0xFFC7CED7),
            startY = p.rimY, endY = p.rimYB,
        )
        drawPath(p.rim, chrome, style = Stroke(g.dp(LUX_RIM_W), cap = StrokeCap.Round))
        drawPath(p.rim, Color.White.copy(alpha = if (light) 0.35f else 0.55f), style = Stroke(g.dp(1f)))
        // Brazos: el filo sigue en horizontal hacia el centro y se desvanece.
        val armW = g.dp(150f)
        listOf(p.rimY, p.rimYB).forEach { y ->
            drawLine(
                Brush.horizontalGradient(listOf((if (light) Color(0xFF5A6472) else Color(0xFFDDE3EA)), Color.Transparent), startX = p.xC0, endX = p.xC0 + armW),
                Offset(p.xC0, y), Offset(p.xC0 + armW, y), g.dp(2.2f), StrokeCap.Round,
            )
        }
        // Zona roja sobre el filo, de [redFrom] al final.
        if (redFrom != null) {
            p.red.rewind()
            val len = p.rimMeasure.length
            p.rimMeasure.getSegment(0f, len * (1f - redFrom), p.red, true)
            drawPath(p.red, Color(0xFFFF3B30).copy(alpha = 0.85f), style = Stroke(g.dp(LUX_RIM_W - 2f)))
        }
    }
}

/** Relleno oro/cobre desde abajo hasta [fraction], con halo y la punta encendida. */
private fun DrawScope.drawLuxGaugeFill(g: GeoPx, mirrored: Boolean, fraction: Float, look: MetalLook) {
    if (fraction <= 0.003f) return
    val p = g.lux(mirrored)
    p.fill.rewind()
    val start = p.length * (1f - fraction.coerceIn(0f, 1f))
    p.measure.getSegment(start, p.length, p.fill, true)
    val top = p.measure.getPosition(start)
    luxSide(g, mirrored) {
        drawPath(p.fill, look.light.copy(alpha = 0.22f), style = Stroke(g.dp(LUX_TRACK_W + 16f)), blendMode = BlendMode.Plus)
        drawPath(p.fill, Brush.verticalGradient(listOf(look.bright, look.mid, look.dark), startY = top.y, endY = p.yB0 + g.dp(10f)), style = Stroke(g.dp(LUX_TRACK_W - 4f)))
        drawPath(p.fill, Color.White.copy(alpha = 0.20f), style = Stroke(g.dp(3f)))
        drawCircle(Brush.radialGradient(listOf(look.tip, look.light.copy(alpha = 0.5f), Color.Transparent), top, g.dp(18f)), g.dp(18f), top, blendMode = BlendMode.Plus)
    }
}

/** Rayas de la escala por fuera del filo: largas en cada cifra y cortas entre medias. */
private fun DrawScope.drawLuxTicks(g: GeoPx, mirrored: Boolean, majors: List<Float>) {
    val p = g.lux(mirrored)
    val c = if (Cockpit.Light) Color(0xFF2A3240) else Color(0xFFC9D0D9)
    val r0 = (LUX_TRACK_W / 2f + LUX_RIM_W + 4f) * g.density
    luxSide(g, mirrored) {
        for (i in majors.indices) {
            val (pt, n) = p.at(majors[i])
            drawLine(c.copy(alpha = 0.85f), pt + n * r0, pt + n * (r0 + g.dp(12f)), g.dp(2f))
            if (i < majors.lastIndex) {
                val (pm, nm) = p.at((majors[i] + majors[i + 1]) / 2f)
                drawLine(c.copy(alpha = 0.45f), pm + nm * r0, pm + nm * (r0 + g.dp(7f)), g.dp(1.3f))
            }
        }
    }
}

/** Cifra de la escala por fuera de las rayas: plata (tinta de día), oro si ya se ha pasado, roja en la zona roja. */
/**
 * Combustible en iDrive Lux: franja fina paralela por dentro del tramo inferior del corchete
 * (como las rayas finas del modelo), en vez de la barra inclinada que lo cruzaba.
 * 0 abajo junto al panel, 1 en el vértice.
 */
private fun DrawScope.drawLuxFuel(g: GeoPx, tm: TextMeasurer, fraction: Float?, style: TextStyle) {
    val p = g.lux(false)
    val path = p.fuel
    val m = p.fuelMeasure
    val half = m.length * 0.5f
    val total = m.length
    val stroke = g.dp(5f)
    val day = Cockpit.Light
    val seg = Path()
    m.getSegment(half, total, seg, true)
    drawPath(seg, if (day) Color.Black.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.10f), style = Stroke(stroke, cap = StrokeCap.Round))
    if (fraction != null && fraction > 0f) {
        val f = fraction.coerceIn(0f, 1f)
        val low = f < 0.15f
        val fill = Path()
        m.getSegment(total - (total - half) * f, total, fill, true)
        val c = when {
            low -> Color(0xFFE5533D)
            day -> Color(0xFF3A4352)
            else -> Color(0xFFDDE6F0)
        }
        drawPath(fill, c, style = Stroke(stroke, cap = StrokeCap.Round))
    }
    // «0» y «1» en los extremos, por dentro.
    val color = if (day) Color(0xFF3A4352) else Color(0xFFB9C2CE)
    listOf("0" to total, "1" to half).forEach { (text, d) ->
        val label = tm.measure(text, style)
        val pt = m.getPosition(d)
        val left = if (text == "0") pt.x - label.size.width else pt.x + g.dp(14f)
        val top = if (text == "0") pt.y - label.size.height - g.dp(8f) else pt.y - label.size.height / 2f
        drawText(label, color = color, topLeft = Offset(left, top))
    }
}

private fun DrawScope.drawLuxMark(g: GeoPx, tm: TextMeasurer, text: String, fraction: Float, mirrored: Boolean, style: TextStyle, reached: Boolean, red: Boolean) {
    val p = g.lux(mirrored)
    val label = tm.measure(text, style)
    val (pt, n) = p.at(fraction)
    val r = (LUX_TRACK_W / 2f + LUX_RIM_W + 18f) * g.density + label.size.width / 2f
    val c = pt + n * r
    val cx = g.mirror(c.x, mirrored)
    val day = Cockpit.Light
    // Como el modelo: todas en plata (tinta oscura de día), sin colorear las ya pasadas.
    val color = if (day) Color(0xFF3A4352) else Color(0xFFB9C2CE)
    drawText(label, color = color, topLeft = Offset(cx - label.size.width / 2f, c.y - label.size.height / 2f), shadow = if (day) null else LabelShadow)
}
