package com.cockpitf30.assistant

import com.cockpitf30.vehicle.Maintenance

import android.Manifest
import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.content.ContextCompat
import com.cockpitf30.fuel.FuelRepository
import com.cockpitf30.fuel.FuelStations
import com.cockpitf30.nav.RouteTracker
import com.cockpitf30.system.AppSettings
import com.cockpitf30.ui.screens.DEMO_CENTER
import com.cockpitf30.ui.screens.GOOGLE_MAPS
import com.cockpitf30.ui.screens.Screen
import com.cockpitf30.ui.screens.hm
import com.cockpitf30.ui.screens.km
import com.cockpitf30.ui.screens.launch
import com.cockpitf30.ui.screens.openMaps
import com.cockpitf30.ui.screens.openMusic
import com.cockpitf30.ui.screens.place
import com.cockpitf30.vehicle.VehicleRepository
import com.cockpitf30.vehicle.trip.TripComputer
import com.cockpitf30.weather.WeatherRepository
import com.cockpitf30.weather.Wind
import com.cockpitf30.weather.wmoCondition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.time.LocalTime
import java.util.Locale
import kotlin.math.sqrt

/** En qué está el asistente. */
enum class AssistantPhase {
    /** Desactivado en Ajustes. */
    OFF,
    NO_PERMISSION,
    /** Falta el modelo de voz y no se está descargando (p. ej. falló la descarga). */
    NO_MODEL,
    DOWNLOADING,
    LOADING,
    /** Escuchando en segundo plano a la espera de «Hola Athos». */
    WAITING,
    /** Tras «Hola Athos»: escuchando la orden. */
    LISTENING,
    /** Respondiendo (en voz o en pantalla). */
    ANSWERING,
    /** La app no está en pantalla: micrófono liberado. */
    PAUSED,
}

data class AssistantState(
    val phase: AssistantPhase = AssistantPhase.PAUSED,
    /** Lo último que ha entendido. */
    val heard: String? = null,
    /** Lo último que ha respondido. */
    val reply: String? = null,
    val replyAt: Long = 0,
    /**
     * Hasta cuándo se deja el texto de la respuesta a la vista después de decirla (tiempo para
     * leerla). Mientras responde ([AssistantPhase.ANSWERING]) se ve siempre.
     */
    val replyUntil: Long = 0,
    /** Su voz está diciendo (o a punto de decir) la respuesta: el texto se ve aunque cambie la fase. */
    val speaking: Boolean = false,
    /** Volumen del micrófono, 0..1, para la animación. */
    val level: Float = 0f,
    /** Descarga del modelo, 0..1. */
    val progress: Float? = null,
    val error: String? = null,
    /** Quién reconoce la orden en curso: "Vosk" (sin conexión) o "Google". */
    val engine: String? = null,
    /** Último texto reconocido, también mientras espera «Hola Athos» (para Diagnóstico). */
    val lastText: String? = null,
    /** Escuchando sin «Hola Athos» justo después de responder (conversación seguida). */
    val followUp: Boolean = false,
    /** En pausa («pausa»): «sigue» retoma lo que estaba diciendo. */
    val paused: Boolean = false,
)

/**
 * Asistente de voz del cockpit. Escucha sin conexión con Vosk (modelo pequeño en español) mientras
 * la app está en pantalla; al oír «Hola Athos» atiende la orden (en la misma frase o en la siguiente),
 * la interpreta con [VoiceCommands] y responde en voz alta con el TextToSpeech de la radio.
 *
 * Si no hay modelo (aún se descarga o no hay Internet), al tocar la tarjeta se usa el reconocedor de
 * Google si la radio lo tiene. «Pregunta a Google …» lleva la pregunta a la app de Google.
 *
 * Aquí quedan el estado y lo que se usa desde fuera; el resto va repartido, como extensiones del
 * objeto, en: `AssistantListening.kt` (micrófono, Vosk y Google), `AssistantPerform.kt` (ejecutar
 * órdenes), `AssistantAnswers.kt` (respuestas con datos), `AssistantUsers.kt`, `AssistantCopilot.kt` y
 * `AssistantSpeech.kt` (TTS y reproducción).
 */
@SuppressLint("StaticFieldLeak") // Solo guarda el applicationContext.
object VoiceAssistant {
    internal const val TAG = "VoiceAssistant"
    internal const val RATE = 16_000
    /** Tiempo para decir la orden después de «Hola Athos». */
    internal const val LISTEN_MS = 7_000L
    /** Tras una pregunta suya, tiempo mínimo para contestar sin «Hola Athos». */
    private const val ASKED_MS = 8_000L
    /** Tras «espera» / «un momento», tiempo mínimo para seguir sin «Hola Athos». */
    private const val HOLD_MS = 8_000L
    /** Silencio tras la última palabra para dar la frase por terminada (Vosk corta en cada pausa). */
    internal const val END_SILENCE_MS = 1_200L
    /** Tras «pausa», tiempo para decir «sigue» sin «Hola Athos». */
    private const val PAUSE_MS = 30_000L
    /** Silencio que basta tras una orden rápida («rendimiento», «radares»): ya no hay más que esperar. */
    internal const val QUICK_SILENCE_MS = 450L
    /** Lo que debe quedarse quieto el parcial de Google con una orden rápida para hacerle caso sin esperar al final. */
    internal const val QUICK_STABLE_MS = 400L
    /** «Hola Athoox» quieto en el parcial este tiempo: se acepta sin esperar al fin de frase de Vosk. */
    internal const val WAKE_EARLY_MS = 300L
    /** Tras abrir una pantalla por voz se sigue escuchando al menos esto (para ir a la siguiente). */
    private const val SCREEN_FOLLOW_MS = 8_000L
    /** Lo mismo cuando lo dicho hasta ahora todavía no se entiende (frase a medias). */
    internal const val END_SILENCE_UNSURE_MS = 2_500L
    /** Al empezar a hablar no se atiende a interrupciones (aún se oye el final de lo que dijo el conductor). */
    internal const val BARGE_GRACE_MS = 800L
    /** Voz por encima de la suya: cuánto más fuerte que sus sílabas fuertes y cuántos bloques seguidos. */
    internal const val VOICE_OVER_RATIO = 1.9f
    internal const val VOICE_OVER_BLOCKS = 3
    internal const val VOICE_OVER_MIN_BLOCKS = 20
    internal const val VOICE_OVER_GRACE_MS = 2_000L
    /** Con el eco ya aprendido ([EchoRef]) se puede cortar casi desde el principio. */
    internal const val VOICE_OVER_REF_GRACE_MS = 500L
    /** Bloques de 100 ms que se guardan para no perder el principio de lo que dices al cortarla. */
    internal const val PREROLL_BLOCKS = 6
    /** Lo que oye en la escucha seguida y empezó antes de esto tras callarse puede ser su propio eco. */
    private const val ECHO_WINDOW_MS = 1_500L
    /** Lo que escucha tras callarse por una voz encima; si nadie dice nada, sigue. */
    private const val VOICE_OVER_LISTEN_MS = 4_500L
    /** Letras por segundo que dice la voz (para saber por dónde va si el motor no lo cuenta). */
    private const val SPOKEN_CHARS_PER_S = 14L
    /**
     * Explicaciones largas (turismo, «háblame de eso»): aunque «callarse al hablarle encima» esté
     * apagado, una voz claramente más fuerte que su eco un rato (gritarle «¡cancela!») la calla y
     * escucha; lo dicho entra en la orden. Más exigente que el modo general para que su propia voz
     * no la corte.
     */
    internal const val LONG_REPLY_CHARS = 180
    // 1.0.50: algo más fácil de cortar gritando (antes 2,6× y 4 bloques): si salta sin querer, como no
    // dices nada, sigue sola a los pocos segundos.
    internal const val SHOUT_RATIO = 2.2f
    internal const val SHOUT_BLOCKS = 3
    /** Tiempo que debe mantenerse en el parcial una orden de interrupción para hacerle caso. */
    internal const val BARGE_STABLE_MS = 700L
    /** Lo mismo para una orden de corte inconfundible («cancela», «detente»…), buscada en todo lo transcrito. */
    internal const val STRONG_STABLE_MS = 200L
    /** Letras hacia atrás que pueden volver como eco (el eco llega con 1-3 s de retraso, ~14 letras/s). */
    private const val RECENT_ECHO_CHARS = 110
    /** Pausa entre frases de una explicación larga: sin su voz sonando se te oye limpio («para», «cancela»). */
    internal const val GAP_MS = 650
    /** En la pausa, voz por encima del ruido de fondo durante tantos bloques de 100 ms = le estás hablando. */
    internal const val GAP_VOICE_BLOCKS = 3
    /** Confianza mínima de cada palabra de una interrupción (frase completa). */
    internal const val BARGE_MIN_CONF = 0.85
    /** Tras una pregunta del copiloto, algo más que tras una respuesta. */
    internal const val COPILOT_EXTRA_MS = 2_000L
    /** Lo que espera un aviso a que acabe la frase en curso antes de darse por perdido. */
    private const val ANNOUNCE_WAIT_MS = 60_000L
    /** Tras una indicación de Maps, un respiro antes de hablar (Maps a veces encadena dos frases). */
    private const val MAPS_AFTER_MS = 1_200L
    /** Cola del altavoz tras el último audio (latencia de salida de la radio). */
    internal const val TAIL_MS = 120L
    /** Reintentos de Google en un mismo turno (fallos al abrirse, o ruido sin palabras). */
    internal const val GOOGLE_RETRIES = 2

    internal val _humor = MutableStateFlow(Personality.DEFAULT_HUMOR)
    /** Nivel de humor, 0..100 % (se guarda en Ajustes). */
    val humor: StateFlow<Int> = _humor.asStateFlow()

    fun loadHumor(context: Context) {
        app = context.applicationContext
        _humor.value = settings().assistantHumor
    }

    fun setHumor(context: Context, level: Int) {
        app = context.applicationContext
        val l = level.coerceIn(0, 100)
        settings().assistantHumor = l
        _humor.value = l
    }

    internal val _state = MutableStateFlow(AssistantState())
    val state: StateFlow<AssistantState> = _state.asStateFlow()

    /** Lo pone la pantalla principal: abre una pantalla de la app. */
    var navigator: ((Screen) -> Unit)? = null
    /** Lo pone la actividad: pide el permiso de micrófono. */
    var permissionRequester: (() -> Unit)? = null

    internal lateinit var app: Context
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Respuesta que no debe callarse aunque hable Google Maps (radar, peligro). */
    @Volatile private var urgentReplyId: String? = null

    init {
        // Convivir con Google Maps: si Maps empieza a hablar mientras ella habla algo que no es urgente,
        // se calla y retoma la frase cuando Maps termina.
        scope.launch {
            com.cockpitf30.radio.NavDuck.guidance.collect {
                if (it) { mapsSpokeAt = System.currentTimeMillis(); yieldToMaps() } else mapsQuietAt = System.currentTimeMillis()
            }
        }
    }

    /** ¿Está hablando Google Maps (o lo ha hecho hace menos de [afterMs])? */
    private var mapsQuietAt = 0L
    /** Cuándo empezó a hablar Maps por última vez (para no tomar su voz por una orden). */
    @Volatile private var mapsSpokeAt = 0L

    /** ¿Ha sonado la voz de Maps desde [since]? */
    private fun mapsSpokeSince(since: Long): Boolean =
        com.cockpitf30.radio.NavDuck.guidance.value || mapsSpokeAt >= since || mapsQuietAt >= since
    internal fun mapsTalking(afterMs: Long = MAPS_AFTER_MS): Boolean {
        if (com.cockpitf30.radio.NavDuck.guidance.value) { mapsQuietAt = System.currentTimeMillis(); return true }
        return System.currentTimeMillis() - mapsQuietAt < afterMs
    }

    /** Espera (como mucho [maxMs]) a que Maps termine su indicación. */
    private suspend fun waitForMaps(maxMs: Long = 30_000L) {
        var w = 0L
        while (w < maxMs && mapsTalking()) { delay(200); w += 200 }
    }

    private fun yieldToMaps() {
        mapsQuietAt = System.currentTimeMillis()
        if (_state.value.phase != AssistantPhase.ANSWERING || !muted || replyId == urgentReplyId) return
        val rest = remainingText(_state.value.reply.orEmpty(), spokenPos)
        logState("habla Google Maps: me callo" + if (rest != null) " y luego sigo" else "")
        noteCut("habla Google Maps")
        unmuteJob?.cancel()
        listenAfterReply = 0
        stopSpeaking()
        SpeechPulse.speaking(false)
        muted = false
        resetRecognizer = true
        lastSpeechEndAt = System.currentTimeMillis()
        _state.update { it.copy(phase = AssistantPhase.WAITING, heard = null, followUp = false, paused = false, replyUntil = 0, speaking = false) }
        if (rest == null) return
        val seq = hushSeq
        scope.launch {
            delay(300)
            waitForMaps(60_000L)
            if (seq == hushSeq && (_state.value.phase == AssistantPhase.WAITING || _state.value.phase == AssistantPhase.NO_MODEL)) say(rest)
        }
    }
    internal var audioJob: Job? = null
    private var installJob: Job? = null
    @Volatile internal var model: Model? = null
    private val modelLock = Any()

    /** El modelo de Vosk, cargándolo si aún no está (una sola vez aunque lo pidan dos a la vez). */
    internal fun loadModel(): Model = model ?: synchronized(modelLock) {
        model ?: run {
            org.vosk.LibVosk.setLogLevel(org.vosk.LogLevel.WARNINGS)
            val t0 = System.currentTimeMillis()
            Model(VoiceModel.dir(app).absolutePath).also { model = it; logState("modelo de voz cargado en ${System.currentTimeMillis() - t0} ms") }
        }
    }

    /**
     * 1.0.101: carga el modelo de voz en segundo plano mientras se ve la intro larga (Avanzado), para
     * que el asistente escuche en cuanto acaba. Sin asistente, sin micro o sin modelo instalado, nada.
     */
    fun preloadModel(delayMs: Long = 0) {
        if (!::app.isInitialized) return
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            delay(delayMs)
            if (model != null || !settings().assistantEnabled || !hasMic() || !VoiceModel.isReady(app)) return@launch
            val th = Thread.currentThread()
            val old = th.priority
            runCatching {
                th.priority = Thread.MIN_PRIORITY + 1
                try { loadModel() } finally { th.priority = old }
            }.onFailure { logState("precarga del modelo de voz: ${it.message ?: it.javaClass.simpleName}") }
        }
    }
    internal var resumed = false

    @Volatile internal var muted = false
    /** Lo que suena por el altavoz frente a lo que oye el micro: para poder cortarla hablando encima. */
    internal val echoRef = EchoRef()
    /** Formato del audio de cada trozo que sintetiza el motor (para [echoRef]); 0 = no aprovechable. */
    internal val synthRate = java.util.concurrent.ConcurrentHashMap<String, Int>()
    /** Al cortarla por voz encima: meter en el reconocedor lo último que oyó (el principio de tu frase). */
    @Volatile internal var feedPreroll = false
    /** Cuándo calló por última vez y cuándo empezó a oírse lo que se está escuchando (para el eco). */
    @Volatile private var lastSpeechEndAt = 0L
    @Volatile internal var heardBeganAt = 0L
    @Volatile internal var resetRecognizer = false
    @Volatile internal var listenUntil = 0L

    /** Memoria de la conversación en curso. */
    internal val conversation = Conversation()
    /** Escuchando sin «Hola Athos» tras una respuesta. */
    internal var followUp = false
    /** Abrir la escucha sin «Hola Athos» al terminar de hablar (y durante cuánto). */
    internal var listenAfterReply = 0L
    /** Por dónde va hablando (carácter de la respuesta, lo dice el motor de voz). */
    @Volatile internal var spokenPos = 0
    /** Lo que quedó por decir al interrumpirla con «pausa» o «espera» (para «sigue»). */
    internal var pausedText: String? = null
    internal var pausedAt = 0L
    /** Gasolineras de la última respuesta, de la más cercana a la más lejana. */
    internal var nearStations: List<com.cockpitf30.fuel.NearStation> = emptyList()

    // Copiloto
    internal var copilotJob: Job? = null
    internal val copilotMemory = Copilot.Memory()
    internal var lastActivityAt = 0L
    internal var lastCopilotAt = 0L
    internal var copilotSnoozeUntil = 0L

    internal var tts: TextToSpeech? = null
    internal var ttsReady = false
    internal var google: SpeechRecognizer? = null
    internal var unmuteJob: Job? = null
    private var deferJob: Job? = null

    internal fun settings() = AppSettings(app)
    private fun hasMic() = ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Solo para capturas de pantalla en tests. */
    internal fun preview(s: AssistantState) { _state.value = s }

    /**
     * La app está en pantalla. Si no lo está pero el asistente sigue escuchando (encima de Maps),
     * las respuestas solo se dicen: no se cambia de pantalla salvo que se pida abrir una.
     */
    @Volatile var appVisible = false
        private set

    /** La app vuelve a estar en pantalla (o ha cambiado un ajuste / el permiso). */
    fun resume(context: Context) {
        appVisible = true
        contactsCache = null
        app = context.applicationContext
        scope.launch(Dispatchers.IO) { contactsCache = com.cockpitf30.system.Contacts.load(app).takeIf { it.isNotEmpty() } }
        resumed = true
        _humor.value = settings().assistantHumor
        if (Personality.userName == null) Personality.userName = com.cockpitf30.system.Profiles.callName(com.cockpitf30.system.Profiles.current(app))
        if (!recentLoaded) { recentLoaded = true; Personality.recent.load(settings().assistantRecentLines) }
        lastActivityAt = System.currentTimeMillis()
        initTts()
        refresh()
        startCopilot()
        // El reconocedor de Google se prepara ya (conectarse a su servicio tarda): así el pitido tras
        // «Hola Athoox» suena antes.
        scope.launch {
            delay(5_000)
            if (resumed && settings().commandsWithGoogle && googleAvailable()) recognizer()
        }
    }

    private var recentLoaded = false

    /**
     * La app sale de pantalla (Maps, Spotify…) pero el conductor quiere seguir usando «Hola Athos»:
     * el micrófono sigue abierto (lo permite el servicio en primer plano con tipo micrófono) y el
     * mini cockpit enseña lo que oye y responde.
     */
    fun background(context: Context) {
        if (!resumed) resume(context)
        appVisible = false
    }

    /** La app sale de pantalla: suelta el micrófono para no molestar a Maps, llamadas, etc. */
    fun pause() {
        noteCut("la app salió de pantalla (activa «Escuchar fuera de la app» para que siga)")
        appVisible = false
        resumed = false
        muted = false
        copilotJob?.cancel()
        copilotJob = null
        stopAudio()
        dropRecognizer()
        stopSpeaking()
        releaseTones()
        _state.update { it.copy(phase = AssistantPhase.PAUSED, level = 0f) }
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        app = context.applicationContext
        settings().assistantEnabled = enabled
        if (!enabled) {
            stopAudio()
            dropRecognizer()
        }
        refresh()
    }

    /** Pone el asistente en el estado que toca según ajustes, permiso y modelo. */
    internal fun refresh() {
        if (!::app.isInitialized) return
        val phase = _state.value.phase
        when {
            !settings().assistantEnabled -> set(AssistantPhase.OFF)
            !resumed -> set(AssistantPhase.PAUSED)
            !hasMic() -> set(AssistantPhase.NO_PERMISSION)
            !VoiceModel.isReady(app) -> install()
            audioJob?.isActive == true || google != null -> Unit
            phase == AssistantPhase.LOADING -> Unit
            // Cargar el modelo de Vosk pesa (CPU y recolector de basura): espera a que pasen la
            // presentación y el barrido de agujas, que si no dan tirones (y el vídeo de Athos).
            demoHold -> Unit
            !com.cockpitf30.ui.components.Startup.splashDone.value -> if (deferJob?.isActive != true) {
                deferJob = scope.launch { com.cockpitf30.ui.components.Startup.splashDone.first { it }; delay(4_500); refresh() }
            }
            else -> startAudio()
        }
    }

    internal fun set(phase: AssistantPhase) = _state.update { it.copy(phase = phase, level = if (phase == AssistantPhase.WAITING || phase == AssistantPhase.LISTENING) it.level else 0f) }

    private fun install() {
        if (installJob?.isActive == true) return
        _state.update { it.copy(phase = AssistantPhase.DOWNLOADING, progress = 0f, error = null) }
        installJob = scope.launch {
            val r = runCatching { VoiceModel.install(app) { p -> _state.update { it.copy(progress = p) } } }
            r.exceptionOrNull()?.let { e ->
                Log.w(TAG, "Descarga del modelo", e)
                _state.update { it.copy(phase = AssistantPhase.NO_MODEL, progress = null, error = e.message ?: e.javaClass.simpleName) }
                return@launch
            }
            _state.update { it.copy(progress = null) }
            refresh()
        }
    }

    // ---------------------------------------------------------------- Vosk (escucha continua)

    /**
     * Demo en curso (1.0.39): el asistente no escucha nada (ni «Athoox», ni el botón del volante,
     * ni la conversación seguida); solo habla lo que le manda la demo. Se apaga el micrófono y no
     * se vuelve a abrir hasta que acaba.
     */
    @Volatile var demoHold = false
        private set

    fun setDemoHold(on: Boolean) {
        if (demoHold == on) return
        demoHold = on
        if (!::app.isInitialized) return
        if (on) {
            logState("demo: no escucho hasta que acabe")
            listenUntil = 0
            followUp = false
            stopGoogle()
            stopAudio()
            _state.update { if (it.phase == AssistantPhase.LISTENING) it.copy(phase = AssistantPhase.WAITING, heard = null, followUp = false) else it.copy(followUp = false) }
        } else {
            logState("demo terminada: vuelvo a escuchar")
            refresh()
        }
    }

    internal var aecLogged = false

    /** El micrófono ha dejado de dar audio: hay que cerrarlo y abrirlo otra vez. */
    internal class MicLost(msg: String) : Exception(msg)

    /** Último fallo atendiendo una orden, con hora y lo último oído (Diagnóstico). */
    @Volatile var lastFailure: String? = null
        internal set

    /**
     * Un fallo al ejecutar una orden no debe matar la escucha (antes, tras un error, «Hola Athos» dejaba
     * de funcionar hasta reiniciar la app): se avisa y se vuelve a esperar.
     */
    internal inline fun safely(what: String, block: () -> Unit) {
        try { block() } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "Fallo en $what", e)
            listenUntil = 0
            followUp = false
            muted = false
            resetRecognizer = true
            val err = "$what: ${e.message ?: e.javaClass.simpleName}"
            lastFailure = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date()) + " · " + err +
                " · oído «${_state.value.lastText.orEmpty()}»" + if (appVisible) "" else " (con otra app delante)"
            // Encima de Maps un «algo ha fallado» solo distrae: se recupera en silencio y queda en Diagnóstico.
            if (appVisible) _state.update { it.copy(phase = AssistantPhase.WAITING, heard = null, followUp = false, paused = false, reply = "Algo ha fallado. Vuelve a intentarlo", replyAt = System.currentTimeMillis(), error = err) }
            else _state.update { it.copy(phase = AssistantPhase.WAITING, heard = null, followUp = false, paused = false, error = err) }
        }
    }

    internal const val ECHO_WINDOW = EchoGate.WINDOW

    internal fun onPartial(text: String) {
        when (_state.value.phase) {
            AssistantPhase.WAITING -> {
                // Con resultados parciales se activaba sin decir «Hola Athos»: solo en sensibilidad alta.
                if (settings().wakeSensitivity < 2) return
                // Por parciales, solo «hola Athoox»: el nombre suelto pasa por la confianza de la frase.
                val rest = VoiceCommands.afterWakeWord(text, solo = false) ?: return
                wake()
                if (rest.isNotBlank()) _state.update { it.copy(heard = rest) }
            }
            AssistantPhase.LISTENING -> {
                if (heardBeganAt == 0L) heardBeganAt = System.currentTimeMillis()
                _state.update { it.copy(heard = VoiceCommands.stripWakeWords(VoiceCommands.afterWakeWord(text) ?: text).ifBlank { null }) }
            }
            else -> Unit
        }
    }

    internal fun onFinal(text: String) {
        when (_state.value.phase) {
            AssistantPhase.WAITING -> {
                val rest = VoiceCommands.afterWakeWord(text) ?: return
                // «Hola Athoox, rendimiento» de un tirón: solo las órdenes rápidas de pantalla (una palabra,
                // que el modelo pequeño no confunde). Lo demás lo escucha Google tras el pitido: antes se
                // ejecutaba lo que hubiera entendido Vosk, que a menudo era otra cosa.
                if (rest.isBlank() || (useGoogle() && VoiceCommands.quick(rest) == null)) wake() else execute(rest)
            }
            AssistantPhase.LISTENING -> {
                val rest = VoiceCommands.stripWakeWords(VoiceCommands.afterWakeWord(text) ?: text)
                if (rest.isNotBlank()) execute(rest, followUp)
            }
            else -> Unit
        }
    }

    // ---------------------------------------------------------------- conductores (por la llave)

    /** Reconocido al arrancar (móvil o voz): pasa a su perfil si hace falta y lo dice. */
    fun identified(context: Context, p: com.cockpitf30.system.Profile, how: com.cockpitf30.system.DriverId.How) {
        app = context.applicationContext
        val cur = com.cockpitf30.system.Profiles.current(app)
        if (p.id != cur.id && p.name.isNotBlank()) {
            saveRecent()
            com.cockpitf30.system.Profiles.switchTo(app, p.name)
            loadProfileState()
        }
        com.cockpitf30.system.DriverId.greeting.value = com.cockpitf30.system.DriverId.Greeting(p.id, p.name, p.capi, how)
        if (p.id != cur.id) announceIfFree(welcome(p.name, "Te he reconocido ${how.text}."))
    }

    /**
     * 1.0.84: se ha arrancado con una llave que no es de ningún conductor. Sin modo invitado: se sigue
     * con el último perfil y la pantalla pregunta de quién es la llave (usuario nuevo o uno que ya existe).
     */
    fun unknownKey(context: Context) {
        app = context.applicationContext
        com.cockpitf30.system.DriverId.greeting.value = null
        announceIfFree("Esta llave es nueva para mí. Dime en la pantalla de quién es y guardaré con ella sus ajustes.")
    }

    /**
     * Pantalla «Llave nueva»: la llave de este arranque es de [name]. Pasa a su perfil (lo crea, con los
     * ajustes de fábrica, si no existe) y le asocia la llave, para entrar directamente la próxima vez.
     */
    fun newKeyOwner(context: Context, name: String) {
        app = context.applicationContext
        com.cockpitf30.system.DriverId.newKey.value = false
        val existed = com.cockpitf30.system.Profiles.find(app, name) != null
        switchUser(name)
        val now = com.cockpitf30.system.Profiles.current(app)
        com.cockpitf30.system.CarKey.associate(app, now.id)
        com.cockpitf30.system.DriverId.greeting.value = com.cockpitf30.system.DriverId.Greeting(now.id, now.name, now.capi, com.cockpitf30.system.DriverId.How.KEY)
        announceIfFree(
            if (existed) "Hecho, ${now.name}. Esta llave ya es tuya: la próxima vez entrarás directamente con tus ajustes."
            else "Encantado, ${now.name}. He creado tu usuario y lo he unido a esta llave: la próxima vez entrarás directamente con tus ajustes.",
        )
    }

    /** Ajustes › Usuarios: se ha cambiado el nombre del perfil actual. */
    fun renamed(context: Context) {
        app = context.applicationContext
        Personality.userName = com.cockpitf30.system.Profiles.callName(com.cockpitf30.system.Profiles.current(app))
        profileVersion.value++
    }

    /** Ajustes: se ha cambiado algo que lee el bucle del micrófono al abrirse. */
    fun restartListening(context: Context) {
        app = context.applicationContext
        if (audioJob?.isActive == true && _state.value.phase != AssistantPhase.ANSWERING) startAudio(quiet = true)
    }

    /** «No soy yo»: los conductores se cambian en Ajustes › Usuarios (sin voz). */
    fun askWho(context: Context, atStart: Boolean = false) {
        app = context.applicationContext
        if (atStart) return
        com.cockpitf30.system.DriverId.greeting.value = null
        com.cockpitf30.ui.screens.SettingsNav.pending = com.cockpitf30.ui.screens.SettingsSection.USERS
        navigator?.invoke(Screen.SETTINGS)
    }

    internal fun onListenTimeout() {
        if (_state.value.phase != AssistantPhase.LISTENING) return
        if (autoResume) {
            autoResume = false
            val rest = pausedText?.takeIf { System.currentTimeMillis() - pausedAt < 60_000L }
            pausedText = null
            echoRef.falseAlarm()
            if (rest != null) { logState("nadie dijo nada: sigo"); say(rest); return }
        }
        if (followUp) {
            // Fin de la conversación seguida: sin «No te he oído», que no se ha preguntado nada.
            followUp = false
            _state.update { it.copy(phase = AssistantPhase.WAITING, heard = null, engine = null, followUp = false, paused = false) }
            return
        }
        _state.update { it.copy(phase = AssistantPhase.WAITING, heard = null, reply = "No te he oído", replyAt = System.currentTimeMillis(), engine = null) }
    }

    /** Tras «Hola Athoox» siguió hablando sin esperar al pitido: esa orden no se ha podido oír. */
    @Volatile internal var spokeAfterWake = false

    /** «Hola Athos»: pitido y a escuchar la orden. */
    private fun wake() {
        if (demoHold) return
        ignoredInFollowUp = 0
        val spoke = spokeAfterWake
        spokeAfterWake = false
        // Las órdenes las entiende mucho mejor el reconocedor de Google (si la radio lo tiene); Vosk
        // solo escucha «Hola Athos» y las interrupciones.
        if (useGoogle()) {
            listenWithGoogle()
            // 1.0.100: lo dicho de un tirón tras el nombre no lo oye nadie (Vosk solo conoce «Hola Athoox» y
            // Google aún no estaba abierto). Antes solo pitaba y a los 8 s «No te he oído»: ahora lo pide en pantalla.
            if (spoke) {
                logState("siguió hablando tras «Hola Athoox» sin esperar al pitido: se pide repetir")
                val now = System.currentTimeMillis()
                _state.update { it.copy(reply = "Dímelo otra vez, después del pitido", replyAt = now, replyUntil = now + 5_000) }
            }
            return
        }
        followUp = false
        heardBeganAt = 0L
        listenUntil = System.currentTimeMillis() + LISTEN_MS
        _state.update { it.copy(phase = AssistantPhase.LISTENING, heard = null, reply = null, engine = "Vosk", followUp = false, paused = false) }
        beep()
    }

    internal fun beep() { tone(loud = true)?.let { runCatching { it.startTone(ToneGenerator.TONE_PROP_BEEP2, 150) } } }

    /** Aviso suave de «ya te escucho» en la conversación seguida (antes no había ninguno y se hablaba antes de tiempo). */
    internal fun cue() { tone(loud = false)?.let { runCatching { it.startTone(ToneGenerator.TONE_PROP_BEEP, 60) } } }

    /**
     * 1.0.86: los dos tonos se crean una vez y se reutilizan. Antes se creaba un ToneGenerator (con su
     * AudioTrack) en cada pitido: en la radio eso retrasaba el pitido justo cuando ya se podía hablar.
     */
    private var beepTone: ToneGenerator? = null
    private var cueTone: ToneGenerator? = null
    private fun tone(loud: Boolean): ToneGenerator? = runCatching {
        if (loud) beepTone ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70).also { beepTone = it }
        else cueTone ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35).also { cueTone = it }
    }.getOrNull()
    private fun releaseTones() {
        beepTone?.let { runCatching { it.release() } }; beepTone = null
        cueTone?.let { runCatching { it.release() } }; cueTone = null
    }

    // ---------------------------------------------------------------- toque en la tarjeta

    /** Tocar la tarjeta: atender una orden ya, sin «Hola Athos». */
    fun tap(context: Context) {
        app = context.applicationContext
        if (demoHold) { logState("demo: toque ignorado (no escucho durante la demo)"); return }
        when (_state.value.phase) {
            AssistantPhase.WAITING, AssistantPhase.ANSWERING -> {
                noteCut("tocaste el asistente")
                if (_state.value.phase == AssistantPhase.ANSWERING) hush("tocaste la tarjeta")
                stopSpeaking()
                muted = false
                resetRecognizer = true
                wake()
            }
            AssistantPhase.LISTENING -> {
                // Segundo toque: cancelar.
                listenUntil = 0
                followUp = false
                stopGoogle()
                _state.update { it.copy(phase = AssistantPhase.WAITING, heard = null, reply = null, followUp = false, paused = false) }
                refresh()
            }
            AssistantPhase.NO_PERMISSION -> permissionRequester?.invoke()
            AssistantPhase.OFF -> setEnabled(context, true)
            else -> {
                // Sin modelo todavía: Google si lo hay; y reintentar la descarga si falló.
                if (_state.value.phase == AssistantPhase.NO_MODEL) install()
                if (!hasMic()) permissionRequester?.invoke() else listenWithGoogle()
            }
        }
    }

    fun googleAvailable(): Boolean = ::app.isInitialized && runCatching { SpeechRecognizer.isRecognitionAvailable(app) }.getOrDefault(false)

    /** Registro de lo que hace el asistente (Diagnóstico): fase, motor y micrófono, con hora. */
    private val _stateLog = MutableStateFlow<List<String>>(emptyList())
    val stateLog: StateFlow<List<String>> = _stateLog.asStateFlow()

    internal fun logState(what: String) {
        val line = java.text.SimpleDateFormat("HH:mm:ss.S", java.util.Locale.getDefault()).format(java.util.Date()) + " · " + what
        _stateLog.update { (listOf(line) + it).take(25) }
    }

    init {
        // Cada cambio de fase queda apuntado, con el motor y si Vosk tiene el micrófono.
        scope.launch {
            _state.map { Triple(it.phase, it.engine, it.followUp) }.distinctUntilChanged().collect { (p, e, f) ->
                logState("$p" + (e?.let { " · $it" } ?: "") + (if (f) " · seguida" else "") + if (audioJob?.isActive == true) " · micro Vosk" else " · sin micro Vosk")
            }
        }
    }

    /** Cuándo se pidió escuchar con Google (para medir lo que tarda en estar listo). */
    internal var googleAskedAt = 0L
    /** Sesión de escucha de Google en curso: los avisos de una anterior se ignoran. */
    internal var googleSession = 0

    internal var quickJob: kotlinx.coroutines.Job? = null

    /** El reconocedor de Google, creado una vez y reutilizado (conectarse a su servicio cada vez tardaba). */
    internal var recognizer: SpeechRecognizer? = null

    internal fun recognizer(): SpeechRecognizer? = recognizer
        ?: runCatching { SpeechRecognizer.createSpeechRecognizer(app) }.onFailure { Log.w(TAG, "Reconocedor", it) }.getOrNull()?.also { recognizer = it }

    /** Frases sueltas ignoradas seguidas en la escucha seguida (eco, ruido). */
    private var ignoredInFollowUp = 0

    /** Estamos contestando dentro de una conversación seguida: cambia el «no te he entendido» por charla. */
    @Volatile internal var replyingInFollowUp = false

    internal fun execute(text: String, inFollowUp: Boolean = false, listen: Boolean = true) {
        val wasAuto = autoResume
        autoResume = false
        listenUntil = 0
        followUp = false
        replyingInFollowUp = inFollowUp
        val now = System.currentTimeMillis()
        val waitingAnswer = conversation.pending != null
        val command = webRoute(conversation.resolve(text, now), text, inFollowUp)
        Log.i(TAG, "«$text» -> $command")
        logState("«${text.take(40)}» → ${command.javaClass.simpleName}")
        val words = VoiceCommands.normalize(text).split(' ').count { it.isNotBlank() }
        // En la escucha seguida se descarta lo suelto (ruido, la radio); una frase de verdad se contesta.
        // Lo oído justo después de hablar puede ser el final de su propia voz (en una tablet el altavoz
        // sigue sonando cuando el motor ya dice que ha terminado): contestarlo cortaba la respuesta.
        // Solo puede ser su eco si empezó a oírse justo al callarse: antes una pregunta de verdad que
        // repetía palabras de la respuesta («llévame a la gasolinera más cercana») se tiraba como eco.
        val soonAfter = heardBeganAt == 0L || heardBeganAt - lastSpeechEndAt < ECHO_WINDOW_MS
        val echo = inFollowUp && !waitingAnswer && command !is Command.Cancel && soonAfter &&
            (VoiceCommands.isEcho(text, lastSaid) || VoiceCommands.normalize(text) == VoiceCommands.normalize(lastSaid))
        if (echo) Log.i(TAG, "Eco de su propia voz, se ignora: «$text»")
        // La voz de Google Maps («en 300 metros gire a la derecha») no es una orden: se ignora si Maps
        // ha hablado mientras se escuchaba (en la escucha seguida, cualquier cosa; tras «Hola Athoox»,
        // lo que suena a indicación) o si en la escucha seguida suena a indicación aunque no se haya visto a Maps.
        val listenFrom = (if (heardBeganAt > 0L) heardBeganAt else now - 8_000L) - 1_500L
        val guidanceLike = VoiceCommands.looksLikeGuidance(text)
        val mapsVoice = command !is Command.Cancel && (
            (mapsSpokeSince(listenFrom) && ((inFollowUp && !waitingAnswer) || guidanceLike)) ||
            (inFollowUp && !waitingAnswer && guidanceLike))
        if (mapsVoice) {
            logState("voz de Google Maps, no es una orden: «${text.take(40)}»")
            if (inFollowUp && listen && canListen() && ignoredInFollowUp < 2) {
                ignoredInFollowUp++
                keepListening(followMs().coerceAtLeast(4_000L))
            } else _state.update { it.copy(phase = AssistantPhase.WAITING, heard = null, followUp = false, paused = false) }
            return
        }
        if (echo || inFollowUp && !waitingAnswer && ((command is Command.Unknown && words < 3) || command == Command.Yes || command == Command.Another)) {
            // Sin «Hola Athos» y sin sentido: será la radio o alguien hablando. No se contesta.
            // Si se había callado por esa voz, sigue donde iba.
            if (wasAuto) { echoRef.falseAlarm(); pausedText?.let { rest -> pausedText = null; logState("no era una orden: sigo"); say(rest); return } }
            // Un trozo de su propio eco o un ruido no acaba la conversación: se sigue escuchando
            // (hasta dos veces seguidas, para que la radio o una charla no la tengan abierta siempre).
            // Antes se cerraba aquí y la charla se cortaba a los dos o tres turnos.
            if (inFollowUp && listen && ignoredInFollowUp < 2 && canListen()) {
                ignoredInFollowUp++
                logState("seguida: «${text.take(30)}» ignorado, sigo escuchando")
                keepListening(followMs().coerceAtLeast(4_000L))
                return
            }
            ignoredInFollowUp = 0
            _state.update { it.copy(phase = AssistantPhase.WAITING, heard = null, followUp = false, paused = false) }
            return
        }
        ignoredInFollowUp = 0
        if (wasAuto) echoRef.trueAlarm()
        _state.update { it.copy(heard = text, followUp = false, paused = false) }
        if (command == Command.Cancel || command == Command.Quiet || command == Command.No || command is Command.Shutdown) hush("«$text»")
        lastActivityAt = now
        val quick = command is Command.Open && VoiceCommands.quick(text) != null
        val denied = command is Command.Open && command.screen == Screen.DIAGNOSTICS && !com.cockpitf30.system.Profiles.current(app).capi
        var reply = perform(command, now)
        // Orden rápida: la confirmación corta y sin broma, para poder decir enseguida la siguiente.
        // Al estilo TARS: «Entendido, Capi, pongo ajustes».
        if (quick && command is Command.Open && !denied) shortName(command.screen)?.let { reply = Personality.ack(humor()) + ", pongo " + Personality.lowerFirst(it) }
        else if (!denied && acknowledges(command)) reply = Personality.acknowledged(reply, humor())
        val repeatable = command is Command.Info || command is Command.WeatherDay
        if (repeatable && conversation.askedRecently(command, now) && kotlin.random.Random.nextDouble() < Personality.jokeChance(humor())) {
            reply = Personality.line("again") + " " + reply
        }
        conversation.record(text, command, reply, now)
        saveRecent()
        val ends = command == Command.Cancel || command == Command.Thanks || command == Command.No || command == Command.Quiet || command is Command.Shutdown ||
            command == Command.TourInfo || command == Command.AboutThat || command == Command.Intro ||
            command is Command.Navigate || command is Command.Call || command == Command.Maps || command == Command.CloseMaps || command == Command.Music ||
            command is Command.AskGoogle || (command is Command.Station && command.action == StationAction.GO) ||
            command is Command.RadioPlay || command == Command.RadioStop || command is Command.RadioNext || command is Command.RadioVolume
        // Si ha preguntado algo («¿te llevo?»), se espera la respuesta un poco más.
        val asked = conversation.pending != null || reply.trimEnd().endsWith("?")
        // Tras abrir una pantalla se sigue escuchando siempre (aunque la escucha seguida esté
        // desactivada): «rendimiento»… «radares»… «ruta» sin repetir «Hola Athoox».
        val screen = command is Command.Open && command.screen != Screen.VEHICLE
        // Explicación por entregas: tras «¿Sigo?» se escucha el «sí» aunque la orden normalmente no siga escuchando.
        val more = (conversation.pending as? Pending.Confirm)?.yes == Command.Resume
        say(reply, listenAfter = when {
            !listen -> 0L
            more -> maxOf(followMs(), ASKED_MS)
            ends -> 0L
            screen -> maxOf(followMs(), SCREEN_FOLLOW_MS)
            !settings().assistantFollowUp -> 0L
            asked -> maxOf(followMs(), ASKED_MS)
            else -> followMs()
        })
    }

    /**
     * 1.0.100: lo que no es una orden del coche pero sí una pregunta o una petición de información va
     * directo a la web (Gemini, Google o Wikipedia), sin el «¿quieres que se lo pregunte a Google?» de
     * antes, que obligaba a otro pitido y un «sí». Tras «Hola Athoox», una frase larga (4+ palabras) que no
     * se entiende también se le pasa a Gemini si hay clave y conexión, en vez de «no te he oído bien».
     * En la escucha seguida las frases que no son preguntas siguen siendo charla (o se ignoran si son ruido).
     */
    internal fun webRoute(c: Command, text: String, inFollowUp: Boolean): Command {
        if (c is Command.InfoAbout) return Command.AskGoogle(c.topic)
        if (c !is Command.Unknown) return c
        if (com.cockpitf30.nav.TrafficInfo.roadQuestion(c.text) != null) return c
        val words = VoiceCommands.normalize(text).split(' ').count { it.isNotBlank() }
        if (words >= 3 && VoiceCommands.isRealQuestion(text)) return Command.AskGoogle(text.trim())
        val st = settings()
        if (!inFollowUp && words >= 4 && useGoogle() && (st.assistantAnswerKey ?: st.assistantCloudKey) != null && online()) return Command.AskGoogle(text.trim())
        return c
    }

    /** Ajustes › Usuarios: alguien ha pulsado «Borrar» en el Capi. */
    fun refuseCapiDelete(context: Context) {
        app = context.applicationContext
        com.cockpitf30.ui.components.AmbientLight.alarm()
        announceIfFree(CapiLines.refusal(humor()))
    }

    /** Ajustes › Usuarios: el Capi ha borrado su cuenta con el PIN. */
    fun capiDeleted(context: Context) {
        app = context.applicationContext
        val now = com.cockpitf30.system.Profiles.current(app)
        Personality.userName = com.cockpitf30.system.Profiles.callName(now)
        _humor.value = settings().assistantHumor
        Personality.recent.load(settings().assistantRecentLines)
        com.cockpitf30.ui.theme.DriveModes.load(app)
        com.cockpitf30.radio.Radio.reloadProfile()
        profileVersion.value++
        announceIfFree(
            if (now.name.isBlank()) "Cuenta de Zeus borrada. Empiezo de cero: el primero que me diga su nombre será el nuevo Zeus."
            else "Cuenta borrada. Ahora Zeus es ${now.name}. Ha sido un honor."
        )
    }

    /** Ajustes › Usuarios: borra un perfil y lo dice. */
    fun deleteUserFromSettings(context: Context, id: String) {
        app = context.applicationContext
        val name = com.cockpitf30.system.Profiles.list(app).firstOrNull { it.id == id }?.name
        if (com.cockpitf30.system.Profiles.delete(app, id)) {
            profileVersion.value++
            name?.takeIf { it.isNotBlank() }?.let { announceIfFree("He borrado a $it.") }
        }
    }

    /** Sube al cambiar de conductor: Ajustes se vuelve a leer. */
    val profileVersion = MutableStateFlow(0)

    /** Ajustes › Conductor: cambia de usuario y lo dice. */
    /** Ajustes › Usuarios: «Usar este perfil». [trusted] si ya se ha comprobado (PIN del admin). */
    fun selectUser(context: Context, name: String, trusted: Boolean = false) {
        app = context.applicationContext
        val text = switchUser(name)
        announceIfFree(text)
    }

    internal const val USERS_BY_KEY = "Te reconozco por la llave del coche. Los conductores se crean y se cambian en Ajustes, Usuarios."

    internal fun saveRecent() { runCatching { settings().assistantRecentLines = Personality.recent.save() } }

    /**
     * Abre una pantalla de la app. Fuera de la app (encima de Maps) solo si se ha pedido
     * expresamente ([force]); las consultas («¿cuánta gasolina?») se contestan sin quitar el mapa.
     */
    internal fun open(screen: Screen, force: Boolean = false) {
        if (appVisible) { navigator?.invoke(screen); return }
        if (!force) return
        if (screen == Screen.VEHICLE) { navigator?.invoke(screen); return }
        // Ya, sin esperar a que acabe de hablar (la voz no depende de la pantalla).
        com.cockpitf30.ui.MainActivity.show(app, screen)
    }

    /**
     * Aviso hablado que no viene de una orden (p. ej. un radar): solo con la app en pantalla y si
     * no se está escuchando al conductor en ese momento.
     */
    fun announce(text: String, urgent: Boolean = false, important: Boolean = urgent, onSaid: (() -> Unit)? = null) {
        // En silencio («desconecta», «cállate media hora») solo se dice lo importante (radares, peligros).
        if (!important && Silence.active()) return
        scope.launch {
            // Si el motor de voz aún arranca (justo al encender), se espera un poco en vez de
            // enseñar el subtítulo sin voz.
            if (!ttsReady && ::app.isInitialized) {
                initTts()
                var w = 0L
                while (!ttsReady && w < TTS_WAIT_MS && _tts.value == TtsStatus.STARTING) { delay(100); w += 100 }
            }
            // Mientras habla Google Maps no se le pisa: lo importante espera poco, lo demás a que acabe.
            if (!urgent && mapsTalking()) waitForMaps(if (important) 8_000L else 30_000L)
            if (urgent && _state.value.phase != AssistantPhase.ANSWERING) {
                // Un radar se dice siempre: aunque la app esté detrás (Maps) o se esté escuchando.
                // Antes se descartaba en esos casos y el halo se ponía rojo sin aviso hablado.
                logState("aviso urgente: «${text.take(40)}»" + if (!resumed) " (app detrás)" else "")
                conversation.record(null, null, text, System.currentTimeMillis())
                say(text)
                urgentReplyId = replyId
                onSaid?.invoke()
                return@launch
            }
            if (!urgent && (!resumed || _state.value.phase == AssistantPhase.LISTENING)) {
                logState("aviso descartado (${if (!resumed) "app fuera de pantalla" else "escuchando"}): «${text.take(30)}»")
                return@launch
            }
            if (_state.value.phase == AssistantPhase.ANSWERING) {
                if (urgent) {
                    // Un radar no espera: corta lo que estaba diciendo, lo dice y luego sigue donde iba.
                    val rest = remainingText(_state.value.reply.orEmpty(), spokenPos)
                    noteCut("aviso urgente: «${text.take(40)}»")
                    conversation.record(null, null, text, System.currentTimeMillis())
                    say(text)
                    urgentReplyId = replyId
                    if (rest != null) sayWhenFree(rest, replyId)
                    return@launch
                }
                // Antes un aviso (radar, briefing…) cortaba a medias lo que estaba diciendo, por ejemplo
                // la explicación de un sitio turístico: ahora espera a que termine.
                var waited = 0L
                while (waited < ANNOUNCE_WAIT_MS && _state.value.phase == AssistantPhase.ANSWERING) { delay(300); waited += 300 }
                if (!resumed || _state.value.phase != AssistantPhase.WAITING && _state.value.phase != AssistantPhase.NO_MODEL) {
                    logState("aviso descartado (ocupado): «${text.take(30)}»")
                    return@launch
                }
            }
            // Aviso largo (un sitio turístico): por entregas, y escucha el «sí» para seguir.
            val (part, more) = if (important) text to false else instalment(text, System.currentTimeMillis())
            conversation.record(null, null, part, System.currentTimeMillis())
            say(part, listenAfter = if (more) maxOf(followMs(), ASKED_MS) else 0L)
            onSaid?.invoke()
        }
    }

    /**
     * Explicaciones largas (turismo, Wikipedia, «háblame de eso») por entregas: dos o tres frases y
     * «¿Sigo?». Así no hace falta cortarla (con «interrumpir» apagado costaba mucho): si no dices «sí»
     * o «sigue», se calla sola. Devuelve el trozo a decir y si queda más.
     */
    internal fun instalment(text: String, now: Long): Pair<String, Boolean> {
        if (text.length <= INSTALMENT_MIN) return text to false
        val parts = SpeechChunks.split(text)
        val first = StringBuilder()
        var i = 0
        while (i < parts.size && (i == 0 || first.length + parts[i].length <= INSTALMENT_CHARS)) {
            if (first.isNotEmpty()) first.append(' ')
            first.append(parts[i]); i++
        }
        if (i >= parts.size || parts.drop(i).sumOf { it.length } < 60) return text to false
        pausedText = parts.drop(i).joinToString(" ")
        pausedAt = now
        conversation.ask(Pending.Confirm(Command.Resume), now)
        return "$first ${MORE_PROMPT.random()}" to true
    }

    private const val INSTALMENT_MIN = 320
    private const val INSTALMENT_CHARS = 230
    private val MORE_PROMPT = listOf("¿Sigo?", "¿Te cuento más?", "¿Quieres que siga?")

    /**
     * Modo demo: contesta como si hubiera oído [text] (sin micrófono), con la misma lógica que una
     * orden de verdad, pero sin quedarse escuchando después.
     */
    fun demoAsk(text: String) {
        if (!::app.isInitialized) return
        scope.launch {
            if (!ttsReady) {
                initTts()
                var w = 0L
                while (!ttsReady && w < TTS_WAIT_MS && _tts.value == TtsStatus.STARTING) { delay(100); w += 100 }
            }
            logState("demo: «$text»")
            execute(text, listen = false)
        }
    }

    /** Para que otros módulos (briefing) dejen constancia en Diagnóstico. */
    fun note(what: String) = logState(what)

    /** Contexto para avisar sin pantalla (radares desde el servicio). */
    fun attach(context: Context) {
        if (!::app.isInitialized) app = context.applicationContext
    }

    /**
     * Arranca el motor de voz al encender (mientras se ve la imagen de inicio) y le hace sintetizar
     * una palabra a un fichero, sin sonido: así carga la voz y el briefing suena al instante. Antes
     * el motor se iniciaba al mostrarse la app y la primera frase tardaba varios segundos.
     */
    fun warmUp(context: Context) {
        attach(context)
        scope.launch {
            initTts()
            var w = 0L
            while (!ttsReady && w < 15_000 && _tts.value == TtsStatus.STARTING) { delay(100); w += 100 }
            val t = tts ?: return@launch
            if (!ttsReady) { logState("voz: no lista para precalentar (${_tts.value.text})"); return@launch }
            val f = java.io.File(app.cacheDir, "warmup.wav")
            val started = System.currentTimeMillis()
            runCatching { t.synthesizeToFile("Hola.", Bundle(), f, "warmup") }
            logState("voz precalentada (motor listo en ${w} ms)")
            // Sin aviso de fin para «warmup»: se borra luego.
            delay(10_000)
            if (System.currentTimeMillis() - started >= 10_000) f.delete()
        }
    }

    /**
     * Una respuesta que llega después (p. ej. el resumen de Wikipedia que se estaba descargando):
     * espera a que acabe lo que está diciendo, sin cortarlo, y no se mete si ya se está con otra orden.
     */
    internal fun sayLater(text: String, seq: Int = hushSeq, listenAfter: Long = 0L) = scope.launch {
        if (seq != hushSeq) { logState("descartado (me mandaste callar): «${text.take(30)}»"); return@launch }
        // 1.0.99: también espera si estás dando otra orden (antes, si la respuesta llegaba justo entonces,
        // se perdía sin decir nada ni dejar rastro).
        fun free(p: AssistantPhase) = p == AssistantPhase.WAITING || p == AssistantPhase.NO_MODEL ||
            (p == AssistantPhase.LISTENING && followUp && _state.value.heard == null)
        var waited = 0L
        while (waited < ANNOUNCE_WAIT_MS && seq == hushSeq &&
            (_state.value.phase == AssistantPhase.ANSWERING || (_state.value.phase == AssistantPhase.LISTENING && !free(_state.value.phase)))) {
            delay(300); waited += 300
        }
        waitForMaps()
        val p = _state.value.phase
        if (seq != hushSeq) { logState("descartado (me mandaste callar): «${text.take(30)}»"); return@launch }
        if (!free(p)) { logState("descartado (${if (p == AssistantPhase.PAUSED) "app fuera de pantalla" else "ocupado: $p"}): «${text.take(30)}»"); return@launch }
        run {
            // Explicación larga: por entregas, «¿Sigo?» y escucha un momento el «sí» (sin «Hola Athoox»).
            val (part, more) = instalment(text, System.currentTimeMillis())
            conversation.record(null, Command.TourInfo, part, System.currentTimeMillis())
            // Tras una explicación larga no se queda escuchando: «Hola Athoox» si quieres algo más
            // (salvo en la charla, que sigue escuchando como una conversación).
            say(part, listenAfter = if (more) maxOf(followMs(), ASKED_MS) else listenAfter)
        }
    }

    /** Dice [text] cuando acabe la frase [afterId] (si entretanto no ha empezado otra ni se escucha). */
    private fun sayWhenFree(text: String, afterId: String) = scope.launch {
        val seq = hushSeq
        var waited = 0L
        while (waited < ANNOUNCE_WAIT_MS && replyId == afterId && _state.value.phase == AssistantPhase.ANSWERING) { delay(300); waited += 300 }
        waitForMaps()
        val p = _state.value.phase
        if (seq == hushSeq && replyId == afterId && resumed && (p == AssistantPhase.WAITING || p == AssistantPhase.NO_MODEL)) say(text)
    }

    /** Último corte de una frase a medias y por qué (Diagnóstico), para encontrar cortes raros. */
    @Volatile var lastCut: String? = null; private set

    internal fun noteCut(why: String) {
        if (_state.value.phase != AssistantPhase.ANSWERING) return
        val said = _state.value.reply.orEmpty()
        val pos = spokenPos
        lastCut = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date()) + " · " + why +
            " · iba por " + (if (pos > 0) "${pos}/${said.length}" else "?/${said.length}") + " letras de «${said.take(40)}…»"
        Log.i(TAG, "Corte: $lastCut")
    }

    /**
     * Aviso en ruta: como [announce], pero si el asistente está escuchando o hablando devuelve false
     * para que se intente un poco después (y no corte lo que se está diciendo).
     */
    /** Llegada a casa: la frase en cuanto no esté escuchando ni hablando (hasta un minuto). Se dice aunque Maps esté delante. */
    fun greetHome() {
        scope.launch {
            repeat(30) {
                val phase = _state.value.phase
                if (phase != AssistantPhase.LISTENING && phase != AssistantPhase.ANSWERING) {
                    announce(Personality.line("home.arrived"), urgent = true, important = false)
                    return@launch
                }
                delay(2_000)
            }
        }
    }

    fun announceIfFree(text: String, important: Boolean = false): Boolean {
        // En silencio, lo que no es importante se da por dicho (el aviso se ve igual en pantalla).
        if (!important && Silence.active()) return true
        val phase = _state.value.phase
        if (phase == AssistantPhase.LISTENING || phase == AssistantPhase.ANSWERING) return false
        announce(text, important = important)
        return true
    }

    /** La agenda leída (se relee al reanudar la app, por si se conectó otro móvil). */
    @Volatile internal var contactsCache: List<com.cockpitf30.system.Contact>? = null

    /** Diagnóstico: olvidar el nombre del conductor, la conversación y las frases ya dichas. */
    fun forgetMemory(context: Context) {
        app = context.applicationContext
        Personality.userName = null
        Personality.recent.clear()
        conversation.forget()
        settings().assistantUserName = null
        settings().assistantRecentLines = null
    }

    /** Diagnóstico: que el copiloto diga algo ya. */
    fun copilotNow(context: Context) {
        app = context.applicationContext
        copilotTick(force = true)
    }

    /** Fin de silencio que ya se ha anunciado (para decirlo una sola vez). */
    internal var silenceEndSeen = 0L

    /** Aviso de consulta externa: «Se lo pregunto a Gemini: …». %1$s = a quién, %2$s = la pregunta. */
    internal val ASKING = listOf("Se lo pregunto a %1\$s: %2\$s.", "Consulto a %1\$s: %2\$s.", "Le pregunto a %1\$s: %2\$s.")
    internal val WILL_TELL = listOf("Te aviso en cuanto lo tenga.", "Te lo cuento en cuanto conteste.", "En unos segundos te digo.")
    internal val STILL = listOf("Sigue buscando, un momento.", "Está tardando un poco, sigo esperando.", "Todavía nada, dame un segundo más.")
    internal val READY = listOf("Ya lo tengo.", "Ya está.", "Ya ha contestado.")

    /** Prueba de Ajustes: el tráfico en la A-4. */
    fun testTraffic(context: Context) {
        attach(context)
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { com.cockpitf30.nav.TrafficInfo.spokenFor("A-4") }.getOrNull() }
            say(text ?: ("No he podido consultar la DGT" + (com.cockpitf30.nav.TrafficInfo.lastError?.let { ": $it" } ?: "")))
        }
    }

    /** Prueba de Ajustes: pregunta algo fijo y lo lee. */
    fun testWebAnswer(context: Context) {
        attach(context)
        scope.launch {
            val a = withContext(Dispatchers.IO) { runCatching { webAnswer("¿Qué tiempo hará mañana en Chipiona?") }.getOrNull() }
            say(a?.let { "${it.source}: ${it.text}" } ?: ("Sin respuesta" + (WebAnswer.serpError?.let { ". Error de SerpApi: $it" } ?: "") +
                (WebAnswer.lastError?.let { ". Error de Gemini: $it" } ?: "")))
        }
    }

    /** Estado del motor de voz de la radio, para Diagnóstico. */
    enum class TtsStatus(val text: String) {
        STARTING("arrancando"),
        NO_ENGINE("la radio no tiene motor de voz: instala «Servicios de voz de Google» desde Play Store"),
        NO_SPANISH("el motor de voz no tiene el español: descarga la voz española"),
        READY("listo"),
    }

    internal val _tts = MutableStateFlow(TtsStatus.STARTING)
    val ttsStatus: StateFlow<TtsStatus> = _tts.asStateFlow()
    /** Motor de voz en uso (paquete) y último error al hablar, para Diagnóstico. */
    @Volatile var ttsEngine: String? = null; internal set
    @Volatile var ttsLastError: String? = null; internal set

    /** Paquete de «Servicios de voz de Google» (voces naturales sin conexión, también de hombre). */
    const val GOOGLE_TTS = "com.google.android.tts"

    /** Diagnóstico: abre Play Store en «Servicios de voz de Google». */
    fun installVoiceEngine(context: Context) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$GOOGLE_TTS"))
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$GOOGLE_TTS"))
        launch(context, if (market.resolveActivity(context.packageManager) != null) market else web)
    }

    /** Diagnóstico: pide al motor que descargue la voz española. */
    fun installSpanishVoice(context: Context) {
        val i = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
        ttsEngine?.let { i.setPackage(it) }
        launch(context, if (i.resolveActivity(context.packageManager) != null) i else Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
    }

    /** Diagnóstico: volver a arrancar el motor de voz (tras instalar algo). */
    fun restartTts(context: Context) {
        app = context.applicationContext
        ttsReady = false
        _tts.value = TtsStatus.NO_ENGINE // para que initTts no espere al arranque anterior
        initTts()
    }

    internal const val ROBOT_ID = "robot-"
    /** Espera máxima a que arranque el motor de voz antes de decir un aviso. */
    private const val TTS_WAIT_MS = 6_000L
    internal const val REPLY_ID = "reply-"
    internal var replySeq = 0
    /** Id de la frase que se está diciendo: los avisos de otras se ignoran. */
    @Volatile internal var replyId = REPLY_ID + 0
    internal var robotSeq = 0
    /** Síntesis a archivo de la voz TARS: true = lista, false = falló (por id). */
    internal val robotReady = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    internal var robotJob: Job? = null
    /** Dónde empieza cada trozo de la frase en curso (letra) y el id del último trozo. */
    @Volatile internal var speechOffsets: List<Int> = emptyList()
    @Volatile internal var lastChunkId: String? = null
    internal var speechStartedAt = 0L
    internal var speechEstimateMs = 0L
    /** Cómo acabó la última frase (Diagnóstico): para ver si se corta y por qué. */
    @Volatile var lastSpeechEnd: String? = null; private set

    internal var player: AudioTrack? = null
    /** Desde cuándo está en la pausa entre dos frases (0 = hablando o callada). */
    @Volatile internal var gapSince = 0L
    /** Ruido de fondo del micro con ella callada (media lenta), para oír voz en las pausas. */
    @Volatile internal var ambient = 0.02f
    @Volatile internal var robotBroken = false

    /** Voces en español del motor de la radio (para elegir en Diagnóstico). */
    fun spanishVoices(): List<String> = runCatching {
        tts?.voices.orEmpty()
            .filter { it.locale.language == "es" && !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.locale.country != "ES" }, { it.name }))
            .map { it.name }
    }.getOrDefault(emptyList())

    /** Voz actual del motor. */
    fun currentVoice(): String? = runCatching { tts?.voice?.name }.getOrNull()

    /** Elegir voz (null = automática) y aplicar tono y velocidad según el estilo. */
    fun applyVoice(name: String? = settings().assistantVoiceName) {
        val t = tts ?: return
        runCatching {
            val robot = settings().assistantRobotVoice
            val voices = t.voices.orEmpty().filter { it.locale.language == "es" && !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            // Sin elegir: una voz masculina local si el motor la marca así (TARS es grave), si no la de siempre.
            val chosen = voices.firstOrNull { it.name == name } ?: if (robot) maleVoice(voices) else null
            // Con Internet (y sin voz de robot, que pasa por archivo), la versión de red: más natural y
            // con entonación de pregunta. Sin cobertura, la local. La elegida a mano «de red» se respeta.
            val online = !robot && settings().assistantNetVoice && online() && System.currentTimeMillis() > netVoiceOffUntil
            voiceOnline = online
            val base = chosen ?: runCatching { t.defaultVoice }.getOrNull()?.takeIf { it.locale.language == "es" }
            val pick = if (online) networkTwin(voices, base) ?: chosen
                else if (chosen?.isNetworkConnectionRequired == true && !online()) voices.firstOrNull { !it.isNetworkConnectionRequired && it.name.substringBeforeLast('-') == chosen.name.substringBeforeLast('-') } ?: chosen
                else chosen
            if (pick != null) t.voice = pick else t.setLanguage(Locale("es", "ES"))
            val st = settings().assistantRobotStrength
            // Encima del estilo, los ajustes de velocidad y tono del conductor.
            t.setPitch((if (robot) st.pitch else 1f) * settings().assistantPitch / 100f)
            t.setSpeechRate((if (robot) st.rate else 1f) * settings().assistantSpeechRate / 100f)
        }.onFailure { Log.w(TAG, "Voz", it) }
    }

    /** Diagnóstico: pasar a la siguiente voz en español y probarla. Devuelve su nombre. */
    fun nextVoice(context: Context): String? {
        app = context.applicationContext
        val list = spanishVoices()
        if (list.isEmpty()) return null
        val i = list.indexOf(currentVoice())
        val next = list[(i + 1) % list.size]
        settings().assistantVoiceName = next
        applyVoice(next)
        testVoice(context)
        return next
    }

    /** Ajustes: una frase corta con el volumen nuevo (se corta si se vuelve a pulsar). */
    fun testVolume(context: Context) {
        app = context.applicationContext
        initTts()
        say("Volumen del asistente al ${settings().assistantVolume} por ciento.")
    }

    /** Racha de órdenes no entendidas seguidas (se reinicia al entender una). */
    private var unknownRun = 0
    private var unknownAt = 0L

    /**
     * Qué tipo de «no te entiendo» toca: la primera vez casi siempre el corto («¿Puedes repetirlo?»,
     * que deja escuchando); si vuelve a fallar en poco rato, uno que da ideas; con humor, a veces uno
     * gracioso. Una frase de una o dos palabras suele ser ruido mal oído: corto.
     */
    internal fun unknownKey(text: String): String {
        val now = System.currentTimeMillis()
        unknownRun = if (now - unknownAt < 60_000L) unknownRun + 1 else 1
        unknownAt = now
        val r = kotlin.random.Random.nextDouble()
        val words = text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        return when {
            // 1.0.100: con el reconocedor de Google una frase de 4+ palabras se ha oído bien (sale escrita):
            // decir «no te he oído bien» era mentira. Se dice que no sabe hacerlo y qué sí sabe.
            words >= 4 && useGoogle() -> if (r < Personality.jokeChance(humor())) "unknown.funny" else "unknown"
            words <= 2 && unknownRun == 1 -> "unknown.short"
            unknownRun == 1 && r < 0.65 -> "unknown.short"
            r < Personality.jokeChance(humor()) -> "unknown.funny"
            unknownRun >= 2 -> "unknown"
            else -> "unknown.short"
        }
    }

    /** Ajustes: probar la voz con Internet (o decir por qué no se usa). */
    fun testNetVoice(context: Context) {
        app = context.applicationContext
        initTts()
        applyVoice()
        val net = runCatching { tts?.voice?.isNetworkConnectionRequired == true }.getOrDefault(false)
        say(when {
            net -> "Esta es la voz con Internet. ¿Te llevo a casa? ¿Pongo la radio?"
            !settings().assistantNetVoice -> "Voz del coche, sin Internet. ¿Te llevo a casa?"
            settings().assistantRobotVoice -> "Con la voz de robot uso la voz del coche. ¿Te llevo a casa?"
            !online() -> "Ahora no hay Internet: uso la voz del coche. ¿Te llevo a casa?"
            else -> "Este motor de voz no tiene voz con Internet en español. ¿Te llevo a casa?"
        })
    }

    @Volatile internal var cloudReply: String? = null
    @Volatile internal var cloudOffUntil = 0L

    /** Ajustes: probar la voz en la nube. Devuelve el error si no ha ido (bloqueante corto: en IO). */
    fun testCloudVoice(context: Context) {
        app = context.applicationContext
        initTts()
        cloudOffUntil = 0L
        say(if (online()) "Hola, soy Athoox con la voz de la nube. ¿Te llevo a casa? ¿O prefieres dar una vuelta?" else "Ahora no hay Internet: uso la voz de la radio.")
    }

    /** Ajustes: siguiente voz de la nube. */
    fun nextCloudVoice(context: Context): String {
        val list = CloudTts.VOICES
        val next = list[(list.indexOf(settings().assistantCloudVoiceName) + 1).mod(list.size)]
        settings().assistantCloudVoiceName = next
        testCloudVoice(context)
        return next
    }

    /** Hasta cuándo no se prueba la voz con Internet (tras fallar por red). */
    @Volatile internal var netVoiceOffUntil = 0L
    /** Con qué estado de red se eligió la voz (para cambiarla si llega o se va la cobertura). */
    @Volatile internal var voiceOnline: Boolean? = null

    /** Diagnóstico: probar la voz con una frase. */
    fun testVoice(context: Context) {
        app = context.applicationContext
        initTts()
        applyVoice()
        say(
            Personality.spice(
                "Hola. Soy Athoox, el asistente del coche. Humor al ${humor()} por ciento.", humor(), null,
                "Todo listo para el despegue.", "Prometo no abrir ninguna escotilla.",
            ),
        )
    }

    /**
     * Lo que hay que hacer cuando termine de hablar: abrir Maps, la música, llamar… Si se abriera
     * antes, Maps se pone delante y corta la frase (la app pasa a segundo plano).
     */
    internal var afterSpeech: (() -> Unit)? = null

    /**
     * Sube cada vez que el conductor manda callar («cancela», tocar la tarjeta…): lo que estaba
     * pendiente de decirse después (la explicación turística que aún se descargaba, el resto de una
     * frase cortada por un radar) se descarta en vez de empezar a sonar al momento.
     */
    @Volatile internal var hushSeq = 0

    /** Lo último que dijo (para no tomar su eco por una orden). */
    internal var lastSaid = ""

    /** Voz TARS ya procesada de frases cortas (las confirmaciones de pantalla se repiten mucho). */
    internal val robotCache = object : LinkedHashMap<String, Pcm>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pcm>?) = size > 48
    }
    internal val robotPreloaded = java.util.concurrent.ConcurrentHashMap<String, Pcm>()
    internal const val ROBOT_CACHE_CHARS = 40

    /**
     * Mientras habla se le puede interrumpir:
     * - «Hola Athos»: corta y escucha una orden nueva.
     * - «para», «cancela», «silencio», «basta»…: corta y se calla.
     * - «pausa»: corta y espera a «sigue» / «continúa» para retomar donde iba.
     * - «espera», «un momento», «a ver»…: corta y escucha sin perder el hilo («sigue» también retoma).
     */
    internal fun onBargeIn(text: String) {
        if (_state.value.phase != AssistantPhase.ANSWERING || !muted) return
        val wake = VoiceCommands.afterWakeWord(text) != null
        val action = if (wake) null else VoiceCommands.bargeAction(text)
        if (!wake && (action == null || action == VoiceCommands.Barge.RESUME)) return
        // Si esa palabra la está diciendo ella misma ahora («para llegar…»), es su eco: no se corta.
        if (!wake && saysItNow(text)) { logState("«$text» ignorado: lo está diciendo ella"); return }
        Log.i(TAG, "Interrumpida ($action): «$text»")
        noteCut("me has interrumpido: oí «$text»")
        // «Hola Athos» = orden nueva: lo pendiente se descarta. «Para», «espera»…: se hace ya.
        if (wake) afterSpeech = null else runAfterSpeech()
        val reply = _state.value.reply.orEmpty()
        val rest = remainingText(reply, spokenPos)
        unmuteJob?.cancel()
        listenAfterReply = 0
        stopSpeaking()
        SpeechPulse.speaking(false)
        muted = false
        resetRecognizer = true
        val now = System.currentTimeMillis()
        lastSpeechEndAt = now
        if (action != VoiceCommands.Barge.STOP && rest != null) { pausedText = rest; pausedAt = now } else pausedText = null
        if (action == VoiceCommands.Barge.STOP) hush("«$text» mientras hablaba")
        when (action) {
            null -> wake()
            VoiceCommands.Barge.STOP -> _state.update { it.copy(phase = AssistantPhase.WAITING, heard = null, followUp = false, paused = false, replyUntil = 0, speaking = false) }
            VoiceCommands.Barge.PAUSE -> listenFollowUp(PAUSE_MS, paused = rest != null)
            else -> keepListening(maxOf(HOLD_MS, followMs()))
        }
    }

    /** Se calló porque alguien hablaba encima: si no se dice nada, retoma la frase. */
    private var autoResume = false

    internal fun onVoiceOver(ratio: Float) {
        if (_state.value.phase != AssistantPhase.ANSWERING || !muted) return
        val rest = remainingText(_state.value.reply.orEmpty(), spokenPos)
        logState("voz encima de la suya (" + (if (ratio >= 0) "${"%.1f".format(ratio)}× su eco" else if (ratio <= -2f) "en la pausa entre frases" else echoRef.describe()) + "): me callo y escucho")
        noteCut("hablaste encima")
        unmuteJob?.cancel()
        listenAfterReply = 0
        stopSpeaking()
        SpeechPulse.speaking(false)
        muted = false
        resetRecognizer = true
        feedPreroll = true
        lastSpeechEndAt = System.currentTimeMillis()
        pausedText = rest; pausedAt = System.currentTimeMillis()
        autoResume = rest != null
        listenFollowUp(VOICE_OVER_LISTEN_MS, paused = rest != null)
    }

    /** Hasta cuándo dejar a la vista una respuesta ya dicha: 3 s más, y al menos lo que se tarda en leerla. */
    internal fun readUntil(reply: String?, replyAt: Long, now: Long): Long =
        maxOf(now + LINGER_MS, replyAt + (reply?.length ?: 0) * READ_MS_PER_CHAR)

    private const val LINGER_MS = 3_000L
    private const val READ_MS_PER_CHAR = 75L

    /** Tiempo de escucha tras responder, de Ajustes (5 s por defecto). */
    internal fun followMs() = settings().assistantFollowSeconds * 1_000L

    /**
     * Sigue la conversación sin «Athoox»: con Google si las órdenes van con Google (entiende frases
     * normales); Vosk libre solo si no hay Google. Antes siempre Vosk aquí, y su modelo pequeño
     * transcribía mal: la charla se cerraba a los dos o tres turnos.
     */
    private fun keepListening(ms: Long) {
        if (useGoogle() && resumed) listenWithGoogle(followUp = true, timeoutMs = ms) else listenFollowUp(ms, paused = false)
    }

    private fun listenFollowUp(ms: Long, paused: Boolean) {
        logState("escucha ${ms / 1000} s" + if (paused) " (en pausa, «sigue»)" else "")
        if (audioJob?.isActive != true) backToVosk()
        followUp = true
        heardBeganAt = 0L
        listenUntil = System.currentTimeMillis() + ms
        _state.update { it.copy(phase = AssistantPhase.LISTENING, heard = null, engine = "Vosk", followUp = true, paused = paused, level = 0f) }
    }

    /** ¿La frase en curso dice «Athoox» (o «hola»)? Entonces «Hola Athoox» oído mientras habla es su eco. */
    internal fun saysOwnName(): Boolean {
        val r = VoiceCommands.normalize(_state.value.reply.orEmpty())
        return VoiceCommands.afterWakeWord(r) != null || Regex("\\b(athoox|athos|atox|hola)\\b").containsMatchIn(r)
    }

    /** ¿Está diciendo [word] justo ahora? Mira el trozo de la respuesta alrededor de la palabra en curso. */
    internal fun saysItNow(word: String): Boolean {
        val reply = _state.value.reply.orEmpty()
        val w = VoiceCommands.normalize(word)
        val pos = spokenPos
        // Todo lo que ya ha dicho (y un poco más): el eco llega con 1-3 s de retraso, y en una
        // explicación larga («construida para la defensa…») una «para» de hace 40 letras la cortaba.
        // Sin posición (voz con filtro, o el motor no la da) se mira la frase entera.
        // Sin posición (o al principio, en el primer trozo) se estima por el tiempo hablando (~14 letras/s):
        // antes se miraba la explicación entera y una «para» de su final ignoraba tu «para» del principio.
        val elapsed = (System.currentTimeMillis() - _state.value.replyAt).coerceAtLeast(0)
        val est = (elapsed * SPOKEN_CHARS_PER_S / 1000).toInt()
        // Solo lo reciente (~8 s de voz hacia atrás): antes era todo lo dicho, y en una explicación larga
        // con un «para» al principio tu «para» ya no cortaba nunca.
        val at = maxOf(pos, est)
        val window = reply.substring((at - RECENT_ECHO_CHARS).coerceIn(0, reply.length), (at + 60).coerceIn(0, reply.length))
        if (" ${VoiceCommands.normalize(window)} ".contains(" $w ")) return true
        // «Canceló», «vasta», «detenta»…: si en lo que dice sale algo que suena a la misma orden, es su eco.
        return w in VoiceCommands.stopKinds(window)
    }

    /** Lo que falta por decir desde el principio de la frase (o trozo entre comas) en curso; null si nada. */
    private fun remainingText(reply: String, pos: Int): String? {
        if (reply.isBlank()) return null
        if (pos <= 0) return reply
        val cut = reply.lastIndexOfAny(charArrayOf('.', ',', ';', ':', '?', '!'), (pos - 1).coerceAtLeast(0))
        return reply.substring(cut + 1).trim().takeIf { it.length > 2 }
    }

    /**
     * Empieza a sonar de verdad (el motor o la nube pueden tardar): el texto se queda al menos
     * [MIN_SHOWN_MS] desde aquí, aunque la frase sea corta o acabe antes.
     */
    internal fun markSpeechStarted() {
        val now = System.currentTimeMillis()
        _state.update { it.copy(replyUntil = maxOf(it.replyUntil, now + MIN_SHOWN_MS)) }
    }
    private const val MIN_SHOWN_MS = 6_000L

    internal fun doneSpeaking(why: String = "?") {
        SpeechPulse.speaking(false)
        _state.update { it.copy(speaking = false) }
        if (_state.value.phase == AssistantPhase.ANSWERING) {
            val took = System.currentTimeMillis() - speechStartedAt
            lastSpeechEnd = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date()) +
                " · $why · ${took / 1000} s (lectura ~${speechEstimateMs / 1000} s) · ${speechOffsets.size} trozos · «${_state.value.reply.orEmpty().take(30)}…» · ${echoRef.describe()}"
            lastSpeechEndAt = System.currentTimeMillis()
        }
        unmuteJob?.cancel()
        muted = false
        runAfterSpeech()
        // Si ya se interrumpió y está escuchando, no se borra lo que se está oyendo.
        if (_state.value.phase != AssistantPhase.ANSWERING) return
        // El texto se queda un poco más para acabar de leerlo.
        val now = System.currentTimeMillis()
        _state.update { it.copy(replyUntil = maxOf(it.replyUntil, readUntil(it.reply, it.replyAt, now))) }
        resetRecognizer = true
        val follow = listenAfterReply
        listenAfterReply = 0
        when {
            resumed && follow > 0 && useGoogle() -> {
                // Se abre Google solo cuando su voz ya ha callado del todo (si no, se oye a sí misma).
                val id = replyId
                scope.launch {
                    var waited = 0L
                    // Ya se ha esperado la cola del altavoz al terminar (finishSoon / waitPlayed): sin más
                    // retraso fijo (antes 150 ms + sondeo de 100 ms), solo por si aún suena algo.
                    while (stillTalking() && waited < 60_000) { delay(40); waited += 40 }
                    if (replyId == id && _state.value.phase == AssistantPhase.ANSWERING) listenWithGoogle(followUp = true, timeoutMs = follow)
                }
            }
            audioJob?.isActive == true && resumed && follow > 0 -> {
                // Conversación seguida: se puede contestar sin volver a decir «Hola Athos».
                followUp = true
                heardBeganAt = 0L
                listenUntil = System.currentTimeMillis() + follow
                _state.update { it.copy(phase = AssistantPhase.LISTENING, heard = null, engine = "Vosk", followUp = true, level = 0f) }
                cue()
            }
            audioJob?.isActive == true -> set(AssistantPhase.WAITING)
            installJob?.isActive == true -> set(AssistantPhase.DOWNLOADING)
            else -> {
                // La orden fue con Google (sin Vosk): volvemos a lo que toque (escuchar «Hola Athos» si ya hay modelo).
                set(AssistantPhase.NO_MODEL)
                refresh()
            }
        }
    }
}
