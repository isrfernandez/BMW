package com.cockpitf30.ui.components

import androidx.compose.foundation.border
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.nav.RouteTracker
import kotlinx.coroutines.delay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shadow
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.DriveModes
import com.cockpitf30.ui.theme.numeric
import com.cockpitf30.vehicle.SourceStatus
import com.cockpitf30.vehicle.VehicleState
import kotlin.math.sin

// Piezas de texto del cuadro: pestañas de valor, nota de carretera, flecha de cambio, línea de estado y chips.

@Composable
internal fun TabValue(
    value: String, caption: String, modifier: Modifier = Modifier, alignEnd: Boolean, glow: Color, intensity: Float,
    shift: com.cockpitf30.vehicle.Shift? = null,
    /** Fondo claro debajo (el mapa, de día): cifras oscuras y sin halo. */
    onLight: Boolean = false,
    below: (@Composable () -> Unit)? = null,
) {
    Column(modifier, horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        Row(verticalAlignment = Alignment.CenterVertically) {
        // Flecha de cambio a la izquierda de la marcha (solo en la pestaña de la marcha).
        if (alignEnd) ShiftArrow(shift, Modifier.size(width = 46.dp, height = 70.dp))
        // Cifra sobre la imagen: sombra oscura para que se lea y, encima, halo del color de su barra.
        Box(Modifier.padding(horizontal = 20.dp)) {
            val big = numeric(80, FontWeight.Bold)
            if (onLight) Text(value, style = big.copy(shadow = Shadow(Color.White, Offset.Zero, 14f)), color = Cockpit.Text, maxLines = 1)
            else {
            Text(value, style = big.copy(shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 3f), 18f)), color = Cockpit.OnDark, maxLines = 1)
            Text(
                value,
                style = big.copy(shadow = Shadow(glow.copy(alpha = 0.55f + 0.4f * intensity), Offset.Zero, 26f + 20f * intensity)),
                color = Cockpit.OnDark, maxLines = 1,
            )
            }
        }
        }
        Text(
            caption,
            style = numeric(20, FontWeight.Medium),
            color = if (onLight) Cockpit.TextDim else glow,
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
internal fun RoadNote(onLight: Boolean = false) {
    val color = if (onLight) Cockpit.TextDim else RoadNoteColor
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
                drawPath(path, color.copy(alpha = 0.85f))
            }
            Spacer(Modifier.width(8.dp))
            Text(last, style = numeric(18, FontWeight.Medium).copy(letterSpacing = 0.5.sp), color = color, maxLines = 1)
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
internal fun StatusLine(state: VehicleState, status: SourceStatus, modifier: Modifier = Modifier) {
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
internal fun CarInfoChips(avgConsumption: Float?, fuelLevel: Float?, modifier: Modifier, inset: Dp, bottom: Dp = 22.dp) {
    val trips by com.cockpitf30.vehicle.trip.TripComputer.state.collectAsStateWithLifecycle()
    val trip = trips.current ?: trips.last
    val consumption = avgConsumption ?: trip?.avgConsumption(trips.tankLiters)
    val liters = fuelLevel?.let { (it * trips.tankLiters).roundToInt() }
    val km = trip?.distanceKm
    val minutes = trip?.let { (it.durationMillis / 60_000L).toInt() }
    Box(modifier) {
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = inset, bottom = bottom),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InfoChip("CONSUMO", consumption?.let { String.format(java.util.Locale.US, "%.1f", it).replace('.', ',') } ?: "--", "l/100")
            InfoChip("DEPÓSITO", liters?.toString() ?: "--", "l", warn = fuelLevel != null && fuelLevel < 0.15f)
        }
        Row(
            Modifier.align(Alignment.BottomEnd).padding(end = inset, bottom = bottom),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InfoChip("VIAJE", km?.let { if (it < 100) String.format(java.util.Locale.US, "%.1f", it).replace('.', ',') else "${it.roundToInt()}" } ?: "--", "km")
            InfoChip("TIEMPO", minutes?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" } ?: "--", "h")
        }
    }
}

/**
 * Fichas de la vista Athoox, de una línea y arriba del todo (1.0.138): altitud y GPS a la izquierda, rumbo y fuerza G a la
 * derecha, donde antes iban los rótulos de estado. Con un radar delante, su aviso ocupa el sitio de las de la derecha.
 * Se refrescan dos veces por segundo y solo mientras se ven.
 */
@Composable
internal fun AthosChips(visible: () -> Boolean, modifier: Modifier, inset: Dp, top: Dp) {
    val shown by remember { derivedStateOf(visible) }
    if (!shown) return
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(500); tick++ } }
    // Leer tick aquí hace que se vuelvan a leer los datos con cada refresco; solo se rehace la ficha que cambia.
    if (tick < 0) return
    val route = RouteTracker.state.value
    val tel = com.cockpitf30.vehicle.telemetry.Telemetry.state.value
    val ahead = com.cockpitf30.nav.SpeedCameras.state.value.ahead
    val here = route.position != null
    Box(modifier) {
        Row(Modifier.align(Alignment.TopStart).padding(start = inset, top = top), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SlimChip("ALTITUD", tel.altitudeM?.roundToInt()?.toString() ?: "--", "m", copper = true)
            SlimChip("GPS", route.fix?.accuracyM?.roundToInt()?.takeIf { here }?.let { "±$it" } ?: "--", if (here) "m" else "sin señal")
        }
        Row(Modifier.align(Alignment.TopEnd).padding(end = inset, top = top), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (ahead != null) SlimChip("RADAR", radarDistance(ahead.meters), ahead.camera.maxspeed?.let { "límite $it" } ?: "delante", width = 312.dp, alert = true)
            else {
                SlimChip("RUMBO", if (here) compass(route.bearing) else "--", if (here) "${(route.bearing.roundToInt() % 360 + 360) % 360}°" else "", width = 138.dp)
                SlimChip("FUERZA", String.format(java.util.Locale.US, "%.2f", kotlin.math.hypot(tel.longG, tel.latG)).replace('.', ','), "g", width = 162.dp, copper = true)
            }
        }
    }
}

/** Punto cardinal de un rumbo en grados. */
internal fun compass(b: Float) = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")[(((b % 360) + 360) % 360 / 45f).roundToInt() % 8]

/** Ficha de una línea: rótulo, cifra y unidad. */
@Composable
private fun SlimChip(caption: String, value: String, unit: String, width: Dp = 150.dp, copper: Boolean = false, alert: Boolean = false) {
    val accent = if (alert) RadarAlert else if (copper) DriveModes.darkPalette.copper else Cockpit.OnDarkAccent
    Row(
        Modifier.width(width).height(36.dp)
            .background(if (alert) RadarAlert.copy(alpha = 0.22f) else Color(0xFF050B14).copy(alpha = 0.58f), ChipShape)
            .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.05f), accent.copy(alpha = if (alert) 0.9f else 0.4f))), ChipShape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            FitText(caption, style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, letterSpacing = 0.6.sp), color = Color.White.copy(alpha = if (alert) 0.95f else 0.6f), minSp = 9.sp)
        }
        Text(value, style = numeric(21, FontWeight.SemiBold), color = Cockpit.OnDark, maxLines = 1)
        if (unit.isNotEmpty()) Text(" $unit", style = numeric(14, FontWeight.Medium), color = Cockpit.OnDarkDim, maxLines = 1)
    }
}

private val ChipShape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)

@Composable
private fun InfoChip(caption: String, value: String, unit: String, warn: Boolean = false, accentColor: Color? = null, valueColor: Color? = null) {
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
            // Encoge el rótulo si no cabe (con la letra grande, «CONSUMO» se cortaba en «CONSUM»).
            FitText(caption, style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp, letterSpacing = 0.6.sp), color = Color.White.copy(alpha = 0.7f), minSp = 10.sp)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = numeric(30, FontWeight.SemiBold), color = valueColor ?: if (warn) accent else Cockpit.OnDark, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Text(unit, style = numeric(15, FontWeight.Medium), color = Cockpit.OnDarkDim, maxLines = 1, modifier = Modifier.padding(bottom = 5.dp))
        }
    }
}
