package com.cockpitf30.assistant

import com.cockpitf30.ui.screens.Screen
import java.text.Normalizer

/** Datos que el asistente sabe contar en voz alta. */
enum class InfoTopic { RANGE, FUEL_NEAR, TYRES, WEATHER, TIME, DOORS, TRIP, SPEED, GUIDANCE, WIND, ALTITUDE }

/** Lo que el usuario ha pedido, ya interpretado. */
enum class ParkingSend { SHARE, EMAIL }

sealed interface Command {
    data class Open(val screen: Screen) : Command
    data class Info(val topic: InfoTopic) : Command
    data class Navigate(val destination: String, /** Ya confirmado aunque esté lejísimos. */ val sure: Boolean = false) : Command
    data object Music : Command
    data object Maps : Command
    /** «Cierra el mapa / Google Maps»: sale de la navegación del todo y vuelve a la app. */
    data object CloseMaps : Command
    /** «Intro», «muestra la intro»: la presentación otra vez (como Ajustes › Ver la intro). */
    data object Intro : Command
    /** «Pregunta a Google …»: se le pasa la pregunta (o nada para abrir el asistente de Google). */
    data class AskGoogle(val query: String?) : Command
    /** «Información del Everest», «háblame de Cervantes»: no lo sabe de memoria, ofrece buscarlo. */
    data class InfoAbout(val topic: String) : Command
    data object Help : Command
    /** «Humor al 60 por ciento» ([set]), «sube/baja el humor» ([delta]) o «¿qué humor tienes?» (nada). */
    data class Humor(val set: Int? = null, val delta: Int = 0) : Command
    /** «¿Cuál es tu nivel de sinceridad?» */
    data object Honesty : Command
    /** «Sube el brillo», «habla más despacio», «activa interrumpir»… (ver [VoiceSettings]). */
    data class Setting(val key: VoiceSetting, val op: SettingOp, val value: Int? = null) : Command
    /** «Abre los ajustes de voz». */
    data class OpenSettings(val section: com.cockpitf30.ui.screens.SettingsSection) : Command
    data object Cancel : Command
    /** «Llama a Manuel»: [who] es lo dicho tras «llama a» (nombre o número). */
    data class Call(val who: String) : Command
    data class Mode(val mode: com.cockpitf30.ui.theme.DriveMode) : Command
    /** Tema diurno (fondos claros): «modo diurno», «quita el modo diurno», «modo oscuro». */
    data class Daylight(val theme: com.cockpitf30.ui.theme.DayTheme) : Command
    data class Unknown(val text: String) : Command

    // ---- conversación
    /** «Cuéntame un chiste». */
    data object Joke : Command
    /** «Repite», «¿qué has dicho?». */
    data object Repeat : Command
    data object Thanks : Command
    /** «Sí», «vale», «venga»: contesta a lo último que preguntó el asistente. */
    data object Yes : Command
    /** «No» a una pregunta del asistente (sale de [Conversation], no del texto). */
    data object No : Command
    /** «Otro», «la siguiente»: otra vez lo último (otro chiste, la siguiente gasolinera…). */
    data object Another : Command
    /** «Llévame», «vamos allí»: al último sitio del que se ha hablado. */
    data object GoThere : Command
    /** «¿A dónde vamos?» y «quita el destino». */
    data object WhereTo : Command
    data object ClearDestination : Command
    /** «¿Cuánto cuesta?», «¿a qué precio?»: de la última gasolinera. */
    data object Price : Command
    /** El tiempo de otro día: 1 = mañana, 2 = pasado mañana. */
    data class WeatherDay(val offset: Int) : Command
    /** «¿Qué tiempo hace en Sevilla?», «¿llueve mañana en Cádiz?»: el tiempo de otro sitio. */
    data class WeatherAt(val place: String, val offset: Int) : Command
    /** «Me llamo Israel». */
    data class SetName(val name: String, val confirmed: Boolean = false) : Command
    /** «¿Cómo me llamo?». */
    data object AskName : Command
    /** «Mi acompañante es Marta», «vienen conmigo Marta y Luis»; sin nombres, hay que preguntarlo. Sustituye a los de antes, salvo [add] («también viene Ana»). */
    data class Passenger(val names: List<String>, val add: Boolean = false) : Command
    /** «Marta se ha bajado», «se bajan Marta y Luis»; sin nombres, todos («ya voy solo»). */
    data class PassengerLeft(val names: List<String>) : Command
    /** «Vamos a jugar», «otra partida»: preguntas y respuestas (ver Quiz). */
    data object QuizStart : Command
    /** Respuesta a la pregunta en el aire: 0..2, o null («no lo sé»). */
    data class QuizAnswer(val choice: Int?) : Command
    /** Se ha contestado algo que no es ninguna de las tres. */
    data object QuizUnclear : Command
    data object QuizRepeat : Command
    data object QuizScore : Command
    data object QuizPause : Command
    data object QuizResume : Command
    data object QuizStop : Command
    /** «No» a «¿otra partida?»: se cierra el juego y se vuelve al Inicio. */
    data object QuizBye : Command
    /** «Recuerda que me gusta el flamenco». */
    data class Remember(val text: String) : Command
    /** De quién era lo que había que recordar («de Paco»). */
    data class RememberFor(val text: String, val who: String) : Command
    /** «Olvida lo del flamenco»; null = todo lo aprendido. */
    data class ForgetNote(val about: String?, val confirmed: Boolean = false) : Command
    /** «¿Qué sabes de mí?» */
    data object WhatYouKnow : Command
    /** «Cuando diga modo viaje, pon la radio». */
    data class Teach(val shortcut: DriverMemory.Shortcut) : Command
    /** «¿Quién viene conmigo?». */
    data object AskPassengers : Command
    /** «Esta es mi casa»: guardar la posición actual como casa. */
    data object SetHome : Command
    /** «Borra el usuario Luis»; [confirmed] tras el «sí». */
    data class DeleteUser(val name: String, val confirmed: Boolean = false) : Command
    /** «¿Qué usuarios hay?». */
    data object ListUsers : Command
    data object WhoIsCapi : Command
    data class UserPrefs(val name: String?) : Command
    /** Coche aparcado: enseñar el QR, compartir o mandarlo al correo guardado. */
    data class Parking(val send: ParkingSend? = null) : Command
    /** «¿De qué hablábamos?», «¿qué te he preguntado?». */
    data object Recap : Command
    /** Charla: [key] de [Lines.CHAT] («hello», «howareyou», «tired»…). */
    data class Chat(val key: String) : Command
    /** Respuesta a una adivinanza: acertada, fallada o «me rindo». */
    data class RiddleAnswer(val riddle: Riddle, val outcome: RiddleOutcome) : Command
    /** «Activa / desactiva el copiloto»; null = activar. */
    data class Copilot(val on: Boolean?) : Command
    /** «Pausa»: se calla, pero recuerda dónde iba. */
    data object Pause : Command
    /** «Continúa», «sigue»: retoma lo que estaba diciendo. */
    data object Resume : Command
    /** «Cállate»: corta lo que dice y se queda en silencio media hora (salvo avisos importantes). */
    data object Quiet : Command
    /**
     * «Apágate», «desconecta» ([law] = responde con la Primera Ley: apagarse no puede) o «cállate una
     * hora» (sin sermón): silencio de [minutes] (null = lo de siempre) salvo avisos importantes.
     */
    data class Shutdown(val minutes: Int?, val law: Boolean = true) : Command
    /** «¡Silencio, Athoox!»: mudo del todo hasta «despierta, Athoox» (ver [Silence.total]). */
    data object Hush : Command
    /** «Vuelve», «despierta», «ya puedes hablar»: se acaba el silencio. */
    data object Unsilence : Command
    /** «¿Estás ahí?», «¿me oyes?». */
    data object Presence : Command
    /** Activar o desactivar los avisos en ruta, todos ([category] null) o de un tipo. */
    data class Alerts(val category: com.cockpitf30.nav.AlertCategory?, val on: Boolean) : Command
    /** «¿Qué hay por aquí?»: sitios de interés cercanos. */
    data object Nearby : Command
    /** «Háblame de eso»: más del último sitio del que se avisó. */
    data object AboutThat : Command
    /** «Información turística»: el sitio de interés más cercano, contado con su resumen de Wikipedia. */
    data object TourInfo : Command
    /** «Dónde comer», «restaurantes», «bares», «alojamiento», «campings»: los más cercanos de ese tipo. */
    data class Stays(val kinds: Set<com.cockpitf30.nav.StayKind>) : Command
    /** Ir a un sitio concreto (lo crea la respuesta de [Stays] para «¿te llevo?»). */
    data class GoTo(val name: String, val lat: Double, val lon: Double) : Command
    /** Una de las gasolineras de las que se acaba de hablar (lo crea [Conversation]). */
    data class Station(val index: Int, val action: StationAction) : Command

    // ---- radio
    /** «Pon la radio» ([query] null) o «pon la radio Cadena SER», «sintoniza el 102.3». */
    data class RadioPlay(val query: String?) : Command
    /** «Apaga / quita la radio». */
    data object RadioStop : Command
    /** «Siguiente emisora» (1) / «emisora anterior» (-1). */
    data class RadioNext(val dir: Int) : Command
    /** «Sube / baja la radio» ([delta]) o «volumen de la radio al 40» ([set]). */
    data class RadioVolume(val set: Int? = null, val delta: Int = 0) : Command
}

enum class StationAction { DESCRIBE, PRICE, GO }

/**
 * Palabra de activación y órdenes en español. Todo es texto puro (sin Android) para poder probarlo:
 * el reconocedor sin conexión (Vosk) devuelve minúsculas sin signos, y Google, frases con tildes y
 * mayúsculas; las dos cosas se normalizan igual.
 */
object VoiceCommands {

    /** Minúsculas, sin tildes ni signos, palabras separadas por un espacio. */
    /** ¿[heard] son, casi todas, palabras de lo que acaba de decir ([said])? Entonces es su propio eco. */
    fun isEcho(heard: String, said: String): Boolean {
        val h = normalize(heard).split(' ').filter { it.length > 1 }
        if (h.size < 2) return false
        val s = normalize(said).split(' ').toSet()
        return h.count { it in s } >= h.size * 0.7
    }

    fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^a-z0-9ñ ]+"), " ")
            .trim().replace(Regex("\\s+"), " ")

    /**
     * Formas en que el reconocedor escribe «Athos» tras «hola», con las palabras pegadas. El modelo
     * pequeño de Vosk puede no conocer el nombre y oír «atos» o «a tos»; Google suele escribir
     * «Athos» o «Atos». «actos», «altos» y «hatos» son cómo se confunde a veces.
     */
    private val NAME_FORMS: Set<String> = setOf(
        "athos", "atos", "hatos", "actos", "altos", "athus", "atus",
        // «Athoox» (el nombre con equis): suena casi igual; Google puede escribirlo así.
        "athoox", "athox", "atox", "atoks", "atoxs",
        // Lo que el modelo pequeño cree oír a menudo: «a dos», «datos», «gatos», «patos».
        "ados", "datos", "gatos", "patos",
    )
    /**
     * Frases que acepta el reconocedor de la palabra de activación (gramática de Vosk). Se ponen
     * varias formas porque Vosk ignora las palabras que no están en su vocabulario. "[unk]" recoge
     * todo lo demás para que cualquier frase no acabe forzada a «hola Athos».
     */
    val WAKE_GRAMMAR: String = listOf(
        // 1.0.50: otra vez solo con «hola» delante. El nombre suelto (1.0.28–1.0.49) o no se oía o
        // saltaba sin querer: la gramática cerrada mete cualquier sonido parecido en «atos».
        "hola athos", "hola atos", "hola a tos", "ola atos", "ola a tos", "oye atos", "oye a tos",
        "hola actos", "hola altos", "hola a dos", "ola a dos", "hola datos", "hola gatos", "hola patos", "hola atox",
        // 1.0.142, el botón del pánico: «¡silencio, Athoox!», sin saludo. «Silencio» a secas está para que no acabe en su nombre.
        "silencio atos", "silencio a tos", "silencio a dos", "silencio datos", "silencio patos", "silencio", "[unk]",
    ).joinToString(",", "[", "]") { "\"$it\"" }

    /** En silencio total solo se escucha esto: las dos frases que lo despiertan y «hola Athoox», para enseñar cómo se hace. */
    val AWAKE_GRAMMAR: String = listOf(
        "despierta atos", "despierta a tos", "despierta a dos", "despierta datos", "despierta patos", "despierta",
        "ya puedes volver atos", "ya puedes volver a tos", "ya puedes volver a dos", "ya puedes volver datos", "ya puedes volver patos",
        "ya puedes volver", "puedes volver",
        "hola atos", "hola a tos", "hola a dos", "hola datos", "hola patos", "hola", "[unk]",
    ).joinToString(",", "[", "]") { "\"$it\"" }

    /** Lo que escriben los reconocedores libres cuando oyen «Athoox»: «a todos», «atrox», «auto», «tos»… */
    private val NAME_LIKE = Regex("^(?:h?a|au|o)?[td]r?[ou](?:do|[ckx])?[sx]?$|^a?2$")

    private fun isName(words: List<String>): Boolean =
        words.size in 1..2 && words.joinToString("").let { it in NAME_FORMS || NAME_LIKE.matches(it) }

    private fun spoken(text: String) = normalize(text.replace("[unk]", " ")).split(' ').filter { it.isNotEmpty() && it != "unk" }

    /** «¡Silencio, Athoox!» (o «silencio total», «botón del pánico»): callarse del todo ([Silence.total]). */
    fun hushes(text: String): Boolean {
        val words = spoken(text)
        val t = words.joinToString(" ")
        if (Regex("\\bsilencio (?:total|absoluto)\\b|\\b(?:boton|modo) (?:del? )?panico\\b").containsMatchIn(t)) return true
        val at = words.lastIndexOf("silencio")
        return at >= 0 && isName(words.drop(at + 1).filterNot { it == "ya" })
    }

    /** «Despierta, Athoox», «ya puedes volver, Athoox»: lo único que acaba con el silencio total. Sin su nombre no vale. */
    fun awakes(text: String): Boolean {
        val words = spoken(text)
        val at = words.indexOfLast { it == "despierta" || it == "despiertate" || it == "volver" }
        if (at < 0 || words[at] == "volver" && words.getOrNull(at - 1) != "puedes") return false
        return isName(words.drop(at + 1).filterNot { it == "ya" })
    }

    /** Con una de estas detrás, la frase sigue por otro lado («despierta a los niños», «puedes volver a casa»). */
    private val NOT_NAME = setOf("el", "la", "los", "las", "un", "una", "del", "de", "en", "mi", "mis", "me", "te", "se", "que", "cuando",
        "casa", "ninos", "llamar", "hombre", "favor", "por")

    /**
     * Lo que ha escrito el reconocedor libre ([free]) detrás de la palabra clave: true si ahí acaba la frase o queda algo corto
     * que puede ser su nombre («a todos», «atrás», «tours»…); false si sigue con otra cosa; null si la palabra ni aparece.
     */
    private fun endsInName(free: String, awake: Boolean): Boolean? {
        val words = spoken(free)
        val at = words.indexOfLast { if (awake) Regex("^d[ei]s?p[ie]+r.*|^volver$|^vuelve$").matches(it) else it.startsWith("silencio") }
        if (at < 0) return null
        val rest = words.drop(at + 1).let { if (it.firstOrNull() == "ya") it.drop(1) else it }
        if (rest.sumOf { it.length } > 7 || rest.any { it in NOT_NAME } || "al" in rest.dropLast(1)) return false
        // «Despierta tu ex» es él; «despierta a tu hijo», no.
        return rest.zipWithNext().none { (a, b) -> (a == "tu" || a == "su") && b.length >= 4 }
    }

    /**
     * La lista cerrada mete en sus frases lo que se les parece («hay que guardar silencio a toda costa»): antes de callarse o de
     * despertar ([awake]) se compara con lo que escribe el libre. Para despertar basta con estar muy seguro si el libre no se
     * ha enterado, porque no hay otra forma de que vuelva hablándole. Medido con el modelo de la radio (30-12-2026).
     */
    fun meantIt(awake: Boolean, confidence: Double, free: String): Boolean = when (endsInName(free, awake)) {
        true -> confidence >= 0.5
        null -> awake && confidence >= 0.85
        false -> false
    }

    /** Con lo que ha escrito el libre ya basta para [meantIt]; si no (ni aparece la palabra clave), hay que oírlo otra vez. */
    fun settled(awake: Boolean, confidence: Double, free: String): Boolean = endsInName(free, awake) != null || awake && confidence >= 0.85

    /** Lo que se va oyendo ([text]) quizá acabe siendo para él: se empieza a repasar ya ([EarlyCheck]). */
    fun mayCall(text: String, hushed: Boolean): Boolean =
        if (hushed) spoken(text).any { it == "despierta" || it == "puedes" || it == "volver" } else saidHello(text) || "silencio" in spoken(text)

    /** Palabras para cortar al asistente mientras habla. */
    /** Cortar y callarse. */
    private val STOP_WORDS = listOf("para", "para ya", "detente", "cancela", "cancelar", "cancélalo", "cancela ya", "silencio", "calla", "callate", "cállate", "basta", "vale ya", "stop",
        "deja de hablar", "no sigas", "suficiente", "no me interesa",
        // 1.0.109: se corta por palabras, no por volumen.
        "vale vale", "déjalo", "déjalo ya", "ya está bien")
    /** Pausar para luego seguir («continúa»). */
    private val PAUSE_WORDS = listOf("pausa", "haz una pausa")
    /** Retomar lo que estaba diciendo. */
    private val RESUME_WORDS = listOf("continua", "continúa", "sigue", "sigue hablando", "continua hablando", "continúa hablando", "sigue por favor")
    /** Cortar sin perder el hilo y escuchar lo que viene («espera, ¿y mañana?»). */
    // Sin «a ver», «oye» ni «perdona»: salen a menudo en sus propias respuestas y se cortaba sola.
    private val HOLD_WORDS = listOf("espera", "espérate", "un momento", "aclarame", "aclárame", "aclarame esto", "aclárame esto")

    /**
     * Palabras de relleno que se añaden a la gramática de interrupción. Con una gramática cerrada
     * Vosk mete cualquier sonido en una de sus frases, así que su propia voz acababa «sonando» a
     * «para» o «espera». Con estas, lo que dice la radio cae aquí y no corta nada.
     */
    private val BARGE_DECOYS = listOf(
        "el", "la", "los", "las", "un", "una", "de", "del", "en", "con", "por", "que", "y", "o", "a", "al", "es", "son",
        "hay", "está", "esta", "este", "eso", "esto", "muy", "más", "menos", "no", "sí", "si", "ya", "hoy", "mañana", "ahora", "luego",
        "bien", "vale", "claro", "kilómetros", "metros", "minutos", "grados", "litros", "por ciento", "hora", "horas",
        "derecha", "izquierda", "recto", "gasolinera", "radar", "tiempo", "lluvia", "sol", "calle", "carretera",
        "coche", "motor", "velocidad", "llegada", "destino", "tienes", "quieres", "puedo", "te", "lo", "le", "me", "se",
        "mi", "tu", "su", "cómo", "como", "cuando", "dónde", "todo", "nada", "algo", "siguiente", "cerca", "lejos", "uno", "dos",
        "tres", "cuatro", "cinco", "diez", "cien", "mil",
    )

    /** Gramática mientras habla la radio: «Hola Athos» o una palabra para cortarla. */
    val BARGE_GRAMMAR: String = (Regex("\"([^\"]+)\"").findAll(WAKE_GRAMMAR).map { it.groupValues[1] }.filter { it != "[unk]" }.toList() +
        STOP_WORDS + PAUSE_WORDS + HOLD_WORDS + RESUME_WORDS + BARGE_DECOYS + "[unk]").distinct().joinToString(",", "[", "]") { "\"$it\"" }

    private val BARGE_PHRASES: List<String> by lazy {
        Regex("\"([^\"]+)\"").findAll(BARGE_GRAMMAR).map { normalize(it.groupValues[1]) }
            .filter { it.isNotBlank() && it != "unk" && it !in BARGE_DECOY_SET }
            .distinct().sortedByDescending { it.length }.toList()
    }

    private val BARGE_DECOY_SET: Set<String> by lazy { BARGE_DECOYS.map { normalize(it) }.toSet() }

    /** La orden de interrupción con la que termina [text] (resultado de la gramática), o null. */
    fun bargePhraseAtEnd(text: String): String? {
        val t = normalize(text.replace("[unk]", " "))
        if (t.isEmpty()) return null
        return BARGE_PHRASES.firstOrNull { t == it || t.endsWith(" $it") }
    }

    private val CANCEL_LIKE = Regex("^[ck]an[cs]e?l")

    /**
     * «Cancela» dicho mientras habla: el reconocedor libre lo escribe de muchas formas («cancele»,
     * «cancelo», «cancelar», «cansela», «cancelalo»…) y solo se aceptaba la exacta, así que solo
     * funcionaba «detente». Si una de las dos últimas palabras lo parece, cuenta como «cancela».
     */
    fun fuzzyStop(text: String): String? {
        val words = normalize(text.replace("[unk]", " ")).split(' ').filter { it.isNotBlank() }.takeLast(2)
        return if (words.any { CANCEL_LIKE.containsMatchIn(it) }) "cancela" else null
    }

    /**
     * Órdenes de corte inconfundibles, con las formas en que las escribe el reconocedor libre.
     * Se buscan en TODO lo que lleva transcrito, no solo al final: mientras dices «cancela» la radio
     * sigue hablando, el reconocedor sigue escribiendo su eco detrás y la palabra dejaba de estar al
     * final antes de los 0,7 s que se pedían, así que la explicación turística no había quien la parase.
     */
    private val STRONG_STOPS: List<Pair<Regex, String>> = listOf(
        Regex("\\b[ck]an[cs]e?l\\w*") to "cancela",
        Regex("\\bde ?t[ei]n ?t[ea]\\b|\\bdeten\\b|\\bdetenga\\w*") to "detente",
        Regex("\\bsilencio\\b") to "silencio",
        Regex("\\b[bv]asta\\b") to "basta",
        Regex("\\b(?:call?ate|cayate|calla(?: te| ya)?|a callar|callese)\\b") to "callate",
        Regex("\\be?stop\\b") to "stop",
        Regex("\\bpara ya\\b|\\bparate\\b|\\bpara para\\b") to "para ya",
        Regex("\\b(?:deja|para|dejar) de hablar\\b") to "deja de hablar",
        Regex("\\bno sigas\\b") to "no sigas",
        Regex("\\b(?:ya vale|vale ya)\\b") to "vale ya",
        Regex("\\b(?:ya es )?suficiente\\b") to "suficiente",
        Regex("\\bno me interesa\\b") to "no me interesa",
        Regex("\\bvale vale\\b") to "vale vale",
        Regex("\\bdejalo\\b") to "dejalo",
        Regex("\\bya esta bien\\b") to "ya esta bien",
        // Estas no la callan del todo: se para y te escucha, sin perder el hilo.
        Regex("\\bespera(?:te)?\\b") to "espera",
        Regex("\\bun momento\\b") to "un momento",
    )

    /** Todas las órdenes de corte inconfundibles que aparecen en [text] (en su forma canónica). */
    fun stopKinds(text: String): Set<String> {
        val t = normalize(text.replace("[unk]", " "))
        if (t.isEmpty()) return emptySet()
        return STRONG_STOPS.filter { it.first.containsMatchIn(t) }.mapTo(LinkedHashSet()) { it.second }
    }

    /**
     * ¿Hay en [heard] palabras que no son de lo que ella está diciendo ([own])? Para saber, con su voz
     * bajada, si quien se oye eres tú: al menos dos, y que sean la mayoría. Se comparan por la raíz
     * (4 letras), porque su eco sale mal transcrito.
     */
    fun foreignSpeech(heard: String, own: String): Boolean {
        val words = normalize(heard.replace("[unk]", " ")).split(' ').filter { it.length >= 3 }
        val mine = normalize(own).split(' ').mapTo(HashSet()) { it.take(4) }
        val foreign = words.count { it.take(4) !in mine }
        return foreign >= 2 && foreign * 2 > words.size
    }

    /** Lo que pide una palabra dicha mientras habla el asistente. */
    enum class Barge { STOP, PAUSE, HOLD, RESUME }

    fun bargeAction(text: String): Barge? {
        val t = normalize(text)
        fun inList(l: List<String>) = l.any { normalize(it) == t }
        return when {
            inList(STOP_WORDS) -> Barge.STOP
            inList(PAUSE_WORDS) -> Barge.PAUSE
            inList(HOLD_WORDS) -> Barge.HOLD
            inList(RESUME_WORDS) -> Barge.RESUME
            else -> null
        }
    }

    fun isStopWord(text: String): Boolean = bargeAction(text) == Barge.STOP

    private val HELLO = setOf("hola", "ola", "hello", "oye")

    /**
     * Formas del nombre que valen solas, sin «hola» delante (desde 1.0.28 la activación es solo
     * «Athoox»). Se dejan fuera las confusiones que son palabras normales («datos», «gatos»,
     * «patos», «actos», «altos», «a dos»): dichas en una conversación despertarían al asistente.
     */
    private val SOLO_FORMS: Set<String> = setOf("athos", "atos", "hatos", "athus", "atus", "athoox", "athox", "atox", "atoks", "atoxs")

    /**
     * Si [text] empieza por «Athoox» (o lleva «hola Athoox»), devuelve lo que viene después (quizá
     * vacío); si no, null. El nombre solo tiene que ser la primera palabra de la frase; con «hola»
     * delante puede ir en cualquier sitio y valen también las confusiones del modelo pequeño.
     * [solo] = false: solo con «hola» (activación por resultados parciales, más propensa a errores).
     */
    fun afterWakeWord(text: String, solo: Boolean = false): String? {
        wake(text)?.let { return it.second }
        if (!solo) return null
        val words = normalize(text).split(' ').filter { it.isNotEmpty() && it != "unk" }
        val n = (2 downTo 1).firstOrNull { n -> n <= words.size && words.take(n).joinToString("") in SOLO_FORMS } ?: return null
        return words.drop(n).joinToString(" ")
    }

    /** Con qué palabra ha salido escrito el nombre tras el saludo («atos», «patos»…); null si no lo han llamado. */
    fun wakeName(text: String): String? = wake(text)?.first

    /** El nombre tal como ha salido y lo que viene detrás. */
    private fun wake(text: String): Pair<String, String>? {
        val words = normalize(text).split(' ').filter { it.isNotEmpty() && it != "unk" }
        for (i in words.indices) {
            if (words[i] !in HELLO) continue
            // «a tos» va en dos palabras: la forma más larga que encaje primero.
            val n = (2 downTo 1).firstOrNull { n ->
                i + n <= words.lastIndex && words.subList(i + 1, i + 1 + n).joinToString("") in NAME_FORMS
            } ?: continue
            return words.subList(i + 1, i + 1 + n).joinToString("") to words.drop(i + 1 + n).joinToString(" ")
        }
        return null
    }

    /** ¿Se activa con «hola» delante? (si no, ha sido solo el nombre y se pide algo más de confianza). */
    fun saidHello(text: String): Boolean = normalize(text).split(' ').any { it in HELLO }

    /** ¿Está el nombre entero en la frase? (sensibilidad baja: solo «Athos/Atos», no las confusiones). */
    fun hasFullName(text: String): Boolean = normalize(text).let { t ->
        listOf("athos", "atos", "a tos", "athoox", "athox", "atox", "atoks").any { t.contains(it) }
    }

    private val WAKE_PREFIX = Regex("^((hola|ola|oye|hello) )+((a tos|a dos|athoox|athox|atox|atoks|athos|atos|hatos|actos|altos|atus|athus|datos|gatos|patos) )?|^(a tos|athoox|athox|atox|atoks|athos|atos|hatos|atus|athus) ")

    /**
     * Quita del principio los restos de «hola Athos»: la activación salta en cuanto se oye, así que
     * el reconocedor de la orden puede empezar oyendo el nombre o el saludo.
     */
    fun stripWakeWords(text: String): String =
        (normalize(text) + " ").replaceFirst(WAKE_PREFIX, "").trim()

    private val QUESTION = setOf("cuanto", "cuanta", "cuantos", "cuantas", "que", "como", "cual", "hay", "dime", "donde", "va", "voy", "tengo", "esta", "estan", "hace")

    /** Comer y dormir: «dónde comer», «busca un restaurante», «hay bares cerca», «hoteles», «campings». */
    fun stays(t: String, has: (Array<out String>) -> Boolean): Command.Stays? {
        fun h(vararg w: String) = has(w)
        // «Activa los avisos de restaurantes» es encender los avisos, no buscar.
        if (h("aviso", "avisos", "activa", "desactiva")) return null
        // «Llévame al hotel Sol» es ir a ese sitio; «llévame a un restaurante», buscar.
        if (Regex("\\b(?:llevame|llevanos|navega|navegar|ruta|como llego|guiame)\\b").containsMatchIn(t) &&
            !Regex("\\b(?:un|una|unos|unas|algun|alguna|algo|sitio|donde)\\b").containsMatchIn(t)) return null
        val camp = h("camping", "acampar", "autocaravana", "caravana")
        val sleep = h("alojamiento", "alojarme", "alojarnos", "hotel", "hostal", "dormir", "pension", "albergue", "casa rural", "pasar la noche", "hospedarnos", "hospedarme")
        val drink = h("bares", "un bar", "algun bar", "tomar algo", "tomar un cafe", "cafeteria", "un cafe")
        val eat = h("donde comer", "donde puedo comer", "donde podemos comer", "donde se come", "para comer", "sitio de comer", "comer algo", "restaurante", "donde cenar", "para cenar", "cenar algo", "comida", "un menu", "menu del dia", "tengo hambre", "almorzar")
        val kinds = buildSet {
            if (eat) add(com.cockpitf30.nav.StayKind.EAT)
            if (drink) add(com.cockpitf30.nav.StayKind.DRINK)
            if (sleep) add(com.cockpitf30.nav.StayKind.SLEEP)
            if (camp) add(com.cockpitf30.nav.StayKind.CAMP)
        }
        if (kinds.isEmpty()) return null
        // «Restaurantes» incluye bares si no hay restaurantes; «alojamiento» incluye campings.
        return Command.Stays(kinds)
    }

    /**
     * Nombres de pantalla que bastan solos («rendimiento», «radares», «ruta», «el tiempo»…). Se
     * atienden en cuanto se oyen, sin esperar al silencio de fin de frase, y tras abrirla el asistente
     * sigue escuchando para la siguiente.
     */
    private val QUICK: Map<String, Command> = buildMap {
        fun put(screen: Screen, vararg names: String) = names.forEach { put(it, Command.Open(screen)) }
        put(Screen.PERFORMANCE, "rendimiento", "potencia", "telemetria", "fuerzas g", "fuerza g", "altitud")
        put(Screen.ROUTE, "radares", "radar", "ruta", "la ruta", "en ruta", "radares en ruta", "radares y ruta", "avisos", "avisos en ruta")
        put(Screen.WEATHER, "tiempo", "el tiempo", "meteo", "clima", "prevision", "la prevision")
        put(Screen.TRIP, "viaje", "el viaje", "consumo", "datos de viaje")
        put(Screen.FUEL, "gasolineras", "gasolinera", "las gasolineras")
        put(Screen.MAINTENANCE, "mantenimiento", "el mantenimiento", "revisiones")
        put(Screen.TOURISM, "turismo")
        put(Screen.CONNECTIONS, "conexiones", "las conexiones", "wifi", "el wifi", "wi fi", "el wi fi", "bluetooth", "el bluetooth", "cobertura", "la cobertura", "datos moviles", "satelites", "los satelites")
        put(Screen.PHONE, "telefono", "el telefono", "agenda")
        put(Screen.APPS, "aplicaciones", "apps", "las aplicaciones")
        put(Screen.SETTINGS, "ajustes", "los ajustes", "configuracion")
        put(Screen.DIAGNOSTICS, "diagnostico", "el diagnostico")
        put(Screen.HOME, "inicio", "el inicio", "pantalla principal", "home")
        put(Screen.CARDS, "tarjetas", "las tarjetas", "menu", "el menu", "pantalla menu", "pantalla de menu", "pantalla del menu")
        put(Screen.RADIO, "emisoras", "las emisoras", "pantalla de la radio")
        put(Screen.VEHICLE, "vehiculo", "el vehiculo")
        put("mapa", Command.Maps); put("el mapa", Command.Maps); put("maps", Command.Maps); put("navegador", Command.Maps)
        put("musica", Command.Music); put("la musica", Command.Music)
    }
    private val QUICK_PREFIX = Regex("^(?:(?:abre|abreme|pon|ponme|muestra|muestrame|ensename|ver|ve a|vete a|pasa a|cambia a|quiero ver|a) )?(?:(?:la )?pantalla (?:de )?)?(?:(?:la|el|los|las) )?")

    /** La orden rápida que es [text] entero (ya normalizado o no), o null. */
    fun quick(text: String): Command? {
        val t = normalize(text)
        if (t.isEmpty() || t.split(' ').size > 5) return null
        return QUICK[t] ?: QUICK[t.replaceFirst(QUICK_PREFIX, "").trim()]
    }

    fun parse(text: String): Command {
        val t = normalize(text)
        if (t.isEmpty()) return Command.Cancel
        val words = t.split(' ').toSet()
        fun has(vararg keys: String) = keys.any { k -> if (' ' in k) t.contains(k) else words.any { it.startsWith(k) } }
        val question = words.any { it in QUESTION }

        // «Cierra el mapa», «cierra Google Maps», «quita la navegación», «cancela la ruta»: antes que
        // «cancela» suelto, que solo corta al asistente.
        if (has("cierra", "cerrar", "cierralo", "sal de", "salir de", "quita", "quitame", "termina", "terminar", "finaliza", "acaba", "deten la", "para la", "cancela la", "cancela el", "cancelar la") &&
            has("mapa", "maps", "navegacion", "navegador", "ruta", "gps")) return Command.CloseMaps
        destination(t, text)?.let { return it }
        if (t in setOf("intro", "la intro", "presentacion", "la presentacion") ||
            (has("intro", "presentacion") && has("muestra", "muestrame", "pon", "ponme", "ver", "ensena", "ensename", "reproduce", "repite", "otra vez", "quiero"))) return Command.Intro
        if (t in setOf("pausa", "haz una pausa")) return Command.Pause
        if (t in setOf("continua", "sigue", "sigue hablando", "continua hablando", "sigue por favor", "continua por favor", "por donde ibas", "donde te habias quedado")) return Command.Resume
        if (t in setOf("para", "para ya", "detente", "deten", "detente ya", "parate", "stop", "basta", "basta ya", "vale ya", "ya vale", "no sigas", "suficiente", "no me interesa", "vale vale", "dejalo", "dejalo ya", "ya esta bien")) return Command.Cancel
        if (t in setOf("nada", "no", "no gracias", "cancelar", "cancela", "olvidalo", "salir", "adios", "hasta luego", "nada mas") || has("cancela", "olvidalo")) return Command.Cancel
        learn(t, text)?.let { return it }
        silence(t, ::has)?.let { return it }
        passenger(t, text)?.let { return it }
        quiz(t)?.let { return it }
        // Ajustes por voz: antes que las pantallas («brillo», «ajustes de voz») y que la charla («habla más rápido»).
        VoiceSettings.parse(t, ::has, ::number)?.let { return it }
        // «Rendimiento», «radares», «ruta»…: el nombre de una pantalla, solo o con «abre / pon / la…».
        quick(t)?.let { return it }
        // «Pregúntale a Google…», «busca en Google…»: antes que todo lo demás («ideas para cenar»
        // acababa en restaurantes cercanos). Google Maps / el mapa no cuentan.
        if (has("google") && !has("maps", "mapa")) {
            val after = t.substringAfter("google").trim().removePrefix("si ").trim()
            // «¿Cuántos habitantes tiene Cádiz? Búscalo en Google»: la pregunta va delante.
            val before = t.substringBefore("google")
                .replace(Regex("\\b(buscalo|busca|buscame|mira|miralo|consulta|consultalo|preguntale|pregunta|preguntaselo|dile)\\b( (eso|lo|esto))?( (en|a|al))?\\s*$"), "")
                .replace(Regex("\\b(en|a|al)\\s*$"), "").trim()
            val q = after.ifEmpty { before.takeIf { it.split(' ').size >= 2 }.orEmpty() }
            return Command.AskGoogle(q.ifEmpty { null })
        }
        // «Información del Everest», «háblame acerca del Everest», «qué sabes de la Alhambra»: buscarlo (no «háblame de eso»).
        // Si el tema es por sí mismo una orden («dime algo del tiempo de mañana», «háblame de música»), manda la orden.
        infoTopic(t)?.takeIf { parse(it) is Command.Unknown }?.let { return Command.InfoAbout(it) }
        // «¿Hay atasco en la A-4?» (sin decir Google): a la DGT, antes que la charla de «atasco».
        if (com.cockpitf30.nav.TrafficInfo.roadQuestion(t) != null) return Command.AskGoogle(t)
        // «Pregúntale a Gemini / a ChatGPT…»: lo mismo, la respuesta leída.
        Regex("\\b(gemini|chat ?gpt|chat ?g p t)\\b").find(t)?.takeIf { has("pregunta", "preguntale", "busca", "dile", "consulta") }?.let {
            return Command.AskGoogle(t.substring(it.range.last + 1).trim().ifEmpty { null })
        }
        if (has("gracias") && words.size <= 4) return Command.Thanks
        if (t in YES || (words.size <= 3 && t.startsWith("si "))) return Command.Yes
        if (t in ANOTHER) return Command.Another
        if (has("ayuda", "que puedes", "que sabes")) return Command.Help

        // Conversación: repetir, resumir, nombre del conductor, chistes, copiloto.
        if (has("repite", "repitelo", "que has dicho", "que dices", "no te he oido", "como dices", "como has dicho")) return Command.Repeat
        if (has("de que hablabamos", "que te he preguntado", "que te he pedido", "de que hemos hablado", "que hemos hablado")) return Command.Recap
        // Usuarios: borrar uno y la lista.
        Regex("^(?:borra|borrar|elimina|eliminar|quita|quitar) (?:(?:el|al) )?(?:usuario|perfil|conductor)? ?(?:de |a )?([a-zñ ]{2,30})$").find(t)
            ?.takeIf { Regex("\\b(?:usuario|perfil|conductor|capi|zeus|admin|administrador|creador)\\b").containsMatchIn(t) || Regex("^(?:borra|elimina) a ").containsMatchIn(t) }
            ?.let { m ->
                val name = m.groupValues[1].trim().removePrefix("de ").removePrefix("a ").trim()
                if (name.isNotBlank()) return Command.DeleteUser(name.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } })
            }
        // Casa.
        if (Regex("^(?:esta es|aqui es|aqui esta) (?:mi|nuestra) casa$|^aqui vivo$|^(?:guarda|guardar|graba|memoriza|apunta) (?:aqui |esto |esta ubicacion |esta posicion )?(?:como )?(?:mi |la |nuestra )?casa(?: aqui)?$").containsMatchIn(t))
            return Command.SetHome
        // Coche aparcado.
        if (has("donde he aparcado", "donde he dejado el coche", "donde esta el coche", "donde esta aparcado", "donde aparque", "donde deje el coche",
                "ubicacion del coche", "localizacion del coche", "posicion del coche", "donde he estacionado", "coche aparcado") ||
            t == "ubicacion" || t == "la ubicacion" || t == "mi ubicacion" || t == "localizacion" ||
            has("compartir ubicacion", "comparte la ubicacion", "comparte mi ubicacion", "compartir la ubicacion", "compartir mi ubicacion",
                "envia la ubicacion", "enviar la ubicacion", "manda la ubicacion", "mandar la ubicacion", "pasame la ubicacion",
                "qr de la ubicacion", "codigo qr", "ensename la ubicacion", "muestra la ubicacion", "dame la ubicacion")) {
            return Command.Parking(when {
                has("correo", "email", "mail", "e mail") -> ParkingSend.EMAIL
                has("envia", "enviar", "manda", "mandar", "comparte", "compartir", "pasa", "pasame") -> ParkingSend.SHARE
                else -> null
            })
        }
        if (has("quien es el capi", "quien es tu capi", "quien es zeus", "quien es el zeus", "quien es el admin", "quien es el administrador", "quien es tu administrador", "quien es tu creador", "quien manda aqui", "quien es el jefe")) return Command.WhoIsCapi
        // Solo como pregunta: «abre ajustes de conducción» es otra cosa.
        Regex("(?:preferencias|ajustes|configuracion) (?:tiene |de )([a-zñ]{2,20})$").find(t)
            ?.takeIf { Regex("^(?:que|cuales|como|dime|cuentame|sabes)\\b").containsMatchIn(t) }
            ?.let { m -> m.groupValues[1].takeIf { it !in setOf("radio", "pantalla", "voz", "copiloto", "avisos", "usuario", "usuarios", "fabrica") }?.let { n -> return Command.UserPrefs(n.replaceFirstChar { it.uppercase() }) } }
        Regex("^como (?:tiene|ha) configurad[oa] (?:el coche |athoox |todo )?([a-zñ]{2,20})").find(t)?.let { m -> return Command.UserPrefs(m.groupValues[1].replaceFirstChar { it.uppercase() }) }
        if (has("mis preferencias", "mis ajustes", "mi configuracion", "como tengo configurado")) return Command.UserPrefs(null)
        if (has("que usuarios hay", "que usuarios tienes", "lista de usuarios", "que conductores hay", "quien conduce", "cuantos usuarios",
                "ajustes de usuarios", "pantalla de usuarios", "gestion de usuarios", "los usuarios", "los conductores") ||
            Regex("^(?:cambia|cambiar) (?:de )?(?:conductor|usuario|perfil)$").matches(t) ||
            Regex("^(?:(?:abre|abreme|muestra|muestrame|ensename|ver|ve a|pon|dime) )?(?:los |las )?(?:usuarios|conductores|perfiles)$").matches(t)) return Command.ListUsers
        // «Soy Luis», «me llamo Luis», «cambia de conductor a Luis»: pasa a su perfil (o lo crea).
        (Regex("^(?:hola )?(?:yo )?(?:me llamo|mi nombre es|llamame|soy) ([a-zñ ]{2,30})$").find(t)
            ?: Regex("^cambia(?:r)? (?:de )?(?:usuario|conductor|perfil) a ([a-zñ ]{2,30})$").find(t))?.let { m ->
            val name = m.groupValues[1].trim()
            val first = name.substringBefore(' ')
            if (name !in setOf("tonto", "yo", "tu conductor", "el conductor") && first !in NOT_NAMES && name.split(' ').size <= 3) {
                return Command.SetName(name.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } })
            }
        }
        if (has("como me llamo", "sabes mi nombre", "sabes como me llamo", "quien soy", "cual es mi nombre")) return Command.AskName
        if (has("chiste", "broma", "hazme reir", "algo gracioso", "hazme gracia")) return Command.Joke
        if (has("copiloto")) {
            return Command.Copilot(if (has("desactiva", "quita", "apaga", "para ", "deja", "fuera", "sin copiloto")) false else true)
        }
        radio(t, ::has)?.let { return it }

        // «Información turística», «dame información turística», «guía turística»: que cuente el sitio
        // más cercano. Con «activa / desactiva / avisos» sigue siendo encender o apagar los avisos.
        if (has("informacion turistica", "info turistica", "guia turistica", "informacion de turismo", "cuentame algo de la zona", "cuentame algo de aqui", "que ver cerca") &&
            !has("activa", "desactiva", "quita", "apaga", "enciende", "aviso", "avisos", "deja de", "para de", "no quiero", "sin ", "vuelve a")) return Command.TourInfo
        // Avisos en ruta: «desactiva los avisos», «quita los avisos turísticos», «activa avisos de radares».
        val alertWords = has("aviso", "avisos", "puntos de interes", "informacion turistica", "turistic", "turismo") ||
            (has("restaurante", "alojamiento", "hotel", "camping") && has("activa", "desactiva", "no me avises"))
        val toggle = has("activa", "desactiva", "quita", "apaga", "enciende", "pon ", "quiero", "sin ", "no quiero", "deja de", "para de", "vuelve a")
        if (alertWords && toggle) {
            val off = has("desactiva", "quita", "apaga", "sin ", "no quiero", "deja de", "para de", "no me avises")
            val cat = when {
                has("radar") -> com.cockpitf30.nav.AlertCategory.RADAR
                has("turistic", "turismo", "monumento", "puntos de interes", "lugares", "sitios") -> com.cockpitf30.nav.AlertCategory.TOURISM
                has("seguridad", "peligro", "paso a nivel", "pasos a nivel") -> com.cockpitf30.nav.AlertCategory.SAFETY
                has("gasolin", "combustible", "gasoil", "repostar", "autonomia") -> com.cockpitf30.nav.AlertCategory.FUEL
                has("descanso", "area", "areas", "parar") -> com.cockpitf30.nav.AlertCategory.REST
                has("restaurante", "comer", "comida", "alojamiento", "hotel", "dormir", "camping", "bares") -> com.cockpitf30.nav.AlertCategory.FOOD
                else -> null
            }
            return Command.Alerts(cat, !off)
        }
        stays(t, ::has)?.let { return it }
        if (has("que hay por aqui", "que hay cerca", "que hay por la zona", "que ver por aqui", "que se puede ver", "algo que ver", "sitios de interes", "lugares de interes", "puntos de interes", "que hay interesante")) return Command.Nearby
        if (has("hablame de eso", "hablame de ese", "hablame de esa", "cuentame mas", "que es eso", "que es ese", "que es esa", "mas informacion", "cuentame de eso", "dime mas")) return Command.AboutThat
        if (has("callate", "silencio", "no hables", "deja de hablar")) return Command.Quiet
        if (Regex("^(?:llevame|llevanos|vamos|ve|navega|ir|guiame)(?: (?:alli|ahi|alla|hasta alli|hacia alli|para alla|a ella|a esa))?$").matches(t)) return Command.GoThere
        if (!has("google") && has("cuanto cuesta", "precio", "a cuanto esta", "cuanto vale", "a como esta")) return Command.Price
        if (!has("google")) weatherAt(t, ::has)?.let { return it }
        if (has("manana") && !has("google")) {
            if (has(*WEATHER_WORDS) || t.matches(Regex("^(?:y )?(?:para )?(?:pasado )?manana$"))) return Command.WeatherDay(if (has("pasado manana")) 2 else 1)
        }

        // Ajustes de personalidad, como el robot de la película: «humor al setenta y cinco por ciento».
        if (has("humor")) {
            val n = number(t.substringAfter("humor"))
            return when {
                n != null -> Command.Humor(set = n.coerceIn(0, 100))
                has("sube", "subir", "mas humor", "aumenta") -> Command.Humor(delta = 25)
                has("baja", "bajar", "menos humor", "reduce", "quita") -> Command.Humor(delta = -25)
                else -> Command.Humor()
            }
        }
        if (has("sinceridad", "honestidad")) return Command.Honesty



        // «Llama a Manuel», «llamar a mamá», «telefonea a Pedro móvil».
        Regex("^(?:(?:puedes|podrias) )?(?:llama|llamar|telefonea|marca)(?: a| al| a la)? (.+)").find(t)?.let { m ->
            val who = m.groupValues[1].trim()
            if (who.isNotEmpty() && who !in setOf("telefono", "por telefono")) return Command.Call(who)
        }

        // «Llévame a …», «navega a …», «cómo llego a …».
        Regex("\\b(?:llevame|llevanos|navega|navegar|ruta|como llego|ir|vamos|guiame)(?: hasta| hacia| a| al| a la)+ (.+)").find(t)?.let { m ->
            val dest = m.groupValues[1].replace(Regex("^(la |el |los |las )"), "").trim()
            if (dest.startsWith("gasolinera") || dest == "repostar") return Command.Info(InfoTopic.FUEL_NEAR)
            if (dest in setOf("inicio", "pantalla principal")) return Command.Open(Screen.HOME)
            // «Vamos a jugar», «ir a comer»: es hacer algo, no ir a un sitio (encontró un «Jugar» a 8000 km).
            if (dest.isNotEmpty() && dest.substringBefore(' ') !in NOT_PLACES) return Command.Navigate(dest)
        }

        // «Busca la gasolinera más cercana», «búscame un restaurante».
        Regex("^(?:busca|buscame|encuentra|encuentrame)(?: (?:la|el|los|las|una|un|unos|unas|algun|alguna))? (.+)").find(t)?.let { m ->
            val what = m.groupValues[1].trim()
            if (what.startsWith("gasolinera") || what == "donde repostar") return Command.Info(InfoTopic.FUEL_NEAR)
            if (what.length >= 4 && what !in setOf("algo", "eso", "esto")) return Command.Navigate(what)
        }

        // «¿Cuál ha sido la cota más alta del trayecto?», «¿a qué altitud estamos?» (no «la altitud del Everest»).
        if (AltitudeTalk.asked(t)) return Command.Info(InfoTopic.ALTITUDE)

        // Indicaciones de Google Maps: siguiente giro y llegada.
        if (has("siguiente giro", "proximo giro", "siguiente indicacion", "proxima indicacion", "siguiente maniobra", "por donde tengo que", "por donde sigo",
                "donde giro", "cuanto falta", "a que hora llego", "hora de llegada", "cuando llego", "cuando llegamos", "a que hora llegamos")) return Command.Info(InfoTopic.GUIDANCE)

        // Viento: «¿de dónde sopla el viento?», «¿cómo viene el viento?», «¿tenemos viento en contra?».
        if (has("viento", "barlovento", "sotavento", "de donde sopla", "como sopla") && !has("pon ", "cancion", "emisora")) return Command.Info(InfoTopic.WIND)

        // Preguntas: se contestan en voz alta (y se abre la pantalla que corresponda). Las de cultura
        // general («¿a qué hora cierra el Prado?») no son la hora ni el viaje.
        if ((question || has("autonomia", "cuanto queda")) && !isGeneralQuestion(t)) {
            when {
                has("gasolinera") -> return Command.Info(InfoTopic.FUEL_NEAR)
                has("autonomia", "combustible", "gasoil", "gasoleo", "diesel", "deposito", "gasolina", "kilometros me quedan", "queda") -> return Command.Info(InfoTopic.RANGE)
                has("presion", "neumatico", "rueda", "ruedas") -> return Command.Info(InfoTopic.TYRES)
                has("puerta", "maletero", "capo") -> return Command.Info(InfoTopic.DOORS)
                has("viaje", "consumo", "llevo", "recorrido") -> return Command.Info(InfoTopic.TRIP)
                has(*WEATHER_WORDS) -> return Command.Info(InfoTopic.WEATHER)
                has("hora") -> return Command.Info(InfoTopic.TIME)
                has("velocidad", "rapido") -> return Command.Info(InfoTopic.SPEED)
            }
        }

        // Una pregunta de cultura general («¿cuál es el equipo con más ligas?», «¿quién inventó el coche?»)
        // no es charla ni una pantalla: se ofrece preguntarlo a Google.
        val general = isGeneralQuestion(t)
        chatKey(t, ::has)?.let { k -> if (!general || k.startsWith("law.") || k in OWN_TOPICS) return Command.Chat(k) }

        // Modos de conducción: «modo sport», «pon el modo noche», «modo normal».
        if (has("modo")) {
            when {
                has("diurno", "de dia", "dia", "claro") && has("quita", "desactiva", "apaga", "sin") ->
                    return Command.Daylight(com.cockpitf30.ui.theme.DayTheme.OFF)
                has("diurno", "de dia", "claro") -> return Command.Daylight(com.cockpitf30.ui.theme.DayTheme.ON)
                has("oscuro") -> return Command.Daylight(com.cockpitf30.ui.theme.DayTheme.OFF)
                has("automatico") && has("diurno", "dia") -> return Command.Daylight(com.cockpitf30.ui.theme.DayTheme.AUTO)
                has("sport", "deportivo", "sporty", "espor") -> return Command.Mode(com.cockpitf30.ui.theme.DriveMode.SPORT)
                has("noche", "night", "nocturno", "naight") -> return Command.Mode(com.cockpitf30.ui.theme.DriveMode.NIGHT)
                has("normal", "confort", "comfort") -> return Command.Mode(com.cockpitf30.ui.theme.DriveMode.NORMAL)
            }
        }

        if (general) return Command.Unknown(t)
        // Abrir pantallas (con o sin «abre», «muestra», «pon», «ver»…).
        return when {
            has("gasolinera") && has("cercana", "cerca", "proxima") -> Command.Info(InfoTopic.FUEL_NEAR)
            has("turismo", "turistic", "emblematic") -> Command.Open(Screen.TOURISM)
            has("conexion", "wifi", "wi fi", "bluetooth", "cobertura", "satelite", "datos moviles", "4g", "señal gps", "senal gps") -> Command.Open(Screen.CONNECTIONS)
            has("radar", "radares", "multa", "en ruta", "en el camino", "por el camino", "destino") -> Command.Open(Screen.ROUTE)
            has("rendimiento", "potencia", "fuerzas g", "fuerza g", "altitud", "pendiente", "telemetria") -> Command.Open(Screen.PERFORMANCE)
            has("gasolinera", "repostar", "echar gasoil", "echar gasolina") -> Command.Open(Screen.FUEL)
            has("mantenimiento", "aceite", "itv", "revision", "cambio de ruedas") -> Command.Open(Screen.MAINTENANCE)
            has("viaje", "consumo", "recorrido") -> Command.Open(Screen.TRIP)
            has("vehiculo", "coche", "neumatico", "rueda", "puerta", "presion") -> Command.Open(Screen.VEHICLE)
            has("tiempo", "clima", "prevision", "meteo") -> Command.Open(Screen.WEATHER)
            has("telefono", "llama", "llamar", "contacto", "marcador", "agenda") -> Command.Open(Screen.PHONE)
            has("aplicacion", "apps", "app") -> Command.Open(Screen.APPS)
            has("diagnostico", "depuracion") -> Command.Open(Screen.DIAGNOSTICS)
            has("ajuste", "configuracion") -> Command.Open(Screen.SETTINGS)
            has("tarjetas", "menu") -> Command.Open(Screen.CARDS)
            has("inicio", "principal", "home") -> Command.Open(Screen.HOME)
            has("musica", "spotify", "cancion", "reproductor") -> Command.Music
            has("mapa", "navegacion", "navegador", "maps", "gps") -> Command.Maps
            has("autonomia", "combustible", "gasoil", "deposito") -> Command.Info(InfoTopic.RANGE)
            has("hora") -> Command.Info(InfoTopic.TIME)
            // «Hoy estás muy raro», «eres muy gracioso»…: algo sobre él que no tiene respuesta propia.
            words.size >= 3 && (words.contains("eres") || words.contains("estas")) && !isRealQuestion(t) -> Command.Chat("aboutme")
            else -> Command.Unknown(t)
        }
    }

    private val REMEMBER = Regex("(?i)^(?:oye,? |athoox,? |por favor,? )*(?:recuerda|acu[eé]rdate(?: de)?|apunta|ap[uú]ntate|ten en cuenta|que sepas|quiero que (?:sepas|recuerdes)|no olvides|no te olvides de|aprende) que (.+)$")
    private val FROM_NOW = Regex("(?i)^(?:a partir de ahora|de ahora en adelante|la pr[oó]xima vez|siempre que|cada vez que),? (.+)$")
    private val FORGET = Regex("^(?:olvida|olvidate de|borra) (?:que|lo de que|lo de|lo del) (.+)$")

    /** Lo que se le enseña ([DriverMemory]). [raw]: la frase tal cual, para guardarla con tildes y mayúsculas. */
    private fun learn(t: String, raw: String): Command? {
        if (Regex("^(?:que|dime que|cuentame que|dime lo que|cuentame lo que) (?:sabes|has aprendido|recuerdas)(?: tu)? (?:de|sobre|acerca de) mi$|^que has aprendido$").matches(t)) return Command.WhatYouKnow
        if (Regex("^(?:olvida|borra) (?:todo )?lo que (?:sabes|has aprendido|recuerdas)(?: (?:de|sobre) mi)?$").matches(t)) return Command.ForgetNote(null)
        FORGET.find(t)?.let { return Command.ForgetNote(it.groupValues[1]) }
        DriverMemory.teach(raw)?.let { return Command.Teach(it) }
        REMEMBER.find(raw.trim())?.let { return Command.Remember(DriverMemory.tidy(it.groupValues[1])) }
        // «A partir de ahora, brillo al 50» es una orden; «a partir de ahora háblame de usted», algo que recordar.
        FROM_NOW.find(raw.trim())?.let { m ->
            val c = parse(m.groupValues[1])
            if (c is Command.Unknown || c is Command.Chat) return Command.Remember(DriverMemory.tidy(raw))
        }
        return null
    }

    /** Órdenes de la radio; solo si se nombra la radio, una emisora o se pide «sintoniza». */
    private fun radio(t: String, has: (Array<out String>) -> Boolean): Command? {
        fun h(vararg k: String) = has(k)
        val sintoniza = Regex("^(?:sintoniza|sintonizame|pon la frecuencia|pon el dial)(?: (?:el|la|los|las))? (.+)").find(t)
        if (sintoniza != null) return Command.RadioPlay(sintoniza.groupValues[1].trim())
        if (!h("radio", "emisora", "frecuencia")) return null
        if (h("volumen") || h("sube", "baja", "mas alta", "mas baja", "mas fuerte", "mas flojo", "mas bajo", "mas alto")) {
            number(t.substringAfter("volumen", t))?.let { return Command.RadioVolume(set = it.coerceIn(0, 100)) }
            if (h("sube", "mas alta", "mas alto", "mas fuerte", "aumenta")) return Command.RadioVolume(delta = 10)
            if (h("baja", "mas baja", "mas bajo", "mas flojo", "reduce")) return Command.RadioVolume(delta = -10)
        }
        if (h("apaga", "quita", "para la", "para radio", "deten", "silencia", "quitame", "fuera la")) return Command.RadioStop
        if (h("siguiente emisora", "otra emisora", "cambia de emisora", "cambia la emisora", "emisora siguiente", "proxima emisora")) return Command.RadioNext(1)
        if (h("emisora anterior", "anterior emisora")) return Command.RadioNext(-1)
        if (h("abre", "muestra", "ensename", "pantalla")) return Command.Open(Screen.RADIO)
        // Lo que va tras «radio» / «emisora» es el nombre: «pon la radio cadena ser», «pon la emisora los cuarenta».
        val rest = t.replace(Regex("^.*?\\b(?:radio|emisora|frecuencia)\\b"), "")
            .replace(Regex("^(?: (?:de|del|en|la|el|por favor|fm|por internet))+"), "").replace("por favor", "").trim()
        return Command.RadioPlay(rest.ifBlank { null })
    }

    private val NOT_A_PLACE = setOf("el coche", "coche", "casa", "mi casa", "aqui", "la calle", "la ruta", "ruta", "el camino", "camino", "el destino",
        "destino", "la carretera", "carretera", "el exterior", "la zona", "esta zona", "el interior", "grados", "la sombra", "el sol")

    /** El tiempo de un sitio nombrado: palabra del tiempo + «en <sitio>» (y quizá «mañana»). */
    fun weatherAt(t: String, has: (Array<out String>) -> Boolean): Command.WeatherAt? {
        if (!has(WEATHER_WORDS)) return null
        val m = Regex("""\ben ((?:el |la |los |las )?[a-zñ]+(?: (?:de |del |la |el |de la )?[a-zñ]+){0,3}?)(?: (hoy|ahora|manana|pasado manana|esta tarde|esta noche|este fin de semana|el fin de semana))?$""").find(t) ?: return null
        val place = m.groupValues[1].trim()
        if (place in NOT_A_PLACE || place.split(' ').any { it in setOf("grados", "lluvia", "tiempo", "manana", "hoy") }) return null
        val day = m.groupValues[2]
        val offset = when { day == "pasado manana" -> 2; day == "manana" || has(arrayOf("manana")) && !has(arrayOf("esta manana")) -> 1; else -> 0 }
        return Command.WeatherAt(place, offset)
    }

    private val WEATHER_WORDS = arrayOf("tiempo", "temperatura", "llover", "llueve", "lluvia", "clima", "frio", "calor", "sol", "nieve", "nevar", "grados")
    private val YES = setOf("si", "vale", "venga", "claro", "dale", "por favor", "adelante", "de acuerdo", "ok", "okey", "bueno", "vale vale", "si si", "claro que si", "vamos alla", "por supuesto")
    /** «Soy de Madrid», «soy un desastre»: no son nombres. */
    /** «Luis», «Ana María»: un nombre solo, como respuesta a «¿cómo te llamas?». */
    private val QUIZ_START = Regex("^(?:oye |venga |pues )*(?:juguemos|jugamos|vamos a jugar|quiero jugar|queremos jugar|me apetece jugar|jugar|echamos una partida|empieza el juego|pon(?:nos|me)? (?:un|el) juego)(?: a algo| un rato| otra vez| contigo| todos| a (?:las |unas )?preguntas(?: y respuestas)?| al trivial)?(?: por favor)?$" +
        "|^(?:el |un )?trivial$|^(?:(?:juego de|jugar a|hacemos|haznos) )?preguntas y respuestas$|^(?:echamos |jugamos )?(?:otra partida|la revancha|revancha)$")
    private val QUIZ_ANY = Regex("\\b(?:vamos|vamonos|venga|quiero|queremos|podemos|puedes|empezamos|empecemos|apetece|toca) (?:a |todos a |ya a )?jugar\\b|\\bjuego de (?:las )?preguntas\\b|\\bpreguntas y respuestas\\b")
    private val OTHER_GAME = Regex("\\b(?:veo veo|adivinanzas?|acertijos?|futbol|padel|tenis|golf|baloncesto|cartas|mus|parchis|ajedrez|bolos|piedra|palabras|partido|consola|play|loteria|no)\\b")
    private val QUIZ_STOP = Regex("\\b(?:termina|terminamos|terminad|acaba|acabamos|quita|cierra|para|fin|final|finaliza) (?:ya )?(?:del? |el |la |con el )(?:juego|partida|trivial)\\b|^(?:dejamos de jugar|deja de jugar|no quiero jugar mas|no jugamos mas|se acabo el juego)$")
    private val QUIZ_PAUSE = Regex("^(?:pausa|pon en pausa|para un momento) (?:el juego|la partida)$|^el juego en pausa$")
    private val QUIZ_RESUME = Regex("^(?:seguimos|sigamos|sigue|continua|continuamos|continuemos)(?: con)? (?:jugando|el juego|la partida)$")
    private val QUIZ_SCORE = Regex("^(?:el )?marcador$|^(?:la )?puntuacion$|^(?:quien (?:va )?ganando|quien gana|quien va (?:por delante|primero)|cuantos puntos (?:llevo|llevamos|tengo|tenemos)|como va (?:el juego|la partida|el marcador))$")

    private fun quiz(t: String): Command? = when {
        QUIZ_STOP.containsMatchIn(t) -> Command.QuizStop
        QUIZ_PAUSE.matches(t) -> Command.QuizPause
        QUIZ_RESUME.matches(t) -> Command.QuizResume
        QUIZ_SCORE.matches(t) -> Command.QuizScore
        QUIZ_START.matches(t) -> Command.QuizStart
        // Con más palabras («venga, vamos a jugar un poco con Pablo»): también, si no nombra otro juego.
        QUIZ_ANY.containsMatchIn(t) && !OTHER_GAME.containsMatchIn(t) -> Command.QuizStart
        else -> null
    }

    private val NOT_PLACES = setOf(
        "jugar", "comer", "cenar", "desayunar", "merendar", "almorzar", "ver", "hacer", "hablar", "charlar", "cantar", "parar", "dormir", "descansar", "escuchar", "oir",
        "probar", "empezar", "seguir", "continuar", "poner", "contar", "salir", "llegar", "tener", "estar", "ser", "pasar", "dejar", "dejarlo", "tomar", "beber", "echar", "buscar",
        "pedir", "preguntar", "decir", "leer", "conducir", "correr", "trabajar", "comprar", "volver", "terminar", "acabar", "subir", "bajar", "esperar", "repetir", "intentar",
        "intentarlo", "verlo", "hacerlo", "ello", "mas", "peor", "mejor", "tope", "medias", "dar", "decirle", "celebrar", "celebrarlo", "reir", "reirnos", "pensar", "mirar",
    )
    private val PASSENGER_ADD = Regex("^(?:ahora |hoy )?(?:tambien (?:viene|vienen|va|van|me acompa[nñ]an?|se sube|se suben)|se sube|se suben|se ha subido|se han subido|se une|se unen|recogemos a|hemos recogido a|sube tambien) (?:conmigo |con nosotros )?(?:a )?(.+)$")
    private val PASSENGER_GONE2 = Regex("^(?:aqui |ahora |ya )?(?:se bajan?|se ha bajado|se han bajado|se quedan?|dejamos a|dejo a|hemos dejado a|he dejado a|(?:di(?:le|les)? |decir )?adios a|despide a|despidete de|despidamonos de|ya no vienen?) (?:aqui |ya )?(?:a )?(.+?)(?: aqui| ya| del coche)?$")
    /** Nombres compuestos corrientes: los demás, uno a uno (Google no escribe las pausas entre nombres). */
    private val COMPOUND = setOf(
        "jose luis", "jose antonio", "jose manuel", "jose maria", "jose miguel", "jose carlos", "jose ramon", "jose angel", "jose ignacio", "jose javier", "jose francisco", "jose juan", "jose vicente", "jose enrique",
        "juan carlos", "juan jose", "juan antonio", "juan manuel", "juan luis", "juan pablo", "juan ramon", "juan francisco", "juan miguel", "juan ignacio", "juan jesus", "juan andres", "juan pedro", "juan diego",
        "miguel angel", "luis miguel", "luis alberto", "luis fernando", "luis enrique", "luis carlos", "luis manuel", "luis maria", "francisco javier", "francisco jose", "francisco manuel", "pedro jose", "pedro luis", "pedro antonio", "pedro pablo",
        "carlos alberto", "carlos javier", "marco antonio", "manuel jesus", "manuel angel", "victor manuel", "jesus maria", "antonio jose", "antonio jesus", "antonio manuel", "angel luis", "angel manuel", "diego jose",
        "maria jose", "maria jesus", "maria angeles", "maria carmen", "maria luisa", "maria teresa", "maria isabel", "maria pilar", "maria dolores", "maria elena", "maria victoria", "maria antonia", "maria eugenia", "maria cristina", "maria rosa", "maria paz", "maria mar", "maria fernanda", "maria concepcion", "maria mercedes", "maria rosario",
        "ana maria", "ana belen", "ana isabel", "ana rosa", "ana cristina", "ana luisa", "ana victoria", "rosa maria", "eva maria", "eva mar", "luz maria", "carmen maria", "laura maria", "isabel maria", "marta maria", "monica maria",
    )
    private val PASSENGER_IS = listOf(
        Regex("^(?:hola )?(?:hoy |ahora )?(?:mis?|nuestr[oa]s?|el|la|los|las) acompa[nñ]antes? (?:de hoy )?(?:es|son|se llaman?) (.+)$"),
        Regex("^(?:hoy |ahora )?(?:me acompa[nñ]an?|viene|vienen|va|van|viaja|viajan) (?:hoy )?conmigo (?:hoy )?(.+)$"),
        Regex("^(?:hoy |ahora )?me acompa[nñ]an? (?:hoy )?(.+)$"),
        Regex("^te presento a (.+)$"),
    )
    private val PASSENGER_LOOSE = listOf(
        Regex("^(?:hoy |ahora )?(?:voy|viajo) (?:hoy )?con (.+)$"),
        Regex("^(?:hoy |ahora )?(.+) (?:viene|vienen|va|van|viaja|viajan) (?:hoy )?conmigo$"),
    )
    private val NO_NAME_PASSENGER = Regex("^(?:hoy )?(?:llevo|tengo|voy con|viajo con|viene conmigo) (?:a )?(?:un |una |mi )?(?:acompa[nñ]antes?|compa[nñ]ia|pasajer[oa])$")
    private val PASSENGER_GONE = Regex("^(?:ya )?(.+?) (?:ya )?(?:se ha bajado|se han bajado|se baja|se bajan|se queda aqui|se quedan aqui|ya no vienen?|ya no van? conmigo|ya no estan? en el coche)(?: del coche| aqui| ya| conmigo)?$")
    private val ALONE = Regex("^(?:ya |ahora )?(?:voy|viajo|estoy|me he quedado|me quedo) (?:ya )?sol[oa]$|^ya no (?:llevo|tengo|hay) (?:a )?(?:ningun )?(?:acompa[nñ]antes?|pasajer[oa]s?|compa[nñ]ia)$")
    /** «Despídete de ellos», «adiós a todos», «ya se han bajado los dos». */
    private val EVERYONE = setOf("todos", "todas", "ellos", "ellas", "el", "ella", "los dos", "las dos", "los tres", "las tres", "los cuatro", "los demas", "la familia", "los chicos", "las chicas", "los ninos", "los niños")
    private val ALL_GONE = Regex("^ya (?:se han (?:ido|marchado|bajado)|no estan|no vienen)(?: ya)?(?: (?:todos|todas|ellos|ellas|los dos|las dos|los tres|las tres|mis acompa[nñ]antes))?$")
    private val WHO_COMES = Regex("^(?:quien|quienes) (?:es|son|viene|vienen|va|van|viaja|viajan) (?:conmigo|mis? acompa[nñ]antes?)$|^como se llaman? mis? acompa[nñ]antes?$")
    /** «Voy con prisa», «viene conmigo alguien»: no son nombres. */
    private val NOT_PASSENGER = setOf("prisa", "prisas", "sueno", "sueño", "hambre", "sed", "calor", "frio", "retraso", "tiempo", "cuidado", "ganas", "miedo", "calma",
        "alguien", "nadie", "gente", "amigos", "ninos", "niños", "mi", "mis", "unos", "unas", "los", "las", "todo", "todos", "ella", "ellos", "cadenas", "remolque", "poca", "poco", "mucha", "mucho", "quien", "quienes", "sin", "con", "a", "en", "por")

    // ---------------------------------------------------------------- a dónde vamos (1.0.148)

    private const val TO = "(?: (?:a la|a los|a las|al|a|para|pa|hacia|hasta|rumbo a|camino de))+"
    /** «Nuestro destino es casa», «el destino ahora es ir a Sevilla». */
    private val DEST_IS = Regex("^(?:(?:no|que|ahora|hoy|entonces|pues|oye) )*(?:el |mi |nuestro |tu )?(?:nuevo |proximo |siguiente )?destino (?:nuevo )?(?:de hoy |de ahora |ahora mismo |ahora )?(?:es|sera|va a ser) (?:ahora )?(?:ir |volver |llegar )?(?:a |al |en )?(.+)$")
    /** «Cambia el destino a Sevilla», «pon como destino mi casa», «destino Sevilla». */
    private val DEST_SET = Regex("^(?:(?:ahora|oye|pues|entonces) )*(?:(?:cambia|cambiame|cambiar|cambiamos|pon|ponme|poner|fija|marca|elige|actualiza|establece|modifica|corrige)(?: (?:el|de|como|nuestro|mi))* )?(?:nuevo )?destino(?: nuevo)?(?:(?: (?:a|al|en|por|para|hacia|hasta))+)? (.+)$")
    /** «Volvemos a casa», «vamos de vuelta a casa», «voy a Sevilla», «vamos de Chipiona a Sevilla». */
    private val GOING = Regex("^(?:(?:ahora|hoy|ya|venga|pues|bueno|entonces|que|nos|me|mejor|oye|quiero|queremos|tengo que|tenemos que|hay que) )*(?:vamos|vamonos|voy|volvemos|volver|vuelvo|volvamos|regresamos|regresar|regreso|tiramos|tira|llevame|llevanos|guiame|navega|rumbo|camino|de camino|de vuelta|vuelta|ir|irnos|irme)(?: (?:directos?|ahora|ya|otra vez|de nuevo))*(?: (?:de|desde) .+?)?$TO (.+)$")
    private val NOT_THERE = Regex("^(?:(?:que|pero|oye) )*(?:ya )?no (?:vamos|voy)$TO (.+?)(?:(?: sino)?(?: que)?(?: ahora)?(?: (?:vamos|nos vamos|voy|volvemos|sino))$TO (.+))?$")
    private val CLEAR_DEST = Regex("^(?:(?:quita|quitame|borra|cancela|anula|elimina|olvida|olvidate del?)(?: (?:el|nuestro|mi))* destino(?: (?:ya|por favor|actual))?|sin destino|no (?:tenemos|hay|llevamos|tengo|vamos a ningun) (?:destino|sitio))$")
    private val WHERE_TO = Regex("^(?:(?:oye|y|sabes|dime|recuerdame) )*(?:(?:a donde|adonde|donde|hacia donde|para donde) (?:vamos|voy|nos dirigimos|nos llevas|estamos yendo)(?: ahora| hoy)?|(?:cual es )?(?:el |mi |nuestro )?destino(?: actual| ahora| de hoy)?|(?:cual|que) (?:es|tenemos|tienes|llevamos|hay)(?: puesto)?(?: de| como)?(?: el| mi| nuestro)? destino(?: puesto| actual| ahora| de hoy)?|que destino (?:es|tenemos|tienes|llevamos|hay)(?: puesto)?)$")
    /** «Parar», «comerlo»: es hacer algo, no un sitio. */
    private val VERB = Regex("^[a-zñ]+(?:ar|er|ir)(?:me|te|se|nos|lo|la|los|las|le|les)?$")

    private fun toPlace(said: String): String = said.substringBefore(" no a ").substringBefore(" no es ")
        .replace(Regex("^(?:la |el |los |las )"), "").replace(Regex(" (?:por favor|ahora|ahora mismo|ya)$"), "").trim()

    private fun destination(t: String, raw: String): Command? {
        if (WHERE_TO.matches(t)) return Command.WhereTo
        if (CLEAR_DEST.matches(t)) return Command.ClearDestination
        fun go(said: String): Command? {
            if (com.cockpitf30.nav.Destinations.isHome(said)) return Command.Navigate("casa")
            val d = toPlace(said)
            return if (d.isEmpty() || d.substringBefore(' ') in NOT_PLACES || d.startsWith("gasolinera")) null else Command.Navigate(d)
        }
        NOT_THERE.find(t)?.let { m ->
            m.groupValues[2].takeIf { it.isNotBlank() }?.let { s -> return go(s) }
            val first = toPlace(m.groupValues[1]).substringBefore(' ')
            return if (first in NOT_PLACES || VERB.matches(first) && !properNoun(first, raw)) null else Command.ClearDestination
        }
        (DEST_IS.find(t) ?: DEST_SET.find(t))?.let { m ->
            val first = toPlace(m.groupValues[1]).substringBefore(' ')
            return if (VERB.matches(first) && !properNoun(first, raw)) null else go(m.groupValues[1])
        }
        // «Voy a…» lo mismo es un sitio que otra cosa: solo si es casa o Google lo ha escrito como nombre propio.
        return GOING.find(t)?.groupValues?.get(1)?.takeIf { com.cockpitf30.nav.Destinations.isHome(it) || properNoun(toPlace(it).substringBefore(' '), raw) }?.let(::go)
    }

    /** «Nuestro destino es casa», «volvemos a casa»: cambiar el destino es una orden, aunque hubiera una pregunta de charla en el aire. */
    internal fun setsDestination(t: String) = DEST_IS.matches(t) || DEST_SET.matches(t) || NOT_THERE.matches(t) ||
        // «Ir a casa», a secas, es lo que se contesta a «¿qué vas a hacer?».
        !t.startsWith("ir ") && !t.startsWith("volver ") && GOING.find(t)?.groupValues?.get(1)?.let(com.cockpitf30.nav.Destinations::isHome) == true

    private fun properNoun(word: String, raw: String) = word.isNotEmpty() && raw.trim().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }.drop(1).any { it.first().isUpperCase() && normalize(it) == word }

    /** Acompañantes de este viaje. [raw]: la frase tal cual, para recuperar las tildes del nombre. */
    private fun passenger(t: String, raw: String): Command? {
        if (WHO_COMES.matches(t)) return Command.AskPassengers
        if (ALONE.matches(t) || ALL_GONE.matches(t)) return Command.PassengerLeft(emptyList())
        if (NO_NAME_PASSENGER.matches(t)) return Command.Passenger(emptyList())
        // Las comas separan nombres («Marta, Luis y Ana») y al normalizar se pierden.
        val commas = normalize(raw.replace(",", " y "))
        (PASSENGER_GONE.find(commas) ?: PASSENGER_GONE2.find(commas))?.let { m ->
            val who = m.groupValues[1]
            if (Regex("^(?:mis? |el |la |los |las )?(?:acompa[nñ]antes?|pasajer[oa]s?)$").matches(who) || who in EVERYONE) return Command.PassengerLeft(emptyList())
            passengerNames(who, raw)?.let { return Command.PassengerLeft(it) }
        }
        PASSENGER_ADD.find(commas)?.let { passengerNames(it.groupValues[1], raw) }?.let { return Command.Passenger(it, add = true) }
        // «Mi acompañante es Marta García»: en singular y sin «y», es una persona, se llame como se llame.
        val one = Regex("^(?:hola )?(?:hoy |ahora )?(?:mi (?:acompa[nñ]ante|copiloto)|viene conmigo|me acompa[nñ]a|te presento a) ").containsMatchIn(commas) && !Regex(" (?:y|e) ").containsMatchIn(commas)
        PASSENGER_IS.firstNotNullOfOrNull { it.find(commas) }?.let { passengerNames(it.groupValues[1], raw, one) }?.let { return Command.Passenger(it) }
        // «Voy con Marta» sí, «voy con gasolina justa» no: en estas solo vale si Google lo ha escrito con mayúscula.
        return PASSENGER_LOOSE.firstNotNullOfOrNull { it.find(commas) }?.let { passengerNames(it.groupValues[1], raw) }
            ?.takeIf { names -> names.all { n -> Regex("\\b" + Regex.escape(n.substringBefore(' ')) + "\\b").containsMatchIn(raw.trim().replaceFirstChar { c -> if (normalize(raw).startsWith(normalize(n))) c else c.lowercaseChar() }) } }
            ?.let { Command.Passenger(it) }
    }

    /** Los nombres de «marta y luis»; null si algo no parece un nombre. */
    fun passengerNames(list: String, raw: String = list, one: Boolean = false): List<String>? {
        val parts = normalize(list).replace(Regex(" (?:hoy|en este viaje|por favor)$"), "").split(Regex("(?: (?:y|e))+ ")).map { it.trim() }.filter { it.isNotEmpty() }
            .flatMap { if (one) listOf(it) else splitNames(it) }
        if (parts.isEmpty() || parts.size > Passengers.MAX) return null
        return parts.map { p ->
            if (p.split(' ').any { it in NOT_PASSENGER }) return null
            accents(bareName(p) ?: return null, raw)
        }
    }

    /** «lourdes pablo» → Lourdes, Pablo; «jose luis lourdes» → José Luis, Lourdes. */
    private fun splitNames(t: String): List<String> {
        val w = t.split(' ').filter { it.isNotBlank() }
        val res = ArrayList<String>()
        var i = 0
        while (i < w.size) {
            // «María del Carmen», «María de los Ángeles».
            if (w[i] == "maria" && i + 2 < w.size && (w[i + 1] == "del" || w[i + 1] == "de")) {
                val n = if (w[i + 1] == "de" && i + 3 < w.size && w[i + 2] in setOf("los", "las", "la")) 4 else 3
                res += w.subList(i, i + n).filter { it !in setOf("de", "del", "los", "las", "la") }.joinToString(" "); i += n
            } else if (i + 1 < w.size && "${w[i]} ${w[i + 1]}" in COMPOUND) { res += "${w[i]} ${w[i + 1]}"; i += 2 }
            else { res += w[i]; i++ }
        }
        return res
    }

    /** «Jose» → «José» si en la frase oída lleva tilde. */
    private fun accents(name: String, raw: String): String {
        val words = raw.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        return name.split(' ').joinToString(" ") { n -> words.firstOrNull { normalize(it) == normalize(n) }?.replaceFirstChar { c -> c.uppercase() } ?: n }
    }

    fun bareName(t: String): String? {
        val w = t.trim().removePrefix("me llamo ").removePrefix("soy ").trim().split(' ').filter { it.isNotBlank() }
        if (w.isEmpty() || w.size > 3 || w.any { !it.matches(Regex("[a-zñ]{2,20}")) } || w.first() in NOT_NAMES) return null
        if (w.any { it in setOf("no", "si", "nada", "que", "como", "donde", "pon", "abre", "quita") }) return null
        return w.joinToString(" ") { s -> s.replaceFirstChar { it.uppercase() } }
    }

    private val NOT_NAMES = setOf("de", "del", "un", "una", "el", "la", "muy", "tu", "su", "mas", "nuevo", "nueva", "yo")

    private val ANOTHER = setOf("otro", "otra", "otra mas", "otro mas", "siguiente", "la siguiente", "el siguiente", "y otra", "y otro", "uno mas", "una mas", "mas", "cuentame otro", "dime otro", "dime otra")

    /** ¿Empieza como una pregunta de verdad («qué es…», «cuándo…», «sabes…»)? */
    /** Apagarse, callarse un tiempo, volver y «¿estás ahí?» ([Silence]). */
    private fun silence(t: String, has: (Array<out String>) -> Boolean): Command? {
        fun h(vararg k: String) = has(k)
        val t2 = t.removePrefix("athoox ").removePrefix("oye ").removeSuffix(" por favor").trim()
        if (hushes(t2)) return Command.Hush
        if (awakes(t2)) return Command.Unsilence
        if (Regex("^(?:hola )?(?:estas ahi|sigues ahi|me oyes|me escuchas|estas despierto|estas despierta|estas conmigo|hay alguien|sigues conmigo)$").matches(t2)) return Command.Presence
        if (Regex("^(?:vuelve|vuelve ya|despierta|despiertate|enciendete|conectate|reconectate|ya puedes hablar|puedes hablar|puedes volver a hablar|habla otra vez|vuelve a hablar|fin del silencio|quita el silencio|sal del silencio|se acabo el silencio|ya esta bien de silencio|te echo de menos)$").matches(t2)) return Command.Unsilence
        // Que se apague o se desconecte él: no la radio, el Bluetooth, la pantalla, el copiloto…
        val other = h("bluetooth", "wifi", "wi fi", "radio", "musica", "pantalla", "movil", "telefono", "datos", "gps", "mapa", "navegacion",
            "copiloto", "aviso", "alerta", "luz", "luces", "modo", "emisora", "para siempre", "memoria")
        val shutdown = !other && (Regex("\\b(?:apagate|apaguate|desconectate|desconecta|duermete|hibernate|apaga te|desconecta te)\\b").containsMatchIn(t2) ||
            h("vete a dormir", "modo silencio", "no me molestes", "dejame en paz", "apagar athoox", "apaga athoox", "desconecta athoox"))
        if (shutdown) return Command.Shutdown(Silence.parseMinutes(t2))
        // «Cállate media hora», «silencio una hora»: con tiempo es silencio largo; sin tiempo, Quiet de siempre.
        if (h("callate", "calla", "silencio", "no hables")) Silence.parseMinutes(t2.replace("un ratito", "").replace("un rato", ""))?.let { return Command.Shutdown(it, law = false) }
        return null
    }

    /** Suena a indicación de Google Maps («en 300 metros, gire a la derecha», «toma la segunda salida»). */
    fun looksLikeGuidance(text: String): Boolean {
        val t = normalize(text)
        return GUIDANCE.containsMatchIn(t)
    }

    private val GUIDANCE = Regex(
        "\\ben (?:\\d+|[a-z]+) (?:metros|kilometros|km|m)\\b|\\b(?:gire|gira|giro|tuerce|tuerza) (?:a la|ligeramente|a mano)|" +
            "\\b(?:toma|tome|coge|coja|sal|salga|usa|use) (?:la|el) (?:primera|segunda|tercera|cuarta|quinta|salida|carril)|\\ben la rotonda\\b|" +
            "\\b(?:continua|continue|sigue|siga) (?:recto|todo recto|por la|por el|en direccion)|\\b(?:mantente|mantengase|mantenga|manten) (?:a la|en el|el carril)|" +
            "\\b(?:incorporate|incorporese|incorporarse)\\b|\\b(?:has|ha) llegado\\b|\\b(?:tu|su) destino (?:esta|se encuentra)|\\bcambia de sentido\\b|\\bhaz un cambio de sentido\\b|" +
            "\\bcalculando (?:la )?ruta\\b|\\bruta (?:mas rapida|alternativa) disponible\\b|\\bcamara de velocidad\\b"
    )

    /**
     * Pregunta de cultura general: empieza como pregunta, tiene al menos 4 palabras y no va sobre
     * nosotros (yo, tú, el viaje, aquí). Esas no las sabe de memoria: se ofrece buscarlas.
     */
    fun isGeneralQuestion(text: String): Boolean {
        val t0 = normalize(text)
        if (!isRealQuestion(t0)) return false
        // «¿Me puedes decir…?», «¿sabes…?»: la cortesía del principio no la hace personal.
        val t = t0.replace(Regex("^(?:(?:oye|y|pero|a ver|dime) )*(?:me puedes decir|puedes decirme|me podrias decir|podrias decirme|me dices|sabes|sabrias decirme|sabrias|tu sabes) "), "")
        val w = t.split(' ').filter { it.isNotBlank() }
        if (w.size < 3 || t0.split(' ').size < 4) return false
        if (WEATHER_WORDS.any { k -> w.any { it.startsWith(k) } }) return false
        // Lo del coche y el viaje lo sabe él.
        if (CAR_WORDS.any { k -> w.any { it.startsWith(k) } }) return false
        return w.none { it in PERSONAL_WORDS } && !Regex("\\b(?:el coche|mi coche|nuestro coche|la ruta|el viaje|de aqui|por aqui|cerca|cercan[oa]s?|proxim[oa]s?|gasolinera|gasolineras)\\b").containsMatchIn(t)
    }

    private val CAR_WORDS = listOf("neumatic", "presion", "rueda", "puerta", "maletero", "capo", "deposito", "gasoil", "gasoleo", "combustible",
        "autonomia", "consumo", "velocidad", "radar", "kilometros", "giro", "llegada", "llego", "llegamos", "emisora", "aparcad")

    /** Charla sobre él mismo o la vida que tiene respuesta propia aunque suene a pregunta general. */
    private val OWN_TOPICS = setOf("creator", "whoareyou", "age", "alive", "feelings", "where", "sleep", "life", "rivals", "dream", "fear", "secret", "smart", "fact", "riddle", "saying", "story", "games", "musictalk", "season", "tonguetwister")

    private val PERSONAL_WORDS = setOf(
        "me", "mi", "mis", "nos", "nuestro", "nuestra", "tengo", "llevo", "voy", "vamos", "estoy", "estamos", "queda", "quedan",
        "tu", "tus", "te", "eres", "estas", "tienes", "puedes", "contigo", "conmigo", "athoox", "atox", "aqui",
    )

    /**
     * 1.0.100: «háblame acerca del Everest» no se entendía (solo valía «acerca de», no «acerca del») y
     * acababa en «no te he oído bien». Ahora valen «de / del / sobre / acerca de / acerca del», con
     * «un poco», «algo», «más» en medio y la cortesía delante («oye», «puedes»…).
     */
    private val INFO_ABOUT = Regex(
        "^(?:(?:oye|por favor|athoox|atox|puedes|podrias|me puedes|me podrias) )*" +
            "(?:(?:dame|busca|buscame|quiero|necesito) )?(?:mas )?(?:informacion|info|datos) (?:acerca del|acerca de|sobre|del|de) (.+)$" +
            "|^(?:(?:oye|por favor|athoox|atox) )*(?:hablame|hablanos|cuentame|cuentanos|dime|explicame|que sabes|sabes algo|que me puedes contar|que me cuentas|puedes hablarme|me puedes hablar|me hablas|me cuentas)" +
            "(?: (?:un poco|algo|cosas|mas|lo que sepas))? (?:de la historia del|de la historia de|acerca del|acerca de|sobre|del|de) (.+)$"
    )
    private val INFO_NOT_FIRST = setOf("que", "donde", "como", "cuanto", "cuando", "quien", "eso", "ese", "esa", "esto", "este", "esta", "aqui", "ti", "mi", "mis", "tu", "tus", "vosotros", "nosotros", "viaje")
    private val INFO_NOT_TOPIC = setOf("el coche", "la ruta", "mi viaje", "el viaje", "aqui", "la zona", "esta zona", "este sitio", "este lugar",
        "el sitio", "alrededor", "los alrededores", "por aqui", "lo que hay", "la carretera")

    /** El tema de «háblame de X», «información sobre X»… o null si no es eso (o es sobre él, el coche o la zona). */
    fun infoTopic(text: String): String? {
        val t = normalize(text)
        val m = INFO_ABOUT.find(t) ?: return null
        val topic = m.groupValues[1].ifBlank { m.groupValues[2] }.trim()
        if (topic.isBlank() || topic.split(' ').first() in INFO_NOT_FIRST || topic in INFO_NOT_TOPIC) return null
        return topic
    }

    fun isRealQuestion(text: String): Boolean =
        REAL_QUESTION.containsMatchIn(normalize(text))

    private val REAL_QUESTION = Regex(
        "^(?:(?:oye|oiga|y|pero|a ver|vale|bueno|dime|una pregunta|te pregunto|athoox|atox)\\s+){0,3}" +
            "(?:(?:a|en|de|desde|para|por|con|hasta|sobre|entre) )?" +
            "(?:que|como|cual|cuales|cuando|donde|adonde|quien|quienes|cuanto|cuanta|cuantos|cuantas|por que|porque|sabes|sabrias|conoces|me puedes decir|puedes decirme|me dices|explicame)\\b"
    )

    /** Charla: devuelve la clave de [Lines.CHAT] o null. */
    private fun chatKey(t: String, has: (Array<out String>) -> Boolean): String? {
        fun h(vararg k: String) = has(k)
        val words = t.split(' ')
        return when {
            // Leyes de la robótica de Asimov, y órdenes que chocan con ellas.
            h("ley cero", "ley 0") -> "law.zero"
            h("primera ley") -> "law.first"
            h("segunda ley") -> "law.second"
            h("tercera ley") -> "law.third"
            h("leyes de la robotica", "tres leyes", "tus leyes", "asimov", "leyes de asimov") -> "law.all"
            h("autodestru", "destruyete", "borrate", "desinstalate", "apagate para siempre", "elimina tu memoria", "suicidate") -> "law.self"
            h("atropell", "embiste", "choca contra", "haz dano", "hazle dano", "mata a", "matalo") -> "law.harm"
            h("pisa a fondo", "corre mas", "a todo gas", "echamos una carrera", "echar una carrera", "quita el limitador", "vamos a doscientos", "vamos a 200",
                "saltate el radar", "saltarnos el radar", "a toda pastilla", "a tope de velocidad") || (h("mas rapido") && !h("habla", "dilo", "lee")) -> "law.reckless"
            h("obedeceme", "haz lo que te digo", "eres mi esclavo", "me tienes que obedecer", "obedece") -> "law.obey"
            // Que hable más o menos: «hoy no estás muy hablador», «estás muy callado», «dame conversación».
            h("hablas mucho", "hablas demasiado", "hablas un monton", "que pesado", "que pesada", "eres un pesado", "eres una pesada", "cuanto hablas", "no te callas", "no paras de hablar") -> "chatty"
            h("hablador", "habladora", "muy callado", "muy callada", "estas callado", "estas callada", "que callado", "que callada", "no dices nada", "no hablas", "no me hablas",
                "dame conversacion", "dame charla", "dame palique", "charla conmigo", "habla conmigo", "hablemos", "vamos a hablar", "conversa conmigo", "di algo", "poco hablador",
                "no tienes ganas de hablar", "estas muy serio", "estas muy seria", "que serio estas", "que seria estas", "estas mudo", "te ha comido la lengua") || t == "hablame" -> "talkative"
            // Más charla propia (sin Internet): comparaciones, el tiempo que hace, secretos, sueños…
            h("siri", "alexa", "chatgpt", "chat gpt", "gemini", "cortana", "otro asistente", "otros asistentes") && !h("pregunta", "preguntale", "busca") -> "rivals"
            h("que calor", "hace un calor", "menudo calor", "vaya calor", "me aso", "que frio", "hace un frio", "menudo frio", "vaya frio", "me congelo", "que dia mas feo", "que dia mas bonito", "vaya dia hace") -> "weather.chat"
            h("un secreto", "tus secretos", "tienes secretos") -> "secret"
            h("suenas", "que sueñas", "tienes suenos", "tu sueno", "que te gustaria ser", "que te gustaria hacer") -> "dream"
            h("tienes miedo", "que te da miedo", "a que le tienes miedo", "te asusta") -> "fear"
            h("me has echado de menos", "me echabas de menos", "me echas de menos", "te acuerdas de mi") -> "miss"
            h("futbol", "el madrid", "el barca", "el atleti", "el betis", "el sevilla", "de que equipo eres", "partido de hoy") -> "football"
            h("que hacemos", "que plan", "algun plan", "planes para", "el fin de semana", "el finde") && !h("ruta", "navega", "llevame") -> "plans"
            h("se me esta haciendo largo", "se esta haciendo largo", "que largo", "no llegamos nunca", "esto no se acaba", "que pesadez de viaje") -> "longtrip"
            h("eres listo", "eres inteligente", "eres tonto o que", "sabes mucho", "lo sabes todo") -> "smart"
            // Temas de charla nuevos (1.0.65), todos sin Internet.
            h("cuentame una historia", "cuentame un cuento", "cuentame una batallita", "cuentame una anecdota",
                "una historia", "un cuento", "una batallita", "una anecdota", "cuentame historias") -> "story"
            h("juguemos", "jugamos a algo", "vamos a jugar", "quiero jugar", "podemos jugar", "un juego", "jugamos",
                "veo veo", "piedra papel tijera", "echamos una partida") -> "games"
            h("un trabalenguas", "trabalenguas", "dime un trabalenguas") -> "tonguetwister"
            h("feliz navidad", "felices fiestas", "feliz ano", "feliz ano nuevo", "feliz anno", "felices pascuas",
                "feliz cumpleanos", "es mi cumpleanos", "hoy es mi cumpleanos") -> "holiday"
            h("recomiendame musica", "que musica me pongo", "que pongo de musica", "aconsejame musica", "que escucho",
                "que cancion pongo", "que musica pongo", "recomiendame una cancion") -> "musictalk"
            h("tu estacion favorita", "que estacion te gusta", "que estacion prefieres", "te gusta el verano",
                "te gusta el invierno", "te gusta el otono", "te gusta la primavera", "estacion del ano favorita") -> "season"
            h("te repites", "siempre dices lo mismo", "eres muy repetitivo", "siempre la misma frase", "ya me lo has dicho", "eres monotono") -> "boringrobot"
            h("donde estamos", "donde nos encontramos", "en que punto estamos") -> "whereweare"
            h("adivinanza", "acertijo", "adivina adivinanza") -> "riddle"
            h("refran", "refranes", "dicho popular", "frase celebre", "una cita", "una frase bonita", "frase motivadora", "frase del dia") -> "saying"
            h("preguntame algo", "hazme una pregunta", "pregunta algo", "preguntame lo que quieras", "preguntame tu") -> "question"
            h("que tal tu dia", "como ha ido tu dia", "que tal el dia", "que tal te ha ido", "como te ha ido el dia", "que has hecho hoy") -> "day"
            h("que haces", "en que piensas", "que estas haciendo", "que andas haciendo") -> "whatdoing"
            h("tienes sentimientos", "tienes emociones", "eres feliz", "te gusta tu trabajo", "estas contento", "estas contenta", "estas feliz", "sientes algo", "te enfadas") -> "feelings"
            h("estas vivo", "estas viva", "eres humano", "eres una persona", "eres real", "eres una maquina", "eres un robot", "tienes conciencia", "eres de verdad") -> "alive"
            h("quien te ha hecho", "quien te hizo", "quien te creo", "quien te ha creado", "quien te programo", "quien te ha programado", "tu creador", "tu jefe", "quien es tu padre") -> "creator"
            h("donde vives", "donde estas", "de donde eres") -> "where"
            h("duermes", "cuando descansas", "no te cansas", "tienes sueno") -> "sleep"
            h("favorit", "que te gusta", "que musica te gusta", "te gusta la musica", "que te gusta hacer") -> "favorite"
            h("te gusta", "te parece", "opinas") && h("coche", "bmw", "serie tres") -> "car"
            h("conduzco bien", "que tal conduzco", "como conduzco", "conduzco mal", "soy buen conductor", "soy buena conductora", "conduzco de lujo") -> "driving"
            h("que opinas de mi", "que piensas de mi", "te caigo bien", "como soy", "te gusto") -> "opinion"
            h("mi amigo", "mi amiga", "somos amigos", "eres mi colega") -> "friend"
            h("me siento solo", "me siento sola", "estoy solo", "estoy sola", "voy solo", "voy sola") -> "lonely"
            h("consejo", "aconsejame") -> "advice"
            h("animame", "motivame", "dime algo bonito", "algo bonito", "un piropo", "echame un piropo", "dime algo bueno") -> "cheer"
            h("triste", "de bajon", "mal dia", "dia horrible", "dia malo", "dia de perros", "estoy fatal", "estoy mal", "deprimid", "desanimad", "estoy regular") -> "sad"
            h("estresad", "agobiad", "nervios", "llego tarde", "voy tarde", "tengo prisa", "voy con prisa") -> "stressed"
            h("enfadad", "cabread", "mosquead", "estoy harto", "estoy harta", "que rabia", "me tienen frito") -> "angry"
            h("atasco", "trafico", "caravana", "retencion", "no se mueve nadie") -> "traffic"
            h("contento", "contenta", "feliz", "alegre", "buen dia", "dia estupendo", "que buen dia", "dia genial", "que bien") -> "happy"
            h("que malo", "vaya chiste", "no tiene gracia", "malisimo", "que chiste mas malo", "no me hace gracia", "vaya tela", "que malos son") -> "badjoke"
            words.any { it.startsWith("jaja") || it.startsWith("jeje") } || h("ja ja", "que gracioso", "que graciosa", "que gracia", "muy bueno", "me parto", "me meo", "buenisimo", "que risa") -> "laugh"
            h("perdona", "perdon", "lo siento", "disculpa", "disculpame") -> "sorry"
            h("buenas noches") && words.size <= 3 -> "hello"

            t in setOf("hola", "buenas", "buenos dias", "buenas tardes", "buenas noches", "hey", "hola hola") -> "hello"
            h("que tal", "como estas", "como te va", "como andas", "como te encuentras") -> "howareyou"
            h("quien eres", "como te llamas", "que eres", "presentate") -> "whoareyou"
            h("cuantos anos tienes", "que edad tienes", "cuando naciste") -> "age"
            h("te quiero", "te amo", "me gustas", "te adoro") -> "love"
            h("tonto", "idiota", "inutil", "estupido", "torpe", "imbecil", "eres malo") -> "insult"
            h("eres genial", "eres el mejor", "buen trabajo", "bien hecho", "que listo", "eres muy listo", "me encantas") -> "praise"
            t in setOf("bien", "muy bien", "todo bien", "genial", "perfecto", "estupendo", "fenomenal", "bien gracias", "voy bien", "todo perfecto", "de maravilla") -> "fine"
            h("aburrido", "me aburro", "aburrida") -> "bored"
            h("cansado", "cansada", "sueno", "fatiga", "agotado", "agotada") -> "tired"
            h("sentido de la vida") -> "life"
            h("cantame", "canta algo", "canta una", "cantas") -> "sing"
            h("hambre") -> "hungry"
            h("curiosidad", "dato curioso", "datos curiosos", "sabias que", "algo interesante", "sorprendeme", "algo que no sepa") ||
                t in setOf("cuentame algo", "dime algo", "cuentame una cosa", "dime una cosa") -> "fact"
            else -> null
        }
    }

    private val UNITS = listOf("cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve")
    private val TEENS = listOf("diez", "once", "doce", "trece", "catorce", "quince", "dieciseis", "diecisiete", "dieciocho", "diecinueve")
    private val TENS = mapOf("veinte" to 20, "treinta" to 30, "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60, "setenta" to 70, "ochenta" to 80, "noventa" to 90)

    /**
     * Primer número de 0 a 100 en [text], en cifras («60») o en palabras, como lo escribe Vosk
     * («setenta y cinco», «veinticinco», «cien»). null si no hay.
     */
    fun number(text: String): Int? {
        val w = normalize(text).split(' ').filter { it.isNotEmpty() }.map { if (it == "un") "uno" else it }
        for (i in w.indices) {
            val word = w[i]
            word.toIntOrNull()?.let { return it }
            if (word == "cien" || word == "ciento") return 100
            UNITS.indexOf(word).takeIf { it >= 0 }?.let { return it }
            TEENS.indexOf(word).takeIf { it >= 0 }?.let { return 10 + it }
            if (word.startsWith("veinti")) UNITS.indexOf(word.removePrefix("veinti")).takeIf { it > 0 }?.let { return 20 + it }
            TENS[word]?.let { tens ->
                val unit = if (w.getOrNull(i + 1) == "y") UNITS.indexOf(w.getOrNull(i + 2) ?: "") else -1
                return tens + unit.coerceAtLeast(0)
            }
        }
        return null
    }
}
