package com.cockpitf30.assistant

import com.cockpitf30.ui.screens.Screen

/** Algo que el asistente ha preguntado y espera que se le conteste. */
sealed interface Pending {
    /** «¿Te llevo?», «¿Te cuento un chiste?»: con un sí se hace [yes]. */
    data class Confirm(val yes: Command, val no: Command = Command.No) : Pending
    /** Ha preguntado «¿cómo te llamas?» al identificar al conductor: basta el nombre solo. */
    data object Name : Pending
    /** «¿Cómo se llama?» tu acompañante. */
    data object PassengerName : Pending
    /** «¿De quién es?» lo que hay que recordar, con acompañantes en el coche. */
    data class Whose(val text: String) : Pending
    /** Pregunta del juego en el aire, con sus tres opciones. */
    data class Quiz(val options: List<String>) : Pending
    /** Hay varios contactos con ese nombre: la siguiente frase es el nombre completo o «el segundo». */
    data class ChooseContact(val names: List<String>) : Pending
    /** Ha preguntado algo de charla («¿y tú qué tal?»): lo que se conteste sin sentido de orden se comenta. */
    data object Reply : Pending
    /** Ha puesto una adivinanza: la siguiente frase es la respuesta (o «me rindo»). */
    data class Guess(val riddle: Riddle) : Pending
}

/** Una vuelta de la conversación: lo oído, cómo se entendió y lo respondido. */
data class Turn(val at: Long, val heard: String?, val command: Command?, val reply: String, /** Quién lo dijo ([SpeakerTurn.Who.label]). */ val who: String? = null)

/**
 * Memoria de la conversación: las últimas frases, lo último de lo que se habló (para entender
 * «¿y mañana?», «otra», «llévame allí») y lo que el asistente ha preguntado. Texto puro, sin Android.
 *
 * El contexto para las preguntas que siguen dura [CONTEXT_MS]; el historial para «¿de qué
 * hablábamos?», [HISTORY_MS].
 */
class Conversation {
    private val turns = ArrayDeque<Turn>()
    var pending: Pending? = null
        private set
    private var pendingAt = 0L

    /** Gasolineras de las que se ha hablado (las más cercanas) y cuál fue la última. */
    var stationCount = 0
        private set
    var stationIndex = 0
        private set

    fun history(): List<Turn> = turns.toList()

    /** Lo último que se ha dicho en voz alta (para «repite»). */
    val lastReply: String? get() = turns.lastOrNull()?.reply

    /** Lo que ha preguntado y aún se puede contestar. */
    fun open(now: Long): Pending? = pending?.takeIf { now - pendingAt < CONTEXT_MS }

    fun ask(p: Pending?, now: Long) {
        pending = p
        pendingAt = now
    }

    fun setStations(count: Int, index: Int = 0) {
        stationCount = count
        stationIndex = index
    }

    fun forget() {
        turns.clear()
        pending = null
        stationCount = 0
        stationIndex = 0
    }

    /** La última orden de la conversación (sin contar repeticiones), si fue hace poco. */
    fun lastCommand(now: Long): Command? =
        turns.lastOrNull { it.command != null && it.command !is Command.Repeat }
            ?.takeIf { now - it.at < CONTEXT_MS }?.command

    /** Lo último que se ha hablado (para la charla con Gemini), lo más antiguo primero. */
    fun recent(now: Long, n: Int = 10): List<ChatBrain.Turn> =
        turns.filter { now - it.at < HISTORY_MS && it.reply.isNotBlank() }.takeLast(n).map { ChatBrain.Turn(it.heard, it.reply, it.who) }

    /** ¿Se ha preguntado lo mismo hace poco? (para «te lo acabo de decir»). */
    fun askedRecently(c: Command, now: Long): Boolean =
        turns.any { it.command == c && now - it.at < AGAIN_MS }

    fun record(heard: String?, command: Command?, reply: String, now: Long, who: String? = null) {
        turns.addLast(Turn(now, heard, command, reply, who))
        while (turns.size > MAX_TURNS) turns.removeFirst()
    }

    /**
     * Interpreta [text] teniendo en cuenta la conversación: respuestas a preguntas del asistente,
     * «otra», «¿y mañana?», «¿cuánto cuesta?», «llévame»…
     */
    fun resolve(text: String, now: Long): Command {
        val t = VoiceCommands.normalize(text)
        val parsed = VoiceCommands.parse(text)
        val p = pending?.takeIf { now - pendingAt < CONTEXT_MS }
        pending = null
        val last = lastCommand(now)

        when (p) {
            is Pending.Confirm -> when (parsed) {
                Command.Yes, Command.GoThere -> return p.yes
                Command.Cancel, Command.No, Command.Quiet -> return p.no
                // «No, ya está bien», «otro día»: también es que no quieren otra partida.
                else -> if (p.yes == Command.QuizStart && !VoiceCommands.isRealQuestion(t) && ENOUGH.containsMatchIn(t)) return p.no
            }
            is Pending.Whose -> if (parsed == Command.Cancel || parsed == Command.No) return Command.No else return Command.RememberFor(p.text, text)
            Pending.Name -> {
                if (parsed is Command.SetName) return parsed
                if (parsed == Command.Cancel || parsed == Command.No) return Command.No
                VoiceCommands.bareName(t)?.let { return Command.SetName(it) }
            }
            Pending.PassengerName -> {
                if (parsed is Command.Passenger || parsed == Command.Cancel || parsed == Command.No) return parsed
                VoiceCommands.passengerNames(text.replace(",", " y ").replace(Regex("(?i)^\\s*(?:se llaman?|es|son)\\s+"), ""), text)?.let { return Command.Passenger(it) }
            }
            is Pending.Quiz -> {
                if (parsed is Command.QuizStop || parsed is Command.QuizPause || parsed is Command.QuizScore) return parsed
                if (parsed == Command.Pause || parsed == Command.Cancel) return Command.QuizPause
                if (Regex("\\b(?:no (?:lo )?se|ni idea|paso|pasamos|me rindo|siguiente pregunta|no tengo ni idea)\\b").containsMatchIn(t)) return Command.QuizAnswer(null)
                if (t == "como vamos") return Command.QuizScore
                val again = parsed == Command.Repeat || Regex("^(?:repite.*|repitela|como|que|otra vez|cuales eran|que opciones .*|las opciones)$").matches(t)
                if (again) return Command.QuizRepeat
                // Una orden de verdad y larga («el tiempo en Sevilla») no es la respuesta «Sevilla».
                val own = parsed is Command.Unknown || parsed is Command.Chat || parsed is Command.InfoAbout || parsed is Command.Yes || parsed is Command.No || parsed is Command.Another
                if (own || t.split(' ').size < 4) com.cockpitf30.assistant.Quiz.match(p.options, text)?.let { return Command.QuizAnswer(it) }
                if (own) return Command.QuizUnclear
            }
            is Pending.ChooseContact -> {
                ordinal(t)?.let { i -> p.names.getOrNull(i)?.let { return Command.Call(VoiceCommands.normalize(it)) } }
                if (parsed is Command.Unknown) return Command.Call(t)
            }
            // Una pregunta de verdad no es «contestar a la charla»: antes «¿qué tal el día?» → «¿quién ganó la liga?»
            // se comentaba con una frase hecha.
            Pending.Reply -> {
                if (parsed is Command.Unknown && t.isNotBlank() && !VoiceCommands.isRealQuestion(t)) return Command.Chat("chat.answer")
                if (Talk.isAnswer(t, parsed)) return Command.Chat("chat.answer")
            }
            is Pending.Guess -> {
                val giveUp = parsed == Command.Cancel || parsed == Command.No ||
                    Regex("\\b(?:me rindo|no se|ni idea|no lo se|dimelo|dime la respuesta|la respuesta|cual es|no caigo|ni flores|paso)\\b").containsMatchIn(t)
                if (p.riddle.matches(t)) return Command.RiddleAnswer(p.riddle, RiddleOutcome.RIGHT)
                if (giveUp) return Command.RiddleAnswer(p.riddle, RiddleOutcome.GIVE_UP)
                if (parsed is Command.Unknown || parsed is Command.Chat || parsed is Command.Yes) return Command.RiddleAnswer(p.riddle, RiddleOutcome.WRONG)
            }
            null -> Unit
        }

        // «Baja a 75», «súbelo un poco», «ponlo al 50» sin decir qué: lo último de lo que se ha hablado
        // (humor, volumen de la radio, brillo, voz…). Antes «¿qué humor tienes?» → «baja a 75 %» era una frase de relleno.
        adjustLast(t, last)?.let { return it }
        val stations = stationCount > 0 && last != null && last.aboutStations()
        when (parsed) {
            Command.Another -> return when {
                last == Command.Joke -> Command.Joke
                stations -> Command.Station(stationIndex + 1, StationAction.DESCRIBE)
                last is Command.WeatherDay -> Command.WeatherDay((last.offset + 1).coerceAtMost(6))
                last is Command.Info && last.topic == InfoTopic.WEATHER -> Command.WeatherDay(1)
                last is Command.Chat && last.key == "bored" -> Command.Joke
                last is Command.Chat && last.key == "fact" -> Command.Chat("fact")
                last is Command.Chat && last.key == "riddle" || last is Command.RiddleAnswer -> Command.Chat("riddle")
                last is Command.Chat && last.key == "saying" -> Command.Chat("saying")
                last is Command.Chat && last.key == "question" -> Command.Chat("question")
                else -> Command.Another
            }
            Command.Price -> return if (stations) Command.Station(stationIndex, StationAction.PRICE) else Command.Info(InfoTopic.FUEL_NEAR)
            Command.GoThere -> if (stations) return Command.Station(stationIndex, StationAction.GO)
            else -> Unit
        }

        // «¿Y …?» tras una pregunta: lo mismo sobre otra cosa.
        val weatherBefore = last is Command.WeatherDay || (last is Command.Info && last.topic == InfoTopic.WEATHER)
        if (weatherBefore && t.matches(Regex("^(?:y )?(?:para )?(?:hoy|ahora)$"))) return Command.Info(InfoTopic.WEATHER)
        if (last != null && t.startsWith("y ") && parsed is Command.Open) {
            asInfo(parsed.screen)?.let { return it }
        }
        if (stations && t.matches(Regex("^(?:y )?(?:la |el )?(?:primera|segunda|tercera|cuarta|quinta|primero|segundo|tercero)$"))) {
            ordinal(t)?.let { return Command.Station(it, StationAction.DESCRIBE) }
        }
        return parsed
    }

    /** Resumen de lo hablado, para «¿de qué hablábamos?»; null si no hay nada. */
    fun recap(now: Long): String? {
        val topics = turns.filter { now - it.at < HISTORY_MS }
            .mapNotNull { it.command?.let(::describe) }
            .distinct().takeLast(4)
        if (topics.isEmpty()) return null
        val list = if (topics.size == 1) topics[0] else topics.dropLast(1).joinToString(", ") + " y " + topics.last()
        return "Hemos hablado de $list"
    }

    /** Un ajuste sin decir de qué ([t] normalizado) aplicado a [last], o null si no lo es o no hay a qué. */
    private fun adjustLast(t: String, last: Command?): Command? {
        if (last == null || t.isBlank()) return null
        val words = t.split(' ').filter { it.isNotBlank() }
        if (words.size > 8 || words.any { it !in ADJUST_WORDS && VoiceCommands.number(it) == null }) return null
        // «un poco» no es el número 1.
        val n = VoiceCommands.number(words.filter { it != "un" && it != "una" }.joinToString(" "))?.coerceIn(0, 100)
        val up = words.any { it in UP_WORDS }
        val down = words.any { it in DOWN_WORDS }
        if (n == null && up == down) return null
        val dir = if (up) 1 else -1
        return when {
            last is Command.Humor -> if (n != null) Command.Humor(set = n) else Command.Humor(delta = 25 * dir)
            last is Command.RadioVolume -> if (n != null) Command.RadioVolume(set = n) else Command.RadioVolume(delta = 10 * dir)
            last is Command.Setting && last.key in LEVEL_SETTINGS ->
                if (n != null) Command.Setting(last.key, SettingOp.SET, n) else Command.Setting(last.key, if (up) SettingOp.UP else SettingOp.DOWN)
            else -> null
        }
    }

    private fun Command.aboutStations() = this is Command.Station || (this is Command.Info && topic == InfoTopic.FUEL_NEAR)

    companion object {
        private val ENOUGH = Regex("^(?:pues |mejor )?(?:no|nada|otro dia|otro rato|luego|mas tarde|despues|ya esta|ya vale|se acabo|hemos terminado|no quiero|no queremos)\\b")
        const val CONTEXT_MS = 2 * 60_000L
        const val AGAIN_MS = 90_000L
        const val HISTORY_MS = 20 * 60_000L
        const val MAX_TURNS = 30

        private val UP_WORDS = setOf("sube", "subelo", "subela", "subele", "mas", "aumenta", "aumentalo", "subir")
        private val DOWN_WORDS = setOf("baja", "bajalo", "bajala", "bajale", "menos", "reduce", "reducelo", "bajar")
        /** Lo único que puede llevar «baja a 75» además del número: si hay otra palabra, es otra orden. */
        private val ADJUST_WORDS = UP_WORDS + DOWN_WORDS + setOf(
            "pues", "vale", "venga", "y", "ahora", "mejor", "entonces", "oye", "por", "favor", "ciento", "porciento", "%",
            "pon", "ponlo", "ponla", "ponle", "dejalo", "dejala", "cambialo", "cambiala", "ajustalo", "ajustala", "ajusta", "cambia",
            "a", "al", "en", "hasta", "un", "una", "poco", "poquito", "el", "la", "lo", "le", "nivel", "y", "solo", "tan", "ya",
        )
        private val LEVEL_SETTINGS = setOf(
            VoiceSetting.BRIGHTNESS, VoiceSetting.NIGHT_BRIGHTNESS, VoiceSetting.CONTRAST, VoiceSetting.COLOR,
            VoiceSetting.VOICE_RATE, VoiceSetting.VOICE_PITCH, VoiceSetting.VOICE_VOLUME,
        )

        private val ORDINALS = listOf(
            listOf("primero", "primera", "uno", "1"), listOf("segundo", "segunda", "dos", "2"),
            listOf("tercero", "tercera", "tres", "3"), listOf("cuarto", "cuarta", "cuatro", "4"), listOf("quinto", "quinta", "cinco", "5"),
        )

        /** «el segundo» → 1. */
        fun ordinal(t: String): Int? {
            val words = t.split(' ')
            return ORDINALS.indexOfFirst { forms -> words.any { it in forms } }.takeIf { it >= 0 }
        }

        private fun asInfo(screen: Screen): Command? = when (screen) {
            Screen.FUEL -> Command.Info(InfoTopic.FUEL_NEAR)
            Screen.TRIP -> Command.Info(InfoTopic.TRIP)
            Screen.WEATHER -> Command.Info(InfoTopic.WEATHER)
            else -> null
        }

        /** Cómo se nombra una orden en el resumen. */
        fun describe(c: Command): String? = when (c) {
            is Command.Info -> when (c.topic) {
                InfoTopic.RANGE -> "la autonomía"
                InfoTopic.FUEL_NEAR -> "las gasolineras cercanas"
                InfoTopic.TYRES -> "las ruedas"
                InfoTopic.WEATHER -> "el tiempo"
                InfoTopic.WIND -> "el viento"
                InfoTopic.TIME -> "la hora"
                InfoTopic.DOORS -> "las puertas"
                InfoTopic.TRIP -> "el viaje"
                InfoTopic.SPEED -> "la velocidad"
                InfoTopic.ALTITUDE -> "la altitud"
                InfoTopic.GUIDANCE -> "las indicaciones del navegador"
            }
            is Command.Station -> "las gasolineras cercanas"
            is Command.WeatherDay -> if (c.offset == 1) "el tiempo de mañana" else "el tiempo de los próximos días"
            is Command.Navigate -> "ir a ${c.destination}"
            is Command.Call -> "llamar a ${c.who}"
            is Command.Joke -> "chistes"
            is Command.Mode -> "el modo de conducción"
            is Command.Daylight -> "el modo diurno"
            is Command.Humor -> "mi humor"
            is Command.SetName, Command.AskName -> "tu nombre"
            is Command.Chat -> when (c.key) {
                "tired" -> "tu cansancio"
                "howareyou", "fine" -> "qué tal estamos"
                "whoareyou", "age" -> "quién soy"
                "fact" -> "curiosidades"
                else -> null
            }
            is Command.Open -> "la pantalla de ${c.screen.name.lowercase().let(::screenName)}"
            is Command.Copilot -> "el modo copiloto"
            is Command.Alerts -> "los avisos en ruta"
            Command.Nearby, Command.AboutThat, Command.TourInfo -> "lo que hay por aquí"
            is Command.Stays, is Command.GoTo -> "dónde comer y dormir"
            else -> null
        }

        private fun screenName(s: String) = when (s) {
            "fuel" -> "gasolineras"; "vehicle" -> "vehículo"; "trip" -> "viaje"; "weather" -> "tiempo"
            "phone" -> "teléfono"; "apps" -> "aplicaciones"; "diagnostics" -> "ajustes"; "home" -> "inicio"
            "route" -> "ruta"; "performance" -> "rendimiento"; else -> s
        }
    }
}
