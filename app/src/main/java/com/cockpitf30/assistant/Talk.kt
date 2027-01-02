package com.cockpitf30.assistant

/**
 * 1.0.115: la conversación de verdad (pregunta del copiloto → lo que contestas → réplica). Lo puro, con tests:
 * qué es una pregunta, qué es una respuesta y no una orden, y lo que dice mientras piensa o si no hay conexión.
 */
internal object Talk {
    /**
     * ¿[text] espera respuesta? Vale la pregunta aunque lleve una coletilla detrás («¿Cuál fue tu primer coche?
     * Los primeros nunca se olvidan»). No las que se contesta él («¿Sabes qué me gusta? Que…», «¿verdad?»).
     */
    fun asks(text: String): Boolean {
        val end = text.lastIndexOf('?')
        if (end < 0) return false
        val after = text.substring(end + 1).trim()
        if (after.isNotEmpty() && Regex("(?i)\\b(?:verdad|eh|no)\\?$").containsMatchIn(text.substring(0, end + 1))) return false
        return !Regex("(?i)^que\\b").containsMatchIn(after)
    }

    /** Palabras con las que empieza una orden de verdad (frase normalizada). */
    private val ORDER = Regex(
        "^(?:(?:oye|pues|vale|venga|bueno|no|mejor|por favor|athoox|atox|y|ahora) )*" +
            "(?:llevame|llevanos|navega|vamos a|pon|ponme|ponnos|ponle|quita|sube|subelo|baja|bajalo|abre|cierra|busca|buscame|buscanos|llama|llamame|dime|dinos|" +
            "cuenta|cuentame|cuentanos|hablame|explicame|ensename|muestra|muestrame|activa|desactiva|repite|repitelo|para|calla|callate|cancela|apaga|enciende|" +
            "cambia|cambiame|sigue|continua|pausa|salta|pregunta|preguntame|desconecta|ajusta|deja|dejame|confirma|haz|hazme|reproduce|me acompana|me acompanan|" +
            "tambien viene|se baja|se bajan|necesito|tengo que)\\b",
    )

    /** ¿[t] (normalizado) empieza como una orden? */
    fun isOrder(t: String) = ORDER.containsMatchIn(t)

    /**
     * Se ha hecho una pregunta de charla y [t] (normalizado) se ha entendido como [c]: ¿es la respuesta? Antes «no»
     * cerraba la conversación, «mi primer coche fue un Clio» abría el iDrive y «me gustaría ir a Japón» ponía la ruta.
     */
    fun isAnswer(t: String, c: Command): Boolean {
        if (t.isBlank() || VoiceCommands.isRealQuestion(t) || ORDER.containsMatchIn(t) || VoiceCommands.setsDestination(t)) return false
        return when (c) {
            Command.Yes, Command.No, Command.Another, Command.GoThere, Command.Music, is Command.RadioPlay,
            is Command.Navigate, is Command.Stays, is Command.WeatherDay, is Command.WeatherAt, is Command.InfoAbout, is Command.Call -> true
            // «no», «nada», «nunca»; «no me interesa» o «para» siguen siendo mandarla callar.
            Command.Cancel -> Regex("^(?:pues )?(?:no|nada|nunca|ninguno|ninguna)\\b").containsMatchIn(t) && VoiceCommands.stopKinds(t).isEmpty()
            Command.Thanks -> t.split(' ').size >= 3
            is Command.Open -> VoiceCommands.quick(t) == null
            is Command.Info -> c.topic == InfoTopic.WEATHER
            else -> false
        }
    }

    private val SOUND = Regex("^(?:e+h*|e+m+|u+h*m*|m+h*m*|h+[aeu]?m+|a+h+|o+h+|b?uf+|pf+)$")
    private val NODS = setOf("aja", "ya", "vale", "ok", "si", "claro", "bueno", "pues", "a", "ver")

    /**
     * «Umm», «eh…»: alguien pensando en alto (o un ruido), no una frase. En plena charla contaba como otra frase tuya: tiraba la
     * respuesta que ya venía y volvía a preguntar. Mientras piensa ([thinking]) tampoco dicen nada «ajá», «vale» o «a ver».
     */
    fun isHesitation(text: String, thinking: Boolean): Boolean {
        val t = VoiceCommands.normalize(text)
        if (t.isBlank() || VoiceCommands.isStopWord(t) || VoiceCommands.stopKinds(t).isNotEmpty()) return false
        return t.split(' ').all { SOUND.matches(it) || thinking && it in NODS }
    }

    /** Dos frases seguidas, como una sola («Fui a Roma» + «y a Florencia» → «Fui a Roma, y a Florencia»). */
    fun join(before: String?, now: String): String {
        val b = before?.trim().orEmpty()
        val n = now.trim()
        if (b.isEmpty()) return n
        if (n.isEmpty()) return b
        val sep = if (b.last() in ".!?…,;:") " " else if (n.first().isLowerCase() || Regex("^(?i)(y|o|pero|bueno|pues|que|aunque|porque)\\b").containsMatchIn(n)) ", " else ". "
        return b + sep + if (sep == ", ") n.replaceFirstChar { it.lowercase() } else n
    }

    /** Mientras Gemini piensa, para que se note que te ha oído. Sin palabras que la corten («espera», «para»…). */
    val THINKING = listOf(
        "Mmm, déjame pensar.", "Mmm…", "Buena respuesta, dame un segundo.", "Ajá, déjame pensarlo.", "Uy, esto merece pensarlo.",
        "Anotado. Le doy una vuelta.", "Vale, pienso.", "Dame un segundo.",
    )

    /** Te ha oído, pero no hay con qué contestar: se dice, en vez de una frase al azar que no venía a cuento. */
    val NO_ANSWER = listOf(
        "Te he oído, pero me he quedado sin cobertura en la mejor parte. Lo retomamos luego.",
        "Te he oído. La réplica brillante se ha perdido por el camino, culpa de la conexión.",
        "Tenía una buena respuesta, pero la conexión no la ha dejado llegar. Luego seguimos.",
        "Te he oído perfectamente. Lo que falla es mi conexión, no tu conversación.",
        "Ahora mismo no me llega la inspiración: la tengo en Internet. Lo dejamos pendiente.",
        "Me lo guardo y te contesto mejor cuando tenga conexión.",
    )

    /** Se te oyó hablar, pero no se entendió nada. */
    val AGAIN = listOf(
        "No te he pillado bien. ¿Me lo repites?", "Se me ha escapado. ¿Cómo era?", "Con el ruido no te he entendido. ¿Otra vez?",
        "Eso último no lo he cogido. ¿Me lo dices de nuevo?",
    )

    /** De qué hablar: se le da un tema a Gemini para que no divague. */
    val TOPICS = listOf(
        "música para el viaje", "comida y restaurantes de carretera", "viajes pendientes", "recuerdos de la infancia", "películas o series",
        "coches de toda la vida", "planes para el fin de semana", "manías al volante", "pueblos con encanto", "aficiones",
        "el trabajo y cómo ha ido el día", "animales", "deporte", "cocina de casa", "libros", "vacaciones de verano", "amigos",
        "tecnología de antes", "lo que se ve por la ventanilla", "refranes y dichos",
    )

    /**
     * 1.0.117: la seguridad manda. Un aviso importante (radar, peligro en ruta) corta lo que estaba diciendo
     * (turismo, charla, una pregunta, el juego), entra con [CUT_IN] y luego lo retoma con su frase. Sin «un
     * momento», «espera» ni «sigue»: son órdenes, y si el micro oye su eco se pararía sola.
     */
    enum class Resume { TOURISM, FOOD, CHAT, QUESTION, QUIZ, OTHER }

    val CUT_IN = listOf("Un segundo…", "Perdona que te corte…", "Te interrumpo…", "Ojo, un aviso…", "Interrumpo un instante…")

    private val RESUME_LINES = mapOf(
        Resume.TOURISM to listOf("Retomo la información turística.", "Vuelta a lo turístico.", "Sigo con el sitio de antes.", "Lo turístico, por donde iba."),
        Resume.FOOD to listOf("Sigo con lo de comer.", "Retomo lo del restaurante."),
        Resume.CHAT to listOf("Sigo con lo que hablábamos.", "Retomo la charla.", "Como te decía."),
        Resume.QUESTION to listOf("Retomo mi pregunta:", "Te lo pregunto otra vez:", "Lo que te preguntaba:"),
        Resume.QUIZ to listOf("Seguimos con el juego.", "De vuelta al juego."),
        Resume.OTHER to listOf("Sigo con lo que te decía.", "Como te iba diciendo."),
    )

    fun resumeLine(kind: Resume, pick: (List<String>) -> String? = { it.randomOrNull() }): String =
        RESUME_LINES.getValue(kind).let { pick(it) ?: it.first() }

    val allResumeLines: List<String> get() = RESUME_LINES.values.flatten()

    /**
     * De qué iba lo cortado: el juego; la ventanita de turismo o comida (o la de «Charla») que acompaña a lo que
     * dice; una pregunta; o lo demás.
     */
    fun resumeKind(quiz: Boolean, popupLabel: String?, popupCategory: String?, question: Boolean): Resume = when {
        quiz -> Resume.QUIZ
        question -> Resume.QUESTION
        popupLabel == "Charla" -> Resume.CHAT
        popupCategory == "TOURISM" -> Resume.TOURISM
        popupCategory == "FOOD" -> Resume.FOOD
        else -> Resume.OTHER
    }

    /** La última pregunta de [text] («¿Cuál fue tu primer coche?»), para volver a hacerla tras un aviso. */
    fun lastQuestion(text: String): String? {
        val end = text.lastIndexOf('?')
        if (end < 0) return null
        val start = text.lastIndexOf('¿', end).takeIf { it >= 0 }
            ?: (text.lastIndexOfAny(charArrayOf('.', '!', '…'), end) + 1)
        return text.substring(start, end + 1).trim().takeIf { it.length > 3 }
    }
}

/**
 * Aviso de que la voz ha cambiado. La buena (Google, con Internet) falla a veces y seguía con la de la radio sin
 * decir nada: ahora lo cuenta, le echa la culpa a Google, y avisa también cuando la recupera.
 */
internal class VoiceWatch {
    /** Ya se ha hablado con la voz buena (al arrancar sin datos no se avisa de nada). */
    private var heardGood = false
    private var told = false
    private var toldAt = -QUIET_MS

    fun goodSpoken() { heardGood = true }

    /**
     * Antes de hablar: la frase que va delante, o null. [wanted]: la voz buena está activada; [good]: esta frase irá
     * con ella; [capped]: se ha llegado al tope mensual de Ajustes (no es culpa de Google y no vuelve hoy).
     */
    fun notice(wanted: Boolean, good: Boolean, capped: Boolean, now: Long, pick: (List<String>) -> String = { it.random() }): String? {
        if (!wanted) { heardGood = false; told = false; return null }
        if (!good && heardGood) {
            heardGood = false
            // Si va y viene, una vez cada cuarto de hora.
            if (now - toldAt < QUIET_MS) { told = false; return null }
            toldAt = now
            told = !capped
            return if (capped) CAPPED else listOf(pick(LOST), pick(FIXING), pick(MEANWHILE)).joinToString(" ")
        }
        if (good && told) { told = false; return pick(BACK) + " " + pick(BACK_TAIL) }
        return null
    }

    companion object {
        const val QUIET_MS = 15 * 60_000L
        const val CAPPED = "He llegado al tope mensual de mi voz buena, el que pusiste en Ajustes. Sigo con la de la radio."
        val LOST = listOf(
            "Vaya, Google me ha dejado sin voz.", "Google se ha quedado con mi voz.", "Atención: Google ha desconectado mi garganta.",
            "Houston, Google ha perdido mi voz.", "Me he quedado sin voz. Ha sido Google, yo no he tocado nada.",
            "Google está afónico y me lo ha pegado.", "Alguien en Google ha tropezado con mi cable.", "Mi voz buena no llega desde Google.",
        )
        val FIXING = listOf(
            "Recomponiendo circuitos de voz.", "Reiniciando cuerdas vocales digitales.", "Estoy soldando un par de cables.", "Ya he puesto una reclamación.",
            "Buscando mi voz por los servidores.", "Haciendo gárgaras de electrones.", "Circuitos de voz en reparación.",
        )
        val MEANWHILE = listOf(
            "Mientras tanto, te hablo así.", "Entretanto, uso la voz de repuesto.", "De momento tiro de la voz de emergencia.",
            "Hasta que vuelva, soy yo con otra voz.", "Sigo siendo yo, aunque no lo parezca.", "Esta es la de la radio. No me juzgues.", "Mientras, esto es lo que hay.",
        )
        val BACK = listOf(
            "Ya vuelvo a tener la voz de siempre.", "Circuitos de voz recompuestos.", "Google me ha devuelto la voz.", "He recuperado mi voz.",
            "Probando, probando. Sí, vuelvo a ser yo.", "Voz original restaurada.",
        )
        val BACK_TAIL = listOf("Qué alivio.", "Como si nada.", "Google no ha pedido perdón.", "Lo otro no ha pasado.", "Te lo había dicho: era Google.", "Seguimos.")
    }
}
