package com.cockpitf30.assistant

import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Repaso adelantado de «Hola Athoox» (1.0.146).
 *
 * Un nombre dudoso ([WakeGate]) se repasa con el reconocedor libre antes de darse por llamado. Hasta ahora se empezaba al final:
 * con la llamada ya reconocida se volvían a oír de golpe los últimos 2,2 s y, mientras, no pasaba nada (ese era el retraso que se
 * notaba). Ahora se empieza en cuanto se oye el «hola», en otro hilo y a la vez que se confirma el nombre: al acabar la
 * frase casi todo está hecho.
 *
 * 1.0.147: lo mismo con «silencio, Athoox» y «despierta, Athoox», que repasaban 4 s.
 *
 * El reconocedor no admite dos hilos a la vez: fuera de aquí solo se puede usar con [active] en false ([finish] y [stop] esperan
 * a que el hilo termine con él).
 */
internal class EarlyCheck(private val ear: Ear) {
    /** El reconocedor libre. */
    interface Ear {
        fun reset()
        /** Oye un bloque; si con él se cierra una frase, lo que decía. */
        fun hear(block: ShortArray): String?
        /** Da por acabado lo que se estaba oyendo. */
        fun finish(): String
    }

    private val thread = Executors.newSingleThreadExecutor { Thread(it, "repaso").apply { isDaemon = true } }
    /** Cambia al abandonar un repaso: lo que quedara en la cola ya no se oye. */
    @Volatile private var turn = 0
    private val said = StringBuilder()
    private var blocks = 0

    /** Hay un repaso en marcha: el reconocedor es suyo. */
    var active = false
        private set

    /** Se ha oído «hola»: empieza por [before], lo último que se grabó (el «hola» ya va dentro). */
    fun start(before: List<ShortArray>) {
        stop()
        active = true
        blocks = 0
        val mine = turn
        thread.submit { if (turn == mine) { said.setLength(0); ear.reset() } }
        before.forEach(::feed)
    }

    /** Lo que se sigue grabando. Si se alarga demasiado, no era una llamada: se deja. */
    fun feed(block: ShortArray) {
        if (!active) return
        if (++blocks > MAX_BLOCKS) { stop(); return }
        val mine = turn
        thread.submit { if (turn == mine) ear.hear(block)?.let { said.append(it).append(' ') } }
    }

    /** Lo que ha entendido de todo lo oído; null si no había ningún repaso en marcha o ha fallado (toca hacerlo a la antigua). */
    fun finish(): String? {
        if (!active) return null
        val text = runCatching { thread.submit(Callable { said.append(ear.finish()); ear.reset(); said.toString().trim() }).get() }.getOrNull()
        active = false
        return text
    }

    /** No era una llamada: se olvida lo oído y el reconocedor queda libre. */
    fun stop() {
        if (!active) return
        turn++
        runCatching { thread.submit { ear.reset() }.get() }
        active = false
    }

    /** Se acabó: cierra el reconocedor con [release] en cuanto el hilo lo suelte, sin esperar (Google está a punto de abrirse). */
    fun close(release: () -> Unit) {
        turn++
        active = false
        thread.submit(release)
        thread.shutdown()
    }

    companion object {
        /** Bloques de 100 ms anteriores con los que empieza: caben el «hola» y lo que Vosk tarda en escribirlo. */
        const val BEFORE_BLOCKS = 12
        /** Más largo que esto (4 s), no es una llamada. */
        const val MAX_BLOCKS = 40
    }
}
