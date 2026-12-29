package com.cockpitf30.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.util.Locale
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import com.cockpitf30.system.AppSettings
import com.cockpitf30.ui.components.WeatherCardContent
import com.cockpitf30.ui.components.WeatherScene
import com.cockpitf30.weather.wmoCondition
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.cockpitf30.weather.WeatherRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.ui.components.CardArt
import com.cockpitf30.ui.components.AssistantCardBody
import com.cockpitf30.assistant.VoiceAssistant
import com.cockpitf30.ui.components.CardTheme
import com.cockpitf30.ui.components.ClusterStrip
import com.cockpitf30.ui.components.glassBackground
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import com.cockpitf30.ui.components.glassOverlay
import com.cockpitf30.ui.components.FocusTile
import com.cockpitf30.ui.components.InitialFocus
import com.cockpitf30.ui.components.PanelTitle
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.vehicle.VehicleRepository
import com.cockpitf30.vehicle.VehicleState
import com.cockpitf30.vehicle.trip.TripComputer
import com.cockpitf30.fuel.FuelStations
import com.cockpitf30.ui.theme.numeric
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

/** Tarjeta de la parrilla panorámica: un resumen rápido de una función. */
private class Card(
    val id: String,
    val title: String,
    val subtitle: String,
    val theme: CardTheme,
    val action: (Context) -> Unit,
    val bodyAlignment: Alignment = Alignment.Center,
    val body: (@Composable () -> Unit)? = null,
)

/**
 * Modo mover de las tarjetas. La pulsación larga del iDrive llega por [longPress]; mientras
 * [moving] no es null, el giro de la ruleta mueve esa tarjeta en vez del foco ([step]).
 */
object Reorder {
    val moving = MutableStateFlow<String?>(null)
    val longPress = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    var step: ((Int) -> Unit)? = null
}

/** Posición de la fila de tarjetas y última pulsada, entre visitas al Inicio (mientras viva la app). */
private object CardRowMemory {
    var gridIndex = 0
    var index = 0
    var offset = 0
    var lastId: String? = null
}

private val CARD_WIDTH = 300.dp
/** Alto del cuadro de instrumentos: 3/4 de los 720 dp de la pantalla. */
private val CLUSTER_HEIGHT = 540.dp
private val CARD_GAP = 16.dp

/**
 * Qué parte del Inicio se pinta. [CLASSIC]: cuadro arriba y fila de tarjetas abajo (lo de siempre).
 * Con el diseño de pantalla completa ([HomeLayout.FULL]) se separan: [CLUSTER] es la pantalla
 * principal (solo el cuadro, a toda altura) y [CARDS] la de tarjetas grandes, que abre el botón Home.
 */
enum class HomePart { CLASSIC, CLUSTER, CARDS }

/** Tarjetas grandes de la pantalla de tarjetas (diseño de pantalla completa). */
private const val GRID_COLUMNS = 4
private val GRID_CARD_HEIGHT = 320.dp

@Composable
fun HomeScreen(onOpen: (Screen) -> Unit, part: HomePart = HomePart.CLASSIC) {
    if (part == HomePart.CLUSTER) {
        // Pantalla principal sin botonera inferior: el cuadro ocupa toda la altura.
        LiveCluster(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp))
        return
    }
    // Los datos del coche (10 lecturas por segundo) se leen solo dentro del cuadro ([LiveCluster]):
    // leídos aquí, cada lectura recomponía también todas las tarjetas.
    val weather by WeatherRepository.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    // Diagnóstico solo para el Capi (se vuelve a mirar al cambiar de conductor).
    val profileVersion by com.cockpitf30.assistant.VoiceAssistant.profileVersion.collectAsStateWithLifecycle()
    val capi = remember(profileVersion) { com.cockpitf30.system.Profiles.current(context).capi }
    val cards = remember(capi) {
        listOf(
            // Antes "Música" (ya está en la barra lateral): ahora el asistente de voz «Hola Athos».
            Card("assistant", "Athoox", "Asistente de voz", CardTheme.ASSIST, { VoiceAssistant.tap(it) }),
            // Juego de preguntas (1.0.114): empieza una partida o sigue la que esté en pausa.
            Card("quiz", "Juego", "Preguntas por turnos", CardTheme.QUIZ, { VoiceAssistant.quizOpen(it) }, Alignment.BottomStart) { QuizBody() },
            // Antes "Navegación" (repetida en la barra lateral): ahora la gasolinera más cercana.
            Card("fuel", "Gasolinera", "La más cercana", CardTheme.FUEL, { onOpen(Screen.FUEL) }),
            // Modo de conducción: cada pulsación pasa al siguiente (Normal → Sport → Night).
            // Radares cercanos (barrido) y el tiempo en ruta.
            Card("radar", "Radares", "", CardTheme.RADAR, { onOpen(Screen.ROUTE) }),
            Card("mode", "Modo", "", CardTheme.MODE, { com.cockpitf30.ui.theme.DriveModes.cycle(it) }),
            // Radio por Internet.
            Card("radio", "Radio", "", CardTheme.RADIO, { onOpen(Screen.RADIO) }),
            // Sitios emblemáticos, dónde comer y dónde dormir, por cercanía y popularidad.
            Card("tourism", "Turismo", "Ver, comer y dormir", CardTheme.TOURISM, { onOpen(Screen.TOURISM) }),
            Card("trip", "Datos de viaje", "Duración, km y consumo", CardTheme.TRIP, { onOpen(Screen.TRIP) }, Alignment.BottomStart) { TripBody() },
            Card("weather", "Tiempo", "", CardTheme.WEATHER, { onOpen(Screen.WEATHER) }),
            Card("vehicle", "Vehículo", "iDrive original del coche", CardTheme.VEHICLE, { onOpen(Screen.VEHICLE) }),
            Card("phone", "Teléfono", "Marcador y contactos", CardTheme.PHONE, { onOpen(Screen.PHONE) }),
            // Wi-Fi, Bluetooth, cobertura de la SIM y GPS sin salir de la app.
            Card("connect", "Conexiones", "Wi-Fi, Bluetooth, 4G y GPS", CardTheme.CONNECT, { onOpen(Screen.CONNECTIONS) }, Alignment.BottomStart) { ConnectBody() },
            Card("service", "Mantenimiento", "Aceite, neumáticos e ITV", CardTheme.SERVICE, { onOpen(Screen.MAINTENANCE) }, Alignment.BottomStart) { ServiceBody() },
            Card("diag", "Diagnóstico", "Información técnica y depuración", CardTheme.DIAG, { onOpen(Screen.DIAGNOSTICS) }),
        ).filter { it.id != "diag" || capi }.associateBy { it.id }
    }
    // Quien tenía guardado el orden con "nav" o "music" encuentra la gasolinera o el asistente en el mismo sitio.
    var order by remember(capi) {
        val saved = settings.cardOrder.map { when (it) { "nav" -> "fuel"; "music" -> "assistant"; else -> it } }
        mutableStateOf(CardOrder.merge(CardOrder.insertAfter(saved, "quiz", "assistant"), cards.keys.toList()))
    }
    val fuel = rememberFuelView()
    val moving by Reorder.moving.collectAsStateWithLifecycle()
    var beforeMove by remember { mutableStateOf(order) }
    var focusedId by remember { mutableStateOf<String?>(null) }
    var suppressClick by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val grid = part == HomePart.CARDS
    // La fila recuerda dónde estaba: al volver de una tarjeta no salta al principio.
    val listState = rememberLazyListState(CardRowMemory.index, CardRowMemory.offset)
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState(CardRowMemory.gridIndex)
    DisposableEffect(listState) {
        onDispose {
            if (grid) {
                CardRowMemory.gridIndex = gridState.firstVisibleItemIndex
            } else {
                CardRowMemory.index = listState.firstVisibleItemIndex
                CardRowMemory.offset = listState.firstVisibleItemScrollOffset
            }
        }
    }
    val scope = rememberCoroutineScope()

    fun startMove(id: String) {
        beforeMove = order
        Reorder.moving.value = id
    }
    fun step(dir: Int) {
        val id = Reorder.moving.value ?: return
        val from = order.indexOf(id)
        order = CardOrder.move(order, from, from + dir)
        val to = order.indexOf(id)
        scope.launch {
            if (grid) gridState.animateScrollToItem(to) else listState.animateScrollToItem((to - 1).coerceAtLeast(0))
        }
    }
    fun finish() {
        settings.cardOrder = order
        Reorder.moving.value = null
    }
    fun cancel() {
        order = beforeMove
        Reorder.moving.value = null
    }
    DisposableEffect(Unit) {
        // Durante la transición entre pantallas conviven dos: cada una solo borra su propio manejador.
        val mine: (Int) -> Unit = ::step
        Reorder.step = mine
        onDispose {
            if (Reorder.step === mine) Reorder.step = null
            if (Reorder.moving.value != null) cancel()
        }
    }
    LaunchedEffect(Unit) { Reorder.longPress.collect { focusedId?.let(::startMove) } }
    BackHandler(enabled = moving != null) { cancel() }

    val firstCard = remember { FocusRequester() }
    InitialFocus(firstCard)

    val stepPx = with(LocalDensity.current) { (CARD_WIDTH + CARD_GAP).toPx() }
    val rowPx = with(LocalDensity.current) { (GRID_CARD_HEIGHT + CARD_GAP).toPx() }
    var dragY by remember { mutableFloatStateOf(0f) }

    @Composable
    fun CardItem(id: String, sizeMod: Modifier, animMod: Modifier) {
                val card = cards.getValue(id)
                val isMoving = moving == id
                val wobble = if (isMoving) {
                    rememberInfiniteTransition(label = "wobble").animateFloat(
                        -0.8f, 0.8f, infiniteRepeatable(tween(140), RepeatMode.Reverse), label = "rot",
                    ).value
                } else 0f
                var mod = sizeMod
                    .then(if (isMoving) Modifier.zIndex(1f) else animMod)
                    .graphicsLayer {
                        translationX = if (isMoving) dragX else 0f
                        translationY = if (isMoving && grid) dragY else 0f
                        rotationZ = wobble
                        val s = if (isMoving) 1.05f else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .onFocusChanged { if (it.isFocused) focusedId = id }
                    .pointerInput(id) {
                        // Táctil: pulsación larga y arrastrar; al soltar se guarda el orden.
                        detectDragGesturesAfterLongPress(
                            onDragStart = { suppressClick = true; startMove(id) },
                            onDrag = { change, amount ->
                                change.consume()
                                dragX += amount.x
                                while (dragX > stepPx / 2 && order.indexOf(id) < order.lastIndex) { step(1); dragX -= stepPx }
                                while (dragX < -stepPx / 2 && order.indexOf(id) > 0) { step(-1); dragX += stepPx }
                                if (grid) {
                                    // En la parrilla, arriba/abajo salta una fila entera.
                                    dragY += amount.y
                                    while (dragY > rowPx / 2 && order.indexOf(id) + GRID_COLUMNS <= order.lastIndex) { repeat(GRID_COLUMNS) { step(1) }; dragY -= rowPx }
                                    while (dragY < -rowPx / 2 && order.indexOf(id) - GRID_COLUMNS >= 0) { repeat(GRID_COLUMNS) { step(-1) }; dragY += rowPx }
                                }
                            },
                            onDragEnd = { dragX = 0f; dragY = 0f; finish() },
                            onDragCancel = { dragX = 0f; dragY = 0f; finish() },
                        )
                    }
                // El foco inicial vuelve a la última tarjeta pulsada (pedir foco en la primera
                // desplazaba la fila hasta el principio).
                val focusId = CardRowMemory.lastId?.takeIf { it in order } ?: order.first()
                if (id == focusId) mod = mod.focusRequester(firstCard)
                // En las tarjetas grandes la ilustración va a tamaño completo.
                val artScale = if (grid) 1f else 0.66f
                FocusTile(
                    onClick = {
                        when {
                            suppressClick -> suppressClick = false
                            isMoving -> finish()
                            moving == null -> {
                                CardRowMemory.lastId = id
                                if (grid) {
                                    CardRowMemory.gridIndex = gridState.firstVisibleItemIndex
                                } else {
                                    CardRowMemory.index = listState.firstVisibleItemIndex
                                    CardRowMemory.offset = listState.firstVisibleItemScrollOffset
                                }
                                card.action(context)
                            }
                        }
                    },
                    selected = isMoving,
                    modifier = mod,
                ) {
                    Box(
                        Modifier.fillMaxSize()
                            .drawBehind { glassBackground(card.theme) }
                            // Placa de cristal por encima de la ilustración y del texto.
                            .drawWithContent { drawContent(); glassOverlay(card.theme.to) },
                    ) {
                        if (card.id == "weather") {
                            weather.forecast?.let { f ->
                                val c = wmoCondition(f.code)
                                WeatherScene(c.kind, f.isDay, f.code, Modifier.matchParentSize(), maxParticles = 40, sunAt = Offset(0.17f, 0.24f))
                                // Velo para que el texto se lea sobre la animación.
                                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.55f)))))
                            }
                            WeatherCardContent(weather, animated = weather.forecast != null, compact = true)
                        } else if (card.id == "assistant") {
                            Box(Modifier.matchParentSize().graphicsLayer {
                                scaleX = artScale; scaleY = artScale
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)
                            }) { CardArt(card.theme) }
                            AssistantCardBody()
                        } else if (card.id == "radar") {
                            RadarCardBody()
                        } else if (card.id == "radio") {
                            RadioCardBody()
                        } else if (card.id == "mode") {
                            val mode = com.cockpitf30.ui.theme.DriveModes.current
                            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
                                Text("COLORES ATHOOX", style = MaterialTheme.typography.labelMedium, color = Cockpit.TextDim)
                                Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)) {
                                    ModeFace(mode, active = true, lit = true, glow = { 0.6f }, hint = "OK: siguiente modo")
                                }
                            }
                        } else if (card.id == "fuel") {
                            Box(Modifier.matchParentSize().graphicsLayer {
                                scaleX = artScale; scaleY = artScale
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)
                            }) { CardArt(card.theme) }
                            FuelCardBody(fuel)
                        } else {
                            // Tarjetas bajas: la ilustración se reduce hacia la esquina superior derecha.
                            Box(Modifier.matchParentSize().graphicsLayer {
                                scaleX = artScale; scaleY = artScale
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)
                            }) { CardArt(card.theme) }
                            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
                                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = card.bodyAlignment) {
                                    card.body?.invoke()
                                }
                                Text(card.title, style = MaterialTheme.typography.headlineSmall)
                                Text(card.subtitle, style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim)
                            }
                        }
                        if (isMoving) MoveHint(Modifier.align(Alignment.TopCenter))
                    }
                }
    }

    if (grid) {
        Column(Modifier.fillMaxSize().padding(top = 6.dp)) {
            PanelTitle("Tarjetas", Modifier.padding(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 4.dp))
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                androidx.compose.foundation.lazy.grid.GridCells.Fixed(GRID_COLUMNS),
                Modifier.weight(1f).fillMaxWidth().onPreviewKeyEvent { e ->
                    if (moving == null || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionLeft -> { step(-1); true }
                        Key.DirectionRight -> { step(1); true }
                        Key.DirectionUp -> { repeat(GRID_COLUMNS) { step(-1) }; true }
                        Key.DirectionDown -> { repeat(GRID_COLUMNS) { step(1) }; true }
                        else -> false
                    }
                },
                state = gridState,
                contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
                verticalArrangement = Arrangement.spacedBy(CARD_GAP),
            ) {
                items(order.size, key = { order[it] }) { i ->
                    CardItem(order[i], Modifier.fillMaxWidth().height(GRID_CARD_HEIGHT), Modifier.animateItem())
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(top = 6.dp, bottom = 8.dp)) {
        // El cuadro (mapa e indicadores) ocupa tres cuartos de la altura (540 de 720 dp); las tarjetas, el resto.
        LiveCluster(Modifier.fillMaxWidth().height(CLUSTER_HEIGHT).padding(horizontal = 12.dp))
        Spacer(Modifier.height(2.dp))
        LazyRow(
            Modifier.weight(1f).fillMaxWidth().onPreviewKeyEvent { e ->
                // En modo mover, el joystick izquierda/derecha también mueve la tarjeta.
                if (moving == null || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { step(-1); true }
                    Key.DirectionRight -> { step(1); true }
                    else -> false
                }
            },
            state = listState,
            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
        ) {
            itemsIndexed(order, key = { _, id -> id }) { _, id ->
                CardItem(id, Modifier.width(CARD_WIDTH).fillMaxHeight(), Modifier.animateItem())
            }
        }
    }
}

/** Tarjeta de radio: lo que suena por Internet y si está sonando. */
@Composable
private fun RadioCardBody() {
    val st by com.cockpitf30.radio.Radio.state.collectAsStateWithLifecycle()
    val c = sourceColor(st.source)
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).background(if (st.playing) c else Cockpit.TextDim, androidx.compose.foundation.shape.RoundedCornerShape(5.dp)))
            Text("  " + st.source.label.uppercase(), style = MaterialTheme.typography.labelMedium, color = c)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
            Text(st.station?.name ?: "Elige emisora", style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text("Radio", style = MaterialTheme.typography.headlineSmall)
        Text(
            (if (st.playing) st.nowPlaying ?: "Sonando" else "Parada") + if (st.ducked) " · bajada" else "",
            style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** El cuadro con los datos del coche en vivo: solo él se recompone con cada lectura. */
@Composable
private fun LiveCluster(modifier: Modifier) {
    val state by VehicleRepository.state.collectAsStateWithLifecycle()
    val status by VehicleRepository.status.collectAsStateWithLifecycle()
    ClusterStrip(state, status, modifier)
}

/**
 * Tarjeta de radares: barrido a la derecha y, a la izquierda, el aviso (distancia y límite) o
 * cuántos hay cerca y el resumen del tiempo en ruta.
 */
@Composable
private fun RadarCardBody() {
    val cams by com.cockpitf30.nav.SpeedCameras.state.collectAsStateWithLifecycle()
    val route by com.cockpitf30.weather.RouteWeather.state.collectAsStateWithLifecycle()
    val ahead = cams.ahead
    Row(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Text(if (ahead != null) "RADAR DELANTE" else "RADARES", style = MaterialTheme.typography.labelMedium, color = if (ahead != null) com.cockpitf30.ui.components.RadarAlert else Cockpit.TextDim)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
                if (ahead != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(com.cockpitf30.ui.components.radarDistance(ahead.meters), style = numeric(30, FontWeight.Medium), maxLines = 1)
                        ahead.camera.maxspeed?.let { Spacer(Modifier.width(8.dp)); com.cockpitf30.ui.components.SpeedSign(it, 40.dp) }
                    }
                }
            }
            com.cockpitf30.ui.components.FitText(
                if (ahead == null) cams.near.firstOrNull()?.let { "A ${com.cockpitf30.ui.components.radarDistance(it.meters)}" } ?: "Sin radares" else (ahead.camera.kind ?: "Radar fijo"),
                Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineSmall,
            )
            Text(route.summary ?: "Tiempo en ruta", style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        com.cockpitf30.ui.components.RadarScope(cams, Modifier.size(104.dp), rangeM = 2000f, rings = listOf(1000f, 2000f), labels = false)
    }
}

/** Indicación del modo mover sobre la tarjeta. */
@Composable
private fun MoveHint(modifier: Modifier = Modifier) {
    Row(
        modifier.padding(top = 10.dp).background(Cockpit.Blue.copy(alpha = 0.9f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("◀  Gira o arrastra  ▶   OK para soltar", style = MaterialTheme.typography.labelLarge, color = Cockpit.Text)
    }
}

/**
 * Tarjeta de la gasolinera más cercana: distancia en grande, marca (rótulo) y dirección.
 * Sin ubicación o sin datos, dice qué falta.
 */
@Composable
private fun FuelCardBody(view: FuelView) {
    val n = view.near.firstOrNull()
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
        // Siempre en una línea: con letra muy grande se acorta para no comerse la distancia.
        val big = com.cockpitf30.ui.theme.DriveModes.textSize == com.cockpitf30.ui.theme.TextSize.XLARGE
        Text(
            if (big) "GASOLINERA CERCANA" else "GASOLINERA MÁS CERCANA",
            style = MaterialTheme.typography.labelMedium, color = Cockpit.TextDim, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
            if (n != null) {
                Text(FuelStations.formatDistance(n.meters), style = numeric(34, FontWeight.Medium), maxLines = 1)
            }
        }
        if (n != null) {
            com.cockpitf30.ui.components.FitText(n.station.brand, Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineSmall)
            Text(place(n.station), style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Text("Gasolineras", style = MaterialTheme.typography.headlineSmall)
            Text(
                when {
                    view.position == null -> "Esperando ubicación"
                    view.state.loading -> "Descargando estaciones…"
                    view.state.error != null -> "Sin datos (${view.state.error})"
                    else -> "Ninguna cerca"
                },
                style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Kilómetros y duración del viaje en curso (o del último), con ancho fijo para que no salten. */
@Composable
private fun TripBody() {
    val trips by TripComputer.state.collectAsStateWithLifecycle()
    val trip = trips.current ?: trips.last
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
        Metric(trip?.let { km(it.distanceKm) } ?: "--", "km", 96.dp)
        Metric(trip?.let { hm(it.durationMillis) } ?: "--", if (trips.current != null) "h · en curso" else "h · último", 150.dp)
    }
}

/** Wi-Fi y cobertura de la SIM de un vistazo (se mira cada 5 s mientras se ve la tarjeta). */
@Composable
private fun ConnectBody() {
    val context = LocalContext.current
    var snap by remember { mutableStateOf(com.cockpitf30.system.Connectivity.snapshot(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(5000)
            snap = com.cockpitf30.system.Connectivity.snapshot(context)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (snap.cell.simReady) {
            com.cockpitf30.ui.screens.Bars(snap.cell.level, Modifier.size(width = 26.dp, height = 20.dp))
            Text(snap.cell.tech ?: "SIM", style = MaterialTheme.typography.titleLarge, maxLines = 1)
        }
        if (snap.wifi.ssid != null) {
            com.cockpitf30.ui.screens.Bars(snap.wifi.level, Modifier.size(width = 26.dp, height = 20.dp))
            Text(snap.wifi.ssid!!, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.width(110.dp))
        }
        if (!snap.cell.simReady && snap.wifi.ssid == null) Text(if (snap.net.internet) "Internet" else "Sin Internet", style = MaterialTheme.typography.titleLarge, color = Cockpit.TextDim)
    }
}

/** Lo más urgente del mantenimiento, con su color. */
@Composable
private fun ServiceBody() {
    val context = LocalContext.current
    val st = remember { com.cockpitf30.vehicle.Maintenance.mostUrgent(com.cockpitf30.ui.screens.serviceStatuses(AppSettings(context))) }
    Column {
        Text(st?.item?.label ?: "Sin datos", style = MaterialTheme.typography.labelMedium, color = Cockpit.TextDim, maxLines = 1)
        // iDrive Lux: el verde de «al día» sobre la tarjeta turquesa no se leía. Al día va en el color
        // del texto; solo «pronto» (ámbar) y «toca ya» (rojo) se colorean.
        val c = st?.let {
            if (com.cockpitf30.ui.theme.DriveModes.idriveStyle && it.level == com.cockpitf30.vehicle.ServiceLevel.OK) Cockpit.Text
            else com.cockpitf30.ui.screens.serviceColor(it.level)
        }
        Text(st?.text ?: "Pon los km", style = MaterialTheme.typography.titleLarge, maxLines = 1, color = c ?: Cockpit.TextDim)
    }
}

@Composable
private fun Metric(value: String, unit: String, width: Dp) {
    // Cifra y unidad en la misma línea: la tarjeta es baja.
    Row(Modifier.width(width), verticalAlignment = Alignment.Bottom) {
        Text(value, style = com.cockpitf30.ui.theme.numeric(28, FontWeight.Medium), textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(1f))
        Text(" $unit", style = MaterialTheme.typography.labelMedium, color = Cockpit.TextDim, maxLines = 1, modifier = Modifier.padding(bottom = 4.dp))
    }
}

internal const val GOOGLE_MAPS = "com.google.android.apps.maps"

/**
 * Abre la app Google Maps instalada (no la web) centrada en la posición actual. Sin posición
 * conocida, o si ya está navegando, la abre normal (Maps se centra solo en la ubicación). Si no está instalada,
 * cualquier app de mapas con un aviso.
 */
internal fun openMaps(context: Context) {
    val pm = context.packageManager
    val maps = pm.getLaunchIntentForPackage(GOOGLE_MAPS)
    if (maps == null) {
        Toast.makeText(context, "Google Maps no está instalado", Toast.LENGTH_SHORT).show()
        launch(context, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")))
        return
    }
    val here = WeatherRepository.lastKnownLocation(context)
    // Con una ruta en marcha, abrir Maps con un «geo:» es pedirle otra cosa, y pregunta
    // «¿Continuar con la navegación?». Se abre tal cual estaba, sin intent nuevo.
    val navigating = com.cockpitf30.nav.MapsGuidanceState.current.value != null
    val intent = if (here != null && !navigating) {
        Intent(Intent.ACTION_VIEW, Uri.parse("geo:%.6f,%.6f?z=16".format(Locale.US, here.latitude, here.longitude)))
            .setPackage(GOOGLE_MAPS)
    } else {
        maps
    }
    // Pantalla dividida: Maps en la otra mitad, si el sistema lo permite (si no, lo ignora).
    if (com.cockpitf30.system.AppSettings(context).splitScreenMaps) {
        intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
    }
    launch(context, intent)
}

/**
 * Pasa la pantalla al iDrive original del coche, igual que el botón del lanzador de la radio:
 * la actividad OsuInfoActivity de CarCanbus manda a la caja CAN la orden de enseñar el vídeo del
 * iDrive y se cierra. Allí, con la ruleta, está «Estado del vehículo» (neumáticos, puertas…).
 * Para volver, el botón de inicio o atrás de la radio.
 */
internal fun openOriginalBmw(context: Context) {
    val candidates = listOf(
        "android.car.app.canbus" to "android.car.app.canbus.instance.osuwy.activity.OsuInfoActivity",
        "android.car.app.video_original" to "android.car.app.video_original.OriginalMain",
        "android.car.app.canbus" to "android.car.app.canbus.activity.MainActivity",
    )
    for ((pkg, cls) in candidates) {
        try {
            context.startActivity(Intent().setClassName(pkg, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Exception) {
        }
    }
    Toast.makeText(context, "No encuentro la app del coche original", Toast.LENGTH_SHORT).show()
}

internal fun openMusic(context: Context) = launch(
    context,
    context.packageManager.getLaunchIntentForPackage("com.spotify.music")
        ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC),
)

internal fun launch(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

enum class Screen(/** Para el informe de fluidez. */ val label: String) {
    HOME("Inicio"), CARDS("Tarjetas"), VEHICLE("Vehículo"), TRIP("Viaje"), APPS("Apps"), DIAGNOSTICS("Diagnóstico"), SETTINGS("Ajustes"),
    WEATHER("Tiempo"), PHONE("Teléfono"), FUEL("Gasolineras"), PERFORMANCE("Rendimiento"), ROUTE("Ruta"), MAINTENANCE("Mantenimiento"),
    RADIO("Radio"), TOURISM("Turismo"), CONNECTIONS("Conexiones"), QUIZ("Juego"),
}

/** Aviso en la tarjeta del juego cuando hay una partida a medias. */
@Composable
private fun QuizBody() {
    val game by com.cockpitf30.assistant.Quiz.game.collectAsStateWithLifecycle()
    if (game?.over == false) Text("Partida a medias", style = MaterialTheme.typography.labelLarge, color = CardTheme.QUIZ.to)
}
