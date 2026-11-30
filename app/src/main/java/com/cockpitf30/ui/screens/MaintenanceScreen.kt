package com.cockpitf30.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cockpitf30.system.AppSettings
import com.cockpitf30.ui.components.FocusTile
import com.cockpitf30.ui.components.InitialFocus
import com.cockpitf30.ui.components.TopBar
import com.cockpitf30.ui.components.TriangleBackground
import com.cockpitf30.ui.components.glassPanel
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.numeric
import com.cockpitf30.vehicle.Maintenance
import com.cockpitf30.vehicle.ServiceItem
import com.cockpitf30.vehicle.ServiceLevel
import com.cockpitf30.vehicle.ServiceRecord
import com.cockpitf30.vehicle.ServiceStatus
import com.cockpitf30.vehicle.trip.TripComputer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val es = Locale("es", "ES")
private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", es)
private val SHORT = DateTimeFormatter.ofPattern("d/M/yy", es)

fun serviceColor(level: ServiceLevel): Color = when (level) {
    ServiceLevel.OK -> Color(0xFF3DDC97)
    ServiceLevel.SOON -> Color(0xFFFFC94D)
    ServiceLevel.DUE -> Color(0xFFFF5A46)
    ServiceLevel.UNKNOWN -> Color(0xFF8A96A6)
}.let {
    // En diurno los tonos claros (verde, ámbar) no se leen sobre blanco ni junto al dibujo verde.
    if (Cockpit.Light) androidx.compose.ui.graphics.lerp(it, Color.Black, 0.45f) else it
}

/** Estado de todas las tareas con los ajustes guardados. */
fun serviceStatuses(settings: AppSettings, now: Long = System.currentTimeMillis()): List<ServiceStatus> {
    val odo = TripComputer.odometerKm()
    return ServiceItem.entries.map { Maintenance.status(it, settings.serviceRecord(it), odo, settings.itvDate, now, everyKm = settings.serviceEveryKm(it), everyMonths = settings.serviceEveryMonths(it)) }
}

/**
 * Mantenimiento: cuentakilómetros (la caja CAN no manda el del coche: se pone una vez y la app
 * suma lo recorrido), y aceite, neumáticos e ITV con lo que queda por km y por fecha.
 */
@Composable
fun MaintenanceScreen() {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    var version by remember { mutableIntStateOf(0) }
    val statuses = remember(version) { serviceStatuses(settings) }
    val odo = remember(version) { TripComputer.odometerKm() }
    val first = remember { FocusRequester() }
    InitialFocus(first)
    fun changed() { version++ }
    // Ficha cuyos plazos se están cambiando (ventana con sliders).
    var editing by remember { mutableStateOf<ServiceItem?>(null) }
    editing?.let { item -> PlazoDialog(item, settings, onDismiss = { editing = null }) { changed() } }

    TriangleBackground(Modifier.fillMaxSize()) {
        // Todo cabe en cualquier pantalla: las fichas se reparten en columnas según el ancho
        // (4 en la radio, 2 o 1 en pantallas estrechas) y la página se desliza si no cabe en alto.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 1000.dp
            val side = if (wide) 24.dp else 16.dp
            val gap = 12.dp
            val cols = ((maxWidth - side * 2 + gap) / (CARD_MIN + gap)).toInt().coerceIn(1, 4)
            val showStatus = maxWidth >= 700.dp
            val fullH = maxHeight
            Column(Modifier.fillMaxSize()) {
                TopBar("Mantenimiento") {
                    val worst = Maintenance.mostUrgent(statuses)
                    if (showStatus) Text(
                        when (worst?.level) {
                            ServiceLevel.DUE -> "Hay tareas vencidas"
                            ServiceLevel.SOON -> "Algo toca pronto"
                            ServiceLevel.OK -> "Todo al día"
                            else -> "Configura los datos"
                        },
                        style = MaterialTheme.typography.bodyMedium, color = worst?.let { serviceColor(it.level) } ?: Cockpit.TextDim, maxLines = 1,
                    )
                    // En pantalla ancha el cuentakilómetros va en la barra de arriba y deja sitio a las fichas.
                    if (wide) OdometerPanel(odo, inline = true, first) { changed() }
                }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = side, end = side, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    if (!wide) OdometerPanel(odo, inline = false, first) { changed() }
                    val replace = statuses.firstOrNull { it.item == ServiceItem.TYRE_REPLACE }
                    val cards = statuses.filter { it.item != ServiceItem.TYRE_REPLACE }
                    // key(version): todo se vuelve a dibujar tras cada cambio (si no, Compose se salta
                    // las piezas cuyos parámetros no cambian y los valores nuevos no se veían).
                    // Si caben, las filas ocupan todo el alto que queda (antes sobraba media pantalla
                    // vacía debajo en la radio); si no caben, la página se desliza como siempre.
                    val rows = (cards.size + cols - 1) / cols
                    val rowMin = ((fullH - TOP_BAR_H - 12.dp - gap * (rows - 1) - if (wide) 0.dp else 72.dp) / rows).coerceAtLeast(0.dp)
                    androidx.compose.runtime.key(version) { cards.chunked(cols).forEach { row ->
                        Row(Modifier.fillMaxWidth().heightIn(min = rowMin).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                            row.forEach { st ->
                                val m = Modifier.weight(1f).fillMaxHeight()
                                if (st.item == ServiceItem.TYRES && replace != null) TyresCard(st, replace, m, settings, odo, { editing = ServiceItem.TYRES }) { changed() }
                                else ServiceCard(st, m, settings, odo, { editing = st.item }) { changed() }
                            }
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    } }
                }
            }
        }
    }
}

/** Ancho mínimo de una ficha: por debajo pasan a la fila siguiente. */
private val CARD_MIN = 250.dp
/** Alto aproximado de la barra de título (para repartir el resto entre las fichas). */
private val TOP_BAR_H = 64.dp

/** Cuentakilómetros: tocar la cifra abre la edición; al guardar se cierra. */
@Composable
private fun OdometerPanel(odo: Long?, inline: Boolean, first: FocusRequester, onChange: () -> Unit) {
    var editing by remember { mutableStateOf(odo == null) }
    val field = remember { FocusRequester() }
    Row(
        if (inline) Modifier else Modifier.fillMaxWidth().glassPanel(16.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FocusTile(onClick = { editing = true }, modifier = Modifier.focusRequester(first)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = if (inline) 2.dp else 4.dp)) {
                Text("KILÓMETROS DEL COCHE", style = if (inline) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium, color = Cockpit.TextDim, maxLines = 1)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(odo?.let { thousands(it) } ?: "Sin poner", style = numeric(if (inline) 22 else 32, FontWeight.Medium), maxLines = 1, softWrap = false)
                    if (odo != null) Text(" km", style = numeric(16), color = Cockpit.TextDim, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
        }
        if (editing) {
            var typed by remember { mutableStateOf(odo?.toString() ?: "") }
            val parsed = typed.toLongOrNull()?.takeIf { it in 1..2_000_000 }
            fun save() { if (parsed != null) { TripComputer.setOdometerKm(parsed); editing = false; onChange() } }
            androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
            OutlinedTextField(
                value = typed, onValueChange = { v -> typed = v.filter(Char::isDigit).take(7) }, singleLine = true,
                placeholder = { Text("Km", style = numeric(22)) },
                textStyle = numeric(24, FontWeight.Medium),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Cockpit.BlueLight, unfocusedBorderColor = Cockpit.TextDim,
                    focusedTextColor = Cockpit.Text, unfocusedTextColor = Cockpit.Text, cursorColor = Cockpit.BlueLight,
                ),
                modifier = (if (inline) Modifier.width(200.dp) else Modifier.weight(1f).widthIn(max = 240.dp)).focusRequester(field),
            )
            StepButton("Guardar", selected = parsed != null) { save() }
            if (odo != null) StepButton("Cancelar") { editing = false }
        } else {
            if (!inline) Spacer(Modifier.weight(1f))
            StepButton("−100") { odo?.let { TripComputer.setOdometerKm((it - 100).coerceAtLeast(0)); onChange() } }
            StepButton("+100") { odo?.let { TripComputer.setOdometerKm(it + 100); onChange() } }
        }
    }
}

@Composable
private fun levelText(level: ServiceLevel) = when (level) {
    ServiceLevel.OK -> "AL DÍA"; ServiceLevel.SOON -> "PRONTO"; ServiceLevel.DUE -> "VENCIDO"; ServiceLevel.UNKNOWN -> "SIN DATOS"
}

/** Cabecera de ficha: nombre, estado y «›». Si [onClick], se toca para abrir los plazos. */
@Composable
private fun CardTitle(label: String, level: ServiceLevel, onClick: (() -> Unit)?) {
    val color = serviceColor(level)
    val row: @Composable () -> Unit = {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).height(18.dp).background(color, RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(8.dp))
            Text(label.uppercase(), style = MaterialTheme.typography.labelLarge, color = Cockpit.TextDim, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            Text(levelText(level), style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, softWrap = false)
            if (onClick != null) Text("  ›", style = MaterialTheme.typography.titleMedium, color = Cockpit.BlueLight, maxLines = 1, softWrap = false)
        }
    }
    if (onClick != null) FocusTile(onClick = onClick, modifier = Modifier.fillMaxWidth()) { row() } else row()
}

/** Lo que queda en dos líneas: «Quedan 10.000 km» y debajo «o 1 año y 4 meses». */
@Composable
private fun Remaining(st: ServiceStatus, big: Int) {
    val main = st.text.substringBefore(" o ")
    val rest = st.text.substringAfter(" o ", "").takeIf { it.isNotEmpty() }
    if (st.level == ServiceLevel.UNKNOWN) { Text(st.text, style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim); return }
    Text(main, style = numeric(big, FontWeight.Medium))
    if (rest != null) Text("o $rest", style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim)
}

@Composable
private fun StepRow(text: String, onStep: (up: Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        MiniStep("−") { onStep(false) }
        MiniStep("+", compact = true) { onStep(true) }
    }
}

/** Última vez («El 3/3/26» y debajo los km) a la izquierda y el botón «Hecho hoy» a la derecha. */
@Composable
private fun DoneRow(item: ServiceItem, verb: String, button: String, settings: AppSettings, odo: Long?, onChange: () -> Unit) {
    val r = settings.serviceRecord(item)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            r?.let {
                listOfNotNull(
                    it.doneAtMillis?.let { at -> "$verb " + java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(SHORT) },
                    it.doneAtKm?.let { km -> "${thousands(km)} km" },
                ).joinToString("\n")
            } ?: "Sin registrar",
            style = MaterialTheme.typography.bodySmall, color = Cockpit.TextDim, modifier = Modifier.weight(1f),
        )
        StepButton(button) { settings.setServiceRecord(item, ServiceRecord(odo, System.currentTimeMillis())); onChange() }
    }
}

private val CARD_PAD = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)

@Composable
private fun ServiceCard(st: ServiceStatus, modifier: Modifier, settings: AppSettings, odo: Long?, onPlazos: () -> Unit, onChange: () -> Unit) {
    val color = serviceColor(st.level)
    val itv = st.item == ServiceItem.ITV
    Column(modifier.glassPanel(16.dp, color).then(CARD_PAD), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        CardTitle(st.item.label, st.level, null)
        Remaining(st, 28)
        ServiceBar(st, Modifier.fillMaxWidth().height(14.dp))
        if (itv) {
            val date = settings.itvDate
            Text(date?.let { "Próxima: ${it.format(DATE)}" } ?: "Sin fecha", style = MaterialTheme.typography.bodyMedium)
            StepRow("Mover 1 mes") { up ->
                settings.itvDate = if (up) (settings.itvDate ?: LocalDate.now()).plusMonths(1) else (settings.itvDate ?: LocalDate.now().plusYears(1)).minusMonths(1)
                onChange()
            }
            StepRow(if (settings.itvYears == 1) "Cada año" else "Cada ${settings.itvYears} años") { up -> settings.itvYears = if (up) 2 else 1; onChange() }
            Spacer(Modifier.weight(1f))
            Row { SmallButton("Pasada hoy") { settings.itvDate = LocalDate.now().plusYears(settings.itvYears.toLong()); onChange() } }
        } else {
            FocusTile(onClick = onPlazos, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(everyText(st.item, settings), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text("›", style = MaterialTheme.typography.titleMedium, color = Cockpit.BlueLight)
                }
            }
            Spacer(Modifier.weight(1f))
            DoneRow(st.item, "El", "Hecho hoy", settings, odo, onChange)
        }
    }
}

/** Neumáticos: la revisión de siempre (presión, desgaste, rotación) y, debajo, la sustitución; dos barras. */
@Composable
private fun TyresCard(check: ServiceStatus, replace: ServiceStatus, modifier: Modifier, settings: AppSettings, odo: Long?, onPlazos: () -> Unit, onChange: () -> Unit) {
    val worst = if (replace.level == ServiceLevel.DUE || (replace.level == ServiceLevel.SOON && check.level != ServiceLevel.DUE)) replace else check
    val color = serviceColor(worst.level)
    Column(modifier.glassPanel(16.dp, color).then(CARD_PAD), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        CardTitle(check.item.label, worst.level, onPlazos)
        listOf(check, replace).forEachIndexed { i, st ->
            val replacing = st.item == ServiceItem.TYRE_REPLACE
            if (i > 0) {
                Spacer(Modifier.weight(1f))
                Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).height(1.dp).background(Cockpit.Ink.copy(alpha = 0.12f)))
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(if (replacing) "Sustitución" else "Revisión", style = MaterialTheme.typography.titleSmall, color = serviceColor(st.level))
                if (!replacing) Text("  presión, desgaste, rotación", style = MaterialTheme.typography.labelSmall, color = Cockpit.TextDim, modifier = Modifier.weight(1f))
            }
            Text(
                if (st.level == ServiceLevel.UNKNOWN) "Sin registrar" else st.text.removePrefix("Quedan "),
                style = numeric(18, FontWeight.Medium),
            )
            ServiceBar(st, Modifier.fillMaxWidth().height(12.dp))
            DoneRow(st.item, "El", if (replacing) "Cambiados hoy" else "Revisados hoy", settings, odo, onChange)
        }
    }
}

/** «Cada 25.000 km o 2 años». */
private fun everyText(item: ServiceItem, settings: AppSettings): String =
    "Cada " + listOfNotNull(settings.serviceEveryKm(item)?.let { "${thousands(it.toLong())} km" }, settings.serviceEveryMonths(item)?.let { Maintenance.months(it) }).joinToString(" o ")

/** Límites de los sliders por tarea: km (mín, máx, paso) y meses (mín, máx, paso). */
private data class Ranges(val km: IntProgression, val months: IntProgression)

private fun ranges(item: ServiceItem) = when (item) {
    ServiceItem.OIL -> Ranges(5_000..40_000 step 1_000, 6..48 step 1)
    ServiceItem.FUEL_FILTER -> Ranges(20_000..120_000 step 5_000, 12..96 step 6)
    ServiceItem.TYRES -> Ranges(2_000..30_000 step 1_000, 1..24 step 1)
    ServiceItem.TYRE_REPLACE -> Ranges(20_000..120_000 step 5_000, 12..120 step 6)
    ServiceItem.ITV -> Ranges(0..0, 0..0)
}

/** Ventana de plazos: para cada tarea, un slider de km y otro de tiempo, y «Borrar registro». */
@Composable
private fun PlazoDialog(item: ServiceItem, settings: AppSettings, onDismiss: () -> Unit, onChange: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) { PlazoContent(item, settings, onDismiss, onChange) }
}

@Composable
internal fun PlazoContent(item: ServiceItem, settings: AppSettings, onDismiss: () -> Unit, onChange: () -> Unit) {
    val items = if (item == ServiceItem.TYRES) listOf(ServiceItem.TYRES, ServiceItem.TYRE_REPLACE) else listOf(item)
    run {
        Column(
            Modifier.widthIn(max = if (items.size > 1) 1100.dp else 620.dp).fillMaxWidth(0.94f)
                // Nunca más alto que la pantalla (360 dp en la radio): lo que no quepa, se desliza.
                .heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.94f).dp)
                .background(Cockpit.SurfaceHigh, RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // «Listo» arriba, junto al título: así no queda fuera de la pantalla.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("PLAZOS Y ÚLTIMO CAMBIO · ${item.label.uppercase()}", style = MaterialTheme.typography.labelLarge, color = Cockpit.TextDim, modifier = Modifier.weight(1f))
                StepButton("Listo", selected = true, onClick = onDismiss)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                items.forEach { it ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val r = ranges(it)
                        if (items.size > 1) Text(if (it == ServiceItem.TYRE_REPLACE) "Sustitución" else "Revisión", style = MaterialTheme.typography.titleMedium)
                        var km by remember { mutableIntStateOf(settings.serviceEveryKm(it) ?: r.km.first) }
                        var mo by remember { mutableIntStateOf(settings.serviceEveryMonths(it) ?: r.months.first) }
                        SliderRow("Cada ${thousands(km.toLong())} km", km, r.km) { v -> km = v; settings.setServiceEveryKm(it, v); onChange() }
                        SliderRow("o cada ${Maintenance.months(mo)}", mo, r.months) { v -> mo = v; settings.setServiceEveryMonths(it, v); onChange() }
                        LastDoneEditor(it, settings, onChange)
                    }
                }
            }
        }
    }
}

/**
 * Fecha y km de la última vez (si se hizo antes de tener la app o se olvidó marcar «Hecho hoy»):
 * día, mes y año con − / +, km de 1.000 en 1.000, y «Borrar registro».
 */
@Composable
private fun LastDoneEditor(item: ServiceItem, settings: AppSettings, onChange: () -> Unit) {
    val zone = java.time.ZoneId.systemDefault()
    val today = LocalDate.now()
    val rec = settings.serviceRecord(item)
    var has by remember { mutableStateOf(rec != null) }
    var date by remember { mutableStateOf(rec?.doneAtMillis?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: today) }
    var km by remember { mutableStateOf(rec?.doneAtKm ?: TripComputer.odometerKm()) }
    fun save(d: LocalDate = date, k: Long? = km) {
        date = d.coerceAtMost(today); km = k?.coerceAtLeast(0)
        settings.setServiceRecord(item, ServiceRecord(km, date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()))
        has = true; onChange()
    }
    var picking by remember { mutableStateOf(false) }
    // Compacto para los 360 dp de alto de la radio: título con los km y «Borrar» en una línea;
    // fecha y ± 1.000 km en otra.
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
        Text(
            (if (has) "Último cambio" else "Último cambio · sin registrar") + (km?.let { " · a los ${thousands(it)} km" } ?: ""),
            style = MaterialTheme.typography.labelMedium, color = Cockpit.TextDim, modifier = Modifier.weight(1f), maxLines = 1,
        )
        if (has) MiniStep("Borrar", compact = true) { settings.setServiceRecord(item, null); has = false; onChange() }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FocusTile(onClick = { picking = true }, modifier = Modifier.weight(1f)) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(date.format(DATE), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1)
                Text("Calendario ›", style = MaterialTheme.typography.labelMedium, color = Cockpit.BlueLight, maxLines = 1, softWrap = false)
            }
        }
        MiniStep("−1.000", compact = true) { save(k = (km ?: 0) - 1_000) }
        MiniStep("+1.000", compact = true) { save(k = (km ?: 0) + 1_000) }
    }
    if (picking) Dialog(onDismissRequest = { picking = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CalendarContent(date, today) { d -> save(d); picking = false }
    }
}

/**
 * Calendario mensual compacto (cabe en los 480 dp de alto de la radio): flechas de año y de mes,
 * los días en rejilla de lunes a domingo; los días futuros no se pueden elegir.
 */
@Composable
internal fun CalendarContent(selected: LocalDate, today: LocalDate, onPick: (LocalDate) -> Unit) {
    var month by remember { mutableStateOf(java.time.YearMonth.from(selected)) }
    val cell = 46.dp
    Column(
        Modifier.background(Cockpit.SurfaceHigh, RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.width(cell * 7), verticalAlignment = Alignment.CenterVertically) {
            MiniStep("«", compact = true) { month = month.minusYears(1) }
            Spacer(Modifier.width(4.dp))
            MiniStep("‹", compact = true) { month = month.minusMonths(1) }
            Text(
                month.format(DateTimeFormatter.ofPattern("LLLL yyyy", es)).replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f),
            )
            val canNext = month < java.time.YearMonth.from(today)
            MiniStep("›", compact = true) { if (canNext) month = month.plusMonths(1) }
            Spacer(Modifier.width(4.dp))
            MiniStep("»", compact = true) { month = minOf(month.plusYears(1), java.time.YearMonth.from(today)) }
        }
        Row {
            listOf("L", "M", "X", "J", "V", "S", "D").forEach {
                Text(it, Modifier.width(cell), style = MaterialTheme.typography.labelMedium, color = Cockpit.TextDim, textAlign = TextAlign.Center)
            }
        }
        val first = month.atDay(1)
        val lead = first.dayOfWeek.value - 1
        val days = month.lengthOfMonth()
        (0 until (lead + days + 6) / 7).forEach { week ->
            Row {
                (0 until 7).forEach { col ->
                    val n = week * 7 + col - lead + 1
                    Box(Modifier.size(cell, 36.dp), contentAlignment = Alignment.Center) {
                        if (n in 1..days) {
                            val d = month.atDay(n)
                            val future = d.isAfter(today)
                            val sel = d == selected
                            if (future) Text("$n", style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim.copy(alpha = 0.4f))
                            else FocusTile(onClick = { onPick(d) }, selected = sel, modifier = Modifier.size(cell - 4.dp, 34.dp)) {
                                Text(
                                    "$n", Modifier.align(Alignment.Center),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (sel || d == today) FontWeight.Bold else FontWeight.Normal),
                                    color = if (d == today && !sel) Cockpit.BlueLight else Cockpit.Text,
                                )
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.width(cell * 7).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton("Hoy") { onPick(today) }
        }
    }
}

/** Texto con el valor y slider a todo el ancho (también con el mando: izquierda / derecha). */
@Composable
private fun SliderRow(text: String, value: Int, range: IntProgression, onValue: (Int) -> Unit) {
    val count = (range.last - range.first) / range.step
    // Texto y slider en la misma línea (antes, uno debajo de otro: no cabía en la radio).
    Row(verticalAlignment = Alignment.CenterVertically) {
    Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(190.dp), maxLines = 1)
    Slider(
        value = value.coerceIn(range.first, range.last).toFloat(),
        onValueChange = { v -> val snapped = range.first + ((v - range.first) / range.step).roundToInt() * range.step; if (snapped != value) onValue(snapped) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        steps = (count - 1).coerceAtLeast(0),
        colors = SliderDefaults.colors(thumbColor = Cockpit.BlueLight, activeTrackColor = Cockpit.BlueLight, inactiveTrackColor = Cockpit.Ink.copy(alpha = 0.15f), activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
        modifier = Modifier.weight(1f),
    )
    }
}

private fun thousands(v: Long) = "%,d".format(es, v).replace(',', '.')

@Composable
private fun MiniStep(label: String, compact: Boolean = false, onClick: () -> Unit) {
    FocusTile(onClick = onClick) {
        Text(label, Modifier.padding(horizontal = if (compact) 10.dp else 14.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium)
    }
}

/** Botón de ancho justo (no se estira ni se corta). */
@Composable
private fun StepButton(label: String, selected: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusTile(onClick = onClick, selected = selected, modifier = modifier) {
        Text(label, Modifier.align(Alignment.Center).padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun RowScope.SmallButton(label: String, onClick: () -> Unit) {
    FocusTile(onClick = onClick, modifier = Modifier.weight(1f)) {
        Text(label, Modifier.align(Alignment.Center).padding(horizontal = 8.dp, vertical = 10.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false)
    }
}

/** Barra de lo consumido del intervalo, del verde al rojo, con brillo en la punta. */
@Composable
private fun ServiceBar(st: ServiceStatus, modifier: Modifier) {
    val color = serviceColor(st.level)
    Canvas(modifier) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(Cockpit.Ink.copy(alpha = 0.08f), cornerRadius = r)
        val f = st.used.coerceIn(0f, 1f)
        if (f > 0f && st.level != ServiceLevel.UNKNOWN) {
            val w = size.width * f
            drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF3DDC97), Color(0xFFFFC94D), Color(0xFFFF5A46)), endX = size.width), size = Size(w, size.height), cornerRadius = r)
            drawCircle(color.copy(alpha = 0.45f), size.height, Offset(w - size.height / 2, size.height / 2), blendMode = BlendMode.Plus)
        }
    }
}
