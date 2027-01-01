package com.cockpitf30.assistant

/**
 * Cuándo se da por acabada tu frase (1.0.147).
 *
 * Google espera un silencio fijo antes de dar lo que has dicho (1,2 s; 1,8 s charlando) y luego aún lo repasa: ese rato, en cada
 * turno, es lo que hacía pesada la conversación. Aquí se mira lo que ya ha escrito: si tiene sentido tal cual, se cierra
 * antes; si se ha quedado a medias («llévame a…»), se le deja su tiempo.
 */
internal object TurnEnd {
    /** Orden sin nada que añadir («sí», «sigue», «qué hora es»). */
    const val ORDER_MS = 650L
    /** Orden o pregunta que podría seguir («qué tiempo hace… en Sevilla»). */
    const val OPEN_MS = 750L
    /** Charlando: si aún querías añadir algo, se junta con esto mientras piensa. */
    const val CHAT_MS = 900L

    /** Con una de estas al final, la frase sigue. */
    private val HANGING = ("a al ante con contra de del desde en entre hacia hasta para por segun sin sobre el la los las lo un una unos unas y e o u ni " +
        "que si como cuando donde cual quien cuanto cuanta cuantos mi tu su mis tus sus me te se le les nos muy mas menos tan ha he " +
        "pero porque aunque pues entonces bueno quiero quieres puedes tengo voy vamos pon ponme llevame llama busca buscame dime cuentame abre este ese esa").split(' ').toSet()

    /** Con estas también, salvo que ya se entienda («qué hora es», «dónde está»). */
    private val LINKING = setOf("es", "esta", "son", "estan", "era", "fue", "hay", "hace")

    /**
     * Lo que ha de estar quieto [text] (lo escrito hasta ahora) para cerrar la frase; null si decide Google, como siempre:
     * lo que no se entiende, lo que se ha quedado a medias y lo que conviene oír entero (a quién llamar, qué recordar).
     */
    fun waitMs(text: String, chatting: Boolean): Long? {
        val words = VoiceCommands.normalize(text).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return null
        // «Sí» a secas es una respuesta; «… si», no.
        if (words.last() in HANGING && words != listOf("si")) return null
        return when (val c = VoiceCommands.parse(text)) {
            is Command.Call, is Command.Remember, is Command.RememberFor, is Command.Teach, is Command.SetName, is Command.Passenger,
            is Command.PassengerLeft, is Command.DeleteUser, is Command.ForgetNote -> null
            is Command.Unknown, is Command.Chat -> if (chatting && words.size > 1 && words.last() !in LINKING) CHAT_MS else null
            // Las que llevan algo dentro (un sitio, un día, un número) podrían seguir.
            else -> if ('(' in c.toString()) OPEN_MS else ORDER_MS
        }
    }
}

/**
 * ¿Sigue hablando? Con el nivel de sonido que da Google (dB): el texto a veces se atasca por la cobertura y no quiere decir que te
 * hayas callado. Con mucho ruido siempre parece que hablas, y entonces decide Google.
 */
internal class Loudness {
    private var low = Float.NaN
    private var high = Float.NaN
    /** La última vez que se oyó algo tan alto como tu voz. */
    var at = 0L
        private set

    fun add(db: Float, now: Long) {
        if (low.isNaN()) { low = db; high = db; return }
        // El ruido de fondo sube poco a poco y baja en el acto.
        low = if (db < low) db else low + (db - low) * 0.03f
        high = maxOf(high, db)
        if (high - low >= 3f && db > low + (high - low) * 0.6f) at = now
    }
}
