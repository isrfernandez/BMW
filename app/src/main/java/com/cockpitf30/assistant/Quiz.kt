package com.cockpitf30.assistant

import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.random.Random

/** Pregunta con tres respuestas; la primera de [options] es la buena (al hacerla se barajan). */
data class QuizItem(val q: String, val options: List<String>, val note: String? = null)

/** Partida en curso. [options] ya barajadas y [right] la posición de la buena. El jugador 0 es el conductor. */
data class QuizGame(
    val players: List<String>,
    val scores: List<Int>,
    val total: Int,
    /** Preguntas hechas, contando la que está en el aire. */
    val asked: Int,
    val question: String,
    val options: List<String>,
    val right: Int,
    val note: String?,
    val paused: Boolean = false,
    val over: Boolean = false,
    /** Resultado de la anterior, para la pantalla: true acierto, false fallo. */
    val lastOk: Boolean? = null,
    val lastText: String? = null,
    /** Aciertos y fallos en orden (la respuesta n es del jugador n % jugadores). */
    val log: List<Boolean> = emptyList(),
    /** Preguntas ya elegidas, en orden (la demo); vacío: al azar del banco. */
    val script: List<QuizItem> = emptyList(),
) {
    fun answersOf(player: Int) = log.filterIndexed { i, _ -> i % players.size == player }
    val turn get() = (asked - 1) % players.size
    val who get() = players[turn]
    val solo get() = players.size == 1
}

/**
 * 1.0.111: «vamos a jugar»: preguntas y respuestas con marcador entre el conductor y sus acompañantes (o
 * en solitario). Todo de viva voz: lee la pregunta y tres opciones, y se contesta «la dos» o la propia
 * respuesta. El acompañante también puede tocarla en pantalla. Sin Internet. Lógica pura (con tests): la
 * dice y la escucha [VoiceAssistant].
 */
object Quiz {
    const val PER_PLAYER = 5
    const val SOLO = 8

    val game = MutableStateFlow<QuizGame?>(null)
    /** La pantalla del juego está delante (entonces la burbuja del asistente sobra). */
    val onScreen = MutableStateFlow(false)
    /** Despedida al no querer otra partida. */
    val BYE = listOf("Vale, lo dejamos aquí. Buena partida.", "Entendido. Guardo las preguntas para otro rato.", "Hecho. La revancha queda pendiente.")
    private val ITEMS: List<QuizItem> by lazy { QuizBank.ITEMS + QuizBankMore.ITEMS }
    val size get() = ITEMS.size
    /** Hay una pregunta en el aire. */
    val playing: Boolean get() = game.value?.let { !it.paused && !it.over } == true

    private val NUM = listOf("uno", "dos", "tres")
    private fun pick(l: List<String>, r: Random) = Personality.recent.choose(l, r) ?: l.first()

    fun start(players: List<String>, random: Random = Random.Default): Pair<QuizGame, String> {
        val n = players.size
        val g = next(QuizGame(players, List(n) { 0 }, if (n == 1) SOLO else PER_PLAYER * n, 0, "", emptyList(), 0, null), random)
        val intro = if (n == 1) "Vamos a jugar. Ocho preguntas, tres opciones cada una. Contesta uno, dos o tres."
            else "Empieza el juego: ${Passengers.joined(players)}. Cinco preguntas por cabeza. Contestad uno, dos o tres, cada cual en su turno."
        return g to "$intro ${ask(g)}"
    }

    /** Dos preguntas cortas y con sorpresa para la demo. */
    private val DEMO = listOf(
        QuizItem("¿Cuál es el animal más rápido del mundo?", listOf("El halcón peregrino", "El guepardo", "El galgo"), "En picado pasa de trescientos por hora."),
        QuizItem("¿De qué color es la caja negra de un avión?", listOf("Naranja", "Negra", "Gris"), "Así se encuentra mejor."),
    )

    /**
     * Demo (1.0.128): la última ronda de una partida reñida, 2 a 3. Con una sola pregunta por cabeza el
     * marcador y el gráfico final salían vacíos; así hay emoción, racha y logro en medio minuto.
     */
    fun demoFinal(driver: String, guest: String, random: Random = Random.Default): Pair<QuizGame, String> {
        val log = listOf(true, false, false, true, true, true, false, true) // conductor, invitada, conductor…
        val g = next(QuizGame(listOf(driver, guest), listOf(2, 3), PER_PLAYER * 2, log.size, "", emptyList(), 0, null, log = log, script = DEMO), random)
        return g to "¡Última ronda! $guest gana tres a dos. ${ask(g)}"
    }

    private fun next(g: QuizGame, random: Random): QuizGame {
        val item = g.script.firstOrNull() ?: Personality.recent.choose(ITEMS.map { it.q }, random)!!.let { q -> ITEMS.first { it.q == q } }
        val mixed = item.options.shuffled(random)
        return g.copy(asked = g.asked + 1, question = item.q, options = mixed, right = mixed.indexOf(item.options[0]), note = item.note, script = g.script.drop(1))
    }

    /** La pregunta con sus opciones, para leerla. */
    fun ask(g: QuizGame): String =
        (if (g.solo) "" else "${g.who}, te toca. ") + g.question + " " + g.options.mapIndexed { i, o -> "${NUM[i].replaceFirstChar { it.uppercase() }}, $o." }.joinToString(" ")

    private val GOOD = listOf("¡Correcto!", "¡Eso es!", "¡Muy bien!", "¡Bingo!", "Exacto.", "Punto conseguido.", "¡Clavado!")
    private val BAD = listOf("No.", "Casi, pero no.", "Esta vez no.", "Lástima.", "Uy, no.")

    /** Respuesta [choice] (0..2; null = «no lo sé»): lo que se dice, con la siguiente pregunta o el final. */
    fun answer(g: QuizGame, choice: Int?, random: Random = Random.Default): Pair<QuizGame, String> {
        val ok = choice == g.right
        val scores = if (ok) g.scores.mapIndexed { i, s -> if (i == g.turn) s + 1 else s } else g.scores
        val good = "la ${NUM[g.right]}, ${g.options[g.right]}"
        val result = (if (ok) pick(GOOD, random) else (if (choice == null) "Era $good." else "${pick(BAD, random)} Era $good.")) + (g.note?.let { " $it" } ?: "")
        val done = g.copy(scores = scores, log = g.log + ok, lastOk = ok, lastText = if (ok) "${g.who}: ¡correcto!" else "Era ${g.options[g.right]}")
        if (g.asked >= g.total) return done.copy(over = true) to "$result ${finalText(done)}"
        // El marcador, solo al acabar cada ronda: en cada pregunta cansaba.
        val round = !g.solo && g.asked % g.players.size == 0
        val n = next(done, random)
        return n to "$result ${if (round) score(done) + " " else ""}${ask(n)}"
    }

    fun score(g: QuizGame): String {
        if (g.solo) return "Llevas ${points(g.scores[0])}."
        if (g.scores.all { it == g.scores[0] }) return if (g.scores[0] == 0) "De momento, nadie ha puntuado." else "Empate a ${g.scores[0]}."
        return g.players.indices.sortedByDescending { g.scores[it] }.joinToString(", ") { "${g.players[it]}, ${g.scores[it]}" } + "."
    }

    private fun points(n: Int) = if (n == 1) "un punto" else "$n puntos"

    fun finalText(g: QuizGame): String {
        val best = g.scores.max()
        val won = " Logro: ${award(g).title.replaceFirstChar { it.lowercase() }}."
        if (g.solo) return "Se acabó: $best de ${g.total}.$won " + when {
            best >= g.total - 1 -> "Impresionante."
            best * 2 >= g.total -> "Nada mal."
            else -> "Yo no se lo cuento a nadie."
        } + " ¿Otra partida?"
        val win = g.players.filterIndexed { i, _ -> g.scores[i] == best }
        val head = when {
            best == 0 -> "Se acabó, y nadie ha puntuado. Histórico."
            win.size > 1 -> "Se acabó. Empate entre ${Passengers.joined(win)}, con ${points(best)}."
            else -> "Se acabó. Gana ${win[0]}, con ${points(best)}. ${score(g)}$won"
        }
        return "$head ¿Otra partida?"
    }

    /** Logro de la partida: [title] y por qué. [gold]: hay alguien a quien celebrar (medalla de oro y confeti). */
    class Award(val title: String, val headline: String, val why: String, val gold: Boolean)

    fun award(g: QuizGame): Award {
        val per = g.total / g.players.size
        val best = g.scores.max()
        val win = g.players.indices.filter { g.scores[it] == best }
        val w = win.first()
        val mine = g.answersOf(w)
        val streak = mine.fold(0 to 0) { (cur, top), ok -> (if (ok) cur + 1 else 0).let { it to maxOf(top, it) } }.second
        if (g.solo) return when {
            best == g.total -> Award("Pleno", "$best de ${g.total}", "Ni un fallo. Histórico.", true)
            best >= 6 -> Award("Cerebro a bordo", "$best de ${g.total}", "Mejor racha: $streak seguidas", true)
            best >= 4 -> Award("Buen nivel", "$best de ${g.total}", "Más de la mitad del camino", false)
            else -> Award("Espíritu deportivo", "$best de ${g.total}", "Lo importante es el viaje", false)
        }
        if (best == 0) return Award("Carretera cortada", "Nadie ha puntuado", "Esto pide revancha", false)
        if (win.size > 1) return Award("Empate técnico", joinedNames(g, win), "Con ${points(best)} cada cual", true)
        val second = g.scores.filterIndexed { i, _ -> i != w }.max()
        // A mitad de partida, ¿iba por detrás?
        val half = per / 2
        val behind = g.players.indices.any { i -> i != w && g.answersOf(i).take(half).count { it } > mine.take(half).count { it } }
        val name = g.players[w]
        return when {
            best == per -> Award("Pleno", name, "No ha fallado ni una", true)
            behind -> Award("Remontada", name, "Iba por detrás y ha acabado ganando", true)
            best - second >= 3 -> Award("Paliza", name, "$best a $second. Sin discusión", true)
            streak >= 3 -> Award("Racha imparable", name, "$streak aciertos seguidos", true)
            best - second == 1 -> Award("Por los pelos", name, "Un solo punto de diferencia", true)
            else -> Award("Medalla de oro", name, "Con ${points(best)}", true)
        }
    }
    private fun joinedNames(g: QuizGame, who: List<Int>) = Passengers.joined(who.map { g.players[it] })

    // ---------------------------------------------------------------- entender la respuesta

    private val INDEX = listOf(
        setOf("uno", "una", "1", "primero", "primera", "a"), setOf("dos", "2", "segundo", "segunda", "b", "be"), setOf("tres", "3", "tercero", "tercera", "c", "ce"),
    )
    private val SMALL = setOf("los", "las", "una", "uno", "unos", "unas", "del", "que", "por", "con", "san", "the", "de", "la", "el", "en", "al", "un", "lo", "da")

    private val FILLER = setOf("la", "el", "opcion", "letra", "numero", "respuesta", "creo", "diria", "que", "es", "por", "favor", "pues", "yo")

    private fun words(t: String) = VoiceCommands.normalize(t).split(' ').filter { it.isNotBlank() }

    /** Qué opción es [heard] («la dos», «Canberra», «creo que los romanos»); null si no se sabe. */
    fun match(options: List<String>, heard: String): Int? {
        val h = words(heard)
        if (h.isEmpty()) return null
        // Opciones que son números («206», «ocho»): se compara el número, dicho o escrito.
        if (options.all { it.toIntOrNull() != null || (' ' !in it && VoiceCommands.number(it) != null) }) {
            val nums = options.map { it.toIntOrNull() ?: VoiceCommands.number(it) }
            val said = h.firstNotNullOfOrNull { it.toIntOrNull() } ?: VoiceCommands.number(heard)
            nums.indexOf(said).takeIf { it >= 0 && said != null }?.let { return it }
        } else {
            // «La segunda» a secas es la opción dos, aunque otra diga «ocho segundos».
            val bare = h.filter { it !in FILLER }
            if (bare.size == 1) INDEX.indexOfFirst { bare[0] in it }.takeIf { it >= 0 }?.let { return it }
            // Por el texto: cuántas palabras de cada opción se han dicho (por la raíz, que Google puede variar).
            val hits = options.map { o ->
                val w = words(o).filter { it.length >= 2 && it !in SMALL }
                if (w.isEmpty()) 0f else w.count { x -> h.any { it == x || (x.length >= 5 && it.length >= 5 && it.take(5) == x.take(5)) } } / w.size.toFloat()
            }
            val best = hits.max()
            if (best > 0f && hits.count { it == best } == 1) return hits.indexOf(best)
        }
        // Por el número de la opción. «A» suelta solo si es toda la respuesta («la a»): es también preposición.
        val short = h.size <= 2 || "opcion" in h || "letra" in h
        val idx = INDEX.indices.filter { i -> h.any { it in INDEX[i] && (it.length > 1 || it[0].isDigit() || short) && !(it == "una" && !short) } }
        return idx.singleOrNull()
    }
}
