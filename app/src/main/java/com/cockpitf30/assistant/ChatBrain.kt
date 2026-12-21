package com.cockpitf30.assistant

import java.time.LocalTime

/**
 * 1.0.105: la charla con Gemini. Lo que no es una orden ni una pregunta para buscar («estoy cansado
 * de conducir», «¿qué te parece el tiempo que hace?», lo que contestas dentro de una conversación)
 * antes recibía una frase hecha que no seguía el hilo. Ahora se le pasa a Gemini con la personalidad
 * de Athoox y las últimas frases de la conversación, para que conteste como un copiloto de verdad.
 *
 * Aquí solo se decide qué va a la charla y se escribe la petición (puro, con tests); la llamada es
 * [WebAnswer.chat]. Sin clave, sin conexión o si tarda, se usa la frase hecha de siempre.
 */
object ChatBrain {
    /**
     * Charla con respuesta propia que se quedan como están: tienen su lógica (adivinanzas, chistes,
     * ofrecimientos con «¿te busco una gasolinera?») o son la personalidad fija de Athoox (las leyes).
     */
    private val KEEP_CANNED = setOf(
        "fact", "saying", "riddle", "question", "joke", "tired", "bored", "talkative", "chatty",
        "sad", "angry", "stressed", "traffic", "lonely", "happy", "aboutme", "story",
    )

    /** ¿Lo contesta Gemini? [words]: palabras de lo oído; [inFollowUp]: dentro de una conversación. */
    fun wants(c: Command, words: Int, inFollowUp: Boolean): Boolean = when (c) {
        is Command.Chat -> !c.key.startsWith("law.") && c.key !in KEEP_CANNED
        // Fuera de una conversación, lo corto y sin sentido sigue siendo «no te he entendido».
        is Command.Unknown -> if (inFollowUp) words >= 3 else words >= 4
        else -> false
    }

    /** Una frase de la conversación: lo que dijo el conductor (null si habló Athoox solo) y la respuesta. */
    data class Turn(val heard: String?, val reply: String)

    fun prompt(heard: String, history: List<Turn>, humor: Int, name: String?, now: LocalTime = LocalTime.now(), passengers: List<String> = emptyList(),
        /** Lo que Athoox acababa de preguntar, si esto es la respuesta. */ answering: String? = null, trip: String = ""): String {
        val sb = StringBuilder()
        sb.append("Eres Athoox, el copiloto de voz del coche del conductor (un BMW Serie 3). ")
        sb.append("Hablas en español de España, de tú, cercano y natural, como un buen copiloto con personalidad propia, al estilo de TARS en Interstellar. ")
        sb.append("Tu nivel de humor está al ${humor.coerceIn(0, 100)} por ciento: con 0 eres serio y escueto; con 100, bromista e irónico, sin pasarte nunca. ")
        sb.append("Lo que contestes se va a leer en voz alta mientras conduce: una o dos frases cortas, como mucho 35 palabras, sin listas, sin emojis, sin asteriscos y sin enlaces. ")
        sb.append("Sigue el hilo de la conversación y no repitas lo que ya has dicho. A veces, si encaja, termina con una pregunta corta para seguir charlando, pero no siempre. ")
        sb.append("No inventes datos del coche, del tráfico, de la ruta ni del tiempo; si te piden hacer algo que no puedes, dilo con naturalidad y sigue la charla. ")
        if (!name.isNullOrBlank()) sb.append("El conductor se llama $name; usa su nombre solo de vez en cuando. ")
        if (passengers.isNotEmpty()) sb.append(
            "En el coche también ${if (passengers.size > 1) "van" else "va"} ${Passengers.joined(passengers)} de acompañante: puede que quien te hable ahora no sea el conductor, " +
                "así que no des por hecho quién es ni su género, e incluye al acompañante en la charla cuando venga a cuento. ")
        sb.append(IMAGE_RULE)
        if (trip.isNotBlank()) sb.append("Contexto del viaje, por si viene a cuento: $trip. ")
        sb.append("Son las %02d:%02d.\n\n".format(now.hour, now.minute))
        if (!answering.isNullOrBlank()) sb.append(
            "Acabas de preguntar: «${answering.trim().takeLast(300)}». Lo último que dice el conductor es su respuesta a esa pregunta. " +
                "Reacciona a lo que ha contestado en concreto, nombrándolo, como quien está escuchando de verdad: opina, bromea o cuenta algo relacionado, y si da pie, repregunta sobre eso mismo. " +
                "Nada de frases comodín como «interesante» o «me lo apunto», y no cambies de tema. " +
                "Viene de un reconocedor de voz: si alguna palabra está mal transcrita, interpreta lo más lógico; si no se entiende, dilo y pregunta.\n\n")
        val recent = history.takeLast(MAX_TURNS)
        if (recent.isNotEmpty()) {
            sb.append("Conversación reciente:\n")
            for (t in recent) {
                t.heard?.takeIf { it.isNotBlank() }?.let { sb.append("Conductor: ").append(it.trim()).append('\n') }
                sb.append("Athoox: ").append(t.reply.trim().take(300)).append('\n')
            }
        }
        sb.append("Conductor: ").append(heard.trim()).append("\nAthoox:")
        return sb.toString()
    }

    /**
     * 1.0.112: una frase nueva del copiloto, para que las de siempre no cansen. [who]: el acompañante a quien
     * va, o null si es para el conductor. [avoid]: lo último que se ha dicho, para no repetir la idea.
     */
    fun copilotPrompt(who: String?, driver: String?, humor: Int, context: String, avoid: List<String>, topic: String? = null): String =
        "Eres Athoox, el copiloto de voz de un BMW Serie 3, al estilo de TARS en Interstellar. Hablas en español de España, de tú. Humor al ${humor.coerceIn(0, 100)} por ciento. " +
            "Rompe el silencio con UNA sola frase original, de como mucho 25 palabras, para decir en voz alta durante el viaje: una pregunta fácil de contestar o un comentario simpático. " +
            "Tiene que entenderse a la primera y tener sentido por sí sola: lenguaje de la calle, nada poético, ni absurdo, ni enrevesado. " +
            (topic?.let { "Tema: $it. " } ?: "") +
            (if (who != null) "Va dirigida a $who, que viaja de acompañante: empieza por su nombre y no des por hecho su género. " else "Va dirigida al conductor${driver?.takeIf { it.isNotBlank() }?.let { ", $it" } ?: ""}. ") +
            "No des datos ni cifras, no inventes nada del coche ni del viaje, nada de consejos de seguridad, sin emojis ni comillas. Contexto: $context." +
            (if (avoid.isEmpty()) "" else " No repitas estas ideas: " + avoid.joinToString(" / ") { it.take(90) } + ".") + " Frase:"

    /**
     * 1.0.116: con la respuesta, el artículo de la Wikipedia de lo que se habla, para enseñar su foto (como en
     * Turismo). Va entre llaves al principio: la limpieza del texto respeta las llaves y no se lee en voz alta.
     */
    private const val IMAGE_RULE =
        "Empieza siempre tu respuesta con el título exacto del artículo de la Wikipedia en español de la cosa concreta y conocida de la que se está hablando " +
            "(una ciudad, un país, un sitio, un modelo de coche, una película, una serie, un grupo o una canción famosa, un plato, un animal…) entre llaves dobles, " +
            "por ejemplo {{Renault Clio}} o {{Roma}}, y luego tu frase. Si no hay nada así, o es una persona que no es famosa, escribe {{}}. Lo de las llaves no se lee en voz alta. "

    /** «{{Renault Clio}} Ah, el Clio…» → («Ah, el Clio…», «Renault Clio»). Sin etiqueta o vacía, sin tema. */
    fun splitImage(text: String): Pair<String, String?> {
        val m = Regex("""\{\{([^{}]*)\}\}""").find(text)
        val topic = m?.groupValues?.get(1)?.trim()?.trim('«', '»', '"', '\'', ' ')?.takeIf { it.length in 2..80 && !it.equals("ninguno", true) && it != "-" }
        val rest = text.replace(Regex("""\{\{[^{}]*\}\}"""), " ").replace(Regex("""\s+"""), " ").trim()
        return rest to topic
    }

    /** Lo que devuelve Gemini a veces lleva el «Athoox:» delante o comillas: fuera. */
    fun tidy(text: String): String = text.trim()
        .removePrefix("Athoox:").trim()
        .trim('"', '«', '»', ' ')

    private const val MAX_TURNS = 6
}
