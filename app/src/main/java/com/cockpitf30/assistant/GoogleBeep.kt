package com.cockpitf30.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import com.cockpitf30.system.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * El reconocedor de Google pone su propio pitido al abrirse y al acabar, y no da opción de quitarlo: tapaba
 * nuestro aviso (1.0.135). Se bajan los volúmenes por los que puede sonar y se devuelven después:
 * - Notificaciones y sistema, al mínimo mientras escucha. Ningún aviso de la app va por ahí.
 * - Multimedia (1.0.136): la app de Google de la radio, más antigua, parece pitar por ahí. Como también es el de la
 *   voz de Athoox, los radares y la música, solo se calla el instante del pitido, vuelve en cuanto hay algo que
 *   decir ([voiceBack]) y no se toca si el navegador está hablando.
 *
 * Mientras Google abre se apunta por dónde suena lo que suena: si el pitido va por notificaciones o sistema (el
 * móvil, la tableta), el multimedia ya no se vuelve a tocar.
 *
 * Se bajan a 1 y no a 0 (salvo el multimedia): con 0 Android puede pasar el aparato a silencio o vibración, o
 * prohibirlo. Lo de antes se guarda en disco: si la app se cierra a medias, se devuelve al volver a abrirla.
 */
internal object GoogleBeep {
    private const val MUSIC = AudioManager.STREAM_MUSIC
    private val QUIET = listOf(AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM)
    private const val SEEN = "vistos"
    /** El pitido de cierre de Google suena un poco después de acabar. */
    private const val AFTER_MS = 700L
    /** Tope del multimedia callado, pase lo que pase. */
    private const val MUSIC_MAX_MS = 1_500L
    /** Lo que se deja pasar desde que Google graba, para que acabe su pitido, antes de nuestro aviso. */
    const val CUE_AFTER_MS = 300L

    private var restoreJob: Job? = null
    private var musicJob: Job? = null
    /** Aparatos con un solo volumen para todo: no se puede tener bajo toda la escucha, solo el instante del pitido. */
    private var shared = false
    private var watcher: AudioManager.AudioPlaybackCallback? = null

    /** Para Diagnóstico: qué se hizo la última vez y qué volúmenes quedaron. */
    @Volatile var note = "aún sin usar"
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("google_beep", Context.MODE_PRIVATE)
    private fun audio(c: Context) = c.getSystemService(AudioManager::class.java)
    // La de notificaciones conserva la clave de la 1.0.135.
    private fun key(stream: Int) = if (stream == AudioManager.STREAM_NOTIFICATION) "volumen" else "volumen_$stream"
    private fun level(stream: Int) = if (stream == MUSIC) 0 else 1

    fun seen(c: Context): Set<Int> = prefs(c).getStringSet(SEEN, null).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()

    /** ¿Hay que callar también el multimedia? Sí mientras no se sepa que el pitido va por otro lado. */
    fun needsMusic(seen: Set<Int>) = seen.none { it in ALERT_USAGES }

    private val ALERT_USAGES = setOf(
        AudioAttributes.USAGE_NOTIFICATION, AudioAttributes.USAGE_NOTIFICATION_EVENT, AudioAttributes.USAGE_NOTIFICATION_RINGTONE,
        AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT, AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_REQUEST,
        AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_DELAYED, AudioAttributes.USAGE_ASSISTANCE_SONIFICATION,
    )

    /** Google va a abrir el micrófono. Devuelve cuánto esperar para nuestro aviso desde que ya graba. */
    @Synchronized fun hush(c: Context, scope: CoroutineScope): Long {
        restoreJob?.cancel(); restoreJob = null
        if (!AppSettings(c).hushGoogleBeep) { note = "desactivado en Ajustes"; return 0 }
        val am = audio(c)
        if (runCatching { am.isVolumeFixed }.getOrDefault(false)) { note = "la radio tiene el volumen fijo: no se puede bajar"; return 0 }
        val before = levels(am)
        watch(c, am)
        if (!shared) for (s in QUIET) {
            val music = am.getStreamVolume(MUSIC)
            lower(c, am, s)
            if (!prefs(c).contains(key(MUSIC)) && am.getStreamVolume(MUSIC) != music) {
                shared = true
                QUIET.forEach { raise(c, am, it) }
                runCatching { am.setStreamVolume(MUSIC, music, 0) }
                break
            }
        }
        val music = needsMusic(seen(c)) && muteMusic(c, scope)
        note = "volumen (notif/sistema/multimedia) $before → ${levels(am)} · multimedia ${if (music) "callado" else "sin tocar"}" + if (shared) " · un solo volumen" else ""
        return if (music) CUE_AFTER_MS else 0
    }

    /** Google ha notado que has acabado: viene su pitido de cierre. */
    @Synchronized fun closing(c: Context, scope: CoroutineScope) {
        if (AppSettings(c).hushGoogleBeep && needsMusic(seen(c)) && !audio(c).isVolumeFixed) muteMusic(c, scope)
    }

    /** Vuelve ya el multimedia: Athoox va a hablar o a dar su aviso. */
    @Synchronized fun voiceBack(c: Context) {
        musicJob?.cancel(); musicJob = null
        raise(c, audio(c), MUSIC)
    }

    /** Google ha terminado: se devuelve el volumen, salvo que vuelva a escuchar enseguida. */
    @Synchronized fun release(c: Context, scope: CoroutineScope) {
        if (watcher == null && (QUIET + MUSIC).none { prefs(c).contains(key(it)) }) return
        restoreJob?.cancel()
        restoreJob = scope.launch { delay(AFTER_MS); restore(c) }
    }

    /** Devuelve ya los volúmenes de antes (si entretanto los ha cambiado el conductor, mandan los suyos). */
    @Synchronized fun restore(c: Context) {
        restoreJob?.cancel(); restoreJob = null
        val am = audio(c)
        unwatch(am)
        voiceBack(c)
        QUIET.forEach { raise(c, am, it) }
    }

    private fun muteMusic(c: Context, scope: CoroutineScope): Boolean {
        val am = audio(c)
        val guiding = runCatching { am.activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE } }.getOrDefault(false)
        if (guiding) return false
        lower(c, am, MUSIC)
        musicJob?.cancel()
        musicJob = scope.launch { delay(MUSIC_MAX_MS); voiceBack(c) }
        return prefs(c).contains(key(MUSIC))
    }

    private fun lower(c: Context, am: AudioManager, s: Int) {
        if (prefs(c).contains(key(s))) return
        runCatching {
            val before = am.getStreamVolume(s)
            if (before <= level(s)) return
            prefs(c).edit().putInt(key(s), before).commit()
            am.setStreamVolume(s, level(s), 0)
        }
    }

    private fun raise(c: Context, am: AudioManager, s: Int) {
        val before = prefs(c).getInt(key(s), -1)
        if (before < 0) return
        runCatching { if (am.getStreamVolume(s) == level(s)) am.setStreamVolume(s, before, 0) }
        prefs(c).edit().remove(key(s)).commit()
    }

    private fun levels(am: AudioManager) = (QUIET + MUSIC).joinToString("/") { runCatching { am.getStreamVolume(it).toString() }.getOrDefault("?") }

    // ── Por dónde suena ─────────────────────────────────────────────────

    private fun watch(c: Context, am: AudioManager) {
        if (watcher != null) return
        val app = c.applicationContext
        runCatching {
            var known = usages(am.activePlaybackConfigurations)
            val w = object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
                    val now = usages(configs)
                    val fresh = now.filter { (u, n) -> n > (known[u] ?: 0) }.keys
                    known = now
                    if (fresh.isNotEmpty()) learn(app, fresh)
                }
            }
            am.registerAudioPlaybackCallback(w, Handler(Looper.getMainLooper()))
            watcher = w
        }
    }

    private fun unwatch(am: AudioManager) {
        watcher?.let { w -> runCatching { am.unregisterAudioPlaybackCallback(w) } }
        watcher = null
    }

    /** Usos que suenan, sin los nuestros (el aviso y la voz) ni los del navegador. */
    private fun usages(l: List<AudioPlaybackConfiguration>): Map<Int, Int> = l.map { it.audioAttributes }
        .filter { it.usage != AudioAttributes.USAGE_ASSISTANT && it.usage != AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE && it.contentType != AudioAttributes.CONTENT_TYPE_SPEECH }
        .groupingBy { it.usage }.eachCount()

    @Synchronized private fun learn(c: Context, fresh: Set<Int>) {
        val all = seen(c) + fresh
        prefs(c).edit().putStringSet(SEEN, all.map { it.toString() }.toSet()).apply()
    }

    /** Líneas del informe de Diagnóstico. */
    fun report(c: Context): String {
        val am = audio(c)
        val fixed = runCatching { am.isVolumeFixed }.getOrDefault(false)
        val max = (QUIET + MUSIC).joinToString("/") { runCatching { am.getStreamMaxVolume(it).toString() }.getOrDefault("?") }
        return "$note · ahora ${levels(am)} de $max · volumen fijo: ${if (fixed) "sí" else "no"} · usos que han sonado con Google abierto: " +
            seen(c).sorted().joinToString().ifEmpty { "ninguno" }
    }
}
