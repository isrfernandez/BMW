package com.cockpitf30.assistant

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import com.cockpitf30.fuel.FuelRepository
import com.cockpitf30.fuel.FuelStations
import com.cockpitf30.nav.RouteTracker
import com.cockpitf30.ui.screens.DEMO_CENTER
import com.cockpitf30.ui.screens.GOOGLE_MAPS
import com.cockpitf30.ui.screens.Screen
import com.cockpitf30.ui.screens.km
import com.cockpitf30.ui.screens.launch
import com.cockpitf30.ui.screens.place
import com.cockpitf30.vehicle.VehicleRepository
import com.cockpitf30.vehicle.trip.TripComputer
import com.cockpitf30.weather.WeatherRepository
import com.cockpitf30.weather.Wind
import com.cockpitf30.weather.wmoCondition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.util.Locale

// Respuestas con datos: dónde dormir/comer, gasolineras, tiempo, información del viaje, avisos, web, tráfico, aparcamiento y llamadas.

/** «¿Dónde he aparcado?», «envía la ubicación del coche». */
internal fun VoiceAssistant.parking(send: ParkingSend?): String {
    val spot = com.cockpitf30.nav.ParkingSpot.let { it.load(app); it.spot.value }
        ?: return "Aún no tengo guardado dónde está el coche. Lo guardo cuando llevas unos segundos parado con buena señal de GPS."
    com.cockpitf30.nav.ParkingSpot.showing.value = true
    val whenS = "desde el ${spot.day()} a las ${spot.time()}"
    return when (send) {
        ParkingSend.EMAIL -> {
            val to = com.cockpitf30.nav.ParkingSpot.email(app)
                ?: return "No tengo ningún correo guardado. Escanea el QR de la pantalla, o añade un correo en Ajustes, Conducción."
            if (com.cockpitf30.nav.ParkingSpot.sendEmail(app)) "Abro el correo para $to con la ubicación. Solo falta enviarlo."
            else "En la radio no hay app de correo. Escanea el QR con el móvil y lo tienes en el mapa."
        }
        ParkingSend.SHARE -> if (com.cockpitf30.nav.ParkingSpot.share(app)) "Elige con qué app la mando."
            else "En la radio no hay apps para compartir. Escanea el QR con el móvil."
        null -> "El coche está aparcado $whenS. Te enseño el QR: escanéalo con el móvil y se abre en el mapa."
    }
}

/**
 * Busca en la agenda y llama. Con un único contacto que encaja llama al terminar de decirlo;
 * con varios pide nombre y apellido; un número dictado se marca tal cual.
 */
internal fun VoiceAssistant.callContact(who: String): String {
    val number = com.cockpitf30.system.VoiceMatch.spokenNumber(who)
    if (number != null) {
        afterSpeaking { com.cockpitf30.system.Contacts.call(app, number) }
        return "Llamando al ${number.chunked(3).joinToString(" ")}"
    }
    val book = contactsCache ?: com.cockpitf30.system.Contacts.load(app).also { if (it.isNotEmpty()) contactsCache = it }
    if (book.isEmpty()) {
        open(Screen.PHONE)
        return if (!com.cockpitf30.system.Contacts.canRead(app)) "No tengo permiso para ver tus contactos. Te abro el teléfono"
        else "No veo la agenda. ¿Está el móvil conectado por Bluetooth?"
    }
    val found = com.cockpitf30.system.VoiceMatch.match(who, book) { it.name }
    val people = found.distinctBy { com.cockpitf30.system.VoiceMatch.normalize(it.name) }
    return when {
        found.isEmpty() -> joke("No encuentro a $who en tus contactos", "call.notfound")
        people.size == 1 -> {
            val c = found.first()
            afterSpeaking { com.cockpitf30.system.Contacts.call(app, c.number) }
            joke("Llamando a ${c.name}", "call.found")
        }
        else -> {
            val names = people.take(3).map { it.name }
            conversation.ask(Pending.ChooseContact(names), System.currentTimeMillis())
            "Tengo ${people.size}: " + names.joinToString(", ") + ". ¿Cuál? Dime nombre y apellido, o el primero, el segundo…"
        }
    }
}

/**
 * «Dónde comer», «hoteles», «campings»: los tres más cercanos, el primero en la ventanita y
 * «¿te llevo?». Si aún no se había descargado, contesta que lo mira y lo dice al llegar.
 */
internal fun VoiceAssistant.stays(c: Command.Stays, now: Long): String {
    val pos = com.cockpitf30.nav.RouteTracker.state.value.position ?: com.cockpitf30.nav.RoutePois.state.value.position
    val bearing = com.cockpitf30.nav.RouteTracker.state.value.bearing
    val fl = com.cockpitf30.nav.FoodLodging
    val before = fl.state.value
    fun reply(): Pair<String, com.cockpitf30.nav.StayView?> {
        val st = fl.state.value
        val near = pos?.let { fl.views(it, bearing, st.stays) } ?: emptyList()
        var kinds = c.kinds
        // Sin restaurantes vale un bar, y sin hoteles un camping (y al revés).
        if (near.none { it.stay.kind in kinds }) {
            kinds = kinds + kinds.flatMap {
                when (it) {
                    com.cockpitf30.nav.StayKind.EAT -> listOf(com.cockpitf30.nav.StayKind.DRINK)
                    com.cockpitf30.nav.StayKind.DRINK -> listOf(com.cockpitf30.nav.StayKind.EAT)
                    com.cockpitf30.nav.StayKind.SLEEP -> listOf(com.cockpitf30.nav.StayKind.CAMP)
                    com.cockpitf30.nav.StayKind.CAMP -> listOf(com.cockpitf30.nav.StayKind.SLEEP)
                }
            }
        }
        val r = fl.answer(kinds, near, st, pos != null)
        r.second?.let { v ->
            conversation.ask(Pending.Confirm(Command.GoTo(v.stay.name, v.stay.lat, v.stay.lon)), System.currentTimeMillis())
            com.cockpitf30.nav.RouteAlerts.show(fl.alert(v).copy(at = System.currentTimeMillis()))
        }
        return r
    }
    if (pos == null) return reply().first
    val far = before.center?.let { com.cockpitf30.nav.RouteTracker.distance(it, pos) > 2500 } ?: true
    if (before.stays.isNotEmpty() && !far) return reply().first
    fl.maybeFetch(null, pos, force = true)
    val seq = hushSeq
    scope.launch {
        val done = kotlinx.coroutines.withTimeoutOrNull(60_000) {
            fl.state.first { it.updatedAt > before.updatedAt || (!it.loading && it.error != null) }
        }
        if (done != null) sayLater(reply().first, seq)
    }
    return if (before.stays.isNotEmpty()) reply().first.substringBefore(" ¿Te llevo") + " Lo actualizo, un momento."
    else "Miro qué hay por aquí, un momento."
}

/**
 * ¿El sitio geocodificado [place] se parece a lo que se pidió [query]? Comparte alguna palabra
 * significativa (≥4 letras). Evita fijar en «Radares y rutas» una ciudad que no es la pedida
 * cuando se pide una dirección o un POI que el geocodificador de ciudades no encuentra bien.
 */
internal fun VoiceAssistant.placeMatchesQuery(place: String, query: String): Boolean {
    fun words(s: String) = VoiceCommands.normalize(s).split(' ').filter { it.length >= 4 }.toSet()
    val q = words(query)
    if (q.isEmpty()) return true
    val p = words(place)
    return q.any { it in p }
}

internal fun VoiceAssistant.navigateTo(q: String) {
    val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(q))).setPackage(GOOGLE_MAPS)
    if (nav.resolveActivity(app.packageManager) != null) launch(app, nav)
    else launch(app, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(q))))
}

/** Una de las gasolineras de las que se acaba de hablar: describirla, su precio o ir. */
internal fun VoiceAssistant.station(c: Command.Station, now: Long): String {
    val n = nearStations.getOrNull(c.index) ?: return Personality.line("nostations")
    conversation.setStations(nearStations.size, c.index)
    val s = n.station
    return when (c.action) {
        StationAction.DESCRIBE -> {
            open(Screen.FUEL)
            conversation.ask(Pending.Confirm(Command.Station(c.index, StationAction.GO)), now)
            (if (c.index == 0) "La más cercana es " else "La siguiente es ") +
                "${s.brand}, a ${FuelStations.formatDistance(n.meters)}, en ${place(s)}" +
                (s.diesel?.let { ". El diésel, a ${FuelStations.formatPrice(it)} euros" } ?: "") +
                ". " + Personality.line("ask.go")
        }
        StationAction.PRICE -> {
            conversation.ask(Pending.Confirm(Command.Station(c.index, StationAction.GO)), now)
            when {
                s.diesel != null -> "En ${s.brand} el diésel está a ${FuelStations.formatPrice(s.diesel)} euros" +
                    (s.gasoline95?.let { " y la gasolina 95 a ${FuelStations.formatPrice(it)}" } ?: "") + ". " + Personality.line("ask.go")
                s.gasoline95 != null -> "En ${s.brand} no hay diésel; la gasolina 95 está a ${FuelStations.formatPrice(s.gasoline95)} euros"
                else -> "No tengo los precios de ${s.brand}"
            }
        }
        StationAction.GO -> {
            afterSpeaking { navigateTo("${s.lat},${s.lon}") }
            joke("Vamos a ${s.brand}, en ${place(s)}", "station.go")
        }
    }
}

/** El tiempo de un sitio nombrado: se consulta aparte (la pantalla sigue con su localidad). */
internal fun VoiceAssistant.weatherAt(c: Command.WeatherAt): String {
    val seq = hushSeq
    val es = Locale("es", "ES")
    scope.launch {
        val got = runCatching { WeatherRepository.forecastFor(c.place) }.getOrNull()
        val text = if (got == null) "No encuentro el tiempo de ${c.place}." else {
            val (place, f) = got
            val d = f.days.getOrNull(c.offset)
            when {
                c.offset == 0 -> "En ${place.name}, ${f.tempC} grados y ${wmoCondition(f.code).text.lowercase(es)}" +
                    (d?.let { ". Hoy entre ${it.minC} y ${it.maxC}" } ?: "") +
                    (d?.precipProbMax?.takeIf { it >= 30 }?.let { ". Probabilidad de lluvia del $it por ciento" } ?: "")
                d == null -> "No tengo previsión de ${place.name} para ese día."
                else -> (if (c.offset == 1) "Mañana" else "Pasado mañana") + " en ${place.name}, ${wmoCondition(d.code).text.lowercase(es)}, entre ${d.minC} y ${d.maxC} grados" +
                    (d.precipProbMax?.takeIf { it >= 30 }?.let { ". Probabilidad de lluvia del $it por ciento" } ?: "")
            }
        }
        sayLater(text, seq)
    }
    return "Miro el tiempo en ${c.place.split(' ').joinToString(" ") { w -> if (w.length > 3) w.replaceFirstChar { it.uppercase() } else w }}."
}

internal fun VoiceAssistant.weatherDay(offset: Int): String {
    open(Screen.WEATHER)
    val f = WeatherRepository.state.value.forecast ?: return "Todavía no tengo el tiempo"
    val d = f.days.getOrNull(offset) ?: return "No tengo previsión para ese día"
    val es = Locale("es", "ES")
    val label = when (offset) {
        0 -> "Hoy"
        1 -> "Mañana"
        2 -> "Pasado mañana"
        else -> "El " + d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, es)
    }
    val rain = d.precipProbMax?.takeIf { it >= 30 }?.let { ". Probabilidad de lluvia del $it por ciento" } ?: ""
    val wind = (if (offset == 0) Wind.today(f) else Wind.day(f, d.date))?.let { ". $it" } ?: ""
    return joke("$label, ${wmoCondition(d.code).text.lowercase(es)}, entre ${d.minC} y ${d.maxC} grados$rain$wind", "weather")
}

internal fun VoiceAssistant.info(topic: InfoTopic, now: Long = System.currentTimeMillis()): String {
    val car = VehicleRepository.state.value
    val es = Locale("es", "ES")
    return when (topic) {
        InfoTopic.RANGE -> {
            val range = car.rangeKm?.let { "Te quedan unos $it kilómetros de autonomía" }
            val level = car.fuelLevel?.let { "el depósito está al ${(it * 100).toInt()} por ciento" }
            val key = if ((car.rangeKm ?: 999) < 80) "range.low" else "range"
            if ((car.rangeKm ?: 999) < 80) conversation.ask(Pending.Confirm(Command.Info(InfoTopic.FUEL_NEAR)), now)
            when {
                range != null && level != null -> joke("$range y $level", key)
                range != null -> joke(range, key)
                level != null -> level.replaceFirstChar { it.uppercase() }
                else -> "Todavía no me llega la autonomía del coche"
            }
        }
        InfoTopic.FUEL_NEAR -> {
            open(Screen.FUEL)
            val route = RouteTracker.state.value
            val pos = route.position
            if (pos == null) {
                "No sé dónde estamos todavía; te abro las gasolineras"
            } else {
                val list = if (!route.live) FuelRepository.demoList(FuelRepository.state.value.stations, DEMO_CENTER) else FuelRepository.state.value.stations
                nearStations = FuelStations.nearest(list, pos, limit = 5)
                if (nearStations.isEmpty()) "No tengo gasolineras cerca"
                else station(Command.Station(0, StationAction.DESCRIBE), now)
            }
        }
        InfoTopic.TYRES -> {
            open(Screen.VEHICLE)
            "La caja no me da la presión. Te abro el iDrive original: entra en Estado del vehículo"
        }
        InfoTopic.DOORS -> {
            open(Screen.VEHICLE)
            joke("No puedo ver las puertas. Te abro el iDrive original", "doors")
        }
        InfoTopic.TRIP -> {
            open(Screen.TRIP)
            val trips = TripComputer.state.value
            val trip = trips.current ?: trips.last
            if (trip == null) "Aún no hay ningún viaje"
            else joke("${if (trips.current != null) "Llevas" else "En el último viaje hiciste"} ${km(trip.distanceKm)} kilómetros en ${Copilot.duration(trip.durationMillis)}", "trip")
        }
        InfoTopic.WEATHER -> {
            open(Screen.WEATHER)
            val w = WeatherRepository.state.value
            val f = w.forecast
            if (f == null) "Todavía no tengo el tiempo"
            else {
                val today = f.days.firstOrNull()
                val rain = today?.precipProbMax?.takeIf { it >= 30 }?.let { ". Probabilidad de lluvia del $it por ciento" } ?: ""
                joke((w.placeName?.let { "En $it, " } ?: "") + "${f.tempC} grados y ${wmoCondition(f.code).text.lowercase(es)}" +
                    (today?.let { ". Hoy entre ${it.minC} y ${it.maxC}" } ?: "") + rain +
                    (Wind.today(f)?.let { ". $it" } ?: ""), "weather")
            }
        }
        InfoTopic.WIND -> {
            val f = WeatherRepository.state.value.forecast
            val w = f?.let { Wind.now(it) }
            if (f == null || w == null) "Todavía no tengo el viento"
            else {
                val route = RouteTracker.state.value
                val moving = (car.speedKmh ?: 0) >= 20 || (!route.live && route.position != null && com.cockpitf30.ui.components.DemoTour.running)
                val rel = if (moving && w.kmh >= Wind.CALM_KMH) " " + Wind.spokenRelative(w, Wind.relative(w.fromDeg, route.bearing)) else ""
                joke((Wind.today(f) ?: Wind.spoken(w)) + "." + rel, "weather")
            }
        }
        InfoTopic.TIME -> LocalTime.now().let { joke("Son las ${it.hour}:${"%02d".format(it.minute)}", "time") }
        InfoTopic.SPEED -> car.speedKmh?.let { joke("Vas a $it kilómetros por hora", "speed") } ?: "No me llega la velocidad"
        InfoTopic.GUIDANCE -> com.cockpitf30.nav.MapsGuidanceState.current.value?.let { com.cockpitf30.nav.MapsGuidanceState.spoken(it) }
            ?: com.cockpitf30.nav.DestinationProgress.spoken()
            ?: if (!com.cockpitf30.nav.MapsGuidanceState.hasAccess(app)) "Para leer las indicaciones de Maps dame acceso a las notificaciones en Ajustes, Junto a Google Maps"
            else "Maps no está navegando ahora mismo"
    }
}

/** «Desactiva los avisos», «activa los avisos turísticos»… */
internal fun VoiceAssistant.alerts(c: Command.Alerts): String {
    val st = settings()
    val cat = c.category
    if (cat == null) {
        st.routeAlerts = c.on
        if (!c.on) com.cockpitf30.nav.RouteAlerts.hide()
        return if (c.on) "Avisos en ruta activados: radares, seguridad, combustible, descanso y sitios turísticos. Puedes quitar uno, por ejemplo: desactiva los avisos turísticos."
        else joke("Vale, sin avisos en ruta. Si los quieres otra vez, di activa los avisos", "cancel")
    }
    st.setAlertCategory(cat, c.on)
    if (c.on && !st.routeAlerts) st.routeAlerts = true
    if (!c.on && (cat == com.cockpitf30.nav.AlertCategory.SAFETY || cat == com.cockpitf30.nav.AlertCategory.RADAR)) {
        Asimov.obeyButCare()?.let { return "Avisos ${cat.spoken} desactivados. $it" }
    }
    return if (c.on) "Avisos ${cat.spoken} activados" else joke("Avisos ${cat.spoken} desactivados", "cancel")
}

// ---------------------------------------------------------------- copiloto

/**
 * «Pregunta a Google…»: busca la respuesta y la lee en dos o tres frases, sin abrir nada en
 * pantalla (conduciendo, mirar la búsqueda es peligroso). Sin pregunta, parado se abre el asistente
 * de Google como antes; en marcha se explica cómo pedirlo.
 */
internal fun VoiceAssistant.askWeb(query: String?): String {
    // «Búscalo en Google», «pregunta eso a Google»: lo último que preguntaste.
    val q = query?.trim()?.takeUnless { VoiceCommands.normalize(it) in setOf("", "lo", "eso", "esto", "por favor", "eso por favor") }
        ?: conversation.history().lastOrNull { it.heard != null && it.command !is Command.AskGoogle && it.heard.split(' ').size >= 3 }?.heard
    if (q.isNullOrBlank()) {
        val moving = (VehicleRepository.state.value.speedKmh ?: 0) > 5
        return if (!moving && canOpenGoogleAssistant(null)) {
            afterSpeaking { openGoogleAssistant(null) }
            joke("Abro Google", "google")
        } else "Dime la pregunta seguida, por ejemplo: pregunta a Google a qué hora cierra el Prado."
    }
    // «¿Hay atasco en la A-4?»: la DGT lo sabe mejor que una búsqueda.
    com.cockpitf30.nav.TrafficInfo.roadQuestion(q)?.let { return askTraffic(it) }
    val seq = hushSeq
    val started = System.currentTimeMillis()
    // A quién se pregunta primero (se dice en voz alta y sirve para avisar si al final contesta otro).
    val st = settings()
    val who = when {
        (st.assistantAnswerKey ?: st.assistantCloudKey) != null -> "Gemini"
        st.assistantSerpKey != null -> "Google"
        else -> "la Wikipedia"
    }
    val job = scope.launch {
        val a = withContext(Dispatchers.IO) { runCatching { webAnswer(q) }.getOrNull() }
        val secs = (System.currentTimeMillis() - started) / 1000
        logState("respuesta web en $secs s (${a?.source ?: "nada"}${WebAnswer.serpError?.let { ", SerpApi: $it" } ?: ""}${WebAnswer.lastError?.let { ", Gemini: $it" } ?: ""})")
        // Si ha tardado, se avisa de que es la respuesta a lo de antes (puede que ya estuvieras a otra cosa).
        val lead = (if (secs >= 6) READY.random() + " " else "") + fallbackLead(who, a?.source)
        sayLater(a?.text?.let { lead + it } ?: noAnswer(who), seq)
    }
    // Si tarda mucho, una sola vez: que sepas que sigue en ello.
    scope.launch {
        delay(9_000)
        if (job.isActive && seq == hushSeq) sayLater(STILL.random(), seq)
    }
    // Dice a quién lo pregunta y repite lo que ha oído: si el reconocedor lo ha oído mal, lo sabes antes.
    return ASKING.random().format(who, q.trimEnd('?', '.')) + " " + WILL_TELL.random()
}

/**
 * Si se preguntó a [asked] pero ha contestado otra fuente ([source] de [WebAnswer.Answer]), se dice al
 * principio: así se sabe que Gemini falló y que se ha probado lo siguiente. Vacío si contestó el mismo.
 */
internal fun fallbackLead(asked: String, source: String?): String {
    val said = when (source) {
        "Gemini" -> "Gemini"
        "Google" -> "Google"
        "Wikipedia" -> "la Wikipedia"
        else -> return ""
    }
    return if (said == asked) "" else "$asked no ha contestado; según ${said}: "
}

/** Nada en ninguna fuente: dice que lo ha intentado todo (con una sola fuente, solo esa). */
internal fun noAnswer(asked: String): String =
    if (asked == "la Wikipedia") "No he encontrado una respuesta clara en la Wikipedia. Prueba a preguntarlo de otra forma."
    else "No he encontrado una respuesta clara: ni $asked ni las otras fuentes han contestado. Puede que no haya conexión; prueba en un momento."

/** Pregunta con las claves de Ajustes (SerpApi con su tope mensual, Gemini, Wikipedia). Bloquea. */
internal fun VoiceAssistant.webAnswer(q: String): WebAnswer.Answer? {
    val st = settings()
    val left = st.serpMonthlyCap - st.serpSearchesThisMonth
    return WebAnswer.ask(q, st.assistantAnswerKey ?: st.assistantCloudKey, st.assistantAnswerModel,
        serpKey = st.assistantSerpKey, allowSerp = left > 0, onSerpSearch = { st.addSerpSearch() }, serpBudgetLeft = left)
}

/** Tráfico en una carretera según la DGT, leído en cuanto llega. */
internal fun VoiceAssistant.askTraffic(road: String): String {
    val seq = hushSeq
    scope.launch {
        val text = withContext(Dispatchers.IO) { runCatching { com.cockpitf30.nav.TrafficInfo.spokenFor(road) }.getOrNull() }
        logState("tráfico $road (${com.cockpitf30.nav.TrafficInfo.lastError ?: "ok"})")
        sayLater(text ?: "No he podido consultar la DGT ahora mismo.", seq)
    }
    return "Miro la DGT en la $road."
}

/**
 * Algo que no sabe de memoria: no gasta búsquedas por su cuenta, pregunta antes «¿se lo pregunto a
 * Google?» y con un «sí» lo busca.
 */
internal fun VoiceAssistant.offerSearch(query: String, now: Long): String {
    conversation.ask(Pending.Confirm(Command.AskGoogle(query)), now)
    return Personality.line("unknown.question")
}

private fun VoiceAssistant.canOpenGoogleAssistant(query: String?): Boolean = googleIntent(query) != null

/** Abre la app de Google con la pregunta, o el asistente de Google si no hay pregunta. */
internal fun VoiceAssistant.openGoogleAssistant(query: String?): Boolean {
    val intent = googleIntent(query) ?: return false
    launch(app, intent)
    return true
}

private fun VoiceAssistant.googleIntent(query: String?): Intent? {
    val pm = app.packageManager
    val candidates = if (query != null) {
        listOf(
            Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query).setPackage("com.google.android.googlequicksearchbox"),
            Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query),
        )
    } else {
        listOf(Intent(Intent.ACTION_VOICE_COMMAND), Intent("android.intent.action.ASSIST"))
    }
    return candidates.firstOrNull { it.resolveActivity(pm) != null }
}

// ---------------------------------------------------------------- voz
