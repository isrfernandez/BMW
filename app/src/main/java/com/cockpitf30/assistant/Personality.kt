package com.cockpitf30.assistant

import java.time.LocalTime
import kotlin.random.Random

/**
 * Memoria de frases ya dichas, para no repetirse: de cada lista se eligen primero las que aún no se
 * han dicho nunca (como una bolsa de la que se saca sin devolver); cuando ya han salido todas, una
 * al azar del tercio que más tiempo lleva sin decirse, así nunca se oye la misma dos veces seguidas
 * y tampoco suenan siempre en el mismo orden.
 *
 * Recuerda cada frase por una huella corta (no el texto), para poder guardar miles en Ajustes
 * ([save]/[load]) y que tampoco se repita al reiniciar la app.
 */
class RecentLines(private val capacity: Int = 4000) {
    /** Huella de cada frase dicha → orden en que se dijo (más alto = más reciente). */
    private val used = LinkedHashMap<Int, Long>()
    private var seq = 0L

    fun choose(candidates: List<String>, random: Random = Random.Default): String? {
        val unique = candidates.distinct()
        if (unique.isEmpty()) return null
        val fresh = unique.filter { key(it) !in used }
        val pick = if (fresh.isNotEmpty()) fresh[random.nextInt(fresh.size)]
        else {
            val oldest = unique.sortedBy { used[key(it)] ?: 0L }
            val window = if (oldest.size <= 2) 1 else maxOf(1, oldest.size / 3)
            oldest[random.nextInt(window)]
        }
        mark(pick)
        return pick
    }

    fun mark(line: String) {
        val k = key(line)
        used.remove(k)
        used[k] = ++seq
        while (used.size > capacity) used.remove(used.keys.first())
    }

    fun contains(line: String) = key(line) in used

    /** Cuántas de [candidates] se han dicho ya (para Diagnóstico y pruebas). */
    fun usedCount(candidates: List<String>) = candidates.distinct().count { key(it) in used }

    fun save(): String = V2 + used.keys.joinToString(",") { it.toString(36) }

    fun load(saved: String?) {
        used.clear(); seq = 0
        if (saved.isNullOrBlank()) return
        val keys = if (saved.startsWith(V2)) saved.removePrefix(V2).split(',').mapNotNull { it.toIntOrNull(36) }
        else saved.split(OLD_SEP).filter { it.isNotBlank() }.map { key(it) } // formato antiguo: el texto entero
        keys.takeLast(capacity).forEach { used.remove(it); used[it] = ++seq }
    }

    fun clear() { used.clear(); seq = 0 }

    private fun key(line: String) = line.hashCode()

    private companion object {
        const val OLD_SEP = "\u0001"
        const val V2 = "v2:"
    }
}

/**
 * Carácter del asistente, al estilo del robot TARS: respuestas secas, con un nivel de humor
 * ajustable de 0 a 100 % («Hola Athos, humor al 60 por ciento»). Las frases están en [Lines].
 */
object Personality {
    const val DEFAULT_HUMOR = 75

    /** Frases dichas hace poco (compartido por todas las claves). */
    val recent = RecentLines()

    /** Nombre del conductor, si lo ha dicho («me llamo Israel»). */
    var userName: String? = null

    /** Probabilidad de que una respuesta lleve broma: 0 % nunca, 100 % siempre (75 % → ~2 de cada 3). */
    fun jokeChance(humor: Int): Double {
        val h = humor.coerceIn(0, 100) / 100.0
        return h * kotlin.math.sqrt(h)
    }

    /** Rellena {name}, {greet} y {humor}; null si la frase pide un nombre que no sabemos. */
    fun fill(line: String, humor: Int = DEFAULT_HUMOR, now: LocalTime = LocalTime.now()): String? {
        if ("{name}" in line && userName.isNullOrBlank()) return null
        return line.replace("{name}", userName.orEmpty())
            .replace("{greet}", greeting(now))
            .replace("{humor}", humor.toString())
    }

    fun greeting(now: LocalTime) = when (now.hour) {
        in 6..13 -> "Buenos días"
        in 14..20 -> "Buenas tardes"
        else -> "Buenas noches"
    }

    /** Una frase de [candidates] que no se haya dicho hace poco (ya rellenada). */
    fun choose(candidates: List<String>, humor: Int = DEFAULT_HUMOR, random: Random = Random.Default): String? {
        val usable = candidates.filter { "{name}" !in it || !userName.isNullOrBlank() }
        val raw = recent.choose(usable, random) ?: return null
        return fill(raw, humor)
    }

    /** Respuesta sin broma de [Lines.PLAIN] para [key] (o [key] tal cual si no existe). */
    fun line(key: String, random: Random = Random.Default): String =
        Lines.PLAIN[key]?.let { choose(it, random = random) } ?: key

    /** Frase de charla de [Lines.CHAT]; con poco humor, la versión «.serio» si la hay. */
    fun chat(key: String, humor: Int, random: Random = Random.Default): String {
        val list = (if (humor < 30) Lines.CHAT["$key.serio"] else null) ?: Lines.CHAT[key] ?: return key
        return choose(list, humor, random) ?: key
    }

    /** Un chiste que no se haya contado aún (o el que más tiempo lleva sin contarse); a veces con entradilla. */
    fun joke(random: Random = Random.Default): String {
        val j = choose(Lines.JOKES, random = random)!!
        return if (random.nextDouble() < INTRO_SHARE) "${line("joke.intro", random)} $j" else j
    }

    /** Una curiosidad que no se haya contado aún; a veces con entradilla. */
    fun fact(random: Random = Random.Default): String {
        val f = choose(Lines.FACTS, random = random)!!
        return if (random.nextDouble() < INTRO_SHARE) "${line("fact.intro", random)} $f" else f
    }

    /** Un refrán o frase célebre que no se haya dicho aún. */
    fun saying(random: Random = Random.Default): String = choose(LinesExtra.SAYINGS, random = random)!!

    /** Una adivinanza que no se haya puesto aún (se recuerda por su pregunta). */
    fun riddle(random: Random = Random.Default): Riddle {
        val q = recent.choose(LinesExtra.RIDDLES.map { it.question }, random)!!
        return LinesExtra.RIDDLES.first { it.question == q }
    }

    private const val INTRO_SHARE = 0.3

    /**
     * Con humor, añade a [plain] una broma de la clave [key] de [Lines.QUIPS] (más [extra]); a veces,
     * una genérica. Una broma que empiece por «=» sustituye a [plain] en vez de añadirse.
     */
    fun spice(plain: String, humor: Int, key: String?, vararg extra: String, random: Random = Random.Default): String {
        if (random.nextDouble() >= jokeChance(humor)) return plain
        val specific = (key?.let { Lines.QUIPS[it].orEmpty() + LinesPlus.QUIPS[it].orEmpty() }.orEmpty()) + extra
        val pool = if (key != null && (specific.isEmpty() || random.nextDouble() < GENERIC_SHARE)) specific + Lines.GENERIC else specific
        val q = choose(pool, humor, random) ?: return plain
        return if (q.startsWith("=")) q.drop(1) else "${plain.trimEnd('.')}. $q"
    }

    /**
     * Confirmación al estilo TARS antes de una orden: «Entendido, Capi», «Ahora mismo, Israel».
     * Con poco humor, sobria; con mucho, más variada. Sin nombre conocido, sin nombre. Sin punto
     * final: va seguida de la acción («…, pongo ajustes»). La broma (si toca) la pone [spice] aparte.
     */
    fun ack(humor: Int, name: String? = userName, random: Random = Random.Default): String {
        val pool = when {
            humor < 30 -> listOf("Entendido", "Hecho")
            humor < 80 -> listOf("Entendido", "Ahora mismo", "Hecho", "Recibido")
            else -> listOf("Entendido", "Ahora mismo", "Recibido", "A la orden", "Marchando", "Afirmativo")
        }
        val word = recent.choose(pool.map { "ack.$it" }, random)?.removePrefix("ack.") ?: pool.first()
        // 1.0.105: el nombre en cada confirmación sonaba a robot; ahora solo a veces.
        return if (name.isNullOrBlank() || random.nextDouble() >= NAME_SHARE) word else "$word, $name"
    }

    /**
     * «Entendido, Capi, abro los ajustes» a partir de la confirmación y de la respuesta normal. 1.0.105:
     * a veces sin confirmación, directamente «Abro los ajustes», como haría una persona.
     */
    fun acknowledged(reply: String, humor: Int, name: String? = userName, random: Random = Random.Default): String =
        if (random.nextDouble() < BARE_SHARE) reply else "${ack(humor, name, random)}, ${lowerFirst(reply)}"

    /** Parte de las confirmaciones que llevan el nombre del conductor. */
    const val NAME_SHARE = 0.35
    /** Parte de las órdenes que se confirman sin «Entendido» delante. */
    const val BARE_SHARE = 0.3

    /**
     * Un aviso dicho al conductor: «Capi, radar a 500 metros». Sin nombre, o si ya lo lleva
     * delante, tal cual.
     */
    fun addressed(text: String, name: String? = userName): String {
        if (name.isNullOrBlank() || text.isBlank() || text.startsWith(name, ignoreCase = true)) return text
        return "$name, ${lowerFirst(text)}"
    }

    /** Primera letra en minúscula, salvo siglas o nombres propios evidentes («iDrive», «BMW», «A-6»). */
    internal fun lowerFirst(t: String): String {
        val first = t.takeWhile { !it.isWhitespace() && it != ',' && it != '.' }
        val acronym = first.length > 1 && first.drop(1).any { it.isUpperCase() || it.isDigit() }
        return if (t.isEmpty() || acronym || !t[0].isUpperCase()) t else t[0].lowercaseChar() + t.substring(1)
    }

    /** Parte de las bromas que salen del montón genérico en vez del de cada tipo de respuesta. */
    private const val GENERIC_SHARE = 0.2

    fun humorReply(level: Int, random: Random = Random.Default): String = when {
        level <= 0 -> choose(listOf(
            "Humor al cero por ciento. Seré tan divertido como un manual de instrucciones.",
            "Humor al cero por ciento. A partir de ahora, solo datos.",
        ), random = random)!!
        level < 40 -> "Humor al $level por ciento. " + choose(listOf("Modo serio.", "Poca broma.", "Seré breve.", "Más datos y menos risas.", "Me pongo la corbata."), random = random)
        level < 90 -> "Humor al $level por ciento. " + choose(listOf("Confirmado.", "Ajustado.", "Me parece razonable.", "Equilibrio perfecto.", "Ni mucho ni poco."), random = random)
        else -> "Humor al $level por ciento. " + choose(listOf("Abróchate el cinturón.", "Tú lo has querido.", "Esto va a ser largo.", "Luego no te quejes.", "Que empiece el espectáculo."), random = random)
    }
}
