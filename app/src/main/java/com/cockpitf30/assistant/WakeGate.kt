package com.cockpitf30.assistant

/**
 * ¿Era «Hola Athoox» o algo que suena parecido? (1.0.140)
 *
 * El modelo pequeño de Vosk no conoce el nombre: cuando el conductor lo llama escribe a menudo «hola datos» o «hola patos», así
 * que esas palabras hay que admitirlas. Pero, con una lista cerrada de frases, también mete ahí lo que dice otro o la radio, y
 * con mucha confianza. Por eso, si el nombre ha salido como una palabra de verdad, se repasa lo oído con el reconocedor libre,
 * que escribe lo que sea: si ni siquiera aparece un saludo, no era para él.
 */
class WakeGate {
    private var rejectedAt = 0L

    /** [free]: lo que el reconocedor libre ha entendido en el mismo audio. Quien repite enseguida es que lo estaba llamando. */
    fun accept(free: String, now: Long): Boolean {
        val ok = insists(now) || sounds(free)
        rejectedAt = if (ok) 0L else now
        return ok
    }

    /** Se le acaba de decir que no: si llama otra vez, vale sin mirar nada más. */
    fun insists(now: Long): Boolean = rejectedAt != 0L && now - rejectedAt in 1..INSIST_MS

    companion object {
        /** Insistir antes de esto vale como llamada, suene como suene. */
        const val INSIST_MS = 8_000L

        /** Formas del nombre que son palabras corrientes. */
        private val REAL_WORDS = setOf("actos", "altos", "ados", "datos", "gatos", "patos")
        /** Lo que tiene que sonar detrás del saludo: «to», «do», «tro», la equis… («Athoox», «a todos», «atrox», «auto»). */
        private val LIKE_NAME = Regex("[td]r?[ou]|x|cs|ct")
        /** Con más palabras que estas detrás del saludo, alguien está hablando de otra cosa («hola a todos, bienvenidos…»). */
        private const val MAX_AFTER = 2

        fun doubtful(text: String): Boolean = VoiceCommands.wakeName(text) in REAL_WORDS

        fun sounds(free: String): Boolean {
            val words = VoiceCommands.normalize(free).split(' ').filter { it.isNotEmpty() && it != "unk" }
            // El libre no ha sacado nada: no hay con qué llevarle la contraria.
            if (words.isEmpty()) return true
            // Con el nombre bien escrito no hay más que hablar, siga lo que siga («hola atos, pon la radio»).
            VoiceCommands.wakeName(free)?.let { if (it !in REAL_WORDS) return true }
            val hello = words.indexOfLast { VoiceCommands.saidHello(it) }
            if (hello < 0) return false
            val after = words.drop(hello + 1)
            return after.isEmpty() || after.size <= MAX_AFTER && LIKE_NAME.containsMatchIn(after.joinToString(""))
        }
    }
}
