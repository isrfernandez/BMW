package com.cockpitf30.assistant

import kotlin.random.Random

/**
 * 1.0.110: los acompañantes («mi acompañante es Marta»). Valen solo para este viaje: se olvidan a los
 * [TRIP_GAP_MS] de parar (lo mismo que da el viaje por terminado), así que repostar no los borra aunque
 * se apague la radio. No son usuarios: no se guardan con los conductores ni cambian ningún ajuste.
 *
 * Los turnos del copiloto se reparten: uno para el conductor y otro para un acompañante, sin hablar más.
 * Lógica pura (con tests); [VoiceAssistant] la guarda y la dice. Las frases no llevan género: por el
 * nombre no se sabe.
 */
object Passengers {
    const val TRIP_GAP_MS = com.cockpitf30.vehicle.trip.TripMath.PAUSE_MS
    /** Dicho antes de arrancar: lo que se espera a que empiece el viaje. */
    const val WAIT_START_MS = 60 * 60_000L
    const val MAX = 4

    /** [moved]: última vez que el coche se movió con ellos dentro (0 = aún no). */
    data class Session(val names: List<String> = emptyList(), val since: Long = 0, val moved: Long = 0) {
        /**
         * 1.0.148: ¿son de otro viaje? [tripStart]: cuándo empezó el de ahora. Al arrancar al día siguiente el coche ya se
         * estaba moviendo cuando se miraba, y ese movimiento se apuntaba como si siguieran dentro: no se iban nunca.
         */
        fun fromOtherTrip(tripStart: Long?) = names.isNotEmpty() && tripStart != null &&
            (if (moved > 0) tripStart - moved > TRIP_GAP_MS else tripStart - since > WAIT_START_MS)

        fun over(now: Long) = names.isEmpty() || (if (moved > 0) now - moved > TRIP_GAP_MS else now - since > WAIT_START_MS)
        fun save() = if (names.isEmpty()) null else "$since|$moved|${names.joinToString(",")}"
    }

    fun load(saved: String?): Session = runCatching {
        val (since, moved, names) = saved!!.split("|", limit = 3)
        Session(names.split(",").filter { it.isNotBlank() }, since.toLong(), moved.toLong())
    }.getOrDefault(Session())

    private fun key(n: String) = VoiceCommands.normalize(n)

    /** Los que vienen ahora. Sustituye a los de antes, salvo con [keep] («también viene Ana»). */
    fun set(s: Session, names: List<String>, now: Long, keep: Boolean = false): Session {
        val old = if (s.over(now)) Session(since = now) else s
        return old.copy(names = ((if (keep) old.names else emptyList()) + names).distinctBy(::key).takeLast(MAX))
    }

    /** Quita a [names] (vacío = a todos). Vale el primer nombre: «José» quita a «José Luis». */
    fun remove(s: Session, names: List<String>): Session =
        if (names.isEmpty()) Session() else s.copy(names = s.names.filter { n -> names.none { key(n) == key(it) || key(n).substringBefore(' ') == key(it) } })

    fun moved(s: Session, lastMove: Long?): Session =
        if (s.names.isEmpty() || lastMove == null || lastMove < s.since || lastMove <= s.moved) s else s.copy(moved = lastMove)

    /** «Marta», «Marta y Luis», «Marta, Luis y Ana». */
    fun joined(names: List<String>): String =
        if (names.size < 2) names.firstOrNull().orEmpty() else names.dropLast(1).joinToString(", ") + (if (key(names.last()).matches(Regex("(?:i|hi[^e]).*"))) " e " else " y ") + names.last()

    // ---------------------------------------------------------------- lo que se dice

    private fun pick(lines: List<String>, random: Random) = Personality.recent.choose(lines, random) ?: lines.first()
    private fun fill(line: String, who: String, driver: String?) = line.replace("{p}", who).replace("{d}", driver.orEmpty())

    private val HELLO = listOf(
        "Hola, {p}. Soy Athoox. Qué bien tenerte a bordo. Ponte el cinturón y disfruta del viaje.",
        "Hola, {p}. Soy Athoox, el copiloto de serie. Tranquilidad: el asiento sigue siendo tuyo.",
        "Te doy la bienvenida a bordo, {p}. Soy Athoox. Cinturón, y a disfrutar del viaje.",
        "{p}, te doy la bienvenida a bordo. Soy Athoox. Temperatura agradable, conversación garantizada y salida puntual.",
        "Encantado, {p}. Soy Athoox. Si necesitas algo, di: hola Athoox. Aquí no hace falta llevar el volante para mandar.",
        "Hola, {p}. Ya somos uno más. Yo me ocupo de los radares y tú de la conversación. ¿Trato hecho?",
    )
    private val HELLO_DRIVER = listOf(
        "{p}, te damos la bienvenida a bordo. {d} al volante y Athoox a la conversación.",
        "Hola, {p}. Soy Athoox. Llevo tiempo aguantando a {d}, así que se agradece la compañía.",
        "Bienvenida sea la compañía. Hola, {p}. Vas en buenas manos: {d} conduce y yo vigilo.",
        "Hola, {p}. Soy Athoox. Si {d} canta, avísame y subo la radio.",
    )
    private val HELLO_MANY = listOf(
        "Os doy la bienvenida a bordo, {p}. Soy Athoox. Cinturones, y a disfrutar del viaje.",
        "Hola, {p}. Soy Athoox. Qué bien teneros a bordo. Cinturones y en marcha.",
        "Hola, {p}. Soy Athoox. Con tanta compañía, esto ya parece una excursión.",
        "Hola, {p}. Soy Athoox. Si necesitáis algo, decid: hola Athoox.",
    )

    fun hello(names: List<String>, driver: String?, humor: Int, random: Random = Random.Default): String = when {
        names.size > 1 -> fill(pick(HELLO_MANY, random), joined(names), driver)
        humor < 30 -> "Te doy la bienvenida a bordo, ${names.first()}. Soy Athoox. Buen viaje."
        driver.isNullOrBlank() -> fill(pick(HELLO + LinesPlus.PASSENGER_HELLO, random), names.first(), driver)
        else -> fill(pick(HELLO + HELLO_DRIVER + LinesPlus.PASSENGER_HELLO, random), names.first(), driver)
    }

    /** 1.0.136: a quien sube por primera vez se le dice cuándo le toca hablar; si no, contesta antes de tiempo. */
    fun howToTalk(names: List<String>, followUp: Boolean): String = when {
        followUp && names.size > 1 -> " Un truco para hablar conmigo: cuando suene el aviso, os toca."
        followUp -> " Un truco para hablar conmigo: cuando suene el aviso, te toca."
        names.size > 1 -> " Para hablar conmigo, decid: hola Athoox, y esperad al aviso."
        else -> " Para hablar conmigo, di: hola Athoox, y espera al aviso."
    }

    private val BYE = listOf(
        "Hasta la próxima, {p}. Ha sido un placer.",
        "Adiós, {p}. No te olvides nada en el coche.",
        "Cuídate, {p}. Aquí tienes tu asiento cuando quieras.",
    )
    private val BYE_MANY = listOf(
        "Hasta la próxima, {p}. Ha sido un placer llevaros.",
        "Adiós, {p}. No os olvidéis nada en el coche.",
    )
    fun bye(names: List<String>, random: Random = Random.Default): String =
        fill(pick(if (names.size > 1) BYE_MANY else BYE + LinesPlus.PASSENGER_BYE, random), joined(names), null)

    /** Frase para un acompañante; [yes] si un «sí» hace algo y [riddle] si es una adivinanza. */
    class Line(val kind: String, val text: String, val yes: Command? = null, val riddle: Riddle? = null)

    /** Encargos: lo que el conductor no debería hacer conduciendo. */
    private val ERRANDS = listOf(
        "{p}, te nombro responsable de la música. Di: pon la radio, y elige tú.",
        "{p}, ¿te encargas tú de buscar dónde comer? Di: dónde comer por aquí, y os digo sitios.",
        "{p}, si alguien tiene que mirar el móvil en este coche, que seas tú. El volante ya está ocupado.",
        "{p}, tienes una misión: que no falte conversación. Si te quedas sin temas, pídeme una adivinanza.",
        "{p}, si veis un sitio bonito, pregúntame qué hay por aquí y te lo cuento.",
    )
    private val TALK = listOf(
        "{p}, ¿qué tal vas por ahí? ¿Todo bien?",
        "{p}, pregunta de copiloto a copiloto: ¿mar o montaña?",
        "{p}, si pudieras cambiar el destino ahora mismo, ¿a dónde iríamos?",
        "{p}, ¿cuál es el mejor viaje en coche que recuerdas?",
        "{p}, ¿qué canción no puede faltar en un viaje?",
        "{p}, para que conste en acta: ¿qué nota le pones al viaje de momento?",
        "{p}, ¿eres más de dormir en el coche o de mirar por la ventanilla?",
        "{p}, ¿qué es lo primero que vas a hacer cuando lleguemos?",
    )

    /** El turno de [who]. No repite el tipo de frase de la vez anterior ([lastKind]). */
    fun line(who: String, s: CopilotSnapshot, humor: Int, lastKind: String?, random: Random = Random.Default): Line {
        val kinds = buildList {
            add("fact"); add("fact"); add("errand"); add("talk"); add("talk"); add("riddle")
            if (humor >= 30) add("joke")
            if (s.sightsNear.isNotEmpty()) { add("sights"); add("sights") }
            if ((s.destKm ?: 0.0) >= 5) add("dest")
        }.filter { it != lastKind }
        return when (val kind = kinds[random.nextInt(kinds.size)]) {
            "fact" -> Line(kind, "$who, una curiosidad para ti. " + (Personality.recent.choose(Lines.FACTS.filter { "{" !in it }, random) ?: Lines.FACTS.first()))
            "joke" -> Line(kind, "$who, ¿te cuento un chiste? Di sí.", yes = Command.Joke)
            "riddle" -> Personality.riddle(random).let { Line(kind, "$who, esta es para ti. ${it.question}", riddle = it) }
            "sights" -> Line(kind, "$who, tú que puedes mirar por la ventanilla: por esta zona está ${s.sightsNear.first()}. ¿Quieres que te cuente algo?", yes = Command.Nearby)
            "dest" -> Line(kind, "$who, para cuando preguntes si falta mucho: quedan unos ${s.destKm!!.toInt()} kilómetros" + (s.destName?.let { " para $it" } ?: "") + ".")
            "errand" -> Line(kind, fill(pick(ERRANDS + LinesPlus.PASSENGER_ERRANDS, random), who, null))
            else -> Line("talk", fill(pick(TALK + LinesPlus.PASSENGER_TALK, random), who, null))
        }
    }

    /** Con descanso o sueño, se le pide ayuda: un humano convence más que un coche. */
    fun helpWith(lineId: String, who: String): String? = when (lineId) {
        "rest" -> "$who, ayúdame a convencerle."
        "late" -> "$who, dale conversación, que es tarde."
        else -> null
    }

    private val ARRIVED = listOf(
        "{p}, hemos llegado. Ha sido un placer llevarte.",
        "Destino alcanzado, {p}. Espero que el asiento haya estado a la altura.",
        "{p}, ya estamos. Gracias por la compañía.",
    )
    private val ARRIVED_MANY = listOf(
        "{p}, hemos llegado. Ha sido un placer llevaros.",
        "Destino alcanzado. {p}, gracias por la compañía.",
    )
    private val STILL_HERE = listOf(
        "{d}, yo sigo aquí, como siempre.",
        "{d}, a ti no te digo adiós: yo me quedo con el coche.",
        "{d}, todo en orden: yo no me muevo de aquí.",
        "{d}, cuando quieras volver, ya sabes dónde estoy.",
    )

    /** Al parar el motor: se despide sin dar por hecho que se bajan (puede ser un descanso). */
    fun stopped(names: List<String>, random: Random = Random.Default): String =
        fill(pick(if (names.size > 1) LinesPlus.PASSENGER_STOP_MANY else LinesPlus.PASSENGER_STOP, random), joined(names), null)

    /** Al llegar al destino: algo para el acompañante y un guiño al conductor. El resumen del viaje va aparte. */
    fun arrived(names: List<String>, driver: String?, tripKm: Double?, movingMs: Long?, random: Random = Random.Default): String {
        val first = fill(pick(if (names.size > 1) ARRIVED_MANY else ARRIVED + LinesPlus.PASSENGER_ARRIVED, random), joined(names), null)
        val data = if (tripKm != null && movingMs != null && tripKm >= 10)
            " ${if (names.size > 1) "Os lleváis" else "Te llevas"} ${tripKm.toInt()} kilómetros en ${Copilot.duration(movingMs)} sin tocar un pedal." else ""
        val last = if (driver.isNullOrBlank()) "Y yo sigo aquí, como siempre." else fill(pick(STILL_HERE + LinesPlus.STILL_HERE, random), "", driver)
        return "$first$data $last"
    }
}

/**
 * ¿Se ha llegado al destino? Hay que haber estado a más de 1 km, quedar menos de 150 m (Maps quita su
 * aviso al llegar: vale lo último que dijo, hasta 3 minutos) y pararse unos segundos. Una vez por destino.
 */
internal class ArrivalWatch {
    private var armed = false
    private var nearAt = 0L
    private var stoppedAt = 0L

    fun step(remainingKm: Double?, speedKmh: Int?, now: Long): Boolean {
        if (remainingKm != null) {
            if (remainingKm > 1.0) { armed = true; nearAt = 0L }
            else if (remainingKm <= 0.15) nearAt = now
        }
        if ((speedKmh ?: 99) > 3) { stoppedAt = 0L; return false }
        if (stoppedAt == 0L) stoppedAt = now
        if (!armed || nearAt == 0L || now - nearAt > 3 * 60_000L || now - stoppedAt < 5_000L) return false
        armed = false; nearAt = 0L
        return true
    }
}
