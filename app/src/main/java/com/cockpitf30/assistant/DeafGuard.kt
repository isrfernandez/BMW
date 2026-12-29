package com.cockpitf30.assistant

/**
 * 1.0.108: a veces el reconocedor de Google se abre bien pero el micrófono le llega mudo («Hola Athoox»,
 * que lo oye Vosk, sigue funcionando). Tras [LIMIT] veces seguidas, la orden siguiente la escucha Vosk
 * (peor con frases largas, pero oye) y la de después vuelve a probar con Google.
 */
internal class DeafGuard {
    private var silentRuns = 0
    fun heard() { silentRuns = 0 }
    fun silent() { silentRuns++ }
    /** ¿Toca Vosk en esta orden? */
    fun useBackup(): Boolean {
        if (silentRuns < LIMIT) return false
        silentRuns = LIMIT - 1
        return true
    }
    private companion object { const val LIMIT = 2 }
}
