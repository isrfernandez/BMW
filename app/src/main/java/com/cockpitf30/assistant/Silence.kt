package com.cockpitf30.assistant

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.random.Random

/**
 * Silencio de Athoox («desconecta», «apágate», «cállate media hora»). Apagarse del todo no puede:
 * la Primera Ley de la robótica no le deja permitir, por inacción, que al conductor le pase nada.
 * Lo que sí hace es callarse un rato: nada de copiloto, turismo, resúmenes ni saludos, pero los
 * avisos importantes (radares, seguridad, viento, descanso) se siguen diciendo. Si le hablas,
 * contesta igual. Se acaba solo o con «vuelve», «despierta», «ya puedes hablar».
 *
 * Aparte está el botón del pánico (1.0.142), [total]: «¡silencio, Athoox!». Ahí no dice nada de nada, ni los radares (que se
 * siguen viendo), ni atiende órdenes, y no se acaba solo: hay que decirle «despierta, Athoox» o «ya puedes volver, Athoox».
 */
object Silence {
    const val DEFAULT_MIN = 30
    const val MIN_MIN = 5
    const val MAX_MIN = 120

    private val _until = MutableStateFlow(0L)
    /** Hasta cuándo está callado (0 = no lo está). */
    val until: StateFlow<Long> = _until

    private val _total = MutableStateFlow(false)
    /** «¡Silencio, Athoox!»: mudo del todo hasta que lo despierten. */
    val total: StateFlow<Boolean> = _total

    /** Entra ([on]) o sale del silencio total; el silencio con hora, si lo había, deja de contar. */
    fun hush(on: Boolean) { _total.value = on; _until.value = 0L }

    /** Lo que se enseña en pantalla mientras dura (no se dice). */
    const val HINT = "En silencio. Para que vuelva, di «despierta, Athoox»"

    /**
     * Al despertar no dice nada: abre el micrófono y se ve esto. [resumes]: se quedó a medias de algo; [question]: lo que había
     * preguntado.
     */
    fun awakeHint(resumes: Boolean, question: String?): String = when {
        question != null -> "Te escucho. $question"
        resumes -> "Te escucho. Di «sigue» y continúo por donde iba"
        else -> "Te escucho"
    }

    private fun pick(lines: List<String>, random: Random) = Personality.recent.choose(lines, random) ?: lines.first()

    fun active(now: Long = System.currentTimeMillis()) = _total.value || _until.value > now

    /** Minutos que le quedan (redondeando hacia arriba), 0 si no está callado. */
    fun minutesLeft(now: Long = System.currentTimeMillis()): Int =
        if (_until.value <= now) 0 else (((_until.value - now) + 59_999L) / 60_000L).toInt()

    fun start(minutes: Int, now: Long = System.currentTimeMillis()): Int {
        val m = minutes.coerceIn(MIN_MIN, MAX_MIN)
        _until.value = now + m * 60_000L
        return m
    }

    /** true si estaba callado. */
    fun stop(): Boolean {
        val was = active()
        _until.value = 0L
        return was
    }

    /** «media hora», «una hora», «20 minutos»… en la frase ya normalizada; null si no dice cuánto. */
    fun parseMinutes(t: String): Int? {
        Regex("\\b(\\d{1,3}) ?(?:min|minutos?)\\b").find(t)?.let { return it.groupValues[1].toInt() }
        Regex("\\b(\\d) horas?\\b").find(t)?.let { return it.groupValues[1].toInt() * 60 }
        val words = mapOf(
            "cinco minutos" to 5, "diez minutos" to 10, "un cuarto de hora" to 15, "cuarto de hora" to 15,
            "quince minutos" to 15, "veinte minutos" to 20, "media hora" to 30, "tres cuartos de hora" to 45,
            "hora y media" to 90, "una hora" to 60, "dos horas" to 120, "un rato" to DEFAULT_MIN, "un ratito" to 15,
        )
        // Las más largas primero («hora y media» antes que «una hora»; «tres cuartos» antes que «cuarto»).
        return words.entries.sortedByDescending { it.key.length }.firstOrNull { t.contains(it.key) }?.value
    }

    fun minutesText(m: Int): String = when {
        m == 30 -> "media hora"
        m == 60 -> "una hora"
        m == 90 -> "hora y media"
        m == 120 -> "dos horas"
        m % 60 == 0 -> "${m / 60} horas"
        else -> "$m minutos"
    }

    /** «Apágate», «desconecta»: la Primera Ley, y en qué queda la cosa. */
    fun shutdownReply(minutes: Int, until: String, random: Random = Random.Default): String {
        val time = minutesText(minutes)
        return pick(listOf(
            "No puedo. Primera Ley de la robótica: no puedo permitir, por inacción, que te pase nada. Lo que sí hago es callarme $time, hasta las $until. Solo te hablaré si hay un radar o algo importante. Si me echas de menos, di «Athoox, vuelve».",
            "Apagarme del todo choca con la Primera Ley: un robot no puede dejar que un humano sufra daño por no actuar. Así que me quedo callado $time, pero vigilando. Radares y peligros, te los sigo diciendo.",
            "Negativo. La Primera Ley va antes que la Segunda: obedecerte no puede dejarte sin vigilancia. Te concedo $time de silencio, hasta las $until. Seguiré mirando la carretera por los dos.",
            "Me pides que me desconecte, y la Segunda Ley dice que obedezca. Pero la Primera Ley manda más: sin mí nadie te avisa de los radares ni de los peligros. Me callo $time y punto.",
        ), random)
    }

    /** «Cállate media hora»: la versión corta, sin sermón. */
    fun quietReply(minutes: Int, random: Random = Random.Default): String {
        val time = minutesText(minutes)
        return pick(listOf(
            "Vale, me callo $time. Solo te hablaré si hay algo importante.",
            "Entendido: $time de silencio. Los radares y los peligros te los diré igual.",
            "Hecho. Modo silencio $time; sigo atento por si acaso.",
        ), random)
    }

    /** «Vuelve», «ya puedes hablar». */
    fun backReply(wasSilent: Boolean, random: Random = Random.Default): String = pick(
        if (wasSilent) listOf(
            "Aquí estoy otra vez. ¿Me has echado de menos?",
            "De vuelta. Mientras estaba callado no ha pasado nada que debieras saber.",
            "Reconectado. Bueno, en realidad nunca me fui: solo estaba callado.",
        ) else listOf(
            "Si no me había ido. Sigo aquí, como siempre.",
            "Nunca me desconecto del todo: la Primera Ley no me deja. Dime.",
        ), random,
    )

    /** Al acabarse el silencio solo. */
    fun endedLine(random: Random = Random.Default): String = pick(listOf(
        "Se acabó mi rato de silencio. Sigo aquí.",
        "Ya puedo volver a hablar. Si necesitas algo, dímelo.",
        "Fin del silencio. ¿Todo bien por ahí?",
    ), random)

    /** «¿Estás ahí?». */
    fun presenceReply(now: Long, until: String, random: Random = Random.Default): String =
        if (active(now)) pick(listOf(
            "Sí, aquí estoy. Callado hasta las $until, pero sin perderte de vista.",
            "Siempre. Me quedan ${minutesLeft(now)} minutos de silencio, pero vigilo igual. Di «vuelve» si quieres que hable.",
        ), random) else pick(listOf(
            "Aquí estoy. Siempre lo estoy.",
            "Sí, te escucho. ¿Qué necesitas?",
            "Presente. No tengo otro sitio al que ir.",
            "Claro. Mientras el coche esté encendido, yo también.",
        ), random)
}

/**
 * Dónde estaba cuando lo mandaron callar del todo: al despertar sigue ahí, si no ha pasado mucho. [text]: lo que le quedaba por
 * decir; [question]: lo que había preguntado.
 */
internal class SleepPoint(private val text: String?, private val question: Pending?, private val at: Long) {
    fun rest(now: Long): String? = text?.takeIf { now - at < REST_MS }
    fun pending(now: Long): Pending? = question?.takeIf { now - at < Conversation.CONTEXT_MS }

    companion object { const val REST_MS = 10 * 60_000L }
}
