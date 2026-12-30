package com.cockpitf30.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.graphics.graphicsLayer
import com.cockpitf30.R
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.cockpitf30.ui.theme.DriveMode
import com.cockpitf30.ui.theme.DriveModes
import com.cockpitf30.ui.theme.numeric
import com.cockpitf30.vehicle.VehicleRepository
import com.cockpitf30.vehicle.SourceStatus
import com.cockpitf30.vehicle.VehicleState
import com.cockpitf30.vehicle.GearEstimator
import kotlin.math.abs
import kotlin.math.sin

internal val Cyan: Color get() = when (DriveModes.current) {
    DriveMode.NORMAL -> Color(0xFF29B6F6)
    DriveMode.SPORT -> Color(0xFFFF4A3A)
    DriveMode.NIGHT -> Color(0xFFFFB238)
}
/** Halo de las cifras grandes, del color de su marcador. */
private val SpeedGlow: Color get() = SpeedMetal.light
private val RpmGlow: Color get() = SteelMetal.light

/** Marcas de velocidad. Escala no lineal: 0–150 ocupa más recorrido que 150–250, como en el iDrive. */
private val SPEED_MARKS = listOf(0, 30, 60, 90, 120, 150, 200, 250)
private fun speedFraction(kmh: Int): Float {
    val v = kmh.coerceIn(0, 250)
    return if (v <= 150) v / 150f * 0.625f else 0.625f + (v - 150) / 100f * 0.375f
}

internal fun speedFromFraction(f: Float): Int =
    (if (f <= 0.625f) f / 0.625f * 150f else 150f + (f - 0.625f) / 0.375f * 100f).roundToInt()

private const val RPM_MAX = 8000

/** Altura (0..1) de cada cifra de la escala, para grabar las marcas en la franja. */
internal val SPEED_FRACTIONS = SPEED_MARKS.map(::speedFraction)
internal val RPM_FRACTIONS = (0..8).map { it * 1000f / RPM_MAX }

/**
 * Cuadro de instrumentos estilo iDrive 8: marcos en chevron cian (velocidad) y rojo (rpm) con las
 * cifras por fuera, panel central con la imagen del coche en vista 3/4 (cerrado o con lo abierto en rojo) y sus indicadores,
 * velocidad y marcha en pestañas oscuras, combustible y aceite, y una línea de estado debajo.
 * Lo que no llega se muestra "--".
 */
@Composable
fun ClusterStrip(state: VehicleState, status: SourceStatus, modifier: Modifier = Modifier) {
    // Los datos llegan cada ~137 ms: la aguja sigue moviéndose entre uno y otro (ver NeedleMotion).
    val realSpeed by rememberNeedle(state.speedKmh?.let(::speedFraction) ?: 0f)
    val realRpm by rememberNeedle(((state.rpm ?: 0).coerceIn(0, RPM_MAX)).toFloat() / RPM_MAX)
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
    // 1.0.97: «Ver la intro» lo repite todo como al arrancar, también el barrido (el usuario).
    LaunchedEffect(Unit) {
        ClusterIntro.replay.collect { n ->
            if (n <= ClusterIntro.sweepReplayHandled) return@collect
            ClusterIntro.sweepReplayHandled = n
            delay(1_500)
            doSweep()
        }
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
    // Athoox, después el coche y otra vez Athoox (1.0.109, antes acababa en el mapa). Deslizando u OK
    // se pasa de una a otra y se queda donde se deje, también al volver de otra pantalla.
    // Si se llega con el botón Home, se abre en la vista Athoox.
    var target by remember { mutableIntStateOf(if (!ClusterIntro.done || ClusterIntro.takeAthosRequest()) -1 else ClusterIntro.lastPage) }
    val page = remember { Animatable(target.toFloat()) }
    val scope = rememberCoroutineScope()
    fun choose(to: Int) {
        val t = to.coerceIn(-1, 1)
        target = t
        ClusterIntro.lastPage = t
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
            ClusterIntro.lastPage = -1
            target = -1
            page.animateTo(-1f, tween(900, easing = FastOutSlowInEasing))
        }
    }
    val knob = rememberKnobStop()
    // Modo demo: enseña cada vista del centro (sin el sonido de la vista Athos).
    val demoPage = DemoTour.clusterPage
    LaunchedEffect(demoPage) {
        val p = demoPage ?: return@LaunchedEffect
        target = p
        ClusterIntro.done = true
        page.animateTo(p.toFloat(), tween(600, easing = FastOutSlowInEasing))
    }
    val athosVoice = remember { AthosVoice() }
    // Para el informe de fluidez: qué página del cuadro se ve.
    LaunchedEffect(Unit) {
        try {
            androidx.compose.runtime.snapshotFlow { page.value }.collect { p ->
                com.cockpitf30.system.FrameStats.page = if (p < -0.5f) "Athoox" else if (p > 0.5f) "mapa" else "coche"
            }
        } finally { com.cockpitf30.system.FrameStats.page = null }
    }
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
            .knobStop(knob)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                // OK pasa a la siguiente: Athos → coche → mapa → Athos.
                choose(if (target == 1) -1 else target + 1)
            },
    ) {
        // Mismo cuadro anguloso con profundidad en Athoox y en iDrive Lux (el usuario lo pidió en ambos).
        val luxShape = true
        val g = remember(maxWidth, maxHeight, luxShape) { Geometry(maxWidth, maxHeight, luxShape) }
        // Cada capa captura solo los datos que pinta: la velocidad cambia 10 veces por segundo y no
        // debe repintar el coche ni las cifras.
        val rangeKm = state.rangeKm
        val fuelLevel = state.fuelLevel
        // Mantenimiento más urgente (aceite, neumáticos o ITV), para el marcador bajo el coche.
        // Se recalcula al cambiar la autonomía (más o menos cada pocos km), no en cada fotograma.
        val service = remember(rangeKm) {
            runCatching { com.cockpitf30.vehicle.Maintenance.mostUrgent(com.cockpitf30.ui.screens.serviceStatuses(com.cockpitf30.system.AppSettings(ctx))) }.getOrNull()
                ?.takeIf { it.level != com.cockpitf30.vehicle.ServiceLevel.UNKNOWN }
        }
        // 1.0.96: el mantenimiento va en el panel, a la izquierda del coche y en simetría con la
        // autonomía (antes era una ficha junto a la marcha que pisaba la autonomía). La temperatura
        // exterior, que ocupaba ese sitio, ya está en la base.
        val serviceMark = remember(service) {
            service?.let { sv ->
                val (value, unit) = serviceValue(sv)
                val color = when (sv.level) {
                    com.cockpitf30.vehicle.ServiceLevel.DUE -> Color(0xFFFF5A46)
                    com.cockpitf30.vehicle.ServiceLevel.SOON -> Color(0xFFFFC94D)
                    else -> Color(0xFF3DDC97)
                }
                ServiceMark(serviceCaption(sv.item), value, unit, color)
            }
        }
        val scene = remember(homeRes, trianglesRes) { CarScene(homeRes, trianglesRes) }
        val frameEmpty = ImageBitmap.imageResource(com.cockpitf30.R.drawable.cuadro_vacio)
        val frameCanal = ImageBitmap.imageResource(com.cockpitf30.R.drawable.cuadro_canal)
        // El cuadro se pinta en capas independientes: cada una solo se vuelve a dibujar cuando cambia
        // lo suyo. Antes un único lienzo repintaba todo (coche, mapa, marcos, cifras) en cada
        // fotograma por el destello de las barras; ahora ese destello es una capa mínima.
        val geoCache = remember { GeoCache() }
        // Qué cifras de la escala quedan ya cubiertas por el relleno (una máscara de bits): la capa
        // de cifras solo se repinta cuando la aguja cruza una marca, no en cada fotograma.
        val speedEngraved by remember { derivedStateOf { engravedMask(SPEED_FRACTIONS, speed) } }
        val rpmEngraved by remember { derivedStateOf { engravedMask(RPM_FRACTIONS, rpm) } }
        // 1) Panel central: coche o mapa. Con el coche a la vista no se repinta nunca.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            tileVersion // se vuelve a dibujar cuando llega una tesela
            val geo = geoCache.get(g, this)
            val pg = page.value
            // Posición, zoom y fase solo se leen si el mapa se ve: el mapa se mueve sin recomponer el cuadro.
            val map = if (pg > 0f) smooth.value.let { now -> MapFrame(route, now.position, now.bearing, zoom, phase) }
            else MapFrame(route, route.position, route.bearing, 17f, 0f)
            drawPanel(geo, scene, rangeKm, serviceMark, measurer, overlay, pg, map, mapText, focused)
        }
        // 1a) Vídeo del cristal de Athos, recortado al panel y deslizándose con la página.
        AthosVideo(g, maxWidth, geoCache, athosVoice) { page.value }
        // Fichas de abajo: con la imagen fija, dentro de la pantalla interior y sin tocar su borde.
        val chipBottom = imagePanel(g, maxWidth)?.let { (_, t, _, h) -> g.frameBottom - (t + h) + 12.dp } ?: 22.dp
        // 1b) Vista Athoox: la voz sobre el vídeo; solo pinta mientras se ve, entrando por la izquierda.
        val veil = DriveModes.videoScene != com.cockpitf30.ui.theme.VideoScene.ADVANCED
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val pg = page.value
            if (pg >= 0f) return@Canvas
            val geo = geoCache.get(g, this)
            drawAthosPanel(geo, pg, athosVoice, veil, focused)
        }
        // 2) Marco (imagen fija, barras vacías en grafito).
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val geo = geoCache.get(g, this)
            drawFrameImage(geo.fm, frameEmpty)
        }
        // 3) Relleno de velocidad y rpm: solo cuando se mueve la aguja.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val geo = geoCache.get(g, this)
            drawFrameImageFill(geo.fm, frameCanal, speedBar(geo, speed), right = false, geo.y0, geo.y1, barTint(speedTone(speed)))
            drawFrameImageFill(geo.fm, frameCanal, rpmBar(geo, rpm), right = true, geo.y0, geo.y1, barTint(rpm))
        }
        // 4) Cifras de la escala y combustible: casi fijo.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val geo = geoCache.get(g, this)
            // Ni el 0 ni lo de arriba del todo (250 / 8) se rotulan: no caben y nunca se llega ahí.
            // Las cifras ya alcanzadas van en cobre; solo se repinta cuando cambia cuáles son.
            val sMask = speedEngraved
            SPEED_MARKS.forEachIndexed { i, v ->
                if (i > 0 && i < SPEED_MARKS.lastIndex) drawMark(geo, measurer, "$v", speedBar(geo, SPEED_FRACTIONS[i]), false, scaleStyle, sMask and (1 shl i) != 0)
            }
            val rMask = rpmEngraved
            (1..7).forEach { k ->
                drawMark(geo, measurer, "$k", rpmBar(geo, RPM_FRACTIONS[k]), true, scaleStyle, rMask and (1 shl k) != 0)
            }

            // Solo combustible: la temperatura del aceite no llega por ninguna vía (ni CAN ni radio).
            drawLuxFuelBar(geo, fuelLevel)
        }

        // Velocidad y marcha en pestañas oscuras sobre el panel, con halo del color de su barra.
        Row(
            Modifier.fillMaxWidth().height(g.frameBottom).padding(top = g.frameTop + 30.dp, bottom = 110.dp + (chipBottom - 22.dp) * 1.6f)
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
            // 1.0.129: de día el mapa es claro y las cifras blancas no se leían encima: allí van oscuras.
            val overMap by remember { derivedStateOf { page.value > 0.5f } }
            val onLight = overMap && com.cockpitf30.ui.theme.Cockpit.Light
            TabValue(shownSpeed?.toString() ?: "--", "km/h", Modifier.weight(1f), alignEnd = false, glow = SpeedGlow, intensity = speedGlow, onLight = onLight, below = { RoadNote(onLight) })
            Spacer(Modifier.weight(1.5f))
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                // Ancho fijo: si no, la ficha de al lado bailaba cada vez que cambiaban las cifras de
                // rpm o aparecía la flecha de cambio (era lo que movía la vista).
                Box(Modifier.width(300.dp), contentAlignment = Alignment.CenterEnd) {
                    // En el barrido, la cifra grande son las rpm, como la velocidad al otro lado: la marcha se
                    // quedaba quieta («--») y parecía que las rpm no se movían.
                    val sweeping by remember { derivedStateOf { sweep.value > 0f } }
                    TabValue(if (sweeping) "$shownRpm" else gearText ?: "--", if (sweeping) "rpm" else shownRpm?.let { "$it rpm" } ?: "-- rpm", alignEnd = true, glow = RpmGlow, intensity = rpmGlow, shift = shift, onLight = onLight)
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
            bottom = chipBottom,
        )
        // Vista Athoox: altitud, GPS, rumbo y fuerza G en fichas de una línea, arriba, para no tapar a Athoox.
        AthosChips(
            { page.value < -0.4f },
            Modifier.fillMaxWidth().height(g.frameBottom)
                .graphicsLayer { alpha = (-page.value * 1.6f - 0.6f).coerceIn(0f, 1f) },
            inset = g.contentInset + 34.dp,
            top = (imagePanel(g, maxWidth)?.get(1) ?: g.frameTop) + 14.dp,
        )
        StatusLine(
            state, status,
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(g.statusHeight)
                .padding(start = g.scaleWidth - 10.dp, end = g.scaleWidth - 10.dp, top = 8.dp),
        )
    }
}

/** Presentación del Inicio: Athoox, el coche unos segundos y otra vez Athoox. */
object ClusterIntro {
    /** Vista Athoox al arrancar y después el coche, antes de volver a ella. */
    const val ATHOS_MIN_MS = 10_000L
    const val ATHOS_MAX_MS = 35_000L
    /** Callado al menos esto (tras el mínimo) para pasar al coche. */
    const val QUIET_MS = 1_500L
    const val CAR_MS = 8_000L
    /** Motor parado al menos esto para repetir el barrido al arrancarlo. */
    const val ENGINE_OFF_MS = 5_000L
    @Volatile var done = false
    /** Vista en la que se quedó el cuadro, para volver a ella desde otra pantalla. */
    @Volatile var lastPage = -1
    /** «Ver la intro»: cada vez que sube, el cuadro vuelve a empezar por la vista Athoox. */
    val replay = kotlinx.coroutines.flow.MutableStateFlow(0)
    @Volatile var replayHandled = 0
    /** Última «Ver la intro» cuyo barrido de agujas ya se hizo. */
    @Volatile var sweepReplayHandled = 0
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
