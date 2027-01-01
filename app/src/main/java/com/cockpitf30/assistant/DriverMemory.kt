package com.cockpitf30.assistant

/**
 * 1.0.137: lo que Athoox aprende de cada conductor («me gusta el flamenco», «mi hija se llama Ana»). Se guarda con
 * sus ajustes, como mucho [MAX] cosas, se le pasa a Gemini al charlar y se ve y se borra en Ajustes › Asistente.
 * Las frases van en primera persona, tal como las diría quien las cuenta. Lógica pura, con tests.
 */
object DriverMemory {
    const val MAX = 40
    private const val MAX_CHARS = 160

    data class Note(val at: Long, val text: String)

    fun load(saved: String?): List<Note> = saved.orEmpty().split('\n').mapNotNull { l ->
        val i = l.indexOf('|')
        val at = l.take(maxOf(i, 0)).toLongOrNull() ?: return@mapNotNull null
        l.substring(i + 1).takeIf { it.isNotBlank() }?.let { Note(at, it) }
    }

    fun save(notes: List<Note>): String? = notes.takeIf { it.isNotEmpty() }?.joinToString("\n") { "${it.at}|${it.text}" }

    fun tidy(text: String): String = text.replace(Regex("\\s+"), " ").trim().trim('.', ',', ' ', '«', '»', '"').take(MAX_CHARS)

    /** Palabras con contenido (sin «que», «me», «los»…), para comparar. */
    private fun keys(t: String) = VoiceCommands.normalize(t).split(' ').filter { it.length > 3 && it !in SKIP }.toSet()
    private val SKIP = setOf("para", "pero", "como", "cuando", "esta", "este", "esto", "sobre", "porque", "mucho", "mucha", "gusta", "gustan", "encanta", "encantan", "llama", "tengo", "todo", "todos")

    /** Añade [text]; si ya había algo casi igual (o lo contrario: «ya no me gusta…»), se queda lo último. */
    fun add(notes: List<Note>, text: String, now: Long): List<Note> {
        val t = tidy(text)
        if (t.length < 4) return notes
        val k = keys(t)
        fun same(n: Note): Boolean {
            val o = keys(n.text)
            if (k.isEmpty() || o.isEmpty()) return VoiceCommands.normalize(n.text) == VoiceCommands.normalize(t)
            return k == o || (minOf(k.size, o.size) >= 2 && (k intersect o).size >= 0.75 * maxOf(k.size, o.size))
        }
        return (notes.filterNot(::same) + Note(now, t)).takeLast(MAX)
    }

    /** Lo que habla de [about] («el flamenco»), para olvidarlo. */
    fun matching(notes: List<Note>, about: String): List<Note> {
        val k = keys(about)
        if (k.isEmpty()) return emptyList()
        return notes.filter { n -> keys(n.text).let { o -> k.all { w -> o.any { it == w || (w.length > 4 && it.startsWith(w.dropLast(1))) } } } }
    }

    /** Lo más nuevo que cabe en una frase hablada. */
    fun spoken(notes: List<Note>, n: Int = 5): String = notes.takeLast(n).reversed().joinToString("; ") { Personality.lowerFirst(it.text) }

    // ── Órdenes propias: «cuando diga modo viaje, pon la radio» ──────────

    data class Shortcut(val phrase: String, val order: String)

    fun loadShortcuts(saved: String?): List<Shortcut> = saved.orEmpty().split('\n').mapNotNull { l ->
        l.split('|').takeIf { it.size == 2 && it.all(String::isNotBlank) }?.let { Shortcut(it[0], it[1]) }
    }

    fun saveShortcuts(l: List<Shortcut>): String? = l.takeIf { it.isNotEmpty() }?.joinToString("\n") { "${it.phrase}|${it.order}" }

    /** La orden que corresponde a [text], o [text] si no es una frase enseñada. */
    fun expand(text: String, l: List<Shortcut>): String {
        val t = VoiceCommands.normalize(text)
        return l.firstOrNull { it.phrase == t }?.order ?: text
    }

    /**
     * «cuando diga modo viaje pon la radio» → («modo viaje», «pon la radio»). Google no pone la coma: se parte por la
     * primera orden de verdad. null si no hay ninguna o si la frase es de las que cortan o contestan («para», «sí»).
     */
    internal fun teach(text: String): Shortcut? {
        val m = Regex("(?i)^(?:oye,? |athoox,? )?(?:siempre que|cuando) (?:yo )?(?:te )?diga:? (.+)$").find(text.trim()) ?: return null
        val w = m.groupValues[1].replace('|', ' ').split(Regex("\\s+")).filter { it.isNotBlank() }
        for (i in 1 until w.size) {
            val order = w.drop(i).joinToString(" ")
            if (!Talk.isOrder(VoiceCommands.normalize(order))) continue
            val c = VoiceCommands.parse(order)
            if (c is Command.Unknown || c is Command.Chat || c is Command.Teach || c == Command.Cancel) continue
            val phrase = VoiceCommands.normalize(w.take(i).joinToString(" "))
            if (phrase.isBlank() || i > 6) return null
            return Shortcut(phrase, order).takeIf { VoiceCommands.parse(phrase) !in RESERVED }
        }
        return null
    }

    private val RESERVED = setOf(Command.Cancel, Command.No, Command.Yes, Command.Quiet, Command.Hush, Command.Unsilence, Command.Pause, Command.Another)
}

/**
 * 1.0.137: quién habla, para no mezclar lo que dicen los acompañantes con el conductor. Google no da el sonido de lo
 * que reconoce, así que no se puede saber por la voz: se sabe por el contexto. Sin acompañantes, el conductor. Con
 * ellos, quien se presente («soy Paco») o a quien Athoox le acabe de hablar; si no, no se sabe, y no se supone.
 */
internal class SpeakerTurn {
    /** [name] null y no [driver]: alguien del coche, sin saber quién. */
    data class Who(val name: String?, val driver: Boolean) {
        /** Cómo sale en la conversación que se le pasa a Gemini. */
        val label get() = if (driver) "Conductor" else name ?: UNKNOWN_LABEL
    }

    private var who: Who? = null
    private var at = 0L

    fun set(w: Who, now: Long) { who = w; at = now }
    fun clear() { who = null }

    /** La conversación sigue: vale otros [HOLD_MS]. */
    fun touch(now: Long) { if (who != null && now - at < HOLD_MS) at = now }

    fun current(passengers: List<String>, now: Long): Who = when {
        passengers.isEmpty() -> DRIVER
        else -> who?.takeIf { now - at < HOLD_MS && (it.driver || passengers.any { p -> same(p, it.name.orEmpty()) }) } ?: UNKNOWN
    }

    companion object {
        const val HOLD_MS = 2 * 60_000L
        const val UNKNOWN_LABEL = "Alguien del coche"
        val DRIVER = Who(null, true)
        val UNKNOWN = Who(null, false)

        private fun same(a: String, b: String): Boolean {
            val x = VoiceCommands.normalize(a); val y = VoiceCommands.normalize(b)
            return x.isNotEmpty() && (x == y || x.substringBefore(' ') == y || x == y.substringBefore(' '))
        }

        /** «Soy Paco, ¿cuánto falta?» → (Paco, «¿cuánto falta?»). Solo con los nombres que van en el coche. */
        fun introduced(text: String, driver: String?, passengers: List<String>): Pair<Who, String>? {
            if (passengers.isEmpty()) return null
            val m = Regex("(?i)^(?:hola,? |oye,? |ahora )*(?:yo )?(?:soy|habla|te habla|aquí|al habla|me llamo)(?: yo)?,? (.+)$").find(text.trim()) ?: return null
            val words = m.groupValues[1].split(Regex("\\s+"))
            for (n in minOf(3, words.size) downTo 1) {
                val name = words.take(n).joinToString(" ").trim(',', '.', ' ')
                val w = passengers.firstOrNull { VoiceCommands.normalize(it) == VoiceCommands.normalize(name) || (n == 1 && same(it, name)) }?.let { Who(it, false) }
                    ?: driver?.takeIf { it.isNotBlank() && (VoiceCommands.normalize(it) == VoiceCommands.normalize(name) || (n == 1 && same(it, name))) }?.let { DRIVER } ?: continue
                return w to words.drop(n).joinToString(" ").trim(',', '.', ' ')
            }
            return null
        }

        /** El nombre que se dice al contestar «¿de quién es?» («de Paco»), o null. */
        fun named(text: String, driver: String?, passengers: List<String>): Who? {
            val t = " " + VoiceCommands.normalize(text) + " "
            fun said(n: String) = VoiceCommands.normalize(n).let { it.isNotEmpty() && (" $it " in t || " ${it.substringBefore(' ')} " in t) }
            return passengers.firstOrNull(::said)?.let { Who(it, false) }
                ?: DRIVER.takeIf { driver?.let(::said) == true || " conductor " in t || " conductora " in t }
        }
    }
}
