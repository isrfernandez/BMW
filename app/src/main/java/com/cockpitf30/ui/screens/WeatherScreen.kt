package com.cockpitf30.ui.screens

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.system.AppSettings
import com.cockpitf30.ui.components.FocusTile
import com.cockpitf30.ui.components.InitialFocus
import com.cockpitf30.ui.components.TopBar
import com.cockpitf30.ui.components.WeatherIcon
import com.cockpitf30.ui.components.HourlyDetail
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import java.time.LocalDate
import android.content.pm.ApplicationInfo
import java.time.LocalDateTime
import com.cockpitf30.ui.components.WeatherScene
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.cockpitf30.ui.components.dayLabel
import com.cockpitf30.ui.components.updatedText
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.numeric
import com.cockpitf30.weather.Place
import com.cockpitf30.weather.WeatherKind
import com.cockpitf30.weather.WeatherRepository
import com.cockpitf30.weather.wmoCondition
import kotlinx.coroutines.launch

/** Previsión de 7 días (con el viento de cada uno) y selección de la localidad: GPS o búsqueda por nombre. */
@Composable
fun WeatherScreen() {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    val scope = rememberCoroutineScope()
    val weather by WeatherRepository.state.collectAsStateWithLifecycle()
    var usingGps by remember { mutableStateOf(settings.weatherPlace == null) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var searchMessage by remember { mutableStateOf<String?>(null) }
    // Registro de las últimas ubicaciones: se relee cada vez que llega una previsión nueva.
    val recent = remember(weather.updatedAtMillis) { settings.recentPlaces }
    // Día abierto en detalle por horas; Back vuelve a la vista de días.
    var selectedDay by remember { mutableStateOf<LocalDate?>(null) }
    BackHandler(enabled = selectedDay != null) { selectedDay = null }
    // Solo en compilaciones de depuración: forzar el tipo de tiempo de la escena para probarla.
    val debuggable = remember { context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }
    var testCode by remember { mutableStateOf<Int?>(null) }

    fun select(place: Place?) {
        settings.weatherPlace = place
        usingGps = place == null
        scope.launch { WeatherRepository.refresh(context) }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { select(null) }
    fun useGps() {
        if (WeatherRepository.hasLocationPermission(context)) select(null)
        else permission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }
    fun search() {
        searchMessage = "Buscando…"
        scope.launch {
            runCatching { WeatherRepository.search(query) }
                .onSuccess { results = it; searchMessage = if (it.isEmpty()) "Sin resultados" else null }
                .onFailure { searchMessage = "Error: ${it.message}" }
        }
    }

    val first = remember { FocusRequester() }
    InitialFocus(first)

    Box(Modifier.fillMaxSize()) {
        // Fondo animado con los bordes difuminados: sin esto el color acababa en un rectángulo duro
        // contra la barra lateral y los bordes de la pantalla.
        Box(Modifier.fillMaxSize().softEdges()) {
        weather.forecast?.let { f ->
            // Viento real de la hora actual y luz cálida cerca del amanecer o el atardecer.
            val now = LocalDateTime.now()
            val hour = f.hours.firstOrNull { !it.time.isBefore(now.withMinute(0).withSecond(0).withNano(0)) }
            val today = f.days.firstOrNull()
            val warm = listOfNotNull(today?.sunrise, today?.sunset).any { kotlin.math.abs(java.time.Duration.between(it, now.toLocalTime()).toMinutes()) < 50 }
            val code = testCode ?: f.code
            WeatherScene(
                wmoCondition(code).kind, f.isDay, code, Modifier.fillMaxSize(), maxParticles = 110, sunAt = Offset(0.52f, 0.25f),
                windKmh = if (testCode != null) 30 else hour?.windKmh ?: 0, windDir = hour?.windDir ?: 270, warm = warm,
            )
            // Velo oscuro a la derecha (selector) y abajo para que todo se lea sobre la animación.
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.66f to Color.Transparent, 0.76f to Color.Black.copy(alpha = 0.55f))))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.45f))))
        }
        }
        Column(Modifier.fillMaxSize()) {
            TopBar("Tiempo") {
                if (debuggable) {
                    FocusTile(onClick = {
                        val i = TEST_CODES.indexOf(testCode)
                        testCode = TEST_CODES[(i + 1) % TEST_CODES.size]
                    }, modifier = Modifier.height(48.dp)) {
                        Text("Prueba: " + (testCode?.let { wmoCondition(it).text } ?: "real"), Modifier.align(Alignment.Center).padding(horizontal = 16.dp), style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.width(16.dp))
                }
                Text(updatedText(weather), style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim)
            }
            val forecast = weather.forecast
            val openDay = selectedDay?.let { d -> forecast?.days?.firstOrNull { it.date == d } }
            if (forecast != null && openDay != null) {
                val now = LocalDateTime.now().withMinute(0).withSecond(0).withNano(0)
                // Hoy, desde la hora actual; otros días, las 24 horas.
                val hours = forecast.hoursOf(openDay.date).filter { openDay.date != LocalDate.now() || !it.time.isBefore(now) }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF06101E).copy(alpha = 0.72f), Color(0xFF06101E).copy(alpha = 0.85f))))) {
                    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 8.dp)) {
                        val back = remember { FocusRequester() }
                        InitialFocus(back)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            FocusTile(onClick = { selectedDay = null }, modifier = Modifier.width(220.dp).height(56.dp).focusRequester(back)) {
                                Text("‹  Volver a los días", Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleMedium)
                            }
                            Text(weather.placeName ?: "", style = MaterialTheme.typography.titleMedium, color = Cockpit.TextDim)
                        }
                        Spacer(Modifier.height(6.dp))
                        HourlyDetail(openDay, hours, Modifier.fillMaxWidth().weight(1f))
                    }
                }
            } else
            Row(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                // Previsión
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    val f = weather.forecast
                    val c = f?.let { wmoCondition(it.code) }
                    Text(weather.placeName ?: "Sin localidad", style = MaterialTheme.typography.headlineSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Con datos, el sol, las nubes o la lluvia los dibuja la escena animada del fondo.
                        if (f == null) {
                            WeatherIcon(c?.kind ?: WeatherKind.CLOUDY, true, Modifier.size(150.dp))
                            Spacer(Modifier.width(24.dp))
                        }
                        Column {
                            Text(f?.let { "${it.tempC}°" } ?: "--°", style = numeric(96, FontWeight.Medium))
                            Text(c?.text ?: "Sin datos", style = MaterialTheme.typography.titleMedium, color = Cockpit.TextDim)
                            f?.let { windLine(it) }?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = Cockpit.TextDim, maxLines = 1) }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text("Pulsa un día para verlo por horas", style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim)
                    Spacer(Modifier.height(8.dp))
                    // Los 7 días siempre enteros: el ancho de cada uno sale del sitio que hay (150 como mucho).
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val days = f?.days ?: emptyList()
                    val gap = 12.dp
                    val tileW = ((maxWidth - gap * 6) / 7).coerceIn(96.dp, 150.dp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        days.forEach { d ->
                            val wind = remember(f, d.date) { com.cockpitf30.weather.Wind.dayParts(f!!.hoursOf(d.date)) }
                            FocusTile(onClick = { selectedDay = d.date }, modifier = Modifier.width(tileW).height(TILE_H)) {
                                Column(
                                    Modifier.fillMaxSize().padding(vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(dayLabel(d.date), style = MaterialTheme.typography.labelLarge, color = Cockpit.TextDim)
                                    WeatherIcon(wmoCondition(d.code).kind, true, Modifier.size(56.dp))
                                    Text("${d.minC}° / ${d.maxC}°", style = numeric(24, FontWeight.Medium), maxLines = 1)
                                    Text(d.precipProbMax?.let { "$it% lluvia" } ?: wmoCondition(d.code).text, style = MaterialTheme.typography.labelMedium, color = Cockpit.TextDim, maxLines = 1)
                                    DayWind(wind)
                                }
                            }
                        }
                    }
                    }
                }
                // Selección de localidad
                Column(Modifier.width(440.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("LOCALIDAD", style = MaterialTheme.typography.labelLarge, color = Cockpit.BlueLight)
                    FocusTile(onClick = ::useGps, selected = usingGps, modifier = Modifier.fillMaxWidth().height(72.dp).focusRequester(first)) {
                        Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.LocationOn, null, tint = Cockpit.BlueLight)
                            Spacer(Modifier.width(14.dp))
                            Text("Usar ubicación GPS", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it },
                            placeholder = { Text("Buscar localidad…") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleMedium,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { search() }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Cockpit.BlueLight, unfocusedBorderColor = Cockpit.GlassBorder,
                                focusedTextColor = Cockpit.Text, unfocusedTextColor = Cockpit.Text, cursorColor = Cockpit.BlueLight,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        FocusTile(onClick = ::search, modifier = Modifier.size(72.dp)) {
                            Icon(Icons.Filled.Search, null, Modifier.align(Alignment.Center).size(32.dp), tint = Cockpit.Text)
                        }
                    }
                    searchMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim) }
                    // Sin búsqueda en marcha se ven las últimas ubicaciones.
                    val showRecent = results.isEmpty() && recent.isNotEmpty()
                    if (showRecent) Text("ÚLTIMAS UBICACIONES", style = MaterialTheme.typography.labelLarge, color = Cockpit.BlueLight)
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                        items(if (showRecent) recent else results) { place ->
                            val selected = !usingGps && settings.weatherPlace?.let { it.lat == place.lat && it.lon == place.lon } == true
                            FocusTile(onClick = { select(place) }, selected = selected, modifier = Modifier.fillMaxWidth().height(72.dp)) {
                                Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.Center) {
                                    com.cockpitf30.ui.components.FitText(place.name, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium)
                                    Text(place.subtitle, style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
        com.cockpitf30.ui.components.LoadingOverlay(weather.loading && weather.forecast == null, "Cargando el tiempo…")
    }
}

private val TILE_H = 284.dp
private val WIND_H = 70.dp

/**
 * Icono del tramo del día en vez de «Mad/Mañ/Tar/Noc», que no cabían: luna con estrella
 * (madrugada), sol saliendo por el horizonte (mañana), sol entero (tarde) y luna (noche).
 */
@Composable
internal fun DayPartIcon(label: String, color: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width; val h = size.height
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.09f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        fun moon(cx: Float, cy: Float, r: Float) {
            val p = androidx.compose.ui.graphics.Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset(cx, cy), r))
            }
            val cut = androidx.compose.ui.graphics.Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset(cx + r * 0.55f, cy - r * 0.35f), r * 0.85f))
            }
            drawPath(androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, p, cut), color)
        }
        fun rays(cx: Float, cy: Float, r0: Float, r1: Float, from: Int, to: Int) {
            for (a in from..to step 45) {
                val rad = Math.toRadians(a.toDouble())
                val dx = kotlin.math.cos(rad).toFloat(); val dy = -kotlin.math.sin(rad).toFloat()
                drawLine(color, androidx.compose.ui.geometry.Offset(cx + dx * r0, cy + dy * r0), androidx.compose.ui.geometry.Offset(cx + dx * r1, cy + dy * r1), stroke.width, cap = stroke.cap)
            }
        }
        when (label) {
            "Madrugada" -> {
                moon(w * 0.42f, h * 0.55f, w * 0.32f)
                val sx = w * 0.82f; val sy = h * 0.2f; val sr = w * 0.13f
                drawLine(color, androidx.compose.ui.geometry.Offset(sx - sr, sy), androidx.compose.ui.geometry.Offset(sx + sr, sy), stroke.width * 0.8f, cap = stroke.cap)
                drawLine(color, androidx.compose.ui.geometry.Offset(sx, sy - sr), androidx.compose.ui.geometry.Offset(sx, sy + sr), stroke.width * 0.8f, cap = stroke.cap)
            }
            "Mañana" -> {
                val cy = h * 0.72f
                drawArc(color, 180f, 180f, useCenter = true, topLeft = androidx.compose.ui.geometry.Offset(w * 0.28f, cy - w * 0.22f), size = androidx.compose.ui.geometry.Size(w * 0.44f, w * 0.44f))
                rays(w / 2, cy, w * 0.31f, w * 0.45f, 0, 180)
                drawLine(color, androidx.compose.ui.geometry.Offset(w * 0.04f, cy + h * 0.06f), androidx.compose.ui.geometry.Offset(w * 0.96f, cy + h * 0.06f), stroke.width, cap = stroke.cap)
            }
            "Tarde" -> {
                drawCircle(color, w * 0.2f, androidx.compose.ui.geometry.Offset(w / 2, h / 2))
                rays(w / 2, h / 2, w * 0.31f, w * 0.46f, 0, 315)
            }
            else -> moon(w * 0.46f, h * 0.5f, w * 0.38f)
        }
    }
}

/**
 * Viento del día en la ficha: hasta cuatro tramos (madrugada, mañana, tarde y noche) con flecha
 * hacia donde sopla y km/h medios; si no cambia en todo el día, uno solo con el rumbo.
 */
@Composable
private fun DayWind(parts: List<com.cockpitf30.weather.Wind.DayPart>) {
    if (parts.isEmpty()) { Spacer(Modifier.height(WIND_H)); return }
    val dim = Cockpit.TextDim
    if (parts.size == 1) {
        val p = parts[0]
        Column(Modifier.height(WIND_H), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (p.calm) {
                Text("Viento en calma", style = MaterialTheme.typography.labelMedium, color = dim, maxLines = 1)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.cockpitf30.ui.components.WindArrow(p.fromDeg, Modifier.size(18.dp), Cockpit.Text)
                    Spacer(Modifier.width(6.dp))
                    Text("${p.kmh}", style = numeric(20, FontWeight.Medium), maxLines = 1)
                    Text(" km/h", style = MaterialTheme.typography.labelSmall, color = dim, maxLines = 1)
                }
                Text("${com.cockpitf30.weather.Wind.short(p.fromDeg)} · todo el día", style = MaterialTheme.typography.labelSmall, color = dim, maxLines = 1)
            }
        }
        return
    }
    Row(Modifier.fillMaxWidth().height(WIND_H).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        parts.forEach { p ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                DayPartIcon(p.label, dim, Modifier.size(18.dp))
                if (p.calm) Text("–", style = numeric(16), color = dim)
                else {
                    com.cockpitf30.ui.components.WindArrow(p.fromDeg, Modifier.size(13.dp), Cockpit.Text)
                    Text("${p.kmh}", style = numeric(15, FontWeight.Medium), maxLines = 1)
                }
            }
        }
    }
}

/** Códigos que recorre el botón de prueba (null = el tiempo real). */
private val TEST_CODES = listOf(null, 2, 3, 63, 95, 73, 45)

/** Funde los bordes de lo que se dibuja hacia transparente (máscara en los cuatro lados). */
private fun Modifier.softEdges(edge: Float = 0.07f): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fadeX = edge * size.height / size.width
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, fadeX to Color.Black, 1f - fadeX to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        drawRect(Brush.verticalGradient(0f to Color.Transparent, edge to Color.Black, 1f - edge to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
    }

/** «Viento de poniente · 15 km/h · flojo · rolando a suroeste por la tarde». */
private fun windLine(f: com.cockpitf30.weather.Forecast): String? {
    val w = com.cockpitf30.weather.Wind.now(f) ?: return null
    if (w.kmh < com.cockpitf30.weather.Wind.CALM_KMH) return "Viento en calma"
    val veer = com.cockpitf30.weather.Wind.veer(f.hours, java.time.LocalDateTime.now(), w.fromDeg)
    return listOfNotNull(
        "Viento ${com.cockpitf30.weather.Wind.from(w.fromDeg)}",
        "${w.kmh} km/h",
        com.cockpitf30.weather.Wind.force(w.kmh),
        veer?.text,
    ).joinToString(" · ")
}
