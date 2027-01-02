package com.cockpitf30.assistant

/**
 * 1.0.148: que nunca se quede sordo.
 *
 * En el coche, al no contestarle una pregunta, dejó de oír «Hola Athoox» hasta que se tocó el icono. La escucha de Google
 * solo se cerraba sola si no había oído nada: con un ruido daba por hecho que alguien había empezado a hablar y esperaba
 * una respuesta de Google que no llegó nunca. Mientras tanto el micrófono no lo tenía nadie más.
 *
 * Lógica pura (con tests): cuándo se da por perdida una escucha de Google ([GoogleWait]) y cuándo hay que devolver el
 * micrófono a quien oye «Hola Athoox» ([EarWatch]).
 */
internal object GoogleWait {
    /** Sin oír nada, lo que se espera además del tiempo de escucha. */
    const val MARGIN_MS = 1_000L
    /** Ha oído algo (un ruido, media frase, o se acabó de hablar) y no dice nada más: con mala cobertura tarda, pero no más de esto. */
    const val SILENT_MS = 8_000L
    /** Ninguna escucha dura más que esto, aunque la radio de fondo no pare de darle palabras. */
    const val MAX_MS = 45_000L

    /** [from]: desde cuándo graba. [began]: empezó a oír algo; [partialAt]: últimas palabras; [ended]: dice que se ha callado (0 = no). */
    fun over(now: Long, from: Long, timeoutMs: Long, began: Long, partialAt: Long, ended: Long): Boolean {
        if (now - from >= maxOf(MAX_MS, timeoutMs + MARGIN_MS)) return true
        val quiet = from + timeoutMs + MARGIN_MS
        return now >= when {
            partialAt > 0 || ended > 0 -> maxOf(partialAt, ended) + SILENT_MS
            began > 0 -> maxOf(quiet, began + SILENT_MS)
            else -> quiet
        }
    }
}

/** Se mira cada pocos segundos: si debería estar oyendo y nadie oye, dice qué hacer. */
internal class EarWatch {
    enum class Fix { CLOSE_GOOGLE, OPEN_MIC, REOPEN_MIC }

    /**
     * [should]: debería estar oyendo (encendido, con permiso y modelo, sin demo ni arranque a medias).
     * [googleAt]: desde cuándo dura el turno de Google (0 = no lo hay); [mic]: el micrófono continuo está en marcha, [openedAt] desde cuándo (0 = aún no)
     * y [soundAt] la última vez que llegó algo que no fuera silencio digital.
     */
    data class Ears(val should: Boolean, val googleAt: Long, val mic: Boolean, val openedAt: Long = 0L, val soundAt: Long = 0L)

    private var nobodySince = 0L
    private var patience = DEAF_MS
    private var reopenedAt = 0L

    fun step(e: Ears, now: Long): Fix? {
        val google = e.googleAt != 0L
        nobodySince = if (!e.should || google || e.mic) 0L else if (nobodySince == 0L) now else nobodySince
        if (!e.should) return null
        // Un turno encadena hasta tres escuchas de Google: por encima de eso, se ha quedado colgado.
        if (google && now - e.googleAt > GOOGLE_MAX_MS) return Fix.CLOSE_GOOGLE
        if (nobodySince != 0L && now - nobodySince >= NOBODY_MS) { nobodySince = 0L; return Fix.OPEN_MIC }
        if (google || !e.mic || e.openedAt == 0L) return null
        if (e.soundAt > reopenedAt) patience = DEAF_MS
        // Ceros desde que se abrió: Android se lo sigue dando a otro. Hay aparatos que en silencio dan ceros de verdad
        // (tabletas, el emulador), así que cada vez se espera el doble.
        if (now - maxOf(e.openedAt, e.soundAt, reopenedAt) < patience) return null
        reopenedAt = now
        patience = (patience * 2).coerceAtMost(DEAF_MAX_MS)
        return Fix.REOPEN_MIC
    }

    companion object {
        const val EVERY_MS = 3_000L
        const val NOBODY_MS = 6_000L
        const val DEAF_MS = 8_000L
        const val DEAF_MAX_MS = 5 * 60_000L
        const val GOOGLE_MAX_MS = 150_000L
    }
}
