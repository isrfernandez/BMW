package com.cockpitf30.ui.screens

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.assistant.StartupBriefing
import com.cockpitf30.assistant.VoiceAssistant
import com.cockpitf30.nav.AlertCategory
import com.cockpitf30.nav.RouteAlerts
import com.cockpitf30.nav.RoutePois
import com.cockpitf30.radio.Radio
import com.cockpitf30.system.AppSettings
import com.cockpitf30.vehicle.trip.TripComputer

// Ajustes › Conducción, Avisos en ruta, Radio y «Junto a Google Maps».

@Composable
internal fun DrivingSettings(onOpen: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val settings = remember { AppSettings(ctx) }
    SettingGroup("Copiloto") {
        var copilot by remember { mutableStateOf(settings.copilotEnabled) }
        ToggleRow("Copiloto", "Con el coche en marcha te habla de vez en cuando contra la fatiga: descansos, autonomía, tiempo o destino.", copilot) {
            copilot = it; settings.copilotEnabled = it
        }
        var minutes by remember { mutableStateOf(settings.copilotMinutes) }
        val options = listOf(5, 10, 15, 20, 30)
        ChoiceRow("Habla cada", null, options.map { "$it min" }, options.indexOf(minutes)) {
            minutes = options[it]; settings.copilotMinutes = minutes
        }
        ActionRow("Probar el copiloto", null, "Probar") { VoiceAssistant.copilotNow(ctx) }
        ActionRow("Juego de preguntas", "Di «vamos a jugar»: más de 600 preguntas, por turnos y con marcador, de viva voz. El acompañante también puede tocar la respuesta.", "Jugar") { VoiceAssistant.quizStart(ctx) }
        var company by remember { mutableStateOf(VoiceAssistant.passengersText(ctx)) }
        if (company == null) Hint("¿Viene alguien? Dile «mi acompañante es Marta»: le saluda y reparte los turnos entre los dos. Solo para este viaje.")
        else ActionRow("Acompañante: $company", "Se olvida solo al terminar el viaje, o di «ya voy solo».", "Se baja") { VoiceAssistant.clearPassengers(ctx); company = null }
    }
    SettingGroup("Al arrancar y al parar") {
        var sound by remember { mutableStateOf(settings.startSound) }
        ToggleRow("Iniciar con sonido", "El sonido de Athoox en la pantalla de arranque.", sound) {
            sound = it; settings.startSound = it
        }
        ActionRow("Ver la intro", "La presentación de Athoox otra vez, con su sonido, y vuelta al Inicio como al arrancar.", "Ver ›") {
            com.cockpitf30.ui.components.Startup.replay.value++
        }
        var briefing by remember { mutableStateOf(settings.briefing) }
        ToggleRow("Briefing al arrancar", "Saludo con el tiempo, los radares cercanos y la autonomía, si han pasado más de 45 minutos desde el anterior.", briefing) {
            briefing = it; settings.briefing = it
        }
        ActionRow("Escuchar el briefing", null, "Probar") { StartupBriefing.speak(ctx) }
        var summary by remember { mutableStateOf(settings.tripSummary) }
        ToggleRow("Resumen al apagar el motor", "Km, tiempo, consumo y nota del viaje.", summary) {
            summary = it; settings.tripSummary = it
        }
        var noTrip by remember { mutableStateOf(false) }
        ActionRow("Ver el resumen", if (noTrip) "Aún no hay ningún trayecto guardado: sale en cuanto hagas el primero." else "El del trayecto en curso o el último.", "Ver") {
            noTrip = !TripComputer.showSummary(System.currentTimeMillis())
        }
    }
    SettingGroup("Casa") {
        val home by com.cockpitf30.nav.HomeArrival.home.collectAsStateWithLifecycle()
        var homeNote by remember { mutableStateOf<String?>(null) }
        ActionRow(
            "Ubicación de casa",
            homeNote ?: when {
                home == null -> "Sin guardar. Pulsa en casa (o di «esta es mi casa»); si no, se aprende sola tras ${com.cockpitf30.nav.HomeArrival.NIGHTS} noches aparcado en el mismo sitio."
                home!!.manual -> "Guardada a mano."
                else -> "Aprendida de dónde duerme el coche. Si no es, guárdala aquí estando en casa."
            },
            "Guardar aquí",
        ) { homeNote = if (com.cockpitf30.nav.HomeArrival.setHere(ctx)) "Guardada: esta es casa." else "Aún sin buena señal de GPS." }
        var greet by remember { mutableStateOf(settings.assistantHomeGreeting) }
        ChoiceRow("Avisar al llegar", "«Ya estamos en casa» al volver.", listOf("Sí", "No"), if (greet) 0 else 1) {
            greet = it == 0
            settings.assistantHomeGreeting = greet
        }
    }
    SettingGroup("Coche aparcado") {
        val spot by com.cockpitf30.nav.ParkingSpot.spot.collectAsStateWithLifecycle()
        ActionRow(
            "Dónde está el coche",
            spot?.let { "Guardado el ${it.day()} a las ${it.time()}. Sale como QR para el móvil y se puede compartir." }
                ?: "Se guarda solo al llevar unos segundos parado con buena señal de GPS.",
            "Ver QR",
        ) { com.cockpitf30.nav.ParkingSpot.showing.value = true }
        var email by remember { mutableStateOf(com.cockpitf30.nav.ParkingSpot.email(ctx)) }
        var editing by remember { mutableStateOf(false) }
        ActionRow("Correo para la ubicación", email ?: "Ninguno. Con un correo guardado, «Enviar» abre el correo ya escrito.", if (email == null) "Añadir" else "Cambiar") { editing = true }
        if (editing) TextDialog("Correo para la ubicación del coche", email.orEmpty(), onDismiss = { editing = false }) { v ->
            when {
                v.isBlank() -> { com.cockpitf30.nav.ParkingSpot.setEmail(ctx, null); email = null; editing = false; null }
                !com.cockpitf30.nav.ParkingSpot.validEmail(v) -> "Ese correo no parece válido."
                else -> { com.cockpitf30.nav.ParkingSpot.setEmail(ctx, v); email = v.trim(); editing = false; null }
            }
        }
    }
    SettingGroup("Sonido deportivo") {
        val es = com.cockpitf30.drive.EngineSound
        var style by remember { mutableStateOf(settings.engineSound) }
        ChoiceRow(
            "Sonido del motor",
            "Por los altavoces, sincronizado con las revoluciones, como el sonido activo de los deportivos: suena al acelerar y queda de fondo al ir constante. Eléctrico: un silbido que sube con la velocidad, solo al acelerar de bajas a medias vueltas. Leyenda: música de banda sonora que cambia de acorde con la velocidad y brilla al acelerar. Parado al ralentí, nada; la música sigue sonando.",
            com.cockpitf30.drive.EngineSound.Style.entries.map { it.label }, style,
        ) { style = it; settings.engineSound = it; es.reload() }
        var level by remember { mutableStateOf(settings.engineSoundLevel) }
        StepperRow("Intensidad", "Respecto al volumen de la radio.", "$level %",
            onMinus = { level = (level - 10).coerceAtLeast(10); settings.engineSoundLevel = level; es.reload() },
            onPlus = { level = (level + 10).coerceAtMost(100); settings.engineSoundLevel = level; es.reload() })
        var pops by remember { mutableStateOf(settings.engineSoundPops) }
        ToggleRow("Petardeo al soltar gas", "Algún petardeo del escape al cortar gas desde arriba.", pops, enabled = style != 0) {
            pops = it; settings.engineSoundPops = it; es.reload()
        }
        ActionRow("Probar el sonido", "Dos acelerones de 7 s, aunque el coche esté parado.", "Probar") {
            if (style == 0) { style = 1; settings.engineSound = 1 }
            es.test()
        }
        var query by remember { mutableStateOf(settings.canQueryMs) }
        val queries = listOf(100, 70, 50, 30)
        // Se refresca al volver a la pantalla: basta para ver si la caja aguanta.
        val measured = if (es.gapAvgMs > 0) "Llegan cada ${es.gapAvgMs} ms de media (la más lenta, ${es.gapMaxMs} ms)." else "Aún no han llegado rpm de la caja CAN."
        ChoiceRow("Leer revoluciones cada", "Más rápido, mejor sincronía (y aguja más fluida) si la caja aguanta. $measured",
            queries.map { "$it ms" }, queries.indexOf(query).coerceAtLeast(0)) {
            query = queries[it]; settings.canQueryMs = query
        }
    }
    SettingGroup("Cuadro") {
        var shift by remember { mutableStateOf(settings.shiftIndicator) }
        ToggleRow("Flecha de cambio de marcha", "Indica cuándo subir o bajar marcha para gastar menos. Se aplica al volver a abrir la pantalla.", shift) {
            shift = it; settings.shiftIndicator = it
        }
    }
    SettingGroup("Mantenimiento") {
        ActionRow("Aceite, neumáticos e ITV", "Kilómetros del coche, intervalos y fechas de revisión.", "Abrir ›") { onOpen(Screen.MAINTENANCE) }
    }
}

@Composable
internal fun AlertSettings() {
    val ctx = LocalContext.current
    val settings = remember { AppSettings(ctx) }
    val scope = rememberCoroutineScope()
    val pois by RoutePois.state.collectAsStateWithLifecycle()
    var on by remember { mutableStateOf(settings.routeAlerts) }
    var cats by remember { mutableStateOf(AlertCategory.entries.filter { settings.alertCategory(it) }.toSet()) }
    SettingGroup("General") {
        ToggleRow("Avisos en ruta", "El asistente avisa mientras conduces. Por voz: «desactiva los avisos».", on) {
            on = it
            settings.routeAlerts = it
            if (!it) RouteAlerts.hide()
        }
        ActionRow(
            "Probar un aviso",
            when {
                pois.loading -> "Descargando puntos de interés…"
                pois.error != null && pois.pois.isEmpty() -> "Sin conexión con OpenStreetMap ahora mismo."
                else -> "${pois.pois.size} puntos de interés en 12 km · ${pois.near.size} a menos de 5 km."
            },
            "Probar",
        ) { RouteAlerts.test(scope) }
    }
    SettingGroup("Qué avisar") {
        AlertCategory.entries.forEach { c ->
            ToggleRow(c.label, alertHint(c), c in cats, enabled = on) { v ->
                cats = if (v) cats + c else cats - c
                settings.setAlertCategory(c, v)
            }
        }
    }
}

private fun alertHint(c: AlertCategory): String = when (c) {
    AlertCategory.RADAR -> "«Radar a 400 metros» con su límite."
    AlertCategory.SAFETY -> "Peligros señalizados y pasos a nivel."
    AlertCategory.FUEL -> "La gasolinera más barata a tu alcance cuando queda poca autonomía."
    AlertCategory.REST -> "Áreas de descanso tras hora y media al volante."
    AlertCategory.TOURISM -> "Monumentos, miradores y pueblos con artículo en Wikipedia, con foto."
    AlertCategory.FOOD -> "Restaurantes a la hora de comer o cenar, y hoteles y campings por la noche o tras tres horas al volante."
    AlertCategory.WIND -> "Viento de proa, de través o de popa según el rumbo, en términos náuticos, cuando sopla con fuerza."
    AlertCategory.ROAD -> "Cuestas y viento que se notan en el esfuerzo, el ritmo del viaje y los túneles o zonas sin cobertura."
}

@Composable
internal fun RadioSettings(onOpen: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val settings = remember { AppSettings(ctx) }
    val radio by Radio.state.collectAsStateWithLifecycle()
    SettingGroup("Sonido") {
        StepperRow("Volumen de la radio", "Independiente del volumen general.", "${radio.volume} %",
            onMinus = { Radio.changeVolume(-5) }, onPlus = { Radio.changeVolume(5) })
        var autoPlay by remember { mutableStateOf(settings.radioAutoPlay) }
        ToggleRow("Poner la última emisora al arrancar", "Vuelve a sonar la última que escuchaste, salvo que ya suene otra música.", autoPlay) {
            autoPlay = it; settings.radioAutoPlay = it
        }
        var duck by remember { mutableStateOf(settings.radioDuckAssistant) }
        ToggleRow("Bajar la radio cuando habla el asistente", "También mientras te escucha, para que te entienda.", duck) {
            duck = it; settings.radioDuckAssistant = it
        }
        var duckNav by remember { mutableStateOf(settings.radioDuckNav) }
        ToggleRow("Bajar la radio con las indicaciones de Google Maps", "Baja la radio por Internet mientras Maps da una indicación.", duckNav) {
            duckNav = it; settings.radioDuckNav = it
            if (it) Thread({ com.cockpitf30.radio.NavDuck.claim(ctx) }, "navegador-radio").start()
        }
        ActionRow("Emisoras y favoritas", null, "Abrir Radio ›") { onOpen(Screen.RADIO) }
    }
}

/**
 * Con Google Maps en pantalla completa: Android no deja meter Maps dentro de la app, así que
 * la app se queda «al lado»: mini cockpit flotante encima, «Hola Athos» sigue escuchando y las
 * indicaciones de Maps se ven en el cockpit al volver.
 */
@Composable
internal fun MapsSettings() {
    val ctx = LocalContext.current
    val settings = remember { AppSettings(ctx) }
    // Los permisos se dan en pantallas del sistema: al volver se miran otra vez.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val resumed by lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val canOverlay = remember(resumed) { com.cockpitf30.overlay.MiniCockpit.canShow(ctx) }
    val hasNotif = remember(resumed) { com.cockpitf30.nav.MapsGuidanceState.hasAccess(ctx) }

    SettingGroup("Encima de Maps") {
        var mini by remember { mutableStateOf(settings.miniCockpit) }
        ToggleRow(
            "Mini cockpit flotante",
            "Barra con velocidad, marcha, rpm, autonomía, radares y el asistente encima de Maps y de otras apps. Se arrastra a donde moleste menos; tocar la velocidad la pliega.",
            mini && canOverlay,
        ) {
            mini = it; settings.miniCockpit = it
            if (it && !canOverlay) com.cockpitf30.overlay.MiniCockpit.requestPermission(ctx)
        }
        if (mini && !canOverlay) {
            ActionRow("Falta el permiso «Mostrar sobre otras apps»", "Sin él no se puede pintar encima de Maps.", "Dar permiso ›") {
                com.cockpitf30.overlay.MiniCockpit.requestPermission(ctx)
            }
        }
        var listen by remember { mutableStateOf(settings.listenOutsideApp) }
        ToggleRow(
            "«Hola Athoox» también con Maps delante",
            "El micrófono sigue abierto fuera de la app. Las preguntas se contestan sin quitar el mapa; «abre la radio» o «vuelve al inicio» traen la app.",
            listen,
        ) {
            listen = it; settings.listenOutsideApp = it
            com.cockpitf30.service.VehicleService.start(ctx)
        }
    }

    SettingGroup("Indicaciones de Maps en la app") {
        Hint("Mientras Maps navega, el próximo giro y la llegada salen arriba del cockpit, y puedes preguntar «¿cuál es el siguiente giro?» o «¿cuánto falta?». Se leen de la notificación de Maps.")
        if (hasNotif) {
            ActionRow("Acceso a notificaciones: concedido", "Para quitarlo, en los ajustes de Android.", "Abrir ›") {
                com.cockpitf30.nav.MapsGuidanceState.requestAccess(ctx)
            }
        } else {
            ActionRow("Acceso a notificaciones", "En la lista que se abre, activa Athoox.", "Dar acceso ›") {
                if (!com.cockpitf30.nav.MapsGuidanceState.requestAccess(ctx)) {
                    android.widget.Toast.makeText(ctx, "Esta radio no tiene esa pantalla de ajustes", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    SettingGroup("Pantalla dividida (experimental)") {
        Hint("Android no deja meter Google Maps dentro de otra app: solo el sistema puede incrustar ventanas ajenas. Lo más parecido es la pantalla dividida, si la radio la permite.")
        var split by remember { mutableStateOf(settings.splitScreenMaps) }
        ToggleRow(
            "Abrir Maps al lado del cockpit",
            "Pide a Android abrir Maps en la otra mitad de la pantalla. Si la radio no tiene pantalla dividida, Maps se abre como siempre (y queda el mini cockpit).",
            split,
        ) { split = it; settings.splitScreenMaps = it }
    }
}
