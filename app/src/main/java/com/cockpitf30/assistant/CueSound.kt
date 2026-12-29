package com.cockpitf30.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.cockpitf30.R

/**
 * Avisos de «ya puedes hablar» (1.0.134): dos notas de cristal tras «Hola Athoox» y una sola, más corta y
 * suave, en la conversación seguida. Sustituyen a los pitidos del sistema (150 ms el primero): lo que avisa va en los primeros
 * 30 ms y el micrófono ya está abierto, así que se puede hablar en el acto. Se generan con tools/avisos.
 *
 * Solo cuando escucha Vosk (1.0.137): el reconocedor de Google pone su propio pitido, que no se puede quitar, y se
 * queda ese solo. Van precargados en memoria (SoundPool) y al volumen de la voz de Athoox (multimedia).
 */
internal object CueSound {
    private var pool: SoundPool? = null
    private var listen = 0
    private var turn = 0

    /** Carga los sonidos; repetirlo no hace nada. */
    @Synchronized fun load(context: Context) {
        if (pool != null) return
        runCatching {
            val p = SoundPool.Builder().setMaxStreams(1)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
            pool = p
            listen = p.load(context, R.raw.cue_listen, 1)
            turn = p.load(context, R.raw.cue_turn, 1)
        }
    }

    /** [soft]: turno de la conversación seguida. */
    @Synchronized fun play(context: Context, soft: Boolean) {
        load(context)
        runCatching { pool?.play(if (soft) turn else listen, 1f, 1f, 1, 0, 1f) }
    }

    /**
     * La 1.0.135 y la 1.0.136 bajaban volúmenes para callar el pitido de Google y los guardaban en disco. Si la app se
     * cerró con alguno bajado, se devuelve una vez.
     */
    fun restoreOldVolumes(context: Context) {
        val p = context.getSharedPreferences("google_beep", Context.MODE_PRIVATE)
        if (p.all.isEmpty()) return
        val am = context.getSystemService(android.media.AudioManager::class.java)
        for ((key, stream) in listOf("volumen" to android.media.AudioManager.STREAM_NOTIFICATION, "volumen_1" to android.media.AudioManager.STREAM_SYSTEM,
            "volumen_3" to android.media.AudioManager.STREAM_MUSIC)) {
            val before = p.getInt(key, -1)
            if (before > 0) runCatching { if (am.getStreamVolume(stream) <= 1) am.setStreamVolume(stream, before, 0) }
        }
        p.edit().clear().apply()
    }

    @Synchronized fun release() {
        pool?.let { runCatching { it.release() } }
        pool = null
    }
}
