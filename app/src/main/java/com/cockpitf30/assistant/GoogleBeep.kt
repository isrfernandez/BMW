package com.cockpitf30.assistant

import android.content.Context
import android.media.AudioManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * El reconocedor de Google pone su propio pitido al abrirse y al acabar, y no da opción de quitarlo: tapaba
 * nuestro aviso (1.0.135). Suena por el volumen de notificaciones, así que ese volumen se baja al mínimo mientras
 * escucha y se devuelve al terminar. Ningún aviso de la app va por ahí (la voz, los radares y la navegación
 * van por el multimedia).
 *
 * Se baja a 1 y no a 0: con 0 Android puede pasar el aparato a silencio o vibración, o prohibirlo.
 * El volumen de antes se guarda en disco: si la app se cierra a medias, se devuelve al volver a abrirla.
 */
internal object GoogleBeep {
    private const val STREAM = AudioManager.STREAM_NOTIFICATION
    private const val QUIET = 1
    private const val KEY = "volumen"
    /** El pitido de cierre de Google suena un poco después de acabar. */
    private const val AFTER_MS = 700L

    private var restoreJob: Job? = null
    /** Aparatos con un solo volumen para todo: bajarlo callaría también a Athoox, así que no se toca. */
    private var shared = false

    private fun prefs(c: Context) = c.getSharedPreferences("google_beep", Context.MODE_PRIVATE)
    private fun audio(c: Context) = c.getSystemService(AudioManager::class.java)

    /** Google va a abrir el micrófono. */
    @Synchronized fun hush(c: Context) {
        restoreJob?.cancel(); restoreJob = null
        if (shared || prefs(c).contains(KEY)) return
        runCatching {
            val am = audio(c)
            val before = am.getStreamVolume(STREAM)
            if (before <= QUIET) return
            val music = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            prefs(c).edit().putInt(KEY, before).commit()
            am.setStreamVolume(STREAM, QUIET, 0)
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != music) {
                shared = true
                restore(c)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, music, 0)
            }
        }
    }

    /** Google ha terminado: se devuelve el volumen, salvo que vuelva a escuchar enseguida. */
    @Synchronized fun release(c: Context, scope: CoroutineScope) {
        if (!prefs(c).contains(KEY)) return
        restoreJob?.cancel()
        restoreJob = scope.launch { delay(AFTER_MS); restore(c) }
    }

    /** Devuelve ya el volumen de antes (si entretanto lo ha cambiado el conductor, manda el suyo). */
    @Synchronized fun restore(c: Context) {
        restoreJob?.cancel(); restoreJob = null
        val before = prefs(c).getInt(KEY, -1)
        if (before < 0) return
        runCatching { audio(c).let { if (it.getStreamVolume(STREAM) == QUIET) it.setStreamVolume(STREAM, before, 0) } }
        prefs(c).edit().remove(KEY).commit()
    }
}
