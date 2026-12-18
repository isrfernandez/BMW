package com.cockpitf30.assistant

import com.cockpitf30.vehicle.Maintenance
import com.cockpitf30.ui.screens.Screen
import com.cockpitf30.ui.screens.launch
import com.cockpitf30.ui.screens.openMaps
import com.cockpitf30.ui.screens.openMusic
import com.cockpitf30.weather.WeatherRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

// Ejecución de las órdenes reconocidas: qué se responde y qué se hace con cada Command.

/** Órdenes que hacen algo (abrir, poner un modo, la radio…): llevan «Entendido, Capi» delante. */
internal fun VoiceAssistant.acknowledges(c: Command): Boolean = when (c) {
    is Command.Open -> c.screen != Screen.MAINTENANCE && c.screen != Screen.TOURISM
    is Command.Mode, is Command.Daylight, Command.Music, Command.Maps, Command.CloseMaps,
    Command.RadioStop, is Command.RadioVolume, is Command.RadioNext -> true
    else -> false
}

/** Lo que dice al abrir una pantalla con una orden rápida (null = la respuesta de siempre). */
internal fun VoiceAssistant.shortName(screen: Screen): String? = when (screen) {
    Screen.PERFORMANCE -> "Rendimiento"
    Screen.ROUTE -> "Radares en ruta"
    Screen.WEATHER -> "El tiempo"
    Screen.TRIP -> "Viaje"
    Screen.FUEL -> "Gasolineras"
    Screen.TOURISM -> "Turismo"
    Screen.CONNECTIONS -> "Conexiones"
    Screen.PHONE -> "Teléfono"
    Screen.APPS -> "Aplicaciones"
    Screen.SETTINGS -> "Ajustes"
    Screen.DIAGNOSTICS -> "Diagnóstico"
    Screen.HOME -> "Inicio"
    Screen.CARDS -> "Tarjetas"
    Screen.RADIO -> "Radio"
    Screen.MAINTENANCE, Screen.VEHICLE -> null
}

/** «21:45». */
private fun VoiceAssistant.clock(at: Long): String =
    java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { "%d:%02d".format(it.hour, it.minute) }

/** Humor de ahora: el de Ajustes, ajustado al ritmo del viaje (más de paseo, menos en ciudad). */
internal fun VoiceAssistant.humor() = com.cockpitf30.drive.DriveCoach.humor(settings().assistantHumor)

/** Respuesta con o sin broma según el nivel de humor; [key] es el tipo de broma de [Lines.QUIPS]. */
internal fun VoiceAssistant.joke(plain: String, key: String?) = Personality.spice(plain, humor(), key)

internal fun VoiceAssistant.perform(c: Command, now: Long = System.currentTimeMillis()): String = when (c) {
    is Command.Open -> if (c.screen == Screen.DIAGNOSTICS && !com.cockpitf30.system.Profiles.current(app).capi) {
        com.cockpitf30.ui.components.AmbientLight.alarm(3_000)
        joke("El diagnóstico y el modo demo son solo para Zeus", null)
    } else {
        open(c.screen, force = true)
        when (c.screen) {
            Screen.FUEL -> joke("Te enseño las gasolineras", "open.fuel")
            Screen.VEHICLE -> joke("Te paso al iDrive original del coche", "open.vehicle")
            Screen.TRIP -> joke("Datos de viaje", "open.trip")
            Screen.WEATHER -> joke("Este es el tiempo", "open.weather")
            Screen.PHONE -> joke("Abro el teléfono", "open.phone")
            Screen.APPS -> joke("Tus aplicaciones", "open.apps")
            Screen.DIAGNOSTICS -> joke("Abro el diagnóstico", null)
            Screen.SETTINGS -> joke("Abro los ajustes", "open.settings")
            Screen.HOME -> joke("Vuelvo al inicio", "open.home")
            Screen.CARDS -> joke("Estas son tus tarjetas", null)
            Screen.ROUTE -> joke("Radares y tiempo en ruta", "open.route")
            Screen.PERFORMANCE -> joke("Rendimiento", "open.performance")
            Screen.MAINTENANCE -> Maintenance.spoken(com.cockpitf30.ui.screens.serviceStatuses(settings())) ?: "Mantenimiento: todo al día"
            Screen.RADIO -> "Abro la radio"
            Screen.TOURISM -> "Lo más interesante de la zona, dónde comer y dónde dormir"
            Screen.CONNECTIONS -> "Wi-Fi, Bluetooth, cobertura y GPS"
        }
    }
    is Command.Info -> info(c.topic, now)
    is Command.Call -> callContact(c.who)
    is Command.Mode -> {
        com.cockpitf30.ui.theme.DriveModes.select(app, c.mode)
        when (c.mode) {
            com.cockpitf30.ui.theme.DriveMode.SPORT -> joke("Modo Sport", "mode.sport")
            com.cockpitf30.ui.theme.DriveMode.NIGHT -> joke("Modo noche", "mode.night")
            com.cockpitf30.ui.theme.DriveMode.NORMAL -> joke("Modo normal", "mode.normal")
        }
    }
    is Command.Daylight -> {
        com.cockpitf30.ui.theme.DriveModes.setDayTheme(app, c.theme)
        when (c.theme) {
            com.cockpitf30.ui.theme.DayTheme.ON -> "Modo diurno puesto"
            com.cockpitf30.ui.theme.DayTheme.OFF -> "Quito el modo diurno"
            com.cockpitf30.ui.theme.DayTheme.AUTO -> "Modo diurno automático"
        }
    }
    is Command.Navigate -> {
        afterSpeaking { navigateTo(c.destination) }
        // La ruta pedida queda fijada también en «Radares y rutas» (tiempo en ruta hasta el destino).
        // El geocodificador es a nivel de ciudad: solo se fija si el resultado casa con lo pedido, para
        // no anunciar el tiempo de un sitio distinto al que Google Maps lleva de verdad.
        scope.launch {
            runCatching { com.cockpitf30.weather.WeatherRepository.search(c.destination) }.getOrNull()?.firstOrNull()
                ?.takeIf { placeMatchesQuery(it.name, c.destination) }
                ?.let { com.cockpitf30.weather.RouteWeather.setDestination(app, it) }
        }
        joke("Vamos a ${c.destination}", "nav")
    }
    Command.Music -> { afterSpeaking { openMusic(app) }; joke("Abro la música", "music") }
    Command.Maps -> { afterSpeaking { openMaps(app) }; joke("Abro el mapa", "maps") }
    Command.Intro -> {
        afterSpeaking { com.cockpitf30.ui.components.Startup.replay.value++ }
        "Ahí va"
    }
    Command.CloseMaps -> {
        afterSpeaking { com.cockpitf30.nav.MapsGuidanceState.exitNavigation(app) }
        if (com.cockpitf30.nav.MapsGuidanceState.current.value != null) "Cierro la navegación" else "Cierro el mapa"
    }
    is Command.AskGoogle -> askWeb(c.query)
    is Command.InfoAbout -> offerSearch(c.topic, now)
    is Command.RadioPlay -> {
        com.cockpitf30.radio.Radio.init(app)
        open(Screen.RADIO)
        com.cockpitf30.radio.Radio.playByVoice(c.query)
    }
    Command.RadioStop -> { com.cockpitf30.radio.Radio.stop(); "Radio apagada" }
    is Command.RadioVolume -> {
        val r = com.cockpitf30.radio.Radio
        if (c.set != null) r.setVolume(c.set) else r.changeVolume(c.delta)
        "Radio al ${r.state.value.volume} por ciento"
    }
    is Command.RadioNext -> { com.cockpitf30.radio.Radio.next(c.dir); if (c.dir > 0) "Siguiente emisora" else "Emisora anterior" }
    Command.Help -> "Puedo abrir gasolineras, viaje, tiempo, teléfono o apps; decirte la autonomía, el tiempo de hoy o de mañana " +
        "y la gasolinera más cercana; llevarte a un sitio, llamar a alguien, contarte un chiste o una curiosidad, o preguntar a Google. " +
        "Después de contestarte sigo escuchando unos segundos, así que puedes seguir: otra, y mañana, llévame. " +
        "Y puedes ajustar mi humor, decir activa el copiloto, qué hay por aquí, información turística, o desactiva los avisos turísticos. Si quieres tranquilidad, dime desconecta o cállate una hora: me quedo en silencio salvo para lo importante, hasta que digas vuelve."
    Command.Cancel -> joke(Personality.line("cancel"), "cancel")
    Command.Thanks -> joke(Personality.line("thanks"), "thanks")
    Command.No -> Personality.line("no")
    Command.Yes -> Personality.line("yes.nocontext")
    Command.Another -> Personality.line("another.nocontext")
    Command.GoThere -> Personality.line("nothere")
    Command.Price -> info(InfoTopic.FUEL_NEAR, now)
    Command.Repeat -> conversation.lastReply ?: Personality.line("repeat.none")
    Command.Recap -> conversation.recap(now) ?: Personality.chat("recap.none", humor())
    Command.Joke -> if (humor() <= 0) Personality.line("joke.nohumor") else Personality.joke()
    is Command.Chat -> chatReply(c.key, now)
    is Command.RiddleAnswer -> {
        val key = when (c.outcome) { RiddleOutcome.RIGHT -> "riddle.right"; RiddleOutcome.WRONG -> "riddle.wrong"; RiddleOutcome.GIVE_UP -> "riddle.giveup" }
        val r = Personality.chat(key, humor()).replace("{answer}", c.riddle.answer)
        conversation.ask(Pending.Confirm(Command.Chat("riddle")), now)
        "$r ${Personality.line("offer.riddle")}"
    }
    // Los conductores ya no se crean ni se cambian por voz: van por la llave y Ajustes › Usuarios.
    is Command.SetName, Command.Guest -> USERS_BY_KEY
    is Command.DeleteUser -> "Los usuarios se borran en Ajustes, Usuarios."
    Command.ListUsers -> {
        // También abre Ajustes › Usuarios, donde se cambian, se ven sus preferencias y se borran.
        com.cockpitf30.ui.screens.SettingsNav.pending = com.cockpitf30.ui.screens.SettingsSection.USERS
        navigator?.invoke(Screen.SETTINGS)
        listUsers()
    }
    Command.WhoIsCapi -> whoIsCapi()
    is Command.UserPrefs -> userPrefs(c.name)
    is Command.Parking -> parking(c.send)
    Command.SetHome -> if (com.cockpitf30.nav.HomeArrival.setHere(app)) "Hecho, aquí es casa. Cuando volvamos te lo diré." else "Aún no tengo buena señal de GPS. Prueba en un momento."
    Command.AskName -> Personality.chat(if (Personality.userName.isNullOrBlank()) "name.unknown" else "name.ask", humor())
    is Command.Copilot -> {
        val on = c.on ?: true
        settings().copilotEnabled = on
        copilotSnoozeUntil = 0
        if (on) Silence.stop()
        if (on) {
            startCopilot()
            "Modo copiloto activado. Te daré conversación cada ${settings().copilotMinutes} minutos más o menos. Si molesto, di cállate un rato."
        } else joke("Modo copiloto desactivado", "cancel")
    }
    Command.Pause -> if (pausedText != null) "Sigo en pausa. Di sigue cuando quieras" else Personality.line("ack")
    Command.Resume -> {
        val rest = pausedText?.takeIf { now - pausedAt < 10 * 60_000L }
        pausedText = null
        rest?.let { instalment(it, now).first } ?: "No me había quedado a medias. Pregúntame lo que quieras"
    }
    is Command.Alerts -> alerts(c)
    Command.Nearby -> com.cockpitf30.nav.RouteAlerts.nearby(scope)
    Command.AboutThat -> com.cockpitf30.nav.RouteAlerts.more()?.let { instalment(it, now).first } ?: "Todavía no te he hablado de ningún sitio. Pregúntame qué hay por aquí."
    Command.TourInfo -> { val seq = hushSeq; com.cockpitf30.nav.RouteAlerts.tourInfo(scope) { text -> sayLater(text, seq) } }
    is Command.Stays -> stays(c, now)
    is Command.GoTo -> {
        afterSpeaking { navigateTo("%.6f,%.6f".format(java.util.Locale.US, c.lat, c.lon)) }
        scope.launch { com.cockpitf30.weather.RouteWeather.setDestination(app, com.cockpitf30.weather.Place(c.name, null, null, c.lat, c.lon)) }
        joke("Vamos a ${c.name}", "nav")
    }
    Command.Quiet -> {
        val m = Silence.start(Silence.DEFAULT_MIN, now)
        copilotSnoozeUntil = Silence.until.value
        Asimov.obey()?.let { "$it Me callo media hora, salvo avisos importantes." } ?: Silence.quietReply(m)
    }
    is Command.Shutdown -> {
        val m = Silence.start(c.minutes ?: Silence.DEFAULT_MIN, now)
        copilotSnoozeUntil = Silence.until.value
        if (c.law) Silence.shutdownReply(m, clock(Silence.until.value)) else Silence.quietReply(m)
    }
    Command.Unsilence -> {
        val was = Silence.stop()
        copilotSnoozeUntil = 0
        Silence.backReply(was)
    }
    Command.Presence -> Silence.presenceReply(now, clock(Silence.until.value))
    is Command.Station -> station(c, now)
    is Command.WeatherDay -> weatherDay(c.offset)
    is Command.WeatherAt -> weatherAt(c)
    is Command.Humor -> {
        val level = settings().assistantHumor
        if (c.set == null && c.delta == 0) {
            "Mi nivel de humor está al $level por ciento"
        } else {
            val l = (c.set ?: (level + c.delta)).coerceIn(0, 100)
            setHumor(app, l)
            Personality.humorReply(l)
        }
    }
    Command.Honesty -> "Sinceridad al noventa por ciento. El diez restante es por tu bien."
    is Command.Setting -> VoiceSettings.apply(app, c, onVoiceChanged = { runCatching { applyVoice() } }, onListenChanged = { restartListening(app) })
    is Command.OpenSettings -> {
        com.cockpitf30.ui.screens.SettingsNav.pending = c.section
        open(Screen.SETTINGS, force = true)
        "Te abro los ajustes de ${c.section.title.lowercase()}."
    }
    is Command.Unknown -> com.cockpitf30.nav.TrafficInfo.roadQuestion(c.text)?.let { askTraffic(it) }
        ?: if (VoiceCommands.isRealQuestion(c.text) && c.text.split(' ').size >= 3) offerSearch(c.text, now)
        // En plena charla, una frase de verdad que no es una orden ni una pregunta no se recibe con
        // un «no te he entendido»: se comenta como si fuera parte de la conversación y se sigue hablando.
        else if (replyingInFollowUp && c.text.trim().split(Regex("\\s+")).size >= 3) Personality.chat("chat.answer", humor())
        else Personality.line(unknownKey(c.text))
}

/**
 * Charla. Algunas respuestas proponen algo (un chiste, el copiloto, callarse) que se acepta con
 * un «sí»; si la respuesta termina en pregunta, lo que se conteste se comenta en vez de no entenderse.
 */
private fun VoiceAssistant.chatReply(key: String, now: Long): String {
    val h = humor()
    fun offer(text: String, offerKey: String, yes: Command): String {
        conversation.ask(Pending.Confirm(yes), now)
        return "$text ${Personality.line(offerKey)}"
    }
    val reply = when (key) {
        "fact" -> Personality.fact()
        "saying" -> Personality.saying()
        "riddle" -> {
            val r = Personality.riddle()
            conversation.ask(Pending.Guess(r), now)
            return r.question
        }
        "tired" -> { conversation.ask(Pending.Confirm(Command.Info(InfoTopic.FUEL_NEAR)), now); Personality.chat(key, h) }
        "bored" -> { conversation.ask(Pending.Confirm(Command.Joke), now); Personality.chat(key, h) }
        // «Hoy no estás muy hablador»: se disculpa y propone el copiloto (si no está) o una curiosidad.
        // Estaba en silencio y le pides que hable: vuelve.
        "talkative" -> if (Silence.stop()) { copilotSnoozeUntil = 0; Silence.backReply(true) }
            else if (!settings().copilotEnabled) offer(Personality.chat(key, h), "offer.copilot", Command.Copilot(true))
            else offer(Personality.chat(key, h), "offer.fact", Command.Chat(if (kotlin.random.Random.nextBoolean()) "fact" else "question"))
        "chatty" -> offer(Personality.chat(key, h), "offer.quiet", Command.Quiet)
        "sad", "angry", "stressed", "traffic" -> offer(Personality.chat(key, h), "offer.joke", Command.Joke)
        "lonely", "happy" -> offer(Personality.chat(key, h), "offer.chat", Command.Chat("question"))
        else -> Personality.chat(key, h)
    }
    if (conversation.pending == null && reply.trimEnd().endsWith("?")) conversation.ask(Pending.Reply, now)
    return reply
}
