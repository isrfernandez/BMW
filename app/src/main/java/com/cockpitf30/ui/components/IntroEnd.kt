package com.cockpitf30.ui.components

/**
 * Espera a que la intro llegue de verdad a su final.
 *
 * Hasta la 1.0.140 mandaba solo el reloj: si el vídeo salía tarde o iba despacio (la radio arrancando, muy cargada), el velo negro
 * caía antes de tiempo y se comía el cierre.
 */
internal object IntroEnd {
    /** Lo más que se le espera de más. */
    const val LATE_MAX_MS = 8_000L
    /** Sin avanzar todo este rato, se da por parado y se sigue. */
    const val STUCK_MS = 1_200L
    private const val STEP_MS = 40L

    /**
     * Vuelve cuando [position] (por dónde va el vídeo, en ms; null si ya no hay) llega a [target]; como mucho en [LATE_MAX_MS].
     * Devuelve lo que ha esperado.
     */
    suspend fun await(target: Long, position: () -> Long?, sleep: suspend (Long) -> Unit): Long {
        var waited = 0L
        var last = -1L
        var still = 0L
        while (waited < LATE_MAX_MS) {
            val at = position() ?: break
            if (at >= target) break
            if (at > last) { last = at; still = 0 } else still += STEP_MS
            if (still >= STUCK_MS) break
            sleep(STEP_MS)
            waited += STEP_MS
        }
        return waited
    }
}
