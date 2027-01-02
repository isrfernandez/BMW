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
import com.cockpitf30.nav.Destinations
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
import com.cockpitf30.vehicle.telemetry.Telemetry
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
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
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
    /** Te ha oído y está pensando la respuesta (Gemini): el panel sigue a la vista y la radio, baja. */
    val thinking: Boolean = false,
    /** 1.0.119: dónde empieza la frase que está diciendo, para que el subtítulo la siga y no se corte. */
    val readFrom: Int = 0,
    /** 1.0.136: dónde acaba lo que suena, desde cuándo y lo que dura: el subtítulo sube a su ritmo. */
    val readTo: Int = 0,
    val readAt: Long = 0,
    val readMs: Long = 0,
    /** Google aún está abriendo el micrófono: lo que se diga ahora se pierde. */
    val opening: Boolean = false,
    /** Ya se oye. Lo que dice por su cuenta no sale escrito hasta entonces (al arrancar, la voz tardaba y el texto iba delante). */
    val voiced: Boolean = true,
) {
    /** Va a decir algo que nadie le ha pedido y aún no suena. */
    val aboutToSpeak: Boolean get() = phase == AssistantPhase.ANSWERING && !voiced && heard == null
}

/**
 * Asistente de voz del cockpit. Escucha sin conexión con Vosk (modelo pequeño en español) mientras
 * la app está en pantalla; al oír «Hola Athos» atiende la orden (en la misma frase o en la siguiente),
 * la interpreta con [VoiceCommands] y responde en voz alta con el TextToSpeech de la radio.
 *
 * Si no hay modelo (aún se descarga o no hay Internet), al tocar la tarjeta se usa el reconocedor de
 * Google si la radio lo tiene. «Pregunta a Google …» lleva la pregunta a la app de Google.
 */
@SuppressLint("StaticFieldLeak") // Solo guarda el applicationContext.
object VoiceAssistant {
    private const val TAG = "VoiceAssistant"
    private const val RATE = 16_000
    /** Tiempo para decir la orden después de «Hola Athos». */
    private const val LISTEN_MS = 7_000L
    /** Tras una pregunta suya, tiempo mínimo para contestar sin «Hola Athos». */
    private const val ASKED_MS = 8_000L
    /** Tras «espera» / «un momento», tiempo mínimo para seguir sin «Hola Athos». */
    private const val HOLD_MS = 8_000L
    /** Silencio tras la última palabra para dar la frase por terminada (Vosk corta en cada pausa). */
    private const val END_SILENCE_MS = 1_200L
    /** Tras «pausa», tiempo para decir «sigue» sin «Hola Athos». */
    private const val PAUSE_MS = 30_000L
    /** Silencio que basta tras una orden rápida («rendimiento», «radares»): ya no hay más que esperar. */
    private const val QUICK_SILENCE_MS = 450L
    /** Lo que debe quedarse quieto el parcial de Google con una orden rápida para hacerle caso sin esperar al final. */
    private const val QUICK_STABLE_MS = 400L
    /** «Hola Athoox» quieto en el parcial este tiempo: se acepta sin esperar al fin de frase de Vosk. */
    private const val WAKE_EARLY_MS = 300L
    /** Tras abrir una pantalla por voz se sigue escuchando al menos esto (para ir a la siguiente). */
    private const val SCREEN_FOLLOW_MS = 8_000L
    /** Lo mismo cuando lo dicho hasta ahora todavía no se entiende (frase a medias). */
    private const val END_SILENCE_UNSURE_MS = 2_500L
    /** Al empezar a hablar no se atiende a interrupciones (aún se oye el final de lo que dijo el conductor). */
    private const val BARGE_GRACE_MS = 800L
    /** Voz por encima de la suya: cuánto más fuerte que sus sílabas fuertes y cuántos bloques seguidos. */
    private const val VOICE_OVER_RATIO = 1.9f
    private const val VOICE_OVER_BLOCKS = 3
    private const val VOICE_OVER_MIN_BLOCKS = 20
    private const val VOICE_OVER_GRACE_MS = 2_000L
    /** Con el eco ya aprendido ([EchoRef]) se puede cortar casi desde el principio. */
    private const val VOICE_OVER_REF_GRACE_MS = 500L
    /** Bloques de 100 ms que se guardan para no perder el principio de lo que dices al cortarla. */
    private const val PREROLL_BLOCKS = 6
    /** Lo que se repasa con el reconocedor libre cuando el nombre ha salido dudoso ([WakeGate]): justo la llamada, o también lo que siguió. */
    private const val CHECK_BLOCKS = 22
    private const val CHECK_LONG_BLOCKS = 40
    /** Lo que oye en la escucha seguida y empezó antes de esto tras callarse puede ser su propio eco. */
    private const val ECHO_WINDOW_MS = 1_500L
    /** Lo que escucha tras callarse por una voz encima; si nadie dice nada, sigue. */
    private const val VOICE_OVER_LISTEN_MS = 4_500L
    /** Letras por segundo que dice la voz (para saber por dónde va si el motor no lo cuenta). */
    private const val SPOKEN_CHARS_PER_S = 14L
    /** Explicación larga: lleva pausas entre frases, para poder oírte en ellas. */
    private const val LONG_REPLY_CHARS = 180
    /** Tiempo que debe mantenerse en el parcial una orden de interrupción para hacerle caso. */
    private const val BARGE_STABLE_MS = 700L
    /** Lo mismo para una orden de corte inconfundible («cancela», «detente»…), buscada en todo lo transcrito. */
    private const val STRONG_STABLE_MS = 200L
    /** Tras cortarlo con «silencio», cuánto se espera a oír su nombre detrás. */
    private const val NAME_AFTER_MS = 1_800L
    /** Letras hacia atrás que pueden volver como eco (el eco llega con 1-3 s de retraso, ~14 letras/s). */
    private const val RECENT_ECHO_CHARS = 110
    /** Pausa entre frases de una explicación larga: sin su voz sonando se te oye limpio («para», «cancela»). */
    private const val GAP_MS = 650
    /** En la pausa, voz por encima del ruido de fondo durante tantos bloques de 100 ms = le estás hablando. */
    private const val GAP_VOICE_BLOCKS = 3
    /** Confianza mínima de cada palabra de una interrupción (frase completa). */
    private const val BARGE_MIN_CONF = 0.85
    /** Tras una pregunta del copiloto, algo más que tras una respuesta. */
    private const val COPILOT_EXTRA_MS = 2_000L
    /** Lo que espera un aviso a que acabe la frase en curso antes de darse por perdido. */
    private const val ANNOUNCE_WAIT_MS = 60_000L
    /** Tras una indicación de Maps, un respiro antes de hablar (Maps a veces encadena dos frases). */
    private const val MAPS_AFTER_MS = 1_200L
    /** Cola del altavoz tras el último audio (latencia de salida de la radio). */
    private const val TAIL_MS = 120L
    /** Sin avanzar la pista de su voz este tiempo, se da por atascada (con Bluetooth tarda algo en arrancar). */
    private const val TRACK_STUCK_MS = 3_000L
    /** Reintentos de Google en un mismo turno (fallos al abrirse, o ruido sin palabras). */
    private const val GOOGLE_RETRIES = 2

    private val _humor = MutableStateFlow(Personality.DEFAULT_HUMOR)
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

    private val _state = MutableStateFlow(AssistantState())
    val state: StateFlow<AssistantState> = _state.asStateFlow()

    /** Lo pone la pantalla principal: abre una pantalla de la app. */
    var navigator: ((Screen) -> Unit)? = null
    /** Lo pone la actividad: pide el permiso de micrófono. */
    var permissionRequester: (() -> Unit)? = null

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + com.cockpitf30.system.CrashLog.guard("asistente"))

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
    private fun mapsTalking(afterMs: Long = MAPS_AFTER_MS): Boolean {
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
    private var audioJob: Job? = null
    private var installJob: Job? = null
    @Volatile private var model: Model? = null
    private val modelLock = Any()

    /** El modelo de Vosk, cargándolo si aún no está (una sola vez aunque lo pidan dos a la vez). */
    private fun loadModel(): Model = model ?: synchronized(modelLock) {
        model ?: run {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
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
        scope.launch(Dispatchers.IO) {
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
    private var resumed = false

    @Volatile private var muted = false
    /** Lo que suena por el altavoz frente a lo que oye el micro: para poder cortarla hablando encima. */
    private val echoRef = EchoRef()
    /** Formato del audio de cada trozo que sintetiza el motor (para [echoRef]); 0 = no aprovechable. */
    private val synthRate = java.util.concurrent.ConcurrentHashMap<String, Int>()
    /** Al cortarla por voz encima: meter en el reconocedor lo último que oyó (el principio de tu frase). */
    @Volatile private var feedPreroll = false
    /** Cuándo calló por última vez y cuándo empezó a oírse lo que se está escuchando (para el eco). */
    @Volatile private var lastSpeechEndAt = 0L
    @Volatile private var heardBeganAt = 0L
    @Volatile private var resetRecognizer = false
    @Volatile private var listenUntil = 0L

    /** Memoria de la conversación en curso. */
    private val conversation = Conversation()
    /** Escuchando sin «Hola Athos» tras una respuesta. */
    private var followUp = false
    /** Abrir la escucha sin «Hola Athos» al terminar de hablar (y durante cuánto). */
    private var listenAfterReply = 0L
    /** Por dónde va hablando (carácter de la respuesta, lo dice el motor de voz). */
    @Volatile private var spokenPos = 0
    /** Lo que quedó por decir al interrumpirla con «pausa» o «espera» (para «sigue»). */
    private var pausedText: String? = null
    private var pausedAt = 0L
    /** Gasolineras de la última respuesta, de la más cercana a la más lejana. */
    private var nearStations: List<com.cockpitf30.fuel.NearStation> = emptyList()

    // Copiloto
    private var copilotJob: Job? = null
    private val copilotMemory = Copilot.Memory()
    private var lastActivityAt = 0L
    private var lastCopilotAt = 0L
    private var copilotSnoozeUntil = 0L

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var google: SpeechRecognizer? = null
    private var unmuteJob: Job? = null
    private var deferJob: Job? = null

    private fun settings() = AppSettings(app)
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
        app = context.applicationContext
        resumed = true
        _humor.value = settings().assistantHumor
        if (Personality.userName == null) Personality.userName = com.cockpitf30.system.Profiles.callName(com.cockpitf30.system.Profiles.current(app))
        if (!recentLoaded) { recentLoaded = true; Personality.recent.load(settings().assistantRecentLines) }
        lastActivityAt = System.currentTimeMillis()
        initTts()
        CueSound.load(app)
        CueSound.restoreOldVolumes(app)
        loadMemory(app)
        refresh()
        startCopilot()
        watchEars()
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
        arrivalJob?.cancel()
        earJob?.cancel()
        stopAudio()
        dropRecognizer()
        stopSpeaking()
        CueSound.release()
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
    private fun refresh() {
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

    private fun set(phase: AssistantPhase) = _state.update { it.copy(phase = phase, level = if (phase == AssistantPhase.WAITING || phase == AssistantPhase.LISTENING) it.level else 0f) }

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

    private fun startAudio(quiet: Boolean = false) {
        if (demoHold) return
        audioJob?.cancel()
        // Al arrancar puede estar ya diciendo el briefing: no se pisa (se quitaba el texto antes de hablar).
        if (!quiet && _state.value.phase != AssistantPhase.ANSWERING) set(AssistantPhase.LOADING)
        audioJob = scope.launch(Dispatchers.IO) {
            try {
                val m = loadModel()
                // Si el micrófono deja de dar audio (pasa en el emulador al hablar la voz), se vuelve a abrir.
                var failures = 0
                while (coroutineScopeActive()) {
                    try {
                        listen(m) { failures = 0 }
                        break
                    } catch (e: MicLost) {
                        failures++
                        Log.w(TAG, "Micrófono perdido (${e.message}); se reabre ($failures)")
                        logState("micrófono: ${e.message}, se reabre ($failures)")
                        _state.update { it.copy(error = "Micrófono reabierto $failures ${if (failures == 1) "vez" else "veces"}: ${e.message}") }
                        if (failures > 40) throw e
                        delay(if (failures <= 3) 300L else 500L * failures.coerceAtMost(6))
                    }
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "Vosk", e)
                logState("Vosk parado: ${e.message ?: e.javaClass.simpleName}")
                // Si está hablando, no se le quita la palabra: solo se apunta el fallo.
                _state.update { if (it.phase == AssistantPhase.ANSWERING) it.copy(error = "Micrófono o modelo: ${e.message ?: e.javaClass.simpleName}")
                    else it.copy(phase = AssistantPhase.NO_MODEL, error = "Micrófono o modelo: ${e.message ?: e.javaClass.simpleName}", level = 0f) }
            }
        }
    }

    private fun stopAudio() {
        audioJob?.cancel()
        audioJob = null
    }

    // ---------------------------------------------------------------- que nunca se quede sordo (ver [EarWatch])

    private var earJob: Job? = null
    /** Desde cuándo graba el micrófono continuo y cuándo le llegó sonido por última vez (0 = nada). */
    @Volatile private var micOpenAt = 0L
    @Volatile private var micSoundAt = 0L

    private fun watchEars() {
        if (earJob?.isActive == true) return
        val watch = EarWatch()
        earJob = scope.launch {
            while (isActive) {
                delay(EarWatch.EVERY_MS)
                runCatching { checkEars(watch) }.onFailure { Log.w(TAG, "Vigilante del micrófono", it) }
            }
        }
    }

    private fun checkEars(watch: EarWatch) {
        val should = resumed && !demoHold && settings().assistantEnabled && com.cockpitf30.ui.components.Startup.splashDone.value &&
            deferJob?.isActive != true && hasMic() && VoiceModel.isReady(app)
        val now = System.currentTimeMillis()
        when (watch.step(EarWatch.Ears(should, if (google != null) googleAskedAt else 0L, audioJob?.isActive == true, micOpenAt, micSoundAt), now)) {
            EarWatch.Fix.CLOSE_GOOGLE -> {
                logState("la escucha de Google se había quedado abierta: la cierro")
                followUp = false
                dropRecognizer()
                if (_state.value.phase == AssistantPhase.LISTENING) _state.update { it.copy(phase = AssistantPhase.WAITING, heard = null, engine = null, followUp = false, paused = false) }
                backToVosk()
            }
            EarWatch.Fix.OPEN_MIC -> {
                logState("nadie tenía el micrófono (${_state.value.phase}): lo abro")
                when (_state.value.phase) {
                    AssistantPhase.ANSWERING -> startAudio(quiet = true)
                    AssistantPhase.LISTENING -> { followUp = false; listenUntil = 0; _state.update { it.copy(phase = AssistantPhase.WAITING, heard = null, engine = null, followUp = false, paused = false) }; startAudio(quiet = true) }
                    AssistantPhase.WAITING -> startAudio(quiet = true)
                    else -> startAudio()
                }
            }
            EarWatch.Fix.REOPEN_MIC -> {
                // Si lo retiene el servicio de Google, al desconectarlo lo suelta.
                logState("no me llega sonido (${micReport().first}): abro el micrófono otra vez")
                if (google == null) dropRecognizer()
                startAudio(quiet = true)
            }
            null -> Unit
        }
    }

    private var aecLogged = false
    /** Lo mínimo que da Google (−2,12 dB) es silencio digital; con algo de ruido ya pasa de aquí. */
    private const val SILENT_DB = -1.9f
    private const val SILENT_CHECK_MS = 900L

    /** El micrófono ha dejado de dar audio: hay que cerrarlo y abrirlo otra vez. */
    private class MicLost(msg: String) : Exception(msg)

    @SuppressLint("MissingPermission") // Se comprueba en refresh().
    private suspend fun listen(m: Model, onAudio: () -> Unit) {
        micOpenAt = 0L
        val minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        fun open(source: Int) = AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, RATE))
            .takeIf { it.state == AudioRecord.STATE_INITIALIZED }
        // VOICE_RECOGNITION quita el control automático de ganancia; si la radio no lo tiene, el micro normal.
        val audio = open(MediaRecorder.AudioSource.VOICE_RECOGNITION) ?: open(MediaRecorder.AudioSource.MIC)
            ?: throw MicLost("no se puede abrir el micrófono")
        // Cancelador de eco del sistema, si lo hay: resta la voz del asistente para oír al conductor encima.
        val echo = runCatching {
            if (android.media.audiofx.AcousticEchoCanceler.isAvailable())
                android.media.audiofx.AcousticEchoCanceler.create(audio.audioSessionId)?.apply { enabled = true }
            else null
        }.getOrNull()
        // Sin cancelador de eco en la radio, «callarse al hablarle encima» se oye a sí misma: queda en Diagnóstico.
        if (!aecLogged) { aecLogged = true; logState("cancelador de eco del sistema: " + if (echo?.enabled == true) "sí" else "no (la voz encima se confunde con su eco)") }
        // Dos reconocedores: uno restringido a la frase de activación (mucho más fiable que buscarla en
        // texto libre, porque el modelo no conoce «BMW») y otro libre para la orden.
        // En silencio total cambia de frases: solo atiende a las que lo despiertan.
        fun wakeRecognizer(hushed: Boolean) = Recognizer(m, RATE.toFloat(), if (hushed) VoiceCommands.AWAKE_GRAMMAR else VoiceCommands.WAKE_GRAMMAR).apply { setWords(true) }
        var hushed = Silence.total.value
        var wakeRec = wakeRecognizer(hushed)
        val cmdRec = Recognizer(m, RATE.toFloat())
        // Huella de voz (si alguien la ha enseñado): quién dice «Hola Athoox» y quién da la orden.
        // Mientras habla la radio solo se escucha «Hola Athos», para poder interrumpirla
        // (con gramática cerrada: su propia voz no se confunde con eso).
        val bargeRec = Recognizer(m, RATE.toFloat(), VoiceCommands.WAKE_GRAMMAR).apply { setWords(true) }
        val freeRec = Recognizer(m, RATE.toFloat())
        var usingCmd = false
        var bargeHit: String? = null
        /** Niveles del micrófono de los últimos segundos hablando (para separar tu voz de su eco). */
        val echoLevels = ArrayList<Float>()
        var bargeSince = 0L
        var overCount = 0
        // 1.0.109: «¿eres tú?» Se ha oído algo encima de su voz: la baja hasta [checkUntil] y mira si son palabras
        // tuyas. [seed]: lo que ya has dicho en ese rato, que es el principio de la orden.
        var checkUntil = 0L
        var checkAfter = 0L
        var seed: String? = null
        // Lo dicho hasta ahora en la orden: Vosk corta en cada pausa corta, y se espera a que el
        // conductor termine de verdad (END_SILENCE_MS sin hablar) antes de entenderla.
        val utterance = StringBuilder()
        var utteranceAt = 0L
        var speaking = false
        val voiceOver = settings().assistantVoiceOver
        /** Lo último que oyó (bloques de 100 ms), para no perder el principio al cortarla. */
        val preroll = ArrayDeque<ShortArray>()
        val gate = WakeGate()
        // 1.0.146: el repaso de un nombre dudoso empieza con el «hola», en otro hilo, en vez de al acabar la frase.
        val early = EarlyCheck(object : EarlyCheck.Ear {
            override fun reset() = freeRec.reset()
            override fun hear(block: ShortArray) = if (freeRec.acceptWaveForm(block, block.size)) JSONObject(freeRec.result).optString("text") else null
            override fun finish(): String = JSONObject(freeRec.finalResult).optString("text")
        })
        /** El parcial lleva un «hola» (o «silencio», o callado, «despierta»): quizá lo estén llamando. */
        var hello = false
        /** «Silencio» ya lo ha cortado; hasta esta hora se mira si detrás venía su nombre (botón del pánico). */
        var nameUntil = 0L
        /** Lo último que se ha oído, escrito por el reconocedor libre. */
        fun reheard(blocks: Int): String {
            val said = StringBuilder()
            early.stop()
            freeRec.reset()
            for (b in preroll.toList().takeLast(blocks)) if (freeRec.acceptWaveForm(b, b.size)) said.append(JSONObject(freeRec.result).optString("text")).append(' ')
            said.append(JSONObject(freeRec.finalResult).optString("text"))
            freeRec.reset()
            return said.toString().trim()
        }
        /** Un nombre dudoso se repasa con el reconocedor libre antes de darse por llamado. */
        fun calledMe(name: String, trailing: Boolean): Boolean {
            if (settings().wakeSensitivity >= 2 || !WakeGate.doubtful(name)) return true
            val t0 = System.currentTimeMillis()
            val ahead = early.finish()
            // Si el adelantado no lo ve claro, se oye otra vez con más de lo de antes: descartaba llamadas de verdad.
            val enough = ahead != null && (WakeGate.sounds(ahead) || gate.insists(t0))
            val heard = if (enough) ahead!! else reheard(if (trailing) CHECK_LONG_BLOCKS else CHECK_BLOCKS)
            val now = System.currentTimeMillis()
            return gate.accept(heard, now).also { ok -> logState("«$name» repasado en ${now - t0} ms${if (enough) " (adelantado)" else if (ahead != null) " (segunda vuelta)" else ""}: sonaba «${heard.takeLast(50)}» → " + if (ok) "me llamas" else "no es a mí") }
        }
        /** «¡Silencio, Athoox!» o, ya callado, «despierta, Athoox»: se comprueba con el reconocedor libre y se hace. */
        suspend fun hushOrAwake(json: JSONObject, clean: String) {
            val conf = confidence(json)
            val t0 = System.currentTimeMillis()
            val ahead = if (conf < 0.5) null else early.finish()
            val heard = when {
                conf < 0.5 -> ""
                ahead == null -> reheard(CHECK_LONG_BLOCKS)
                VoiceCommands.settled(hushed, conf, ahead) -> ahead
                else -> reheard(CHECK_BLOCKS)
            }
            val sure = VoiceCommands.meantIt(hushed, conf, heard)
            logState("«$clean» (confianza ${"%.2f".format(conf)}; repasado en ${System.currentTimeMillis() - t0} ms, sonaba «${heard.takeLast(40)}») → " + if (sure) (if (hushed) "despierto" else "silencio total") else "no es a mí")
            if (sure) withContext(Dispatchers.Main) { safely("silencio total") { if (hushed) awaken(app, "«$clean»") else panic(app, "«$clean»") } }
        }
        try {
            audio.startRecording()
            // Justo después de usar el reconocedor de Google el micrófono puede seguir ocupado unos
            // instantes: antes esto paraba Vosk para siempre (no se podía cortar ni seguir hablando).
            if (audio.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw MicLost("el micrófono está ocupado")
            micOpenAt = System.currentTimeMillis()
            withContext(Dispatchers.Main) { if (_state.value.phase == AssistantPhase.LOADING) set(AssistantPhase.WAITING) }
            val buf = ShortArray(RATE / 10) // 100 ms
            var lastPartial = ""
            var partialAt = 0L
            var lastLevel = 0L
            var badReads = 0
            var silentSince = 0L
            var heardSomething = false
            var mutedSince = 0L
            var gapVoice = 0
            while (coroutineScopeActive()) {
                val n = audio.read(buf, 0, buf.size)
                if (n <= 0) {
                    // Un error de lectura seguido (p. ej. ERROR_DEAD_OBJECT) no se arregla solo.
                    if (++badReads > 20) throw MicLost("error de lectura $n")
                    delay(50); continue
                }
                badReads = 0
                val now = System.currentTimeMillis()
                if (n == buf.size) {
                    preroll.addLast(buf.copyOf()); while (preroll.size > CHECK_LONG_BLOCKS) preroll.removeFirst()
                    early.feed(preroll.last())
                }
                // Ceros exactos durante mucho rato (sin estar callado) = el micrófono se ha quedado mudo.
                var allZero = true
                for (i in 0 until n) if (buf[i].toInt() != 0) { allZero = false; break }
                if (!allZero) { silentSince = 0L; micSoundAt = now; if (!heardSomething) { heardSomething = true; onAudio() } }
                else if (!muted) {
                    // Solo esperando «Hola Athos»: en plena conversación no se reabre (cortaba la frase).
                    // Windows/el emulador dan ceros exactos en silencio, así que se espera bastante.
                    if (silentSince == 0L) silentSince = now
                    else if (heardSomething && now - silentSince > 15_000 && _state.value.phase == AssistantPhase.WAITING) throw MicLost("sin audio")
                }
                if (now - lastLevel > 80) {
                    lastLevel = now
                    val lvl = if (muted) 0f else rms(buf, n)
                    // Solo se publica si cambia de forma apreciable: cada publicación recompone la
                    // tarjeta y la burbuja del asistente, y con ruido de fondo eran 12 por segundo.
                    val shown = _state.value.level
                    if (kotlin.math.abs(lvl - shown) >= 0.04f || (lvl == 0f && shown != 0f)) _state.update { it.copy(level = lvl) }
                }
                if (resetRecognizer) {
                    early.stop(); hello = false
                    resetRecognizer = false; wakeRec.reset(); cmdRec.reset(); lastPartial = ""
                    if (nameUntil == 0L) { bargeRec.reset(); freeRec.reset() }
                    utterance.clear(); speaking = false
                }
                if (hushed != Silence.total.value) { hushed = !hushed; wakeRec.close(); wakeRec = wakeRecognizer(hushed); lastPartial = "" }
                if (nameUntil != 0L) {
                    early.stop(); hello = false
                    // «Silencio…» ya lo ha cortado: si detrás dice «…Athoox», no es solo esta frase, es el botón del pánico.
                    val closed = JSONObject(if (bargeRec.acceptWaveForm(buf, n)) bargeRec.result else bargeRec.partialResult).let { it.optString("text").ifBlank { it.optString("partial") } }
                    val free = JSONObject(if (freeRec.acceptWaveForm(buf, n)) freeRec.result else freeRec.partialResult).let { it.optString("text").ifBlank { it.optString("partial") } }
                    val named = VoiceCommands.hushes(closed) || VoiceCommands.hushes(free)
                    if (named || muted || now > nameUntil) {
                        nameUntil = 0L; bargeRec.reset(); freeRec.reset()
                        if (named) withContext(Dispatchers.Main) { safely("silencio total") { panic(app, "«$free» mientras hablaba") } }
                    }
                }
                // Por si no llega el aviso de fin de la voz: nunca más de 30 s sordo.
                // Una explicación larga (con la voz TARS, lenta) pasa de 30 s: solo se da por perdido si ya no suena.
                if (muted) { if (mutedSince == 0L) mutedSince = now else if (now - mutedSince > 30_000 && (now - mutedSince > 180_000 || !stillTalking())) { muted = false; resetRecognizer = true } }
                else { mutedSince = 0L; if (checkUntil != 0L) { checkUntil = 0L; duckVoice(false) } }
                if (muted) {
                    // Mientras habla, el reconocedor libre hace falta para oírte encima.
                    early.stop(); hello = false
                    // El eco conocido aprende también durante la gracia (lo que suena frente a lo que oye).
                    // Con la voz bajada no se aprende: se creería que los altavoces suenan menos.
                    val overRef = if (checkUntil != 0L) false else echoRef.mic(buf, n, now)
                    if (mutedSince != 0L && now - mutedSince < BARGE_GRACE_MS) { bargeRec.reset(); freeRec.reset(); echoLevels.clear(); continue }
                    echoLevels.add(rms(buf, n)); if (echoLevels.size > ECHO_WINDOW) echoLevels.removeAt(0)
                    // Dos oídos mientras habla:
                    // - «Hola Athos» con la gramática cerrada (el modelo no conoce «BMW»);
                    // - las palabras de corte («para», «cancela», «pausa»…) con el reconocedor LIBRE. Antes iban
                    //   en la gramática cerrada, que mete cualquier sonido en una de sus palabras: de su propia
                    //   voz («Castillo de Alcalá») sacaba «cállate». El libre transcribe su eco como lo que es,
                    //   y si aun así sale una palabra de corte que ella misma acaba de decir, se ignora.
                    val gFinal = bargeRec.acceptWaveForm(buf, n)
                    val gJson = JSONObject(if (gFinal) bargeRec.result else bargeRec.partialResult)
                    val gRaw = if (gFinal) gJson.optString("text") else gJson.optString("partial")
                    // «Di Hola Athoox»: si la frase que está diciendo lleva su nombre, su eco no es una orden.
                    val wakeHit = VoiceCommands.bargePhraseAtEnd(gRaw)?.takeIf { VoiceCommands.afterWakeWord(it) != null && (!gFinal || bargeConfident(gJson, it)) && !saysOwnName() }
                    val fFinal = freeRec.acceptWaveForm(buf, n)
                    val fRaw = JSONObject(if (fFinal) freeRec.result else freeRec.partialResult).optString(if (fFinal) "text" else "partial")
                    val tail = fRaw.trim().split(' ').filter { it.isNotBlank() }.takeLast(3).joinToString(" ")
                    // «Cancela», «detente», «silencio»… en cualquier parte de lo transcrito (no solo al final:
                    // su eco sigue escribiéndose detrás), salvo que sea una palabra que ella misma está diciendo.
                    val strong = VoiceCommands.stopKinds(fRaw).firstOrNull { !saysItNow(it) }
                    // Pausa entre frases: su voz no suena, así que lo que se oiga por encima del ruido puedes ser tú.
                    val gapAt = gapSince
                    gapVoice = if (gapAt != 0L && now - gapAt > 200 && rms(buf, n) > maxOf(ambient * 3f, 0.08f)) gapVoice + 1 else 0
                    val wordHit = strong ?: (VoiceCommands.bargePhraseAtEnd(tail) ?: VoiceCommands.fuzzyStop(tail))?.takeIf { VoiceCommands.afterWakeWord(it) == null }
                    // El parcial libre crece sin parar mientras suena la voz: se reinicia de vez en cuando.
                    if (fRaw.length > 120) freeRec.reset()
                    if (gFinal && wakeHit == null) bargeRec.reset()
                    // «¡Silencio, Athoox!» encima de su voz: la lista cerrada lo oye mejor que el libre, y con la frase ya entera
                    // no hay que esperar a que diga su nombre después.
                    if ((VoiceCommands.hushes(fRaw) || gFinal && VoiceCommands.hushes(gRaw) && confidence(gJson) >= HUSH_OVER_CONF) && !saysItNow("silencio")) {
                        bargeHit = null; checkUntil = 0L; nameUntil = 0L
                        bargeRec.reset(); freeRec.reset()
                        withContext(Dispatchers.Main) { safely("silencio total") { panic(app, "«${gRaw.takeLast(30)}» mientras hablaba; libre: «${fRaw.takeLast(30)}»") } }
                        continue
                    }
                    val hit = wakeHit ?: wordHit
                    if (hit != bargeHit) { bargeHit = hit; bargeSince = now }
                    val stableMs = if (wakeHit == null && strong != null) STRONG_STABLE_MS else BARGE_STABLE_MS
                    if (hit != null && (gFinal && wakeHit != null || fFinal && wordHit != null || now - bargeSince >= stableMs)) {
                        bargeHit = null; checkUntil = 0L
                        // Tras «silencio» se sigue oyendo la misma frase, por si acaba en su nombre.
                        if (hit == "silencio") nameUntil = now + NAME_AFTER_MS else { bargeRec.reset(); freeRec.reset() }
                        val ratio = voiceOverEcho(echoLevels).second
                        _state.update { it.copy(lastText = "(hablando) $hit") }
                        withContext(Dispatchers.Main) { safely("interrupción") { logState("oído mientras habla: «$hit» (micro ${"%.1f".format(ratio)}× su eco; libre: «${fRaw.takeLast(40)}»)"); onBargeIn(hit) } }
                    } else if (checkUntil != 0L) {
                        if (VoiceCommands.foreignSpeech(fRaw, recentReply())) {
                            val said = fRaw.replace("[unk]", " ").trim()
                            checkUntil = 0L; seed = said
                            bargeRec.reset(); freeRec.reset()
                            withContext(Dispatchers.Main) { safely("voz encima") { onVoiceOver(said) } }
                        } else if (now >= checkUntil) {
                            // No eras tú (su eco, la radio, un ruido): sigue como si nada, sin haberse cortado.
                            checkUntil = 0L; checkAfter = now + CHECK_REST_MS
                            echoLevels.clear(); overCount = 0
                            duckVoice(false)
                            logState("no eras tú («${fRaw.takeLast(30)}»): sigo")
                        }
                    } else if (hit == null && voiceOver && now >= checkAfter) {
                        // 1.0.109: el volumen ya no la corta nunca, solo hace sospechar. Antes se callaba con su
                        // propio eco o con la radio. Sin la opción (por defecto), solo la cortan las palabras.
                        val loud = echoLevels.size >= VOICE_OVER_MIN_BLOCKS && now - mutedSince > VOICE_OVER_GRACE_MS &&
                            voiceOverEcho(echoLevels).second >= VOICE_OVER_RATIO
                        overCount = if (loud) overCount + 1 else 0
                        val suspect = gapVoice >= GAP_VOICE_BLOCKS ||
                            (if (echoRef.active) overRef && now - mutedSince > VOICE_OVER_REF_GRACE_MS else overCount >= VOICE_OVER_BLOCKS)
                        if (suspect && duckVoice(true)) {
                            overCount = 0; gapVoice = 0
                            checkUntil = now + CHECK_MS
                            freeRec.reset()
                            logState("oigo algo encima: bajo la voz y miro si eres tú")
                        }
                    }
                    continue
                }
                if (_state.value.phase == AssistantPhase.WAITING || _state.value.phase == AssistantPhase.LISTENING) echoRef.idle(buf, n)
                if (_state.value.phase == AssistantPhase.WAITING) ambient = ambient * 0.98f + rms(buf, n) * 0.02f
                val wantCmd = _state.value.phase == AssistantPhase.LISTENING
                if (wantCmd != usingCmd) {
                    usingCmd = wantCmd
                    (if (wantCmd) cmdRec else wakeRec).reset()
                    early.stop(); hello = false
                    lastPartial = ""
                    utterance.clear(); speaking = false
                }
                if (feedPreroll && usingCmd) {
                    // Se calló porque hablabas encima: lo que ya habías dicho entra también en la orden.
                    feedPreroll = false
                    val said = seed
                    seed = null
                    if (!said.isNullOrBlank()) { utterance.append(said); utteranceAt = now }
                    else for (b in preroll.toList().takeLast(PREROLL_BLOCKS + 1).dropLast(1)) if (cmdRec.acceptWaveForm(b, b.size)) {
                        val t = JSONObject(cmdRec.result).optString("text").replace("[unk]", "").trim()
                        if (t.isNotBlank()) { if (utterance.isNotEmpty()) utterance.append(' '); utterance.append(t); utteranceAt = now }
                    }
                }
                val rec = if (usingCmd) cmdRec else wakeRec
                if (rec.acceptWaveForm(buf, n)) {
                    val json = JSONObject(rec.result)
                    val text = json.optString("text")
                    lastPartial = ""
                    speaking = false
                    val clean = text.replace("[unk]", "").trim()
                    if (text.isNotBlank()) _state.update { it.copy(lastText = text) }
                    if (clean.isNotBlank()) {
                        if (usingCmd) {
                            if (utterance.isNotEmpty()) utterance.append(' ')
                            utterance.append(clean)
                            utteranceAt = now
                            if (listenUntil > 0) listenUntil = maxOf(listenUntil, now + END_SILENCE_UNSURE_MS + 1_000)
                        } else if (hushed && VoiceCommands.awakes(clean) || !hushed && VoiceCommands.hushes(clean)) {
                            hushOrAwake(json, clean)
                        } else if (wakeAccepted(json, clean, settings().wakeSensitivity)) {
                            // ¿Ha seguido hablando tras «Hola Athoox» sin esperar al pitido? (palabras [unk] detrás del nombre)
                            val trailing = text.substringAfterLast(clean.substringAfterLast(' '), "")
                            val more = trailing.split(' ').count { it == "[unk]" } >= 2
                            if (calledMe(clean, more)) {
                                spokeAfterWake = more
                                withContext(Dispatchers.Main) { safely("onFinal") { onFinal(clean) } }
                            }
                        }
                    }
                    early.stop(); hello = false
                } else {
                    val partial = JSONObject(rec.partialResult).optString("partial")
                    if (partial != lastPartial) {
                        lastPartial = partial
                        partialAt = now
                        if (listenUntil > 0) listenUntil = maxOf(listenUntil, now + 2_500)
                        val clean = partial.replace("[unk]", "").trim()
                        speaking = clean.isNotBlank()
                        if (speaking) utteranceAt = now
                        val greeted = !usingCmd && VoiceCommands.mayCall(clean, hushed)
                        if (greeted && !hello && (settings().wakeSensitivity < 2 || !VoiceCommands.saidHello(clean))) early.start(preroll.toList().takeLast(EarlyCheck.BEFORE_BLOCKS))
                        else if (!greeted) early.stop()
                        hello = greeted
                        val shown = listOf(utterance.toString(), clean).filter { it.isNotBlank() }.joinToString(" ")
                        if (shown.isNotBlank()) withContext(Dispatchers.Main) { safely("onPartial") { onPartial(shown) } }
                    } else if (!usingCmd && partial.isNotBlank() && now - partialAt >= WAKE_EARLY_MS &&
                        partial.replace("[unk]", "").trim().let { (if (hushed) VoiceCommands.awakes(it) else VoiceCommands.hushes(it)) || VoiceCommands.afterWakeWord(it)?.isBlank() == true }) {
                        // «Hola Athoox» (o «silencio, Athoox», o «despierta, Athoox») y se ha callado: no se espera al fin de frase de Vosk (medio
                        // segundo o más de silencio); se cierra ya la frase y se mira su confianza.
                        val json = JSONObject(rec.finalResult)
                        val clean = json.optString("text").replace("[unk]", "").trim()
                        lastPartial = ""
                        speaking = false
                        if (if (hushed) VoiceCommands.awakes(clean) else VoiceCommands.hushes(clean)) hushOrAwake(json, clean)
                        else if (clean.isNotBlank() && wakeAccepted(json, clean, settings().wakeSensitivity) && calledMe(clean, false)) {
                            logState("«$clean» aceptado sin esperar al fin de frase (${_state.value.lastText?.substringAfterLast('(')}")
                            withContext(Dispatchers.Main) { safely("onFinal") { onFinal(clean) } }
                        }
                        early.stop(); hello = false
                    }
                }
                // Terminó de hablar: se entiende la frase entera.
                // Si lo dicho aún no tiene sentido («busca la…»), se espera más: estará pensando.
                val endSilence = when {
                    utterance.isEmpty() -> END_SILENCE_MS
                    VoiceCommands.quick(VoiceCommands.stripWakeWords(utterance.toString())) != null -> QUICK_SILENCE_MS
                    VoiceCommands.parse(VoiceCommands.stripWakeWords(utterance.toString())) is Command.Unknown -> END_SILENCE_UNSURE_MS
                    else -> END_SILENCE_MS
                }
                if (utterance.isNotEmpty() && !speaking && (now - utteranceAt >= endSilence || listenUntil in 1 until now)) {
                    val whole = utterance.toString()
                    utterance.clear()
                    listenUntil = 0
                    withContext(Dispatchers.Main) { safely("onFinal") { onFinal(whole) } }
                }
                if (listenUntil in 1 until now && !speaking) {
                    listenUntil = 0
                    withContext(Dispatchers.Main) { safely("timeout") { onListenTimeout() } }
                }
            }
        } finally {
            runCatching { audio.stop() }
            runCatching { echo?.release() }
            audio.release()
            early.close { freeRec.close() }
            wakeRec.close()
            cmdRec.close()
            bargeRec.close()
        }
    }

    /**
     * Un fallo al ejecutar una orden no debe matar la escucha (antes, tras un error, «Hola Athos» dejaba
     * de funcionar hasta reiniciar la app): se avisa y se vuelve a esperar.
     */
    /** Último fallo atendiendo una orden, con hora y lo último oído (Diagnóstico). */
    @Volatile var lastFailure: String? = null
        private set

    private inline fun safely(what: String, block: () -> Unit) {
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

    /**
     * ¿Vale esta frase de activación? Mira la confianza de cada palabra que da Vosk y, en sensibilidad
     * baja, exige la sigla entera («be eme uve doble»). 0 = baja, 1 = normal, 2 = alta.
     */
    private fun wakeAccepted(json: JSONObject, text: String, sensitivity: Int): Boolean {
        if (VoiceCommands.afterWakeWord(text) == null) return false
        val words = json.optJSONArray("result")
        val confs = if (words == null || words.length() == 0) listOf(1.0)
        else (0 until words.length()).map { words.getJSONObject(it).optDouble("conf", 1.0) }
        // «Hola Athos» es corto: la «a» de «a tos» sale casi siempre con poca confianza y antes, con
        // el mínimo de todas las palabras, se descartaba. Ahora en sensibilidad normal vale la media.
        val minConf = if (sensitivity == 0) confs.min() else confs.average()
        // Solo «Athoox» (una palabra, sin «hola»): se pide más confianza, que una palabra suelta
        // se confunde antes con el ruido o con lo que habla otro.
        val needed = if (VoiceCommands.saidHello(text)) when (sensitivity) { 0 -> 0.8; 1 -> 0.55; else -> 0.0 }
        else when (sensitivity) { 0 -> 0.85; 1 -> 0.6; else -> 0.4 }
        val full = VoiceCommands.hasFullName(text)
        val ok = minConf >= needed && (sensitivity > 0 || full)
        _state.update { it.copy(lastText = "$text (confianza ${"%.2f".format(minConf)}${if (ok) "" else ", descartada"})") }
        return ok
    }

    /** Confianza media de las palabras de verdad de la frase (sin los [unk]). */
    private fun confidence(json: JSONObject): Double {
        val words = json.optJSONArray("result") ?: return 1.0
        return (0 until words.length()).map { words.getJSONObject(it) }.filter { it.optString("word") != "[unk]" }.map { it.optDouble("conf", 1.0) }.ifEmpty { listOf(1.0) }.average()
    }

    /** ¿Están las últimas palabras (la orden [hit]) reconocidas con confianza alta? */
    private fun bargeConfident(json: JSONObject, hit: String): Boolean {
        val words = json.optJSONArray("result") ?: return true
        val n = hit.split(' ').size
        if (words.length() < n) return true
        return (words.length() - n until words.length()).all { words.getJSONObject(it).optDouble("conf", 1.0) >= BARGE_MIN_CONF }
    }

    private suspend fun coroutineScopeActive() = kotlin.coroutines.coroutineContext.isActive

    private const val ECHO_WINDOW = EchoGate.WINDOW
    private fun voiceOverEcho(levels: List<Float>) = EchoGate.voiceOverEcho(levels)


    private fun rms(buf: ShortArray, n: Int): Float {
        var sum = 0.0
        for (i in 0 until n) sum += buf[i].toDouble() * buf[i]
        // ~3000 de RMS es voz alta cerca del micro.
        return (sqrt(sum / n) / 3000.0).toFloat().coerceIn(0f, 1f)
    }

    private fun onPartial(text: String) {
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

    private fun onFinal(text: String) {
        when (_state.value.phase) {
            AssistantPhase.WAITING -> {
                val rest = VoiceCommands.afterWakeWord(text) ?: return
                if (Silence.total.value) { showHushed(); return }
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

    // ---------------------------------------------------------------- conductores

    /** «Buenos días, Luis. Te reconozco la voz. Ajusto tu perfil: …», con los ajustes ya cargados. */
    private fun welcome(name: String, how: String = ""): String {
        val h = java.time.LocalTime.now().hour
        val hello = when (h) { in 6..12 -> "Buenos días"; in 13..20 -> "Buenas tardes"; else -> "Buenas noches" }
        val st = settings()
        val copilot = if (st.copilotEnabled) "copiloto activado" else "copiloto desactivado"
        return "$hello, $name. ${how.let { if (it.isBlank()) "" else "$it " }}Ajusto tu perfil: humor al ${st.assistantHumor} por ciento y $copilot."
    }

    /** Lo que se guarda en memoria se vuelve a leer del perfil que acaba de entrar. */
    private fun loadProfileState() {
        loadMemory(app)
        speaker.clear()
        Personality.userName = com.cockpitf30.system.Profiles.callName(com.cockpitf30.system.Profiles.current(app))
        _humor.value = settings().assistantHumor
        Personality.recent.load(settings().assistantRecentLines)
        com.cockpitf30.ui.theme.DriveModes.load(app)
        com.cockpitf30.radio.Radio.reloadProfile()
        copilotMemory.said.clear()
        // La voz, la velocidad y el «interrumpir» son de cada conductor: se aplican ya.
        runCatching { applyVoice() }
        com.cockpitf30.system.PanelTuning.loadLook(app)
        com.cockpitf30.ui.components.AmbientLight.reload()
        profileVersion.value++
        if (audioJob?.isActive == true && _state.value.phase != AssistantPhase.ANSWERING) startAudio(quiet = true)
    }

    /** Aviso de arranque: «Soy Luis». El perfil de Zeus sigue pidiendo su PIN si lo tiene. */
    fun pickDriver(context: Context, p: com.cockpitf30.system.Profile) {
        if (p.capi && com.cockpitf30.system.Profiles.hasPin(context)) {
            com.cockpitf30.system.DriverId.greeting.value = null
            com.cockpitf30.system.DriverId.askPin.value = p.name
        } else selectUser(context, p.name)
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
    fun askWho(context: Context) {
        app = context.applicationContext
        com.cockpitf30.system.DriverId.greeting.value = null
        com.cockpitf30.ui.screens.SettingsNav.pending = com.cockpitf30.ui.screens.SettingsSection.USERS
        navigator?.invoke(Screen.SETTINGS)
    }


    private fun onListenTimeout() {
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

    /** «Hola Athos»: pitido y a escuchar la orden. */
    /** Tras «Hola Athoox» siguió hablando sin esperar al pitido: esa orden no se ha podido oír. */
    @Volatile private var spokeAfterWake = false

    private fun wake() {
        if (demoHold) return
        if (Silence.total.value) { showHushed(); return }
        ignoredInFollowUp = 0
        val spoke = spokeAfterWake
        spokeAfterWake = false
        // Las órdenes las entiende mucho mejor el reconocedor de Google (si la radio lo tiene); Vosk
        // solo escucha «Hola Athos» y las interrupciones.
        val backup = useGoogle() && googleDeaf.useBackup()
        if (backup) logState("Google sigue mudo: esta orden la escucha Vosk")
        if (useGoogle() && !backup) {
            listenWithGoogle()
            // 1.0.100: lo dicho de un tirón tras el nombre no lo oye nadie (Vosk solo conoce «Hola Athoox» y
            // Google aún no estaba abierto). Antes solo pitaba y a los 8 s «No te he oído»: ahora lo pide en pantalla.
            if (spoke) {
                logState("siguió hablando tras «Hola Athoox» sin esperar al pitido: se pide repetir")
                val now = System.currentTimeMillis()
                _state.update { it.copy(reply = "Dímelo otra vez, después del aviso", replyAt = now, replyUntil = now + 5_000) }
            }
            return
        }
        followUp = false
        heardBeganAt = 0L
        listenUntil = System.currentTimeMillis() + LISTEN_MS
        _state.update { it.copy(phase = AssistantPhase.LISTENING, heard = null, reply = null, engine = "Vosk", followUp = false, paused = false) }
        beep()
    }

    private fun beep() = CueSound.play(app, soft = false)

    /** Aviso suave de «ya te escucho» en la conversación seguida (antes no había ninguno y se hablaba antes de tiempo). */
    private fun cue() = CueSound.play(app, soft = true)

    // ---------------------------------------------------------------- toque en la tarjeta

    /** Tocar la tarjeta: atender una orden ya, sin «Hola Athos». */
    fun tap(context: Context) {
        app = context.applicationContext
        if (demoHold) { logState("demo: toque ignorado (no escucho durante la demo)"); return }
        if (Silence.total.value && settings().assistantEnabled) { showHushed(); return }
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

    /** Ajustes: órdenes con Google, y la radio tiene su reconocedor. */
    private fun useGoogle(): Boolean = settings().commandsWithGoogle && googleAvailable()

    fun googleAvailable(): Boolean = ::app.isInitialized && runCatching { SpeechRecognizer.isRecognitionAvailable(app) }.getOrDefault(false)

    /**
     * Escucha una orden con el reconocedor de Google (entiende el habla normal mucho mejor que el
     * modelo pequeño de Vosk). El micrófono de Vosk se suelta mientras tanto y se vuelve a abrir al
     * acabar, para oír «Hola Athos» y las interrupciones. [followUp]: conversación seguida, sin pitido
     * ni «No te he oído» si no se dice nada.
     */
    private fun listenWithGoogle(followUp: Boolean = false, timeoutMs: Long = LISTEN_MS, cue: Boolean = true) {
        if (demoHold) return
        if (!SpeechRecognizer.isRecognitionAvailable(app)) {
            if (!followUp && !openGoogleAssistant(null)) say("Aún no tengo el modelo de voz y la radio no tiene el reconocedor de Google")
            return
        }
        this.followUp = followUp
        listenUntil = 0
        heardBeganAt = 0L
        googleAskedAt = System.currentTimeMillis()
        _state.update { it.copy(phase = AssistantPhase.LISTENING, heard = null, reply = if (followUp) it.reply else null, engine = "Google", followUp = followUp, paused = false, opening = true) }
        val vosk = audioJob
        audioJob = null
        stopGoogle()
        scope.launch {
            // Hasta que Vosk suelta el micrófono, Google no puede abrirlo (error «ocupado»).
            vosk?.cancelAndJoin()
            if (_state.value.phase != AssistantPhase.LISTENING || _state.value.engine != "Google") { backToVosk(); return@launch }
            startGoogle(followUp, timeoutMs, cueOnReady = cue)
        }
    }

    /** Se puede seguir escuchando: con Google o con el micrófono de Vosk abierto. */
    private fun canListen() = resumed && (useGoogle() || audioJob?.isActive == true)

    /** Vuelve a abrir el micrófono de Vosk sin tocar la fase (puede estar respondiendo). */
    private fun backToVosk() {
        if (!resumed || audioJob?.isActive == true || !VoiceModel.isReady(app) || !settings().assistantEnabled) return
        logState("vuelve Vosk")
        startAudio(quiet = true)
    }

    /** Registro de lo que hace el asistente (Diagnóstico): fase, motor y micrófono, con hora. */
    private val _stateLog = MutableStateFlow<List<String>>(emptyList())
    val stateLog: StateFlow<List<String>> = _stateLog.asStateFlow()

    private fun logState(what: String) {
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
    private var googleAskedAt = 0L
    /** Sesión de escucha de Google en curso: los avisos de una anterior se ignoran. */
    private var googleSession = 0

    /** 1.0.108: cuenta las veces seguidas que a Google no le llega nada de sonido. */
    private val googleDeaf = DeafGuard()

    /** Micrófonos abiertos ahora mismo en el aparato y si Android los tiene silenciados (Diagnóstico). */
    private fun micReport(): Pair<String, Boolean> = runCatching {
        val all = app.getSystemService(AudioManager::class.java).activeRecordingConfigurations
        val q = android.os.Build.VERSION.SDK_INT >= 29
        val each = all.joinToString(", ") { "fuente ${it.clientAudioSource}" + if (q && it.isClientSilenced) " SILENCIADO" else "" }
        "micros abiertos: ${all.size}" + (if (all.isEmpty()) "" else " ($each)") to (q && all.isNotEmpty() && all.all { it.isClientSilenced })
    }.getOrElse { "micros: ${it.javaClass.simpleName}" to false }

    /**
     * Una escucha de Google (un turno). 1.0.86, rehecho para la conversación seguida:
     * - Si Google falla ANTES de que hables (el reconocedor reutilizado da «ocupado», «error de cliente»
     *   o «no coincide» al instante; pasa mucho al abrirlo turno tras turno), se crea uno nuevo y se
     *   reintenta en el acto, sin pitar otra vez. Antes, en la conversación seguida, se caía a Vosk
     *   libre: el modelo pequeño no entiende frases normales, así que a la segunda o tercera frase «no
     *   entendía nada», ignoraba lo oído dos veces y cerraba la conversación.
     * - Si oye algo sin palabras (ruido, la cola de su propia voz) y queda tiempo, vuelve a escuchar
     *   con Google el tiempo que queda (con aviso suave).
     * - Vosk solo vuelve a abrir el micrófono cuando Google ha terminado del todo (Android 10 da el
     *   micrófono a la app de delante: con Vosk abierto a la vez, Google solo oiría silencio).
     */
    private fun startGoogle(followUp: Boolean, timeoutMs: Long, attempt: Int = 0, cueOnReady: Boolean = true) {
        val r = recognizer()
        if (r == null) { _state.update { it.copy(engine = "Vosk") }; settingsFallback(); return }
        google = r
        val session = ++googleSession
        var started = false
        var ready = false
        // 1.0.102: para Diagnóstico, cuánto sonido le llega a Google y si llegó a darnos algo.
        var peakDb = -99f
        var partials = 0
        var lastPartial: String? = null
        /** Cuándo cambió lo escrito por última vez, lo alto que suena y si ya se le ha pedido que acabe. */
        var partialAt = 0L
        val loud = Loudness()
        var closing = false
        /** Cuándo empezó a oír algo y cuándo dijo que se había acabado; [gaveUp]: Google no contesta y se cierra desde aquí. */
        var beganAt = 0L
        var endedAt = 0L
        var gaveUp = false
        val askedAt = System.currentTimeMillis()
        // La ventana de la conversación seguida cuenta desde que Google ya graba (tarda en abrirse).
        var readyAt = askedAt
        fun left() = readyAt + timeoutMs - System.currentTimeMillis()
        fun live() = google === r && googleSession == session
        /** Otra escucha de Google en el mismo turno, con reconocedor nuevo si el de ahora se ha roto. */
        fun again(why: String, fresh: Boolean, ms: Long, cue: Boolean) {
            logState("Google $why: reintento ${attempt + 1}")
            quickJob?.cancel()
            if (fresh) dropRecognizer() else stopGoogle()
            startGoogle(followUp, ms, attempt + 1, cueOnReady = cue)
        }
        fun finish(result: String?, error: Int?) {
            if (!live()) return
            // Google a veces falla al cerrar la frase (mala cobertura, ruido) cuando ya la había transcrito: vale lo oído.
            val text = result?.takeIf { it.isNotBlank() } ?: lastPartial?.also { logState("Google sin final (${googleError(error)}): uso lo ya oído") }
            if (text.isNullOrBlank()) logState(
                "Google sin texto: ${googleError(error)} · nivel máx ${peakDb.toInt()} dB · " +
                    (if (started) "oyó empezar a hablar" else "no oyó voz") + " · $partials parciales · ${System.currentTimeMillis() - readyAt} ms",
            )
            // Mudo del todo (ni ruido de fondo): el reconocedor se reutiliza siempre, así que uno que se queda
            // sordo lo estaría hasta cerrar la app. «No coincide» no contaba como avería: ahora se renueva.
            if (!text.isNullOrBlank() || started || peakDb > SILENT_DB) googleDeaf.heard()
            else if (!followUp) { googleDeaf.silent(); dropRecognizerLater() }
            quickJob?.cancel()
            stopGoogle()
            turnEndedAt = if (text.isNullOrBlank()) 0L else maxOf(partialAt, loud.at)
            this.followUp = false
            if (_state.value.phase == AssistantPhase.LISTENING) set(if (VoiceModel.isReady(app)) AssistantPhase.WAITING else AssistantPhase.NO_MODEL)
            when {
                !text.isNullOrBlank() -> {
                    val cmd = VoiceCommands.afterWakeWord(text)?.ifBlank { null } ?: text
                    execute(cmd, followUp)
                }
                // Había una pregunta en el aire y se te oyó hablar: antes se iba sin decir nada. Se pide repetir una vez.
                // (No mientras piensa la respuesta: ahí un ruido no merece «¿me lo repites?».)
                followUp && started && !gaveUp && !repeatAsked && !Quiz.playing && settings().assistantFollowUp && chatInFlight == null &&
                    (conversation.pending == Pending.Reply || conversation.pending is Pending.Confirm) -> {
                    repeatAsked = true
                    logState("seguida: hablaste y no se entendió; pide repetir")
                    say(Personality.recent.choose(Talk.AGAIN) ?: Talk.AGAIN.first(), listenAfter = maxOf(followMs(), ASKED_MS))
                }
                followUp -> logState("seguida: fin (${error?.let { "Google $it" } ?: "sin nada"})")
                error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == null ->
                    _state.update { it.copy(reply = "No te he oído", replyAt = System.currentTimeMillis(), replyUntil = System.currentTimeMillis() + 3_000) }
                else -> {
                    lastFailure = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date()) + " · reconocedor de Google: error $error"
                    say("El reconocedor de Google ha fallado. Prueba otra vez")
                }
            }
            // Si no ha vuelto a escuchar con Google, Vosk recupera el micrófono («Athoox», cortarla hablando).
            if (google == null && !(_state.value.phase == AssistantPhase.LISTENING && _state.value.engine == "Google")) backToVosk()
        }
        /** Ya graba: pitido (o aviso suave en la conversación seguida) en ese momento, no antes. */
        fun onReady() {
            if (ready || !live()) return
            ready = true
            readyAt = System.currentTimeMillis()
            logState("Google listo en ${readyAt - googleAskedAt} ms" + if (attempt > 0) " (intento ${attempt + 1})" else "")
            // Google pone su pitido al abrir: el nuestro encima sobraba (1.0.137).
            _state.update { it.copy(opening = false) }
            // Si a Google no le llega ni el ruido de fondo, se mira quién tiene el micrófono; si Android lo
            // ha silenciado, reconocedor nuevo en el acto (con su pitido: lo dicho hasta ahora se ha perdido).
            scope.launch {
                delay(SILENT_CHECK_MS)
                if (!live() || started || partials > 0 || peakDb > SILENT_DB) return@launch
                val (report, silenced) = micReport()
                logState("Google no recibe sonido · $report")
                if (silenced && attempt < GOOGLE_RETRIES) again("silenciado por Android", fresh = true, ms = timeoutMs, cue = true)
            }
        }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = onReady()
            override fun onBeginningOfSpeech() {
                onReady(); started = true
                if (beganAt == 0L) beganAt = System.currentTimeMillis()
                if (heardBeganAt == 0L && live()) heardBeganAt = System.currentTimeMillis()
            }
            override fun onRmsChanged(rmsdB: Float) {
                if (!live()) return
                onReady()
                if (rmsdB > peakDb) peakDb = rmsdB
                loud.add(rmsdB, System.currentTimeMillis())
                val l = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                if (kotlin.math.abs(l - _state.value.level) >= 0.04f) _state.update { it.copy(level = l) }
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { endedAt = System.currentTimeMillis() }
            override fun onError(error: Int) {
                if (!live()) return
                val now = System.currentTimeMillis()
                // Falla al abrirse (antes de oír nada y enseguida): reconocedor nuevo y otra vez, sin pitar de nuevo.
                val glitch = !closing && !started && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT &&
                    error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS && (!ready || now - readyAt < 1_500)
                if (glitch && attempt < GOOGLE_RETRIES) {
                    again("error $error al abrirse", fresh = true, ms = if (ready) left().coerceAtLeast(3_000L) else timeoutMs, cue = !ready && cueOnReady)
                    return
                }
                // Conversación seguida: ha oído algo sin palabras (ruido, la cola de su voz) y queda tiempo.
                if (followUp && lastPartial == null && error == SpeechRecognizer.ERROR_NO_MATCH && left() > 1_500 && attempt < GOOGLE_RETRIES) {
                    heardBeganAt = 0L
                    again("sin palabras", fresh = false, ms = left(), cue = true)
                    return
                }
                // Cualquier fallo de verdad: la próxima vez, un reconocedor nuevo (no arrastrar uno roto).
                if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) dropRecognizerLater()
                finish(null, error)
            }
            override fun onResults(results: Bundle?) = finish(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(), null)
            override fun onPartialResults(partialResults: Bundle?) {
                if (!live()) return
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() } ?: return
                partials++
                val same = t == lastPartial
                lastPartial = t
                if (!same) partialAt = System.currentTimeMillis()
                if (heardBeganAt == 0L) heardBeganAt = System.currentTimeMillis()
                _state.update { it.copy(heard = t) }
                // Ya se está cerrando, o Google repite lo mismo: la cuenta sigue.
                if (closing || same && quickJob?.isActive == true) return
                // «Rendimiento», «radares», «ruta»: en cuanto el parcial lo dice y se queda quieto, se
                // hace (Google aún esperaría 1,2 s de silencio y luego el resultado final).
                quickJob?.cancel()
                val cmd = VoiceCommands.afterWakeWord(t)?.ifBlank { null } ?: t
                if (VoiceCommands.quick(cmd) != null) quickJob = scope.launch {
                    delay(QUICK_STABLE_MS)
                    if (live() && _state.value.heard == t) {
                        logState("orden rápida «$cmd» sin esperar al final de Google")
                        finish(t, null)
                    }
                } else TurnEnd.waitMs(cmd, chatting())?.let { wait ->
                    // 1.0.147: una frase que ya tiene sentido se cierra en cuanto te callas, sin esperar el silencio fijo de
                    // Google. Si no hay nada que afinar («sí», «sigue») se hace ya; si no, se
                    // le pide que acabe (así da su versión buena) y, si tarda, vale lo que ya ha escrito.
                    quickJob = scope.launch {
                        while (true) { val left = maxOf(partialAt, loud.at) + wait - System.currentTimeMillis(); if (left <= 0) break; delay(left) }
                        if (!live()) return@launch
                        closing = true
                        logState("frase acabada («${t.takeLast(30)}», ${System.currentTimeMillis() - partialAt} ms quieta): no espero a Google")
                        if (wait > TurnEnd.ORDER_MS) { runCatching { r.stopListening() }; delay(CLOSE_MS) }
                        if (live()) finish(lastPartial, null)
                    }
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        runCatching {
            r.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    // Que no corte a la primera pausa («llévame a… la gasolinera»).
                    // 1.0.120: en plena charla se deja respirar más (1,8 s): una pausa entre dos frases ya no corta.
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, if (chatting()) CHAT_SILENCE_MS else 1_200L)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, if (chatting()) CHAT_SILENCE_MS else 1_200L)
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName),
            )
        }.onFailure {
            if (attempt < GOOGLE_RETRIES) { again("no arranca (${it.javaClass.simpleName})", fresh = true, ms = timeoutMs, cue = cueOnReady); return }
            finish(null, -1)
            dropRecognizer(); return
        }
        // Si nadie habla en el tiempo de escucha, se cierra (Google a veces espera mucho más).
        scope.launch {
            // Desde que graba (como mucho se esperan 3 s a que se abra).
            var w = 0L
            while (!ready && w < 3_000 && live()) { delay(100); w += 100 }
            val from = if (ready) readyAt else System.currentTimeMillis()
            // 1.0.148: también si ha oído un ruido y luego no dice nada más. Antes se quedaba esperando para siempre, sordo.
            while (live() && !GoogleWait.over(System.currentTimeMillis(), from, timeoutMs, beganAt, partialAt, endedAt)) delay(250)
            if (!live()) return@launch
            gaveUp = started || partials > 0
            if (gaveUp) { logState("Google oyó algo y no contesta: cierro yo la escucha"); dropRecognizerLater() }
            finish(null, SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        }
    }

    /** Google no ha podido arrancar: se sigue con Vosk. */
    private fun settingsFallback() {
        followUp = false
        set(AssistantPhase.WAITING)
        backToVosk()
    }

    private var quickJob: kotlinx.coroutines.Job? = null
    /** Cuándo dejaste de hablar en la última orden (0 = ya contestada): para medir lo que tarda en contestar. */
    private var turnEndedAt = 0L
    /** Lo que se espera a la versión final de Google tras pedirle que acabe. */
    private const val CLOSE_MS = 400L

    /** El reconocedor de Google, creado una vez y reutilizado (conectarse a su servicio cada vez tardaba). */
    private var recognizer: SpeechRecognizer? = null

    private fun recognizer(): SpeechRecognizer? = recognizer
        ?: runCatching { SpeechRecognizer.createSpeechRecognizer(app) }.onFailure { Log.w(TAG, "Reconocedor", it) }.getOrNull()?.also { recognizer = it }

    /** Acaba la escucha de Google en curso (suelta el micrófono) sin desconectar el reconocedor. */
    private fun stopGoogle() {
        google?.let { runCatching { it.cancel() } }
        google = null
        googleSession++
    }

    /** Desconecta el reconocedor de Google (la app sale de pantalla o falla): se creará otro. */
    private fun dropRecognizer() {
        stopGoogle()
        recognizer?.let { runCatching { it.destroy() } }
        recognizer = null
    }

    /** Tras un error del servicio: se desconecta en cuanto acabe lo que está pasando. */
    private fun dropRecognizerLater() = scope.launch { delay(50); if (google == null) dropRecognizer() }

    // ---------------------------------------------------------------- órdenes y respuestas

    /** Frases sueltas ignoradas seguidas en la escucha seguida (eco, ruido). */
    private var ignoredInFollowUp = 0

    /** Ya se ha pedido repetir esta respuesta (solo una vez por pregunta). */
    private var repeatAsked = false

    /** Estamos contestando dentro de una conversación seguida: cambia el «no te he entendido» por charla. */
    @Volatile private var replyingInFollowUp = false

    /** «Umm…» en plena charla: la conversación sigue como estaba (la respuesta que venga de camino, también). */
    private fun keepThread(text: String, listen: Boolean) {
        logState("seguida: «${text.take(20)}» no es una frase, sigue la charla")
        // Ya está contestando: no se le quita la palabra.
        if (_state.value.phase == AssistantPhase.ANSWERING) return
        val rest = pausedText?.takeIf { autoResume }
        autoResume = false
        listenUntil = 0
        followUp = false
        heardBeganAt = 0L
        _state.update { it.copy(heard = null, followUp = false, paused = false) }
        if (rest != null) { pausedText = null; echoRef.falseAlarm(); say(rest); return }
        val thinking = chatInFlight != null
        if (listen && settings().assistantFollowUp && canListen() && (thinking || ignoredInFollowUp < 3)) {
            if (!thinking) ignoredInFollowUp++
            val ms = if (thinking) CHAT_WAIT_MS else maxOf(followMs(), ASKED_MS)
            if (useGoogle()) listenWithGoogle(followUp = true, timeoutMs = ms, cue = !thinking) else listenFollowUp(ms, paused = false)
        } else if (_state.value.phase == AssistantPhase.LISTENING) set(if (VoiceModel.isReady(app)) AssistantPhase.WAITING else AssistantPhase.NO_MODEL)
    }

    private fun execute(text: String, inFollowUp: Boolean = false, listen: Boolean = true) {
        // Antes que nada: ni una pregunta a medias ni el juego se quedan con «¡silencio, Athoox!».
        if (VoiceCommands.hushes(text)) { panic(app, "«${text.take(30)}»"); return }
        if (inFollowUp && !Quiz.playing && Talk.isHesitation(text, chatInFlight != null)) { keepThread(text, listen); return }
        val wasAuto = autoResume
        autoResume = false
        listenUntil = 0
        followUp = false
        replyingInFollowUp = inFollowUp
        val now = System.currentTimeMillis()
        val waitingAnswer = conversation.pending != null || chatInFlight != null
        // Solo es «la respuesta a su pregunta» si de verdad preguntó; si no, es seguir la charla.
        val question = if (conversation.pending == Pending.Reply) conversation.lastReply?.takeIf { Talk.asks(it) } else null
        repeatAsked = false
        // Quién habla: una conversación nueva empieza sin saberlo (con acompañantes); «soy Paco» lo dice.
        if (!inFollowUp) speaker.clear()
        val intro = if (conversation.pending is Pending.Quiz || conversation.pending == Pending.Name || conversation.pending == Pending.PassengerName || conversation.pending is Pending.Whose) null
            else SpeakerTurn.introduced(text, Personality.userName, passengers())
        if (intro != null) {
            speaker.set(intro.first, now)
            logState("habla ${if (intro.first.driver) "el conductor" else "un acompañante"}")
            if (intro.second.isNotBlank()) { execute(intro.second, inFollowUp = true, listen = listen); return }
            val hi = "Dime, ${if (intro.first.driver) Personality.userName else intro.first.name}."
            thinkingId++
            _state.update { it.copy(heard = text, followUp = false, paused = false, thinking = false) }
            conversation.ask(Pending.Reply, now)
            conversation.record(text, null, hi, now, intro.first.label)
            say(hi, listenAfter = if (listen) maxOf(followMs(), ASKED_MS) else 0L)
            return
        }
        speaker.touch(now)
        val order = DriverMemory.expand(text, shortcuts.value)
        if (order != text) logState("orden propia: «${text.take(30)}» → «${order.take(30)}»")
        val command = webRoute(conversation.resolve(order, now), order, inFollowUp).let {
            // «No» con el resultado del juego en pantalla, aunque haya pasado un rato desde la pregunta.
            if ((it == Command.Cancel || it == Command.No) && Quiz.game.value?.over == true && Quiz.onScreen.value) Command.QuizBye else it
        }
        Log.i(TAG, "«$text» -> $command")
        logState("«${text.take(40)}» → ${command.toString().substringBefore('(')}")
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
        // Otra orden: lo que estuviera pensando para la anterior ya no se dice.
        thinkingId++
        _state.update { it.copy(heard = text, followUp = false, paused = false, thinking = false) }
        if (command == Command.Cancel || command == Command.Quiet || command == Command.No || command is Command.Shutdown) hush("«$text»")
        lastActivityAt = now
        // 1.0.105: charla con Gemini (sigue el hilo), en vez de una frase hecha.
        if (ChatBrain.wants(command, words, inFollowUp) && chatWithGemini(text, command, now, listen, question)) return
        chatInFlight = null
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
        conversation.record(text, command, reply, now, speaker.current(passengers(now), now).label)
        saveRecent()
        val ends = command == Command.Cancel || command == Command.Thanks || command == Command.No || command == Command.Quiet || command is Command.Shutdown ||
            command == Command.QuizBye || command == Command.TourInfo || command == Command.AboutThat || command == Command.Intro ||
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
            Quiz.playing && conversation.pending is Pending.Quiz -> QUIZ_LISTEN_MS
            more -> maxOf(followMs(), ASKED_MS)
            ends -> 0L
            screen -> maxOf(followMs(), SCREEN_FOLLOW_MS)
            !settings().assistantFollowUp -> 0L
            asked -> maxOf(followMs(), ASKED_MS)
            else -> followMs()
        })
    }

    /**
     * Contesta [text] con Gemini, con la personalidad de Athoox y las últimas frases de la conversación.
     * false (y se contesta como siempre) si no hay clave o conexión. Si Gemini no llega a tiempo, la
     * frase hecha de siempre. Si mientras tanto has dado otra orden o la has mandado callar, no dice nada.
     */
    private fun chatWithGemini(text: String, command: Command, now: Long, listen: Boolean, question: String? = null): Boolean {
        val st = settings()
        val key = st.assistantAnswerKey ?: st.assistantCloudKey ?: return false
        if (!online()) {
            // Contestabas a su pregunta: mejor decir que no hay conexión que una frase al azar.
            if (question == null) return false
            sayNoAnswer(text, command)
            return true
        }
        val seq = hushSeq
        val mine = ++thinkingId
        // 1.0.120: frases seguidas. Si sigues hablando mientras piensa la anterior («Fui a Roma. Bueno, y a Florencia»),
        // se juntan y contesta a todo junto, en vez de quedarse con la primera y perder el resto.
        val before = chatInFlight?.takeIf { now - it.second < JOIN_MS }
        val said = Talk.join(before?.first, text)
        if (before != null) logState("charla: junto «${before.first.take(25)}» + «${text.take(25)}»")
        val flight = said to now
        chatInFlight = flight
        val who = speaker.current(passengers(now), now)
        val prompt = ChatBrain.prompt(said, conversation.recent(now), humor(), Personality.userName, passengers = passengers(),
            answering = question ?: chatQuestion.takeIf { before != null }, trip = tripContext(copilotSnapshot(now)),
            speaker = who.label, memory = memory.value.map { it.text }, guests = guestNotes.filterKeys { g -> passengers().any { it == g } }, learn = st.assistantLearn)
        if (before == null) chatQuestion = question
        // Lo que añadas mientras piensa es parte de la charla (un «bueno, sí» no es un «sí» a nada).
        if (conversation.pending == null) conversation.ask(Pending.Reply, now)
        _state.update { it.copy(thinking = true) }
        // Mientras piensa, sigue escuchando (sin pitido): lo que añadas se junta con lo de antes.
        if (listen && settings().assistantFollowUp && canListen()) {
            if (useGoogle()) listenWithGoogle(followUp = true, timeoutMs = CHAT_WAIT_MS, cue = false) else listenFollowUp(CHAT_WAIT_MS, paused = false)
        }
        scope.launch {
            try {
                val started = System.currentTimeMillis()
                // 1.0.115: si tarda, dice algo corto («Mmm, déjame pensar») y el panel sigue a la vista. 1.0.120: más
                // tarde (2,6 s) y nunca mientras sigues hablando: antes te pisaba si encadenabas otra frase.
                var fillerId: String? = null
                val filler = launch {
                    delay(THINK_FILLER_MS)
                    if (seq == hushSeq && mine == thinkingId && quietListening() && settings().assistantSpeaks) {
                        stopThinkListen()
                        say(Personality.recent.choose(Talk.THINKING) ?: Talk.THINKING.first(), plain = true)
                        fillerId = replyId
                        _state.update { it.copy(thinking = true) }
                    }
                }
                val raw = withContext(Dispatchers.IO) { runCatching { WebAnswer.chat(prompt, key, st.assistantAnswerModel, CHAT_WAIT_MS) }.getOrNull() }
                    ?.let(ChatBrain::splitLearned)?.let { (t, learned) ->
                        if (st.assistantLearn && seq == hushSeq && mine == thinkingId) learned.forEach { (from, note) -> learnFromChat(who, from, note) }
                        ChatBrain.splitImage(t)
                    }
                val answer = raw?.first?.let(ChatBrain::tidy)?.takeIf { it.isNotBlank() }
                // La foto de lo que se habla, mientras contesta (como la ventanita de Turismo).
                raw?.second?.takeIf { answer != null }?.let { showTopic(it, seq, mine) }
                filler.cancel()
                logState("charla con Gemini: " + if (answer != null) "en ${System.currentTimeMillis() - started} ms" else "sin respuesta (${WebAnswer.chatError ?: "?"})")
                // Si está diciendo algo (el «mmm» o un radar), la respuesta espera: antes se tiraba. Y si estás
                // hablando (añades algo), también: lo tuyo llegará y se contestará todo junto.
                var w = 0L
                // 1.0.144: al «mmm» se le espera poco. Si se atasca (pasó con «Mmm…»), la respuesta le pasa por encima.
                fun fillerStuck() = _state.value.phase == AssistantPhase.ANSWERING && fillerId == replyId &&
                    System.currentTimeMillis() - (if (voicedAt > 0L) voicedAt else speechStartedAt) > FILLER_MAX_MS
                while (seq == hushSeq && mine == thinkingId && w < ANNOUNCE_WAIT_MS && !fillerStuck() &&
                    (_state.value.phase == AssistantPhase.ANSWERING || _state.value.phase == AssistantPhase.LOADING || (_state.value.phase == AssistantPhase.LISTENING && !quietListening()))) { delay(80); w += 80 }
                if (seq != hushSeq || mine != thinkingId) return@launch
                // Nadie habla: se cierra la escucha de mientras pensaba y contesta.
                if (_state.value.phase == AssistantPhase.LISTENING) stopThinkListen()
                if (fillerStuck()) logState("«${_state.value.reply}» no terminaba: contesto igual")
                else if (!idle()) { logState("charla descartada (ocupado: ${_state.value.phase})"); return@launch }
                chatInFlight = null
                if (answer == null && (question != null || command is Command.Unknown || command == Command.Chat("chat.answer"))) { sayNoAnswer(said, command); return@launch }
                val at = System.currentTimeMillis()
                val reply = answer ?: perform(command, at)
                conversation.record(said, command, reply, at, who.label)
                saveRecent()
                // 1.0.120: la charla queda abierta aunque no repregunte: lo que digas después («ya ves», «qué va»,
                // «sí, hombre») sigue la conversación en vez de tirarse como ruido por corto.
                if (conversation.pending == null) conversation.ask(Pending.Reply, at)
                chatOpenUntil = at + CHAT_OPEN_MS
                say(reply, listenAfter = when {
                    !listen || !settings().assistantFollowUp -> 0L
                    Talk.asks(reply) -> maxOf(followMs(), ASKED_MS) + COPILOT_EXTRA_MS
                    else -> maxOf(followMs(), ASKED_MS)
                })
            } finally {
                if (mine == thinkingId) _state.update { it.copy(thinking = false) }
                // También si otra orden la dejó atrás: se quedaba «esperando respuesta» y cualquier ruido contaba como charla.
                if (chatInFlight === flight) chatInFlight = null
            }
        }
        return true
    }

    // ---------------------------------------------------------------- lo aprendido y quién habla (ver [DriverMemory])

    private val speaker = SpeakerTurn()
    private val _memory = MutableStateFlow<List<DriverMemory.Note>>(emptyList())
    internal val memory: StateFlow<List<DriverMemory.Note>> = _memory
    private val _shortcuts = MutableStateFlow<List<DriverMemory.Shortcut>>(emptyList())
    internal val shortcuts: StateFlow<List<DriverMemory.Shortcut>> = _shortcuts
    /** Lo que cuentan los acompañantes: solo para este viaje, sin guardar y sin mezclar con el conductor. */
    private val guestNotes = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    fun loadMemory(context: Context) {
        val s = AppSettings(context)
        _memory.value = DriverMemory.load(s.assistantMemory)
        _shortcuts.value = DriverMemory.loadShortcuts(s.assistantShortcuts)
    }

    private fun setMemory(l: List<DriverMemory.Note>) { _memory.value = l; settings().assistantMemory = DriverMemory.save(l) }
    private fun setShortcuts(l: List<DriverMemory.Shortcut>) { _shortcuts.value = l; settings().assistantShortcuts = DriverMemory.saveShortcuts(l) }
    internal fun forgetNote(context: Context, n: DriverMemory.Note) { app = context.applicationContext; setMemory(_memory.value - n) }
    internal fun forgetShortcut(context: Context, s: DriverMemory.Shortcut) { app = context.applicationContext; setShortcuts(_shortcuts.value - s) }

    private fun noteFor(who: SpeakerTurn.Who, text: String, now: Long) {
        val name = who.name
        if (who.driver) setMemory(DriverMemory.add(_memory.value, text, now))
        else if (name != null) guestNotes[name] = (guestNotes[name].orEmpty() + DriverMemory.tidy(text)).distinct().takeLast(10)
    }

    /** Gemini propone recordar [note], dicho por [from]. Si no está claro que sea el conductor, a él no se le apunta. */
    private fun learnFromChat(who: SpeakerTurn.Who, from: String, note: String) {
        val owner = if (who.driver || who.name != null) who
            else SpeakerTurn.named(from, null, passengers())?.takeIf { !it.driver } ?: run { logState("no lo apunto: no sé quién lo ha dicho"); return }
        noteFor(owner, note, System.currentTimeMillis())
        logState("aprendido de ${if (owner.driver) "la charla" else "un acompañante (solo este viaje)"}")
    }

    private var thinkingId = 0

    /** Lo que se le ha pasado a Gemini y aún no tiene respuesta (para juntar frases seguidas), y cuándo. */
    @Volatile private var chatInFlight: Pair<String, Long>? = null
    /** La pregunta a la que contestabas en esa frase (se mantiene al juntar la siguiente). */
    private var chatQuestion: String? = null
    /** Hasta cuándo se considera que estáis charlando (pausas más largas al escuchar). */
    @Volatile private var chatOpenUntil = 0L
    private fun chatting() = System.currentTimeMillis() < chatOpenUntil || chatInFlight != null || conversation.pending == Pending.Reply

    /** Escuchando y sin que nadie hable todavía. */
    private fun quietListening(): Boolean {
        val s = _state.value
        return s.phase == AssistantPhase.WAITING || s.phase == AssistantPhase.NO_MODEL ||
            // Un ruido que no se convierte en palabras no es que sigas hablando: la respuesta esperaba hasta 9 s por él.
            (s.phase == AssistantPhase.LISTENING && s.heard.isNullOrBlank() && (heardBeganAt == 0L || System.currentTimeMillis() - heardBeganAt > NOISE_MS))
    }

    /** Cierra la escucha de mientras pensaba (vuelve Vosk a la espera de «Athoox»). */
    private fun stopThinkListen() {
        if (_state.value.phase != AssistantPhase.LISTENING) return
        stopGoogle()
        listenUntil = 0
        followUp = false
        set(if (VoiceModel.isReady(app)) AssistantPhase.WAITING else AssistantPhase.NO_MODEL)
        backToVosk()
    }

    /** Ventanita con la foto de la Wikipedia de [name], si la hay y nadie la ha mandado callar entretanto. */
    private fun showTopic(name: String, seq: Int, mine: Int) = scope.launch {
        val w = withContext(Dispatchers.IO) { com.cockpitf30.nav.Wiki.topic(name) }
        logState("charla: foto de «$name» " + if (w != null) "(${w.title})" else "no encontrada")
        if (w == null || seq != hushSeq || mine != thinkingId) return@launch
        com.cockpitf30.nav.RouteAlerts.show(com.cockpitf30.nav.RouteAlert(
            id = "chat:" + w.title, category = com.cockpitf30.nav.AlertCategory.TOURISM, title = w.title, subtitle = "De lo que estamos hablando",
            speech = "", text = com.cockpitf30.nav.Wiki.firstSentences(w.extract, 220), image = w.image, label = "Charla",
        ))
    }
    private const val THINK_FILLER_MS = 2_600L
    /** Empezó a oírse algo y en este tiempo no ha salido ni una palabra. */
    private const val NOISE_MS = 1_300L
    /** Lo más que se espera a que acabe esa frase corta cuando la respuesta ya está. */
    private const val FILLER_MAX_MS = 6_000L
    /** Frases seguidas: lo que dices mientras piensa la anterior se junta con ella. */
    private const val JOIN_MS = 15_000L
    /** Pausa que deja Google antes de dar la frase por acabada, en plena charla. */
    private const val CHAT_SILENCE_MS = 1_800L
    /** Lo que dura «estamos charlando» tras su última respuesta. */
    private const val CHAT_OPEN_MS = 60_000L
    private const val CHAT_WAIT_MS = 9_000L
    private fun idle() = _state.value.phase.let { it == AssistantPhase.WAITING || it == AssistantPhase.NO_MODEL }

    private fun sayNoAnswer(heard: String, command: Command) {
        val reply = Personality.recent.choose(Talk.NO_ANSWER) ?: Talk.NO_ANSWER.first()
        conversation.record(heard, command, reply, System.currentTimeMillis())
        saveRecent()
        say(reply)
    }

    /** Órdenes que hacen algo (abrir, poner un modo, la radio…): llevan «Entendido, Capi» delante. */
    private fun acknowledges(c: Command): Boolean = when (c) {
        is Command.Open -> c.screen != Screen.MAINTENANCE && c.screen != Screen.TOURISM
        is Command.Mode, is Command.Daylight, Command.Music, Command.Maps, Command.CloseMaps,
        Command.RadioStop, is Command.RadioVolume, is Command.RadioNext -> true
        else -> false
    }

    /** Lo que dice al abrir una pantalla con una orden rápida (null = la respuesta de siempre). */
    private fun shortName(screen: Screen): String? = when (screen) {
        Screen.PERFORMANCE -> "Rendimiento"
        Screen.ROUTE -> "Radares en ruta"
        Screen.WEATHER -> "El tiempo"
        Screen.TRIP -> "Viaje"
        Screen.FUEL -> "Gasolineras"
        Screen.TOURISM -> "Turismo"
        Screen.CONNECTIONS -> "Conexiones"
        Screen.QUIZ -> "Juego"
        Screen.PHONE -> "Teléfono"
        Screen.APPS -> "Aplicaciones"
        Screen.SETTINGS -> "Ajustes"
        Screen.DIAGNOSTICS -> "Diagnóstico"
        Screen.HOME -> "Inicio"
        Screen.CARDS -> "Tarjetas"
        Screen.RADIO -> "Radio"
        Screen.MAINTENANCE, Screen.VEHICLE -> null
    }

    /**
     * Ajustes › Usuarios: pasa al perfil [name] (o lo crea si no existe, con «Nuevo conductor»).
     * Ya no se hace por voz: «soy …» creaba usuarios con cualquier palabra mal entendida.
     */
    private fun switchUser(name: String): String {
        saveRecent()
        val r = com.cockpitf30.system.Profiles.switchTo(app, name)
        val now = com.cockpitf30.system.Profiles.current(app)
        loadProfileState()
        com.cockpitf30.system.DriverId.greeting.value = com.cockpitf30.system.DriverId.Greeting(now.id, now.name, now.capi, com.cockpitf30.system.DriverId.How.SAID)
        return when (r) {
            com.cockpitf30.system.ProfileSwitch.SAME -> welcome(now.name)
            com.cockpitf30.system.ProfileSwitch.SWITCHED -> welcome(now.name)
            com.cockpitf30.system.ProfileSwitch.CREATED -> "Encantado, $name. He creado tu perfil, con los ajustes de fábrica."
            com.cockpitf30.system.ProfileSwitch.NAMED -> if (now.capi) "Encantado, $name. Eres el primero, así que tienes el rol Zeus." else "Encantado, $name."
        }
    }

    private fun listUsers(): String {
        val all = com.cockpitf30.system.Profiles.list(app).filter { it.name.isNotBlank() }
        val cur = com.cockpitf30.system.Profiles.current(app)
        if (all.isEmpty()) return "Aún no hay usuarios. Te abro Ajustes, Usuarios, para crear el tuyo."
        if (all.size == 1) return "Solo te conozco a ti, ${all[0].name}."
        val names = all.map { it.name }
        val list = names.dropLast(1).joinToString(", ") + " y " + names.last()
        return "Hay ${all.size} usuarios: $list. Ahora conduce ${cur.name.ifBlank { "alguien sin nombre" }}."
    }

    private fun whoIsCapi(): String {
        val capi = com.cockpitf30.system.Profiles.capi(app)?.takeIf { it.name.isNotBlank() }
            ?: return "Aún no hay Zeus. El primero que me diga su nombre lo será."
        val cur = com.cockpitf30.system.Profiles.current(app)
        return if (capi.id == cur.id) "El rol Zeus es tuyo, ${capi.name}. Mi creador, nada menos."
        else "El rol Zeus es de ${capi.name}. Es quien me creó, y su cuenta no se toca."
    }

    /** «¿Qué preferencias tiene Luis?»: lo más importante de su perfil, dicho corto. */
    private fun userPrefs(name: String?): String {
        val cur = com.cockpitf30.system.Profiles.current(app)
        val p = if (name == null) cur else com.cockpitf30.system.Profiles.find(app, name)
            ?: return "No tengo ningún usuario que se llame $name."
        val v = com.cockpitf30.system.Profiles.values(app, p.id)
        val s = com.cockpitf30.system.Profiles.summary(v).toMap()
        val who = if (p.id == cur.id) "Tú tienes" else "${p.name.ifBlank { "Ese perfil" }} tiene"
        val role = if (p.capi) " Y tiene el rol Zeus." else ""
        return "$who el humor al ${s["Humor"]}, voz ${s["Voz"]?.lowercase()}, copiloto ${s["Copiloto"]?.lowercase()}, " +
            "avisos en ruta: ${s["Avisos en ruta"]?.lowercase()}, y pantalla ${s["Pantalla"]?.lowercase()}.$role " +
            "El detalle está en Ajustes, Usuarios."
    }

    /** «¿Dónde he aparcado?», «envía la ubicación del coche». */
    private fun parking(send: ParkingSend?): String {
        val spot = com.cockpitf30.nav.ParkingSpot.let { it.load(app); it.spot.value }
            ?: return "Aún no tengo guardado dónde está el coche. Lo guardo cuando llevas unos segundos parado con buena señal de GPS."
        com.cockpitf30.nav.ParkingSpot.showing.value = true
        val whenS = "desde el ${spot.day()} a las ${spot.time()}"
        return when (send) {
            ParkingSend.EMAIL -> {
                val to = com.cockpitf30.nav.ParkingSpot.email(app)
                    ?: return "No tengo ningún correo guardado. Escanea el QR de la pantalla, o añade un correo en Ajustes, Conducción."
                if (com.cockpitf30.nav.ParkingSpot.sendEmail(app)) "Abro el correo para $to con la ubicación. Solo falta enviarlo."
                else "En la radio no hay app de correo. Escanea el QR con el móvil y lo tienes en el mapa."
            }
            ParkingSend.SHARE -> if (com.cockpitf30.nav.ParkingSpot.share(app)) "Elige con qué app la mando."
                else "En la radio no hay apps para compartir. Escanea el QR con el móvil."
            null -> "El coche está aparcado $whenS. Te enseño el QR: escanéalo con el móvil y se abre en el mapa."
        }
    }

    /**
     * 1.0.100: lo que no es una orden del coche pero sí una pregunta o una petición de información va
     * directo a la web (Gemini, Google o Wikipedia), sin el «¿quieres que se lo pregunte a Google?» de
     * antes, que obligaba a otro pitido y un «sí». Tras «Hola Athoox», una frase larga (4+ palabras) que no
     * se entiende también se le pasa a Gemini si hay clave y conexión, en vez de «no te he oído bien».
     * En la escucha seguida las frases que no son preguntas siguen siendo charla (o se ignoran si son ruido).
     */
    internal fun webRoute(c: Command, text: String, inFollowUp: Boolean): Command {
        // Con la frase entera («dame información sobre el monte Athos»): Gemini la entiende mejor que solo el tema.
        if (c is Command.InfoAbout) return Command.AskGoogle(text.trim())
        if (c !is Command.Unknown) return c
        if (com.cockpitf30.nav.TrafficInfo.roadQuestion(c.text) != null) return c
        val words = VoiceCommands.normalize(text).split(' ').count { it.isNotBlank() }
        if (words >= 3 && VoiceCommands.isRealQuestion(text)) return Command.AskGoogle(text.trim())
        // 1.0.105: lo demás que no se entiende ya no va a la búsqueda («Se lo pregunto a Gemini: …»):
        // si es largo lo contesta la charla con Gemini (ver [chatWithGemini]).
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

    private fun profileBack(name: String): String {
        val st = settings()
        val copilot = if (st.copilotEnabled) "copiloto activado" else "copiloto desactivado"
        return "Hola de nuevo, $name. He cargado tus ajustes: humor al ${st.assistantHumor} por ciento y $copilot."
    }

    private const val USERS_BY_KEY = "Al arrancar sigo con quien condujo la última vez, y en la pantalla puedes cambiar. Los conductores se crean en Ajustes, Usuarios."

    private fun saveRecent() { runCatching { settings().assistantRecentLines = Personality.recent.save() } }

    /**
     * Abre una pantalla de la app. Fuera de la app (encima de Maps) solo si se ha pedido
     * expresamente ([force]); las consultas («¿cuánta gasolina?») se contestan sin quitar el mapa.
     */
    private fun open(screen: Screen, force: Boolean = false) {
        if (appVisible) { navigator?.invoke(screen); return }
        if (!force) return
        if (screen == Screen.VEHICLE) { navigator?.invoke(screen); return }
        if (screen == Screen.HOME) com.cockpitf30.ui.components.ClusterIntro.showAthos()
        // Ya, sin esperar a que acabe de hablar (la voz no depende de la pantalla).
        com.cockpitf30.ui.MainActivity.show(app, screen)
    }

    /**
     * Busca en la agenda y llama. Con un único contacto que encaja llama al terminar de decirlo;
     * con varios pide nombre y apellido; un número dictado se marca tal cual.
     */
    private fun callContact(who: String): String {
        val number = com.cockpitf30.system.VoiceMatch.spokenNumber(who)
        if (number != null) {
            afterSpeaking { com.cockpitf30.system.Contacts.call(app, number) }
            return "Llamando al ${number.chunked(3).joinToString(" ")}"
        }
        // La del móvil conectado por Bluetooth; sin móvil, la de la radio (ver [PhoneLink]).
        val agenda = com.cockpitf30.system.PhoneLink.agenda.value
        val book = agenda.contacts
        if (book.isEmpty()) {
            open(Screen.PHONE)
            return when {
                agenda.phone != null && agenda.status == com.cockpitf30.system.BookStatus.LOADING -> "Estoy pidiendo la agenda a tu móvil. Dame un momento y me lo repites"
                agenda.phone != null -> "Tu móvil no me deja ver sus contactos. Dale permiso a la radio en los ajustes de Bluetooth del móvil"
                !com.cockpitf30.system.Contacts.canRead(app) -> "No tengo permiso para ver tus contactos. Te abro el teléfono"
                else -> "La radio no tiene contactos. Conecta tu móvil por Bluetooth y uso los suyos"
            }
        }
        val found = com.cockpitf30.system.VoiceMatch.match(who, book) { it.name }
        val people = found.distinctBy { com.cockpitf30.system.VoiceMatch.normalize(it.name) }
        return when {
            found.isEmpty() -> joke("No encuentro a $who en tus contactos", "call.notfound")
            people.size == 1 -> {
                val c = found.first()
                afterSpeaking { com.cockpitf30.system.Contacts.call(app, c.number, c.name) }
                joke("Llamando a ${c.name}", "call.found")
            }
            else -> {
                val names = people.take(3).map { it.name }
                conversation.ask(Pending.ChooseContact(names), System.currentTimeMillis())
                "Tengo ${people.size}: " + names.joinToString(", ") + ". ¿Cuál? Dime nombre y apellido, o el primero, el segundo…"
            }
        }
    }

    /**
     * Aviso hablado que no viene de una orden (p. ej. un radar): solo con la app en pantalla y si
     * no se está escuchando al conductor en ese momento.
     */
    fun announce(text: String, urgent: Boolean = false, important: Boolean = urgent, onSaid: (() -> Unit)? = null) {
        // El botón del pánico calla también los radares y los peligros: esos quedan solo en pantalla.
        if (Silence.total.value) { if (important) logState("en silencio total, solo en pantalla: «${text.take(40)}»"); return }
        // En silencio («desconecta», «cállate media hora») solo se dice lo importante (radares, peligros).
        if (!important && Silence.active()) return
        // En una llamada por el móvil, lo mismo: no se mete en la conversación.
        if (!important && com.cockpitf30.system.PhoneLink.inCall) { logState("aviso descartado (en una llamada): «${text.take(30)}»"); return }
        // La ventanita que acompaña a lo que se está diciendo (antes de que la tape la del aviso).
        val popup = com.cockpitf30.nav.RouteAlerts.current.value?.takeIf { com.cockpitf30.nav.RouteAlerts.visible(it, System.currentTimeMillis()) }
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
                // 1.0.117: si estaba esperando tu respuesta a una pregunta (o al juego), la vuelve a hacer después.
                val st = _state.value
                val waiting = st.phase == AssistantPhase.LISTENING && st.heard == null && conversation.pending != null
                val game = Quiz.game.value?.takeIf { Quiz.playing && waiting }
                val question = if (waiting && game == null) Talk.lastQuestion(lastSaid) else null
                val back = when {
                    game != null -> "${Talk.resumeLine(Talk.Resume.QUIZ, ::pickLine)} ${Quiz.ask(game)}"
                    question != null -> "${Talk.resumeLine(Talk.Resume.QUESTION, ::pickLine)} $question"
                    else -> null
                }
                val pending = conversation.pending
                conversation.record(null, null, text, System.currentTimeMillis())
                ownSay(if (back != null) "${pickLine(Talk.CUT_IN)} $text" else text, plain = true)
                urgentReplyId = replyId
                onSaid?.invoke()
                if (back != null) {
                    logState("aviso: luego vuelvo a la pregunta")
                    resumeAfter(back, replyId, listenAfter = if (game != null) QUIZ_LISTEN_MS else maxOf(followMs(), ASKED_MS), pending = pending)
                }
                return@launch
            }
            // Lo importante (viento, descanso) se dice también con la app detrás. 1.0.137: si justo se está escuchando,
            // espera a que acabe en vez de perderse.
            if (!urgent && !important && !resumed) { logState("aviso descartado (app fuera de pantalla): «${text.take(30)}»"); return@launch }
            if (!urgent) {
                var w = 0L
                while (w < ANNOUNCE_WAIT_MS && _state.value.phase == AssistantPhase.LISTENING) { delay(300); w += 300 }
            }
            if (_state.value.phase == AssistantPhase.ANSWERING) {
                if (urgent) {
                    // Un radar o un peligro no espera: corta lo que estaba diciendo (turismo, charla, una
                    // pregunta…), entra con «Un segundo…», lo dice y luego lo retoma con su frase
                    // («Retomo la información turística.»). 1.0.117: antes seguía sin más, a media frase.
                    val reply = _state.value.reply.orEmpty()
                    val rest = remainingText(reply, spokenPos)
                    val wasUrgent = replyId == urgentReplyId
                    val listenAfter = listenAfterReply
                    val pending = conversation.pending
                    val kind = Talk.resumeKind(Quiz.playing, popup?.label, popup?.category?.name, Talk.asks(reply) && pending != null)
                    noteCut("aviso urgente: «${text.take(40)}»")
                    conversation.record(null, null, text, System.currentTimeMillis())
                    ownSay(if (wasUrgent) text else "${pickLine(Talk.CUT_IN)} $text", plain = true)
                    urgentReplyId = replyId
                    if (rest != null) {
                        val again = if (kind == Talk.Resume.QUESTION) Talk.lastQuestion(reply)?.takeIf { it !in rest } else null
                        val back = if (wasUrgent) rest else "${Talk.resumeLine(kind, ::pickLine)} $rest" + (again?.let { " $it" } ?: "")
                        logState("aviso urgente: luego retomo (${kind.name.lowercase()})")
                        resumeAfter(back, replyId, listenAfter, pending, popup)
                    }
                    return@launch
                }
                // Antes un aviso (radar, briefing…) cortaba a medias lo que estaba diciendo, por ejemplo
                // la explicación de un sitio turístico: ahora espera a que termine.
                var waited = 0L
                while (waited < ANNOUNCE_WAIT_MS && _state.value.phase == AssistantPhase.ANSWERING) { delay(300); waited += 300 }
                if (!resumed && !important || _state.value.phase != AssistantPhase.WAITING && _state.value.phase != AssistantPhase.NO_MODEL) {
                    logState("aviso descartado (ocupado): «${text.take(30)}»")
                    return@launch
                }
            }
            // Aviso largo (un sitio turístico): por entregas, y escucha el «sí» para seguir.
            val (part, more) = if (important) text to false else instalment(text, System.currentTimeMillis())
            conversation.record(null, null, part, System.currentTimeMillis())
            ownSay(part, listenAfter = if (more) maxOf(followMs(), ASKED_MS) else 0L)
            onSaid?.invoke()
        }
    }

    /**
     * Explicaciones largas (turismo, Wikipedia, «háblame de eso») por entregas: dos o tres frases y
     * «¿Sigo?». Así no hace falta cortarla (con «interrumpir» apagado costaba mucho): si no dices «sí»
     * o «sigue», se calla sola. Devuelve el trozo a decir y si queda más.
     */
    private fun instalment(text: String, now: Long): Pair<String, Boolean> {
        if (text.length <= INSTALMENT_MIN) return text to false
        val parts = SpeechChunks.split(text)
        val i = firstInstalment(parts)
        if (i >= parts.size || parts.drop(i).sumOf { it.length } < 60) return text to false
        pausedText = parts.drop(i).joinToString(" ")
        pausedAt = now
        conversation.ask(Pending.Confirm(Command.Resume), now)
        return "${parts.take(i).joinToString(" ")} ${MORE_PROMPT.random()}" to true
    }

    private const val INSTALMENT_MIN = 320
    private const val ANSWER_HOLD_MS = 30_000L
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

    /** Demo (1.0.117): el copiloto saca conversación con una pregunta, como en la ruta. */
    fun demoChatQuestion(question: String) {
        if (!::app.isInitialized) return
        scope.launch {
            demoVoice()
            val now = System.currentTimeMillis()
            conversation.ask(Pending.Reply, now)
            conversation.record(null, null, question, now)
            logState("demo: copiloto «${question.take(40)}»")
            ownSay(question)
        }
    }

    /** Demo: lo que «contestas» ([heard]), su réplica y la foto de [topic] en la ventanita «Charla». */
    fun demoChatAnswer(heard: String, reply: String, topic: String) {
        if (!::app.isInitialized) return
        scope.launch {
            demoVoice()
            val now = System.currentTimeMillis()
            conversation.ask(null, now)
            conversation.record(heard, Command.Chat("chat.answer"), reply, now)
            logState("demo: «$heard»")
            // En la burbuja, lo que «has contestado» encima de su réplica, como en una charla de verdad.
            _state.update { it.copy(heard = heard) }
            say(reply)
            showTopic(topic, hushSeq, thinkingId)
        }
    }

    /** Demo (1.0.118): se guardan los acompañantes de verdad y se empieza sin nadie; al acabar, vuelven. */
    private var demoPassengerBackup: Passengers.Session? = null
    fun demoPassengersStart() {
        if (!::app.isInitialized) return
        demoPassengerBackup = passengerSession()
        savePassengers(Passengers.Session())
        passengerTurn = false
    }
    fun demoPassengersEnd() {
        if (!::app.isInitialized) return
        savePassengers(demoPassengerBackup ?: Passengers.Session())
        demoPassengerBackup = null
    }

    /** Demo: el copiloto le habla al acompañante (curiosidad, recado, adivinanza…), como en ruta. */
    fun demoPassengerTalk() {
        if (!::app.isInitialized) return
        scope.launch {
            demoVoice()
            val now = System.currentTimeMillis()
            val who = passengers(now).firstOrNull() ?: return@launch
            val l = Passengers.line(who, copilotSnapshot(now), humor(), "talk")
            passengerKind = l.kind
            logState("demo: al acompañante «${l.text.take(40)}»")
            // En la demo nadie contesta: sin pregunta pendiente.
            copilotSay(l.text, null)
        }
    }

    /** Demo: se sube [name], con su bienvenida ([text]) siempre igual (en ruta van variando). */
    fun demoPassenger(name: String, heard: String, text: String) = demoSay(heard) { now ->
        savePassengers(Passengers.set(Passengers.Session(), listOf(name), now))
        text
    }

    /** Demo: la última ronda de una partida reñida contra [guest] (ver [Quiz.demoFinal]). */
    fun demoQuiz(guest: String, heard: String) = demoSay(heard) { now ->
        val (g, text) = Quiz.demoFinal(Personality.userName?.takeIf { it.isNotBlank() } ?: "Piloto", guest)
        quizOn(g, now)
        text
    }

    /** Demo: quien conduce acierta de viva voz y queda la pregunta decisiva. */
    fun demoQuizRight(heard: String) = demoSay(heard) { now ->
        val g = Quiz.game.value ?: return@demoSay null
        val (n, _) = Quiz.answer(g, g.right)
        quizOn(n, now)
        "¡Correcto! ${g.note.orEmpty()} ¡Empate a ${n.scores.max()}! ${n.who}, si aciertas, ganas. ${n.question} " + Quiz.ask(n).substringAfter(n.question).trim()
    }

    /** Demo: [heard] en la burbuja y, encima, lo que contesta [reply]. */
    private fun demoSay(heard: String, reply: (Long) -> String?) {
        if (!::app.isInitialized) return
        scope.launch {
            demoVoice()
            val now = System.currentTimeMillis()
            val text = reply(now) ?: return@launch
            conversation.record(heard, null, text, now)
            logState("demo: «$heard»")
            _state.update { it.copy(heard = heard) }
            say(text)
        }
    }

    private suspend fun demoVoice() {
        if (ttsReady) return
        initTts()
        var w = 0L
        while (!ttsReady && w < TTS_WAIT_MS && _tts.value == TtsStatus.STARTING) { delay(100); w += 100 }
    }

    /** Para que otros módulos (briefing) dejen constancia en Diagnóstico. */
    fun note(what: String) = logState(what)

    /** Contexto para avisar sin pantalla (radares desde el servicio). */
    fun attach(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        // El silencio total no se acaba por apagar la radio: solo si lo despiertan.
        if (settings().assistantHushed) Silence.hush(true)
    }

    // ---------------------------------------------------------------- botón del pánico

    /**
     * «¡Silencio, Athoox!» (o el botón «Silencio»): se calla en el acto, tira lo que tuviera pendiente y no vuelve a decir
     * nada ni a atender órdenes hasta [awaken]. No contesta: se ve en pantalla.
     */
    fun panic(context: Context, why: String) {
        if (!::app.isInitialized) app = context.applicationContext
        if (Silence.total.value) return
        noteCut("silencio total")
        val now = System.currentTimeMillis()
        // Dónde se queda, para seguir ahí al despertar. El juego ya sabe ponerse en pausa solo.
        sleepPoint = SleepPoint(
            when {
                _state.value.phase == AssistantPhase.ANSWERING -> if (replyPlain) null else remainingText(_state.value.reply.orEmpty(), spokenPos)
                // «Silencio…» ya lo había cortado hace un momento, antes de oír su nombre.
                now - cutAt < NAME_AFTER_MS + 1_000 -> cutText
                else -> pausedText?.takeIf { now - pausedAt < SleepPoint.REST_MS }
            },
            conversation.open(now).takeIf { it !is Pending.Quiz }, now,
        )
        Silence.hush(true)
        settings().assistantHushed = true
        hush("silencio total ($why)")
        thinkingId++
        autoResume = false
        pausedText = null
        listenAfterReply = 0
        listenUntil = 0
        followUp = false
        conversation.ask(null, System.currentTimeMillis())
        runAfterSpeech()
        unmuteJob?.cancel()
        stopGoogle()
        stopSpeaking()
        SpeechPulse.speaking(false)
        muted = false
        resetRecognizer = true
        lastSpeechEndAt = System.currentTimeMillis()
        val phase = _state.value.phase
        if (phase == AssistantPhase.ANSWERING || phase == AssistantPhase.LISTENING) set(if (audioJob?.isActive == true) AssistantPhase.WAITING else AssistantPhase.NO_MODEL)
        showHushed()
        refresh()
    }

    /** «Despierta, Athoox», «ya puedes volver, Athoox» (o el botón «Despertar»). */
    fun awaken(context: Context, why: String) {
        if (!::app.isInitialized) app = context.applicationContext
        if (!Silence.total.value) return
        Silence.hush(false)
        settings().assistantHushed = false
        copilotSnoozeUntil = 0
        lastActivityAt = System.currentTimeMillis()
        logState("fin del silencio total ($why)")
        // 1.0.147: sin discurso (eran 5 s y luego había que volver a llamarlo). Escucha ya, y sigue donde estaba.
        val now = System.currentTimeMillis()
        val rest = sleepPoint?.rest(now)
        val question = sleepPoint?.pending(now)
        sleepPoint = null
        pausedText = rest
        pausedAt = now
        conversation.ask(question, now)
        ignoredInFollowUp = 0
        val hint = Silence.awakeHint(rest != null || Quiz.game.value?.paused == true, if (question != null) conversation.lastReply?.let(Talk::lastQuestion) else null)
        _state.update { it.copy(heard = null, reply = hint, replyAt = now, replyUntil = now + HINT_MS) }
        if (demoHold || !canListen()) { refresh(); return }
        val google = useGoogle()
        keepListening(ASKED_MS)
        if (!google) cue()
    }
    /** Dónde estaba al mandarlo callar del todo. */
    private var sleepPoint: SleepPoint? = null
    /** Lo que le quedaba por decir la última vez que lo cortaste del todo («para», «silencio»), y cuándo. */
    private var cutText: String? = null
    private var cutAt = 0L

    /** Enseña unos segundos cómo despertarlo, sin decirlo. */
    private fun showHushed() {
        val now = System.currentTimeMillis()
        _state.update { it.copy(heard = null, reply = Silence.HINT, replyAt = now, replyUntil = now + HINT_MS, engine = null, followUp = false, paused = false, thinking = false, speaking = false, voiced = false, readFrom = 0, readTo = 0) }
    }
    private const val HINT_MS = 7_000L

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
            // La primera frase del saludo, ya hecha: sale en cuanto toca, y lo demás se prepara mientras suena.
            if (StartupBriefing.due(app)) prepare(t, Briefing.greeting(java.time.LocalDateTime.now().hour, settings().assistantUserName?.takeIf { it.isNotBlank() }))
            // Sin aviso de fin para «warmup»: se borra luego.
            delay(10_000)
            if (System.currentTimeMillis() - started >= 10_000) f.delete()
        }
    }

    /** Deja hecha una frase corta con la voz TARS (la normal ya empieza enseguida). */
    private suspend fun prepare(t: TextToSpeech, phrase: String) {
        val s = settings()
        if (!s.assistantRobotVoice || !s.assistantRobotStrength.filter || useCloud() || phrase.length > ROBOT_CACHE_CHARS) return
        val chunk = phrase.replace("Athoox", "Átox")
        val key = robotKey(chunk)
        if (synchronized(robotCache) { robotCache[key] } != null) return
        val id = "prep-${++robotSeq}"
        val f = robotFile(id)
        prepared = null
        if (runCatching { t.synthesizeToFile(chunk, Bundle(), f, id) }.getOrDefault(TextToSpeech.ERROR) != TextToSpeech.SUCCESS) return
        var w = 0L
        while (prepared != id && w < 10_000) { delay(50); w += 50 }
        if (prepared == id) withContext(Dispatchers.Default) { runCatching { RobotVoice.readWav(f)?.let { RobotVoice.process(it, s.assistantRobotStrength) } }.getOrNull() }
            ?.takeIf { it.samples.isNotEmpty() }?.let { synchronized(robotCache) { robotCache[key] = it }; logState("saludo preparado en $w ms") }
        f.delete()
    }
    @Volatile private var prepared: String? = null

    /**
     * Una respuesta que llega después (p. ej. el resumen de Wikipedia que se estaba descargando):
     * espera a que acabe lo que está diciendo, sin cortarlo, y no se mete si ya se está con otra orden.
     */
    private fun sayLater(text: String, seq: Int = hushSeq, listenAfter: Long = 0L) = scope.launch {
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
    private fun sayWhenFree(text: String, afterId: String) = resumeAfter(text, afterId)

    /**
     * Tras un aviso urgente ([afterId]), retoma lo cortado ([text], ya con su «Retomo…»): con la misma escucha
     * de después y la misma pregunta pendiente, y vuelve a sacar la ventanita de turismo o de la charla.
     */
    private fun resumeAfter(
        text: String, afterId: String, listenAfter: Long = 0L, pending: Pending? = null,
        popup: com.cockpitf30.nav.RouteAlert? = null,
    ) = scope.launch {
        val seq = hushSeq
        var waited = 0L
        while (waited < ANNOUNCE_WAIT_MS && replyId == afterId && _state.value.phase == AssistantPhase.ANSWERING) { delay(300); waited += 300 }
        waitForMaps()
        val p = _state.value.phase
        // Libre: ni hablando ni escuchando (también mientras se descarga la voz o en la demo, sin micrófono).
        if (seq == hushSeq && replyId == afterId && (resumed || com.cockpitf30.ui.components.DemoTour.running) &&
            p != AssistantPhase.ANSWERING && p != AssistantPhase.LISTENING && p != AssistantPhase.PAUSED) {
            delay(RESUME_GAP_MS)
            if (seq != hushSeq || replyId != afterId) return@launch
            if (pending != null) conversation.ask(pending, System.currentTimeMillis())
            popup?.takeIf { it.category != com.cockpitf30.nav.AlertCategory.SAFETY }?.let { com.cockpitf30.nav.RouteAlerts.show(it.copy(at = System.currentTimeMillis())) }
            ownSay(text, listenAfter = listenAfter)
        }
    }
    private const val RESUME_GAP_MS = 500L

    private fun pickLine(l: List<String>): String = Personality.recent.choose(l) ?: l.first()

    /** Último corte de una frase a medias y por qué (Diagnóstico), para encontrar cortes raros. */
    @Volatile var lastCut: String? = null; private set

    private fun noteCut(why: String) {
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
    fun greetHome() = sayOnArrival(Personality.line("home.arrived") + (arrivedLine()?.let { " $it" } ?: ""))

    private fun sayOnArrival(text: String) {
        scope.launch {
            repeat(30) {
                val phase = _state.value.phase
                if (phase != AssistantPhase.LISTENING && phase != AssistantPhase.ANSWERING) {
                    announce(text, urgent = true, important = false)
                    return@launch
                }
                delay(2_000)
            }
        }
    }

    /**
     * Un aviso en ruta (lo conecta CockpitApp). Van dirigidos al conductor, al estilo TARS: «Capi, curva cerrada a la
     * derecha…»; turismo y dónde comer son sugerencias largas y van sin nombre. Los peligros no esperan, como un radar:
     * cortan la charla y luego la retoman. Viento y descanso se dicen aunque Athoox esté en silencio.
     */
    internal fun deliverAlert(a: com.cockpitf30.nav.RouteAlert): Boolean {
        val cat = a.category
        val casual = cat == com.cockpitf30.nav.AlertCategory.TOURISM || cat == com.cockpitf30.nav.AlertCategory.FOOD
        val speech = if (casual) a.speech else Personality.addressed(a.speech)
        if (cat == com.cockpitf30.nav.AlertCategory.SAFETY) { announce(speech, urgent = true); return true }
        val important = cat == com.cockpitf30.nav.AlertCategory.RADAR || cat == com.cockpitf30.nav.AlertCategory.WIND || cat == com.cockpitf30.nav.AlertCategory.REST || a.id.startsWith("cover.nogps")
        // Con la app fuera de pantalla lo demás no se dice: que espere, por si vuelve.
        if (!important && !resumed) return false
        return announceIfFree(speech, important)
    }

    fun announceIfFree(text: String, important: Boolean = false): Boolean {
        // En silencio, lo que no es importante se da por dicho (el aviso se ve igual en pantalla).
        if (Silence.total.value || !important && Silence.active()) return true
        val phase = _state.value.phase
        if (phase == AssistantPhase.LISTENING || phase == AssistantPhase.ANSWERING) return false
        announce(text, important = important)
        return true
    }

    /** «21:45». */
    private fun clock(at: Long): String =
        java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { "%d:%02d".format(it.hour, it.minute) }

    /** La agenda leída (se relee al reanudar la app, por si se conectó otro móvil). */

    /** Humor de ahora: el de Ajustes, ajustado al ritmo del viaje (más de paseo, menos en ciudad). */
    private fun humor() = com.cockpitf30.drive.DriveCoach.humor(settings().assistantHumor)

    /** Respuesta con o sin broma según el nivel de humor; [key] es el tipo de broma de [Lines.QUIPS]. */
    private fun joke(plain: String, key: String?) = Personality.spice(plain, humor(), key)

    private fun perform(c: Command, now: Long = System.currentTimeMillis()): String = when (c) {
        is Command.Open -> if (c.screen == Screen.DIAGNOSTICS && !com.cockpitf30.system.Profiles.current(app).capi) {
            com.cockpitf30.ui.components.AmbientLight.alarm(3_000)
            joke("El diagnóstico y el modo demo son solo para Zeus", null)
        } else {
            open(c.screen, force = true)
            when (c.screen) {
                Screen.FUEL -> joke("Te enseño las gasolineras", "open.fuel")
                Screen.VEHICLE -> joke("Te paso al iDrive original del coche", "open.vehicle")
                Screen.TRIP -> joke("Datos de viaje", "open.trip")
                Screen.WEATHER -> joke("Este es el tiempo", "open.weather")
                Screen.PHONE -> joke("Abro el teléfono", "open.phone")
                Screen.APPS -> joke("Tus aplicaciones", "open.apps")
                Screen.DIAGNOSTICS -> joke("Abro el diagnóstico", null)
                Screen.SETTINGS -> joke("Abro los ajustes", "open.settings")
                Screen.HOME -> joke("Vuelvo al inicio", "open.home")
                Screen.CARDS -> joke("Estas son tus tarjetas", null)
                Screen.ROUTE -> joke("Radares y tiempo en ruta", "open.route")
                Screen.PERFORMANCE -> joke("Rendimiento", "open.performance")
                Screen.MAINTENANCE -> Maintenance.spoken(com.cockpitf30.ui.screens.serviceStatuses(settings())) ?: "Mantenimiento: todo al día"
                Screen.RADIO -> "Abro la radio"
                Screen.TOURISM -> "Lo más interesante de la zona, dónde comer y dónde dormir"
                Screen.CONNECTIONS -> "Wi-Fi, Bluetooth, cobertura y GPS"
                Screen.QUIZ -> "El juego de preguntas"
            }
        }
        is Command.Info -> info(c.topic, now)
        is Command.Call -> callContact(c.who)
        is Command.Mode -> {
            com.cockpitf30.ui.theme.DriveModes.select(app, c.mode)
            when (c.mode) {
                com.cockpitf30.ui.theme.DriveMode.SPORT -> joke("Modo Sport", "mode.sport")
                com.cockpitf30.ui.theme.DriveMode.NIGHT -> joke("Modo noche", "mode.night")
                com.cockpitf30.ui.theme.DriveMode.NORMAL -> joke("Modo normal", "mode.normal")
            }
        }
        is Command.Daylight -> {
            com.cockpitf30.ui.theme.DriveModes.setDayTheme(app, c.theme)
            when (c.theme) {
                com.cockpitf30.ui.theme.DayTheme.ON -> "Modo diurno puesto"
                com.cockpitf30.ui.theme.DayTheme.OFF -> "Quito el modo diurno"
                com.cockpitf30.ui.theme.DayTheme.AUTO -> "Modo diurno automático"
            }
        }
        is Command.Navigate -> if (Destinations.isHome(c.destination)) goHome() else goTo(c)
        Command.WhereTo -> com.cockpitf30.weather.RouteWeather.state.value.name.let { name ->
            when {
                name == null && com.cockpitf30.nav.DestinationProgress.state.value.source == com.cockpitf30.nav.ProgressSource.MAPS ->
                    "Maps nos lleva a algún sitio, pero no me dice a cuál. ${com.cockpitf30.nav.DestinationProgress.spoken().orEmpty()}."
                name == null -> "No tengo ningún destino puesto. Dime: vamos a, y el sitio."
                else -> "Vamos a $name." + (com.cockpitf30.nav.DestinationProgress.spoken()?.let { " $it." } ?: "")
            }
        }
        Command.ClearDestination -> com.cockpitf30.weather.RouteWeather.state.value.name.let { name ->
            scope.launch { com.cockpitf30.weather.RouteWeather.setDestination(app, null) }
            if (name == null) "No tenía ningún destino puesto." else "Hecho, ya no vamos a $name."
        }
        Command.Music -> { afterSpeaking { openMusic(app) }; joke("Abro la música", "music") }
        Command.Maps -> { afterSpeaking { openMaps(app) }; joke("Abro el mapa", "maps") }
        Command.Intro -> {
            afterSpeaking { com.cockpitf30.ui.components.Startup.replay.value++ }
            "Ahí va"
        }
        Command.CloseMaps -> {
            afterSpeaking { com.cockpitf30.nav.MapsGuidanceState.exitNavigation(app) }
            if (com.cockpitf30.nav.MapsGuidanceState.current.value != null) "Cierro la navegación" else "Cierro el mapa"
        }
        is Command.AskGoogle -> askWeb(c.query)
        is Command.InfoAbout -> askWeb(c.topic)
        is Command.RadioPlay -> {
            com.cockpitf30.radio.Radio.init(app)
            open(Screen.RADIO)
            com.cockpitf30.radio.Radio.playByVoice(c.query)
        }
        Command.RadioStop -> { com.cockpitf30.radio.Radio.stop(); "Radio apagada" }
        is Command.RadioVolume -> {
            val r = com.cockpitf30.radio.Radio
            if (c.set != null) r.setVolume(c.set) else r.changeVolume(c.delta)
            "Radio al ${r.state.value.volume} por ciento"
        }
        is Command.RadioNext -> { com.cockpitf30.radio.Radio.next(c.dir); if (c.dir > 0) "Siguiente emisora" else "Emisora anterior" }
        Command.Help -> "Puedo abrir gasolineras, viaje, tiempo, teléfono o apps; decirte la autonomía, el tiempo de hoy o de mañana " +
            "y la gasolinera más cercana; llevarte a un sitio, llamar a alguien, contarte un chiste o una curiosidad, o preguntar a Google. " +
            "Después de contestarte sigo escuchando unos segundos, así que puedes seguir: otra, y mañana, llévame. " +
            "Y puedes ajustar mi humor, decir activa el copiloto, qué hay por aquí, información turística, o desactiva los avisos turísticos. Si quieres tranquilidad, dime desconecta o cállate una hora: me quedo en silencio salvo para lo importante, hasta que digas vuelve."
        Command.Cancel -> joke(Personality.line("cancel"), "cancel")
        Command.Thanks -> joke(Personality.line("thanks"), "thanks")
        Command.No -> Personality.line("no")
        Command.Yes -> Personality.line("yes.nocontext")
        Command.Another -> Personality.line("another.nocontext")
        Command.GoThere -> Personality.line("nothere")
        Command.Price -> info(InfoTopic.FUEL_NEAR, now)
        Command.Repeat -> conversation.lastReply ?: Personality.line("repeat.none")
        Command.Recap -> conversation.recap(now) ?: Personality.chat("recap.none", humor())
        Command.Joke -> if (humor() <= 0) Personality.line("joke.nohumor") else Personality.joke()
        is Command.Chat -> chatReply(c.key, now)
        is Command.RiddleAnswer -> {
            val key = when (c.outcome) { RiddleOutcome.RIGHT -> "riddle.right"; RiddleOutcome.WRONG -> "riddle.wrong"; RiddleOutcome.GIVE_UP -> "riddle.giveup" }
            val r = Personality.chat(key, humor()).replace("{answer}", c.riddle.answer)
            conversation.ask(Pending.Confirm(Command.Chat("riddle")), now)
            "$r ${Personality.line("offer.riddle")}"
        }
        // Los conductores ya no se crean ni se cambian por voz: van por el aviso de arranque y Ajustes › Usuarios.
        is Command.SetName -> USERS_BY_KEY
        is Command.DeleteUser -> "Los usuarios se borran en Ajustes, Usuarios."
        Command.ListUsers -> {
            // También abre Ajustes › Usuarios, donde se cambian, se ven sus preferencias y se borran.
            com.cockpitf30.ui.screens.SettingsNav.pending = com.cockpitf30.ui.screens.SettingsSection.USERS
            navigator?.invoke(Screen.SETTINGS)
            listUsers()
        }
        Command.WhoIsCapi -> whoIsCapi()
        is Command.UserPrefs -> userPrefs(c.name)
        is Command.Parking -> parking(c.send)
        Command.SetHome -> if (com.cockpitf30.nav.HomeArrival.setHere(app)) "Hecho, aquí es casa. Cuando volvamos te lo diré." else "Aún no tengo buena señal de GPS. Prueba en un rato."
        is Command.Passenger -> {
            val before = passengers()
            val fresh = c.names.filter { n -> before.none { VoiceCommands.normalize(it) == VoiceCommands.normalize(n) } }
            when {
                c.names.isEmpty() -> { conversation.ask(Pending.PassengerName, now); "Qué bien, compañía. ¿Cómo se llama?" }
                c.names.any { VoiceCommands.normalize(it) == VoiceCommands.normalize(Personality.userName.orEmpty()) } -> "Ese es tu nombre. Dime el de quien te acompaña: mi acompañante es, y su nombre."
                fresh.isEmpty() && (c.add || c.names.size == before.size) -> "Sí, ya lo tengo apuntado: ${Passengers.joined(before)}."
                fresh.isEmpty() -> { savePassengers(Passengers.set(passengerSession(), c.names, now)); "Apuntado. Hoy ${if (c.names.size > 1) "vienen" else "viene"} ${Passengers.joined(c.names)}." }
                else -> {
                    savePassengers(Passengers.set(passengerSession(), c.names, now, keep = c.add))
                    passengerTurn = false
                    // Quien no conoce a Athoox no sabe cuándo puede contestarle.
                    Passengers.hello(fresh, Personality.userName, humor()) + Passengers.howToTalk(fresh, settings().assistantFollowUp)
                }
            }
        }
        is Command.PassengerLeft -> {
            val before = passengers()
            val after = Passengers.remove(passengerSession(), c.names)
            val gone = before.filter { it !in after.names }
            when {
                before.isEmpty() -> if (c.names.isEmpty()) "Aquí estamos, tú y yo. Como siempre." else "No tenía apuntado a nadie con ese nombre."
                gone.isEmpty() -> "No tengo apuntado a ${Passengers.joined(c.names)}. Conmigo vienen ${Passengers.joined(before)}."
                else -> { savePassengers(after); Passengers.bye(gone) }
            }
        }
        Command.AskPassengers -> passengers().let { p ->
            if (p.isEmpty()) "Que yo sepa, vamos tú y yo. Si viene alguien, dime: mi acompañante es, y su nombre."
            else "Hoy ${if (p.size > 1) "vienen" else "viene"} ${Passengers.joined(p)}. Y yo, claro."
        }
        Command.AskName -> Personality.chat(if (Personality.userName.isNullOrBlank()) "name.unknown" else "name.ask", humor())
        is Command.Copilot -> {
            val on = c.on ?: true
            settings().copilotEnabled = on
            copilotSnoozeUntil = 0
            if (on) Silence.stop()
            if (on) {
                startCopilot()
                "Modo copiloto activado. Te daré conversación cada ${settings().copilotMinutes} minutos más o menos. Si molesto, di cállate un rato."
            } else joke("Modo copiloto desactivado", "cancel")
        }
        Command.Pause -> if (pausedText != null) "Sigo en pausa. Di sigue cuando quieras" else Personality.line("ack")
        Command.QuizStart -> {
            val (g, text) = Quiz.start(listOf(Personality.userName?.takeIf { it.isNotBlank() } ?: "Piloto") + passengers())
            quizOn(g, now); open(Screen.QUIZ); text
        }
        is Command.QuizAnswer -> Quiz.game.value?.takeIf { !it.over }?.let { g -> Quiz.answer(g.copy(paused = false), c.choice).let { (n, text) -> quizOn(n, now); text } } ?: QUIZ_NONE
        Command.QuizUnclear -> Quiz.game.value?.let { quizOn(it, now); "No te he pillado. Di uno, dos o tres." } ?: QUIZ_NONE
        Command.QuizRepeat, Command.QuizResume -> Quiz.game.value?.takeIf { !it.over }?.let { g -> g.copy(paused = false).let { if (g.paused) open(Screen.QUIZ); quizOn(it, now); Quiz.ask(it) } } ?: QUIZ_NONE
        Command.QuizScore -> Quiz.game.value?.let { g -> if (g.over) Quiz.score(g) else { quizOn(g.copy(paused = false), now); Quiz.score(g) + " Seguimos. " + Quiz.ask(g) } } ?: QUIZ_NONE
        Command.QuizPause -> Quiz.game.value?.takeIf { !it.over }?.let { Quiz.game.value = it.copy(paused = true); "Juego en pausa. Di: seguimos jugando, cuando queráis." } ?: QUIZ_NONE
        Command.QuizBye -> { Quiz.game.value = null; conversation.ask(null, now); if (Quiz.onScreen.value) open(Screen.HOME); Quiz.BYE.random() }
        is Command.Remember -> speaker.current(passengers(now), now).let { who ->
            if (!who.driver && who.name == null) {
                conversation.ask(Pending.Whose(c.text), now)
                "¿De quién lo apunto: de ${(listOf(Personality.userName?.takeIf { it.isNotBlank() } ?: "quien conduce") + passengers()).let { it.dropLast(1).joinToString(", ") + " o de " + it.last() }}?"
            } else { noteFor(who, c.text, now); remembered(who) }
        }
        is Command.RememberFor -> SpeakerTurn.named(c.who, Personality.userName, passengers()).let { who ->
            if (who == null) "No me ha quedado claro de quién es, así que no lo apunto. Dime: soy, y tu nombre, y me lo repites."
            else { speaker.set(who, now); noteFor(who, c.text, now); remembered(who) }
        }
        is Command.ForgetNote -> when {
            c.about == null && !c.confirmed && _memory.value.isNotEmpty() -> { conversation.ask(Pending.Confirm(Command.ForgetNote(null, confirmed = true)), now); "¿Seguro que olvido todo lo que me has contado?" }
            c.about == null -> { setMemory(emptyList()); "Hecho. Empezamos de cero." }
            else -> DriverMemory.matching(_memory.value, c.about).let { l ->
                if (l.isEmpty()) "No tenía apuntado nada de eso." else { setMemory(_memory.value - l.toSet()); "Olvidado: ${DriverMemory.spoken(l)}." }
            }
        }
        Command.WhatYouKnow -> speaker.current(passengers(now), now).let { who ->
            val guest = who.name?.let { guestNotes[it] }.orEmpty()
            when {
                who.name != null -> if (guest.isEmpty()) "De ti, ${who.name}, aún nada. Cuéntame algo." else "En este viaje me has contado: ${guest.takeLast(5).joinToString("; ")}. Al bajarte lo olvido."
                !who.driver -> "Eso depende de quién pregunte. Dime: soy, y tu nombre."
                _memory.value.isEmpty() -> "Todavía poco. Dime: recuerda que, y lo que quieras, o cuéntamelo charlando."
                else -> "En tus palabras: ${DriverMemory.spoken(_memory.value)}." + if (_memory.value.size > 5) " Y ${_memory.value.size - 5} cosas más, en Ajustes, Asistente." else ""
            }
        }
        is Command.Teach -> { setShortcuts(_shortcuts.value.filterNot { it.phrase == c.shortcut.phrase } + c.shortcut); "Aprendido. Cuando digas ${c.shortcut.phrase}, haré esto: ${c.shortcut.order}." }
        Command.QuizStop -> Quiz.game.value?.let { g -> Quiz.game.value = null; if (Quiz.onScreen.value) open(Screen.HOME); "Dejamos el juego. " + if (g.scores.sum() > 0) Quiz.score(g) else "Otro día más." } ?: QUIZ_NONE
        Command.Resume -> if (pausedText == null && Quiz.game.value?.paused == true) perform(Command.QuizResume, now) else {
            val rest = pausedText?.takeIf { now - pausedAt < 10 * 60_000L }
            pausedText = null
            rest?.let { instalment(it, now).first } ?: "No me había quedado a medias. Pregúntame lo que quieras"
        }
        is Command.Alerts -> alerts(c)
        Command.Nearby -> com.cockpitf30.nav.RouteAlerts.nearby(scope)
        Command.AboutThat -> com.cockpitf30.nav.RouteAlerts.more()?.let { instalment(it, now).first } ?: "Todavía no te he hablado de ningún sitio. Pregúntame qué hay por aquí."
        Command.TourInfo -> { val seq = hushSeq; com.cockpitf30.nav.RouteAlerts.tourInfo(scope) { text -> sayLater(text, seq) } }
        is Command.Stays -> stays(c, now)
        is Command.GoTo -> {
            afterSpeaking { navigateTo("%.6f,%.6f".format(java.util.Locale.US, c.lat, c.lon)) }
            scope.launch { com.cockpitf30.weather.RouteWeather.setDestination(app, com.cockpitf30.weather.Place(c.name, null, null, c.lat, c.lon)) }
            joke("Vamos a ${c.name}", "nav")
        }
        Command.Quiet -> {
            val m = Silence.start(Silence.DEFAULT_MIN, now)
            copilotSnoozeUntil = Silence.until.value
            Asimov.obey()?.let { "$it Me callo media hora, salvo avisos importantes." } ?: Silence.quietReply(m)
        }
        Command.Hush -> { panic(app, "orden"); "" }
        is Command.Shutdown -> {
            val m = Silence.start(c.minutes ?: Silence.DEFAULT_MIN, now)
            copilotSnoozeUntil = Silence.until.value
            if (c.law) Silence.shutdownReply(m, clock(Silence.until.value)) else Silence.quietReply(m)
        }
        Command.Unsilence -> {
            val was = Silence.stop()
            copilotSnoozeUntil = 0
            Silence.backReply(was)
        }
        Command.Presence -> Silence.presenceReply(now, clock(Silence.until.value))
        is Command.Station -> station(c, now)
        is Command.WeatherDay -> weatherDay(c.offset)
        is Command.WeatherAt -> weatherAt(c)
        is Command.Humor -> {
            val level = settings().assistantHumor
            if (c.set == null && c.delta == 0) {
                "Mi nivel de humor está al $level por ciento"
            } else {
                val l = (c.set ?: (level + c.delta)).coerceIn(0, 100)
                setHumor(app, l)
                Personality.humorReply(l)
            }
        }
        Command.Honesty -> "Sinceridad al noventa por ciento. El diez restante es por tu bien."
        is Command.Setting -> VoiceSettings.apply(app, c, onVoiceChanged = { runCatching { applyVoice() } }, onListenChanged = { restartListening(app) })
        is Command.OpenSettings -> {
            com.cockpitf30.ui.screens.SettingsNav.pending = c.section
            open(Screen.SETTINGS, force = true)
            "Te abro los ajustes de ${c.section.title.lowercase()}."
        }
        is Command.Unknown -> com.cockpitf30.nav.TrafficInfo.roadQuestion(c.text)?.let { askTraffic(it) }
            ?: if (VoiceCommands.isRealQuestion(c.text) && c.text.split(' ').size >= 3) askWeb(c.text)
            // En plena charla, una frase de verdad que no es una orden ni una pregunta no se recibe con
            // un «no te he entendido»: se comenta como si fuera parte de la conversación y se sigue hablando.
            else if (replyingInFollowUp && c.text.trim().split(Regex("\\s+")).size >= 3) Personality.chat("chat.answer", humor())
            else Personality.line(unknownKey(c.text))
    }

    /**
     * Charla. Algunas respuestas proponen algo (un chiste, el copiloto, callarse) que se acepta con
     * un «sí»; si la respuesta termina en pregunta, lo que se conteste se comenta en vez de no entenderse.
     */
    private fun chatReply(key: String, now: Long): String {
        val h = humor()
        fun offer(text: String, offerKey: String, yes: Command): String {
            conversation.ask(Pending.Confirm(yes), now)
            return "$text ${Personality.line(offerKey)}"
        }
        val reply = when (key) {
            "fact" -> Personality.fact()
            "saying" -> Personality.saying()
            "riddle" -> {
                val r = Personality.riddle()
                conversation.ask(Pending.Guess(r), now)
                return r.question
            }
            "tired" -> { conversation.ask(Pending.Confirm(Command.Info(InfoTopic.FUEL_NEAR)), now); Personality.chat(key, h) }
            "bored" -> { conversation.ask(Pending.Confirm(Command.Joke), now); Personality.chat(key, h) }
            // «Hoy no estás muy hablador»: se disculpa y propone el copiloto (si no está) o una curiosidad.
            // Estaba en silencio y le pides que hable: vuelve.
            "talkative" -> if (Silence.stop()) { copilotSnoozeUntil = 0; Silence.backReply(true) }
                else if (!settings().copilotEnabled) offer(Personality.chat(key, h), "offer.copilot", Command.Copilot(true))
                else offer(Personality.chat(key, h), "offer.fact", Command.Chat(if (kotlin.random.Random.nextBoolean()) "fact" else "question"))
            "chatty" -> offer(Personality.chat(key, h), "offer.quiet", Command.Quiet)
            "sad", "angry", "stressed", "traffic" -> offer(Personality.chat(key, h), "offer.joke", Command.Joke)
            "lonely", "happy" -> offer(Personality.chat(key, h), "offer.chat", Command.Chat("question"))
            else -> Personality.chat(key, h)
        }
        if (conversation.pending == null && Talk.asks(reply)) conversation.ask(Pending.Reply, now)
        return reply
    }

    /**
     * «Dónde comer», «hoteles», «campings»: los tres más cercanos, el primero en la ventanita y
     * «¿te llevo?». Si aún no se había descargado, contesta que lo mira y lo dice al llegar.
     */
    private fun stays(c: Command.Stays, now: Long): String {
        val pos = com.cockpitf30.nav.RouteTracker.state.value.position ?: com.cockpitf30.nav.RoutePois.state.value.position
        val bearing = com.cockpitf30.nav.RouteTracker.state.value.bearing
        val fl = com.cockpitf30.nav.FoodLodging
        val before = fl.state.value
        fun reply(): Pair<String, com.cockpitf30.nav.StayView?> {
            val st = fl.state.value
            val near = pos?.let { fl.views(it, bearing, st.stays) } ?: emptyList()
            var kinds = c.kinds
            // Sin restaurantes vale un bar, y sin hoteles un camping (y al revés).
            if (near.none { it.stay.kind in kinds }) {
                kinds = kinds + kinds.flatMap {
                    when (it) {
                        com.cockpitf30.nav.StayKind.EAT -> listOf(com.cockpitf30.nav.StayKind.DRINK)
                        com.cockpitf30.nav.StayKind.DRINK -> listOf(com.cockpitf30.nav.StayKind.EAT)
                        com.cockpitf30.nav.StayKind.SLEEP -> listOf(com.cockpitf30.nav.StayKind.CAMP)
                        com.cockpitf30.nav.StayKind.CAMP -> listOf(com.cockpitf30.nav.StayKind.SLEEP)
                    }
                }
            }
            val r = fl.answer(kinds, near, st, pos != null)
            r.second?.let { v ->
                conversation.ask(Pending.Confirm(Command.GoTo(v.stay.name, v.stay.lat, v.stay.lon)), System.currentTimeMillis())
                com.cockpitf30.nav.RouteAlerts.show(fl.alert(v).copy(at = System.currentTimeMillis()))
            }
            return r
        }
        if (pos == null) return reply().first
        // En la demo se recorre Madrid en un rato: con lo ya descargado basta (si no, contestaba tarde, ya en otra escena).
        val far = (before.center?.let { com.cockpitf30.nav.RouteTracker.distance(it, pos) > 2500 } ?: true) && !(demoHold && before.stays.isNotEmpty())
        if (before.stays.isNotEmpty() && !far) return reply().first
        // 1.0.118: con datos de otra zona ya no se dice lo viejo y luego lo nuevo (salía dos veces el mismo
        // restaurante): se dice una sola vez, con lo recién descargado (o lo de antes si no llega).
        fl.maybeFetch(null, pos, force = true)
        val seq = hushSeq
        scope.launch {
            val done = kotlinx.coroutines.withTimeoutOrNull(if (before.stays.isNotEmpty()) 12_000L else 60_000L) {
                fl.state.first { it.updatedAt > before.updatedAt || (!it.loading && it.error != null) }
            }
            // Sin un segundo «estoy buscando» si aún no ha llegado nada: ya se ha dicho que lo mira.
            if (done != null || before.stays.isNotEmpty()) {
                val r = reply()
                if (r.second != null || !fl.state.value.loading) sayLater(r.first, seq)
            }
        }
        // Sin «un momento»: es una orden de espera y su eco la pararía.
        return "Miro qué hay por aquí, un segundo."
    }

    /** «Vamos a Sevilla». */
    private fun goTo(c: Command.Navigate): String {
        // Un sitio que solo existe a miles de kilómetros casi siempre es algo mal entendido: se pregunta.
        val look = scope.async { runCatching { Destinations.find(app, c.destination, c.sure) } }
        val seq = hushSeq
        afterSpeaking {
            scope.launch {
                val km = kotlinx.coroutines.withTimeoutOrNull(2_500) { look.await() }?.getOrNull()?.farKm
                if (km == null) { headTo(c.destination, c.sure, look); navigateTo(c.destination) }
                else if (seq == hushSeq) {
                    logState("destino «${c.destination}» a $km km: se pregunta antes")
                    conversation.ask(Pending.Confirm(Command.Navigate(c.destination, sure = true)), System.currentTimeMillis())
                    say("El ${c.destination.replaceFirstChar { it.uppercase() }} que encuentro está a unos ${km / 100 * 100} kilómetros. ¿Vamos igualmente?", listenAfter = ASKED_MS)
                }
            }
        }
        return joke("Vamos a ${c.destination}", "nav")
    }

    /** «Vamos a casa»: a la guardada (o aprendida); Maps recibe el punto exacto y no la palabra «casa». */
    private fun goHome(): String {
        val home = Destinations.home(app)
        if (home != null) {
            scope.launch { com.cockpitf30.weather.RouteWeather.setDestination(app, home) }
            afterSpeaking { navigateTo("%.6f,%.6f".format(java.util.Locale.US, home.lat, home.lon)) }
            return joke("Vamos a casa", "nav")
        }
        com.cockpitf30.weather.RouteWeather.request(app, "casa")
        afterSpeaking { navigateTo("casa") }
        return "Vamos a casa. Aún no sé dónde está: cuando lleguemos, dime, esta es mi casa, y la próxima vez ya lo sabré."
    }

    /**
     * El destino, también en «Radares y ruta», el copiloto y lo que falta. El de antes se quita ya; el nuevo se pone en cuanto
     * se sabe dónde está y, sin conexión, se vuelve a buscar un rato.
     */
    private fun headTo(name: String, sure: Boolean, look: kotlinx.coroutines.Deferred<Result<Destinations.Found>>) {
        val weather = com.cockpitf30.weather.RouteWeather
        val shown = name.replaceFirstChar { it.uppercase() }
        weather.request(app, shown)
        scope.launch {
            var got = look.await()
            var tries = 0
            while (got.isFailure && tries++ < 30) {
                delay(20_000)
                if (weather.wanted() != shown) return@launch
                got = runCatching { Destinations.find(app, name, sure) }
            }
            if (weather.wanted() != shown) return@launch
            val place = got.getOrNull()?.place
            logState("destino «$shown»: " + (place?.let { "${it.name}${it.region?.let { r -> " ($r)" } ?: ""}" } ?: "solo sé el nombre${got.exceptionOrNull()?.let { e -> " (${e.javaClass.simpleName})" } ?: ""}"))
            if (place != null) weather.setDestination(app, place)
        }
    }

    private fun navigateTo(q: String) {
        val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(q))).setPackage(GOOGLE_MAPS)
        if (nav.resolveActivity(app.packageManager) != null) launch(app, nav)
        else launch(app, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(q))))
    }

    /** Una de las gasolineras de las que se acaba de hablar: describirla, su precio o ir. */
    private fun station(c: Command.Station, now: Long): String {
        val n = nearStations.getOrNull(c.index) ?: return Personality.line("nostations")
        conversation.setStations(nearStations.size, c.index)
        val s = n.station
        return when (c.action) {
            StationAction.DESCRIBE -> {
                open(Screen.FUEL)
                conversation.ask(Pending.Confirm(Command.Station(c.index, StationAction.GO)), now)
                (if (c.index == 0) "La más cercana es " else "La siguiente es ") +
                    "${s.brand}, a ${FuelStations.formatDistance(n.meters)}, en ${place(s)}" +
                    (s.diesel?.let { ". El diésel, a ${FuelStations.formatPrice(it)} euros" } ?: "") +
                    ". " + Personality.line("ask.go")
            }
            StationAction.PRICE -> {
                conversation.ask(Pending.Confirm(Command.Station(c.index, StationAction.GO)), now)
                when {
                    s.diesel != null -> "En ${s.brand} el diésel está a ${FuelStations.formatPrice(s.diesel)} euros" +
                        (s.gasoline95?.let { " y la gasolina 95 a ${FuelStations.formatPrice(it)}" } ?: "") + ". " + Personality.line("ask.go")
                    s.gasoline95 != null -> "En ${s.brand} no hay diésel; la gasolina 95 está a ${FuelStations.formatPrice(s.gasoline95)} euros"
                    else -> "No tengo los precios de ${s.brand}"
                }
            }
            StationAction.GO -> {
                afterSpeaking { navigateTo("${s.lat},${s.lon}") }
                joke("Vamos a ${s.brand}, en ${place(s)}", "station.go")
            }
        }
    }

    /** El tiempo de un sitio nombrado: se consulta aparte (la pantalla sigue con su localidad). */
    private fun weatherAt(c: Command.WeatherAt): String {
        val seq = hushSeq
        val es = Locale("es", "ES")
        scope.launch {
            val got = runCatching { WeatherRepository.forecastFor(c.place) }.getOrNull()
            val text = if (got == null) "No encuentro el tiempo de ${c.place}." else {
                val (place, f) = got
                val d = f.days.getOrNull(c.offset)
                when {
                    c.offset == 0 -> "En ${place.name}, ${f.tempC} grados y ${wmoCondition(f.code).text.lowercase(es)}" +
                        (d?.let { ". Hoy entre ${it.minC} y ${it.maxC}" } ?: "") +
                        (d?.precipProbMax?.takeIf { it >= 30 }?.let { ". Probabilidad de lluvia del $it por ciento" } ?: "")
                    d == null -> "No tengo previsión de ${place.name} para ese día."
                    else -> (if (c.offset == 1) "Mañana" else "Pasado mañana") + " en ${place.name}, ${wmoCondition(d.code).text.lowercase(es)}, entre ${d.minC} y ${d.maxC} grados" +
                        (d.precipProbMax?.takeIf { it >= 30 }?.let { ". Probabilidad de lluvia del $it por ciento" } ?: "")
                }
            }
            sayLater(text, seq)
        }
        return "Miro el tiempo en ${c.place.split(' ').joinToString(" ") { w -> if (w.length > 3) w.replaceFirstChar { it.uppercase() } else w }}."
    }

    private fun weatherDay(offset: Int): String {
        open(Screen.WEATHER)
        val f = WeatherRepository.state.value.forecast ?: return "Todavía no tengo el tiempo"
        val d = f.days.getOrNull(offset) ?: return "No tengo previsión para ese día"
        val es = Locale("es", "ES")
        val label = when (offset) {
            0 -> "Hoy"
            1 -> "Mañana"
            2 -> "Pasado mañana"
            else -> "El " + d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, es)
        }
        val rain = d.precipProbMax?.takeIf { it >= 30 }?.let { ". Probabilidad de lluvia del $it por ciento" } ?: ""
        val wind = (if (offset == 0) Wind.today(f) else Wind.day(f, d.date))?.let { ". $it" } ?: ""
        return joke("$label, ${wmoCondition(d.code).text.lowercase(es)}, entre ${d.minC} y ${d.maxC} grados$rain$wind", "weather")
    }

    private fun info(topic: InfoTopic, now: Long = System.currentTimeMillis()): String {
        val car = VehicleRepository.state.value
        val es = Locale("es", "ES")
        return when (topic) {
            InfoTopic.RANGE -> {
                val range = car.rangeKm?.let { "Te quedan unos $it kilómetros de autonomía" }
                val level = car.fuelLevel?.let { "el depósito está al ${(it * 100).toInt()} por ciento" }
                val key = if ((car.rangeKm ?: 999) < 80) "range.low" else "range"
                if ((car.rangeKm ?: 999) < 80) conversation.ask(Pending.Confirm(Command.Info(InfoTopic.FUEL_NEAR)), now)
                when {
                    range != null && level != null -> joke("$range y $level", key)
                    range != null -> joke(range, key)
                    level != null -> level.replaceFirstChar { it.uppercase() }
                    else -> "Todavía no me llega la autonomía del coche"
                }
            }
            InfoTopic.FUEL_NEAR -> {
                open(Screen.FUEL)
                val route = RouteTracker.state.value
                val pos = route.position
                if (pos == null) {
                    "No sé dónde estamos todavía; te abro las gasolineras"
                } else {
                    val list = if (!route.live) FuelRepository.demoList(FuelRepository.state.value.stations, DEMO_CENTER) else FuelRepository.state.value.stations
                    nearStations = FuelStations.nearest(list, pos, limit = 5)
                    if (nearStations.isEmpty()) "No tengo gasolineras cerca"
                    else station(Command.Station(0, StationAction.DESCRIBE), now)
                }
            }
            InfoTopic.TYRES -> {
                open(Screen.VEHICLE)
                "La caja no me da la presión. Te abro el iDrive original: entra en Estado del vehículo"
            }
            InfoTopic.DOORS -> {
                open(Screen.VEHICLE)
                joke("No puedo ver las puertas. Te abro el iDrive original", "doors")
            }
            InfoTopic.TRIP -> {
                open(Screen.TRIP)
                val trips = TripComputer.state.value
                val trip = trips.current ?: trips.last
                if (trip == null) "Aún no hay ningún viaje"
                else joke("${if (trips.current != null) "Llevas" else "En el último viaje hiciste"} ${km(trip.distanceKm)} kilómetros en ${Copilot.duration(trip.durationMillis)}", "trip")
            }
            InfoTopic.WEATHER -> {
                open(Screen.WEATHER)
                val w = WeatherRepository.state.value
                val f = w.forecast
                if (f == null) "Todavía no tengo el tiempo"
                else {
                    val today = f.days.firstOrNull()
                    val rain = today?.precipProbMax?.takeIf { it >= 30 }?.let { ". Probabilidad de lluvia del $it por ciento" } ?: ""
                    joke((w.placeName?.let { "En $it, " } ?: "") + "${f.tempC} grados y ${wmoCondition(f.code).text.lowercase(es)}" +
                        (today?.let { ". Hoy entre ${it.minC} y ${it.maxC}" } ?: "") + rain +
                        (Wind.today(f)?.let { ". $it" } ?: ""), "weather")
                }
            }
            InfoTopic.WIND -> {
                val f = WeatherRepository.state.value.forecast
                val w = f?.let { Wind.now(it) }
                if (f == null || w == null) "Todavía no tengo el viento"
                else {
                    val route = RouteTracker.state.value
                    val moving = (car.speedKmh ?: 0) >= 20 || (!route.live && route.position != null && com.cockpitf30.ui.components.DemoTour.running)
                    val rel = if (moving && w.kmh >= Wind.CALM_KMH) " " + Wind.spokenRelative(w, Wind.relative(w.fromDeg, route.bearing)) else ""
                    joke((Wind.today(f) ?: Wind.spoken(w)) + "." + rel, "weather")
                }
            }
            InfoTopic.TIME -> LocalTime.now().let { joke("Son las ${it.hour}:${"%02d".format(it.minute)}", "time") }
            InfoTopic.SPEED -> car.speedKmh?.let { joke("Vas a $it kilómetros por hora", "speed") } ?: "No me llega la velocidad"
            InfoTopic.ALTITUDE -> {
                val trips = TripComputer.state.value
                val trip = trips.current ?: trips.last
                val good = Telemetry.goodAltitude()
                AltitudeTalk.line(good ?: Telemetry.state.value.altitudeM, good != null || isDemo(), trip?.altMaxM, trip?.altMaxAt, trip?.altMinM, trips.current != null)
            }
            InfoTopic.GUIDANCE -> com.cockpitf30.nav.MapsGuidanceState.current.value?.let { com.cockpitf30.nav.MapsGuidanceState.spoken(it) }
                ?: com.cockpitf30.nav.DestinationProgress.spoken()
                ?: if (!com.cockpitf30.nav.MapsGuidanceState.hasAccess(app)) "Para leer las indicaciones de Maps dame acceso a las notificaciones en Ajustes, Junto a Google Maps"
                else "Maps no está navegando ahora mismo"
        }
    }

    /** «Desactiva los avisos», «activa los avisos turísticos»… */
    private fun alerts(c: Command.Alerts): String {
        val st = settings()
        val cat = c.category
        if (cat == null) {
            st.routeAlerts = c.on
            if (!c.on) com.cockpitf30.nav.RouteAlerts.hide()
            return if (c.on) "Avisos en ruta activados: radares, seguridad, combustible, descanso y sitios turísticos. Puedes quitar uno, por ejemplo: desactiva los avisos turísticos."
            else joke("Vale, sin avisos en ruta. Si los quieres otra vez, di activa los avisos", "cancel")
        }
        st.setAlertCategory(cat, c.on)
        if (c.on && !st.routeAlerts) st.routeAlerts = true
        if (!c.on && (cat == com.cockpitf30.nav.AlertCategory.SAFETY || cat == com.cockpitf30.nav.AlertCategory.RADAR)) {
            Asimov.obeyButCare()?.let { return "Avisos ${cat.spoken} desactivados. $it" }
        }
        return if (c.on) "Avisos ${cat.spoken} activados" else joke("Avisos ${cat.spoken} desactivados", "cancel")
    }

    // ---------------------------------------------------------------- copiloto

    private fun startCopilot() {
        if (copilotJob?.isActive == true || !resumed) return
        copilotJob = scope.launch {
            while (isActive) {
                delay(15_000)
                runCatching { copilotTick(force = false) }.onFailure { Log.w(TAG, "Copiloto", it) }
            }
        }
        arrivalJob?.cancel()
        arrivalJob = scope.launch {
            while (isActive) {
                delay(2_000)
                runCatching { quizTick() }.onFailure { Log.w(TAG, "Juego", it) }
                runCatching { arrivalTick() }.onFailure { Log.w(TAG, "Llegada", it) }
            }
        }
    }

    // ---------------------------------------------------------------- juego de preguntas (ver [Quiz])

    private const val QUIZ_LISTEN_MS = 10_000L
    private const val QUIZ_RESULT_MS = 60_000L
    private const val QUIZ_NONE = "Ahora no estamos jugando. Di: vamos a jugar, y empezamos."
    private fun remembered(who: SpeakerTurn.Who) =
        if (who.driver) listOf("Apuntado.", "Lo recordaré.", "Anotado, no se me olvida.").random() else "Apuntado, ${who.name}. Lo recuerdo durante este viaje."

    private var quizHush = 0
    /** Cuándo acabó la partida que está en pantalla. */
    private var quizOverAt = 0L
    private var quizMisses = 0
    private var quizIdle = 0

    /** Guarda la partida y deja la pregunta en el aire (o, al acabar, «¿otra partida?»). */
    private fun quizOn(g: QuizGame, now: Long) {
        if (Quiz.game.value?.asked != g.asked) quizMisses = 0
        Quiz.game.value = g
        if (g.over) quizOverAt = now
        quizHush = hushSeq; quizIdle = 0
        com.cockpitf30.nav.RouteAlerts.leisureHoldUntil = now + 60_000L
        conversation.ask(if (g.over) Pending.Confirm(Command.QuizStart, no = Command.QuizBye) else Pending.Quiz(g.options), now)
    }

    private fun quizSay(text: String) {
        conversation.record(null, null, text, System.currentTimeMillis())
        // Se guardan las preguntas hechas: al contestar tocando no se guardaban y podían repetirse otro día.
        saveRecent()
        lastActivityAt = System.currentTimeMillis()
        say(text, listenAfter = if (demoHold) 0L else if (Quiz.playing) QUIZ_LISTEN_MS else if (conversation.pending != null && settings().assistantFollowUp) ASKED_MS else 0L)
    }

    /** Cada 2 s: si nadie contesta (o un aviso ha cortado la pregunta), la repite una vez; luego, pausa. */
    private fun quizTick() {
        val g = Quiz.game.value ?: return
        // Nadie ha contestado a «¿otra partida?»: tras un rato con el resultado, al Inicio sin decir nada.
        if (g.over && !demoHold && Quiz.onScreen.value && (_state.value.phase == AssistantPhase.WAITING || _state.value.phase == AssistantPhase.NO_MODEL) &&
            System.currentTimeMillis() - maxOf(quizOverAt, lastSpeechEndAt) > QUIZ_RESULT_MS) {
            Quiz.game.value = null; conversation.ask(null, System.currentTimeMillis()); open(Screen.HOME); return
        }
        // En la demo lleva la partida el guion.
        if (!Quiz.playing || demoHold) return
        val now = System.currentTimeMillis()
        // En silencio total se puede jugar tocando: sin repetir la pregunta ni ponerse en pausa por no oír nada.
        if (Silence.total.value && hushSeq == quizHush) return
        // Mandarla callar («para», tocar la tarjeta del asistente) pausa el juego sin decir nada más.
        if (hushSeq != quizHush) { Quiz.game.value = g.copy(paused = true); conversation.ask(null, now); logState("juego en pausa: la has mandado callar"); return }
        val phase = _state.value.phase
        // Sin el modelo de Vosk (NO_MODEL) también se juega: escucha Google y se puede tocar la respuesta.
        if ((phase != AssistantPhase.WAITING && phase != AssistantPhase.NO_MODEL) || mapsTalking(3_000L)) { quizIdle = 0; return }
        if (++quizIdle < 2) return
        if (++quizMisses == 1) { quizOn(g, now); quizSay("¿Os repito la pregunta? " .takeIf { !g.solo }.orEmpty() + Quiz.ask(g)) }
        else {
            Quiz.game.value = g.copy(paused = true); conversation.ask(null, now)
            quizSay("Dejo el juego en pausa. Di: seguimos jugando, cuando queráis.")
        }
    }

    /** Respuesta tocada en la pantalla ([asked]: de qué pregunta, por si ya se ha pasado a otra). */
    fun quizTap(asked: Int, choice: Int) {
        val g = Quiz.game.value ?: return
        if (g.asked != asked || !Quiz.playing) return
        val (n, text) = Quiz.answer(g, choice)
        logState("juego: respuesta ${choice + 1} tocada en pantalla")
        quizOn(n, System.currentTimeMillis())
        quizSay(text)
    }

    fun quizResume() { if (Quiz.game.value?.paused == true) quizSay(perform(Command.QuizResume)) }
    fun quizEnd() {
        val over = Quiz.game.value?.over == true
        if (conversation.pending is Pending.Quiz || over) conversation.ask(null, System.currentTimeMillis())
        if (over) { Quiz.game.value = null; if (Quiz.onScreen.value) open(Screen.HOME) } else if (Quiz.game.value != null) quizSay(perform(Command.QuizStop))
    }

    /** Tarjeta «Juego» del Inicio: sigue la partida a medias o empieza otra. */
    fun quizOpen(context: Context) {
        app = context.applicationContext
        val g = Quiz.game.value
        when {
            g == null || g.over -> quizStart(context)
            g.paused -> quizResume()
            else -> open(Screen.QUIZ)
        }
    }

    /** Ajustes: empezar sin decirlo. */
    fun quizStart(context: Context) { app = context.applicationContext; quizSay(perform(Command.QuizStart)) }

    // ---------------------------------------------------------------- acompañantes (ver [Passengers])

    private var arrivalJob: Job? = null
    private val arrival = ArrivalWatch()
    private var arrivalSaidAt = 0L
    /** El próximo turno del copiloto es para un acompañante (si lo hay). */
    private var passengerTurn = false
    private var passengerNext = 0
    private var passengerKind: String? = null
    private var session: Passengers.Session? = null

    private fun passengerSession(): Passengers.Session = session ?: Passengers.load(settings().passengers).also { session = it }
    private fun savePassengers(s: Passengers.Session) { guestNotes.keys.retainAll(s.names.toSet()); session = s; settings().passengers = s.save() }

    /** Los que van en el coche ahora (vacío si el viaje en que se dijeron ya terminó). */
    private fun passengers(now: Long = System.currentTimeMillis()): List<String> {
        val trip = TripComputer.state.value.current
        // Primero se mira si son de otro viaje; solo si no, lo que se mueve el coche cuenta como que siguen dentro.
        val s = passengerSession().let { if (it.fromOtherTrip(trip?.startMillis)) it else Passengers.moved(it, trip?.lastMoveMillis) }
        if (s.names.isNotEmpty() && (s.over(now) || s.fromOtherTrip(trip?.startMillis))) { savePassengers(Passengers.Session()); logState("acompañantes olvidados: el viaje terminó") ; return emptyList() }
        // Se guarda como mucho una vez por minuto mientras se mueve.
        if (s.moved - passengerSession().moved >= 60_000L || (s.moved > 0 && passengerSession().moved == 0L)) savePassengers(s)
        return s.names
    }

    /** Para Ajustes: quién viene (texto) o null. */
    fun passengersText(context: Context): String? {
        app = context.applicationContext
        return passengers().takeIf { it.isNotEmpty() }?.let(Passengers::joined)
    }

    /** Ajustes: se bajan todos. */
    fun clearPassengers(context: Context) { app = context.applicationContext; savePassengers(Passengers.Session()) }

    /** Al llegar al destino, con acompañante: se despide y le hace un guiño al conductor. */
    private fun arrivalTick() {
        val km = com.cockpitf30.nav.DestinationProgress.state.value.remainingKm
        if (!arrival.step(km, VehicleRepository.state.value.speedKmh ?: RouteTracker.state.value.fix?.speedKmh?.toInt(), System.currentTimeMillis())) return
        logState("destino alcanzado")
        arrivedLine()?.let { sayOnArrival(it) }
    }

    /** El motor se ha parado al acabar un trayecto: con acompañantes, se despide. true si dice algo (el resumen espera). */
    fun farewellAtStop(): Boolean {
        if (!::app.isInitialized || !settings().assistantEnabled || Silence.active()) return false
        val now = System.currentTimeMillis()
        val who = passengers(now)
        if (who.isEmpty() || now - arrivalSaidAt < 10 * 60_000L) return false
        arrivalSaidAt = now
        sayOnArrival(Passengers.stopped(who))
        return true
    }

    /** La frase de llegada para los acompañantes, o null si no los hay o ya se ha dicho hace poco. */
    private fun arrivedLine(): String? {
        val now = System.currentTimeMillis()
        val who = passengers(now)
        if (who.isEmpty() || now - arrivalSaidAt < 10 * 60_000L) return null
        arrivalSaidAt = now
        val trip = TripComputer.state.value.current
        return Passengers.arrived(who, Personality.userName, trip?.distanceKm, trip?.movingMillis)
    }

    /** Diagnóstico: olvidar el nombre del conductor, la conversación y las frases ya dichas. */
    fun forgetMemory(context: Context) {
        app = context.applicationContext
        Personality.userName = null
        Personality.recent.clear()
        conversation.forget()
        setMemory(emptyList()); setShortcuts(emptyList()); guestNotes.clear()
        settings().assistantUserName = null
        settings().assistantRecentLines = null
    }

    /** Diagnóstico: que el copiloto diga algo ya. */
    fun copilotNow(context: Context) {
        app = context.applicationContext
        copilotTick(force = true)
    }

    private fun isDemo() = VehicleRepository.status.value.sourceName == "Demo"

    /** Fin de silencio que ya se ha anunciado (para decirlo una sola vez). */
    private var silenceEndSeen = 0L

    private fun copilotTick(force: Boolean) {
        if (Silence.total.value) return
        val st = settings()
        val phase = _state.value.phase
        val now = System.currentTimeMillis()
        // El silencio se ha acabado solo: lo dice una vez, sin esperar al turno del copiloto.
        val su = Silence.until.value
        if (su != 0L && now >= su && su != silenceEndSeen) {
            silenceEndSeen = su
            Silence.stop()
            if (announceIfFree(Silence.endedLine())) lastCopilotAt = now
            return
        }
        // Jugando, el copiloto no mete sus frases (los avisos importantes van por otro lado). En la demo
        // habla el guion: el copiloto por su cuenta la pisaría.
        if (Quiz.playing || _state.value.thinking || (demoHold && !force)) return
        val who = passengers(now)
        if (!force) {
            // Con el copiloto apagado, al acompañante se le habla igual (lo has presentado tú), a su ritmo.
            if (!resumed || !(st.copilotEnabled || who.isNotEmpty()) || !st.assistantEnabled) return
            if (phase != AssistantPhase.WAITING && phase != AssistantPhase.NO_MODEL) return
            // Con Google Maps hablando, el copiloto espera su turno.
            if (mapsTalking(5_000L)) return
            if (now < copilotSnoozeUntil) return
            val demo = isDemo()
            // Solo con el coche en marcha (en demo, siempre).
            if (!demo && TripComputer.state.value.current == null) return
            val factor = com.cockpitf30.drive.DriveCoach.state.value.rhythm?.intervalFactor ?: 1f
            if (now - maxOf(lastActivityAt, lastCopilotAt) < (Copilot.intervalMs(st.copilotMinutes, demo) * factor * (if (st.copilotEnabled) 1 else 2)).toLong()) return
        } else if (phase == AssistantPhase.LISTENING || phase == AssistantPhase.ANSWERING) return
        val snap = copilotSnapshot(now)
        // Los turnos se reparten; lo urgente (descanso, combustible, hielo…) no espera, y en ciudad no hay charla.
        val theirs = who.isNotEmpty() && (passengerTurn || !st.copilotEnabled) && !Copilot.hasUrgent(snap, copilotMemory) &&
            snap.rhythm != com.cockpitf30.drive.Rhythm.CIUDAD
        if (theirs) {
            val l = Passengers.line(who[passengerNext++ % who.size], snap, humor(), passengerKind)
            passengerTurn = false; passengerKind = l.kind; lastCopilotAt = now
            // Lo que conteste es suyo, no del conductor.
            speaker.set(SpeakerTurn.Who(who[(passengerNext - 1) % who.size], false), now)
            val asks = Talk.asks(l.text) || l.yes != null || l.riddle != null
            val name = l.text.substringBefore(',')
            if (l.kind == "talk" && freshLine(name, snap) { t -> copilotSay(t ?: l.text, Pending.Reply.takeIf { Talk.asks(t ?: l.text) }) }) return
            copilotSay(l.text, l.riddle?.let { Pending.Guess(it) } ?: l.yes?.let { Pending.Confirm(it) } ?: Pending.Reply.takeIf { asks })
            return
        }
        if (!st.copilotEnabled && !force && !Copilot.hasUrgent(snap, copilotMemory)) return
        val line = Copilot.next(snap, copilotMemory, knowsName = !Personality.userName.isNullOrBlank()) ?: return
        lastCopilotAt = now
        passengerTurn = true
        speaker.set(SpeakerTurn.DRIVER, now)
        if (line.id.startsWith("idle.") && line.yes == null && freshLine(null, snap) { t -> copilotSay(t ?: line.text, Pending.Reply.takeIf { Talk.asks(t ?: line.text) }) }) return
        val question = line.yes != null || Talk.asks(line.text)
        // Descanso y madrugada: a veces con la Primera Ley (no permitir, por inacción, que te pase nada).
        val law = if (line.id == "rest" || line.id == "late") Asimov.inaction()?.let { "$it " } else null
        val help = who.firstOrNull()?.let { Passengers.helpWith(line.id, it) }?.let { "$it " } ?: ""
        val text = help + (law ?: "") + if (question) line.text else Personality.spice(line.text, humor(), "copilot")
        // Una pregunta sin propuesta («¿qué tal vas?»): lo que contestes se comenta en vez de no entenderse.
        conversation.ask(line.yes?.let { Pending.Confirm(it) } ?: Pending.Reply.takeIf { question }, now)
        repeatAsked = false
        conversation.record(null, null, text, now)
        saveRecent()
        ownSay(text, listenAfter = if (question && st.assistantFollowUp) followMs() + COPILOT_EXTRA_MS else 0L)
    }

    private fun copilotSay(text: String, pending: Pending?) {
        val now = System.currentTimeMillis()
        repeatAsked = false
        conversation.ask(pending, now)
        conversation.record(null, null, text, now)
        saveRecent()
        ownSay(text, listenAfter = if (pending != null && settings().assistantFollowUp) followMs() + COPILOT_EXTRA_MS else 0L)
    }

    /**
     * Más o menos la mitad de las veces que el copiloto habla por hablar, pide a Gemini una frase nueva en vez
     * de tirar de las de siempre. true si se encarga ([then] recibe la frase, o null si no ha llegado: entonces
     * la de siempre). Si entretanto hablas, la mandas callar o empieza un juego, no dice nada.
     */
    private fun freshLine(who: String?, s: CopilotSnapshot, then: (String?) -> Unit): Boolean {
        val st = settings()
        val key = st.assistantAnswerKey ?: st.assistantCloudKey ?: return false
        if (kotlin.random.Random.nextDouble() >= FRESH_SHARE || !online()) return false
        val context = "son las ${s.hour} horas" + tripContext(s).let { if (it.isEmpty()) "" else ", $it" }
        val prompt = ChatBrain.copilotPrompt(who, Personality.userName, humor(), context, conversation.recent(s.now, 8).map { it.reply }, Talk.TOPICS.random(), _memory.value.takeLast(12).map { it.text })
        val seq = hushSeq
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { WebAnswer.chat(prompt, key, st.assistantAnswerModel) }.getOrNull() }
                ?.let(ChatBrain::tidy)?.takeIf { it.length in 8..260 }
            val p = _state.value.phase
            if (seq != hushSeq || Quiz.playing || (p != AssistantPhase.WAITING && p != AssistantPhase.NO_MODEL) || mapsTalking(3_000L)) return@launch
            logState("copiloto: " + if (text != null) "frase nueva de Gemini" else "sin Gemini (${WebAnswer.chatError ?: "?"}), una de las de siempre")
            then(text)
        }
        return true
    }
    private const val FRESH_SHARE = 0.7

    /** Lo del viaje que se le cuenta a Gemini para charlar: tiempo, rato de viaje y ritmo (nunca dónde estás ni a dónde vas). */
    private fun tripContext(s: CopilotSnapshot): String = listOfNotNull(
        s.weatherText?.let { "tiempo: ${it.lowercase()}" }, s.movingMs?.takeIf { it > 10 * 60_000L }?.let { "llevan ${Copilot.duration(it)} de viaje" },
        s.rhythm?.let { "ritmo de ${it.name.lowercase()}" },
        // En decenas de metros: basta para charlar de un puerto y no señala ningún sitio.
        s.altM?.let { "altitud de unos ${it / 10 * 10} metros" }, s.altMaxM?.let { "cota más alta del viaje ${it / 10 * 10} metros" },
    ).joinToString(", ")

    private fun copilotSnapshot(now: Long): CopilotSnapshot {
        val car = VehicleRepository.state.value
        val trips = TripComputer.state.value
        val trip = trips.current
        val route = RouteTracker.state.value
        val rw = com.cockpitf30.weather.RouteWeather.state.value
        // Solo se cuenta como itinerario si se ha pedido ir a ese sitio en esta sesión; el destino que
        // quedó guardado de un viaje anterior no se anuncia hasta que se vuelva a pedir una ruta.
        val dest = rw.destination?.takeIf { rw.requested }
        val pos = route.position
        // Lo que falta por carretera (dato real de Google Maps si está navegando), no la línea recta
        // desde una posición que puede ser vieja. Maps manda: su kilometraje es exacto, así que se usa
        // siempre que exista; solo si no hay navegación en vivo se estima con la línea recta al destino.
        val progress = com.cockpitf30.nav.DestinationProgress.state.value.let {
            if (rw.requested || it.source == com.cockpitf30.nav.ProgressSource.MAPS) it else com.cockpitf30.nav.DestinationProgressState()
        }
        val destKm = progress.remainingKm
            ?: if (dest != null && pos != null && route.fix?.let { android.os.SystemClock.elapsedRealtime() - it.elapsedMs < 30_000 } == true)
                RouteTracker.distance(pos, com.cockpitf30.nav.GeoPoint(dest.lat, dest.lon)) * 1.25 / 1000.0 else null
        val f = WeatherRepository.state.value.forecast
        val cond = f?.code?.let(::wmoCondition)
        val rainAhead = rw.points.firstOrNull { (it.precipProb ?: 0) >= 50 || (it.precipMm ?: 0f) >= 0.5f }?.km
        val t = LocalTime.now()
        return CopilotSnapshot(
            now = now, hour = t.hour, minute = t.minute, demo = isDemo(),
            speedKmh = car.speedKmh,
            rhythm = com.cockpitf30.drive.DriveCoach.state.value.rhythm,
            movingMs = trip?.movingMillis,
            tripMs = trip?.durationMillis,
            tripKm = trip?.distanceKm,
            tripAvgKmh = trip?.avgSpeedKmh,
            rangeKm = car.rangeKm,
            avgConsumption = car.avgConsumption ?: trip?.avgConsumption(trips.tankLiters),
            destName = progress.name ?: dest?.name,
            destKm = destKm,
            destArrival = progress.arrival.takeIf { destKm != null && progress.remainingKm != null },
            weatherKind = cond?.kind,
            weatherText = cond?.text,
            tempC = f?.tempC ?: car.outsideTempC?.let { kotlin.math.round(it).toInt() },
            rainAheadKm = rainAhead,
            camerasNear = com.cockpitf30.nav.SpeedCameras.state.value.near.size,
            sightsNear = if (settings().alertOn(com.cockpitf30.nav.AlertCategory.TOURISM)) com.cockpitf30.nav.RoutePois.state.value.near
                .filter { it.poi.category == com.cockpitf30.nav.AlertCategory.TOURISM && it.poi.kind != "place" }.mapNotNull { it.poi.name }.take(2) else emptyList(),
            altM = Telemetry.goodAltitude()?.toInt(), altMaxM = trip?.altMaxM?.toInt(),
        )
    }

    /**
     * «Pregunta a Google…»: busca la respuesta y la lee en dos o tres frases, sin abrir nada en
     * pantalla (conduciendo, mirar la búsqueda es peligroso). Sin pregunta, parado se abre el asistente
     * de Google como antes; en marcha se explica cómo pedirlo.
     */
    private fun askWeb(query: String?): String {
        // «Búscalo en Google», «pregunta eso a Google»: lo último que preguntaste.
        val q = query?.trim()?.takeUnless { VoiceCommands.normalize(it) in setOf("", "lo", "eso", "esto", "por favor", "eso por favor") }
            ?: conversation.history().lastOrNull { it.heard != null && it.command !is Command.AskGoogle && it.heard.split(' ').size >= 3 }?.heard
        if (q.isNullOrBlank()) {
            val moving = (VehicleRepository.state.value.speedKmh ?: 0) > 5
            return if (!moving && canOpenGoogleAssistant(null)) {
                afterSpeaking { openGoogleAssistant(null) }
                joke("Abro Google", "google")
            } else "Dime la pregunta seguida, por ejemplo: pregunta a Google a qué hora cierra el Prado."
        }
        // «¿Hay atasco en la A-4?»: la DGT lo sabe mejor que una búsqueda.
        com.cockpitf30.nav.TrafficInfo.roadQuestion(q)?.let { return askTraffic(it) }
        val seq = hushSeq
        val started = System.currentTimeMillis()
        // Mientras llega la respuesta, los avisos de turismo y restaurantes esperan (radares y seguridad, no).
        com.cockpitf30.nav.RouteAlerts.leisureHoldUntil = started + ANSWER_HOLD_MS
        // A quién se pregunta primero (se dice en voz alta y sirve para avisar si al final contesta otro).
        val st = settings()
        val who = when {
            (st.assistantAnswerKey ?: st.assistantCloudKey) != null -> "Gemini"
            st.assistantSerpKey != null -> "Google"
            else -> "la Wikipedia"
        }
        val job = scope.launch {
            val a = withContext(Dispatchers.IO) { runCatching { webAnswer(q) }.getOrNull() }
            val secs = (System.currentTimeMillis() - started) / 1000
            logState("respuesta web en $secs s (${a?.source ?: "nada"}${WebAnswer.lastError?.let { ", Gemini: $it" } ?: ""}, SerpApi: ${WebAnswer.serpNote})")
            // Si ha tardado, se avisa de que es la respuesta a lo de antes (puede que ya estuvieras a otra cosa).
            val lead = (if (secs >= 6) READY.random() + " " else "") + fallbackLead(who, a?.source)
            val text = a?.text?.let { lead + it } ?: noAnswer(who)
            com.cockpitf30.nav.RouteAlerts.leisureHoldUntil = System.currentTimeMillis() + 3_000 + text.length.coerceAtMost(INSTALMENT_MIN) * 80L
            sayLater(text, seq)
        }
        // Si tarda mucho, una sola vez: que sepas que sigue en ello.
        scope.launch {
            delay(9_000)
            if (job.isActive && seq == hushSeq) sayLater(STILL.random(), seq)
        }
        // Dice a quién lo pregunta y repite lo que ha oído: si el reconocedor lo ha oído mal, lo sabes antes.
        return ASKING.random().format(who, q.trimEnd('?', '.')) + " " + WILL_TELL.random()
    }

    /** Aviso de consulta externa: «Se lo pregunto a Gemini: …». %1$s = a quién, %2$s = la pregunta. */
    private val ASKING = listOf("Se lo pregunto a %1\$s: %2\$s.", "Consulto a %1\$s: %2\$s.", "Le pregunto a %1\$s: %2\$s.")
    private val WILL_TELL = listOf("Te aviso en cuanto lo tenga.", "Te lo cuento en cuanto conteste.", "En unos segundos te digo.")
    private val STILL = listOf("Sigue buscando, un segundo.", "Está tardando un poco, sigo esperando.", "Todavía nada, dame un segundo más.")
    private val READY = listOf("Ya lo tengo.", "Ya está.", "Ya ha contestado.")

    /** Pregunta con las claves de Ajustes (SerpApi con su tope mensual, Gemini, Wikipedia). Bloquea. */
    private fun webAnswer(q: String): WebAnswer.Answer? {
        val st = settings()
        val left = st.serpMonthlyCap - st.serpSearchesThisMonth
        return WebAnswer.ask(q, st.assistantAnswerKey ?: st.assistantCloudKey, st.assistantAnswerModel,
            serpKey = st.assistantSerpKey, allowSerp = left > 0, onSerpSearch = { st.addSerpSearch() }, serpBudgetLeft = left)
    }

    /** Tráfico en una carretera según la DGT, leído en cuanto llega. */
    private fun askTraffic(road: String): String {
        val seq = hushSeq
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { com.cockpitf30.nav.TrafficInfo.spokenFor(road) }.getOrNull() }
            logState("tráfico $road (${com.cockpitf30.nav.TrafficInfo.lastError ?: "ok"})")
            sayLater(text ?: "No he podido consultar la DGT ahora mismo.", seq)
        }
        return "Miro la DGT en la $road."
    }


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

    private fun canOpenGoogleAssistant(query: String?): Boolean = googleIntent(query) != null

    /** Abre la app de Google con la pregunta, o el asistente de Google si no hay pregunta. */
    private fun openGoogleAssistant(query: String?): Boolean {
        val intent = googleIntent(query) ?: return false
        launch(app, intent)
        return true
    }

    private fun googleIntent(query: String?): Intent? {
        val pm = app.packageManager
        val candidates = if (query != null) {
            listOf(
                Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query).setPackage("com.google.android.googlequicksearchbox"),
                Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query),
            )
        } else {
            listOf(Intent(Intent.ACTION_VOICE_COMMAND), Intent("android.intent.action.ASSIST"))
        }
        return candidates.firstOrNull { it.resolveActivity(pm) != null }
    }

    // ---------------------------------------------------------------- voz

    /** Estado del motor de voz de la radio, para Diagnóstico. */
    enum class TtsStatus(val text: String) {
        STARTING("arrancando"),
        NO_ENGINE("la radio no tiene motor de voz: instala «Servicios de voz de Google» desde Play Store"),
        NO_SPANISH("el motor de voz no tiene el español: descarga la voz española"),
        READY("listo"),
    }

    private val _tts = MutableStateFlow(TtsStatus.STARTING)
    val ttsStatus: StateFlow<TtsStatus> = _tts.asStateFlow()
    /** Motor de voz en uso (paquete) y último error al hablar, para Diagnóstico. */
    @Volatile var ttsEngine: String? = null; private set
    @Volatile var ttsLastError: String? = null; private set

    /** Paquete de «Servicios de voz de Google» (voces naturales sin conexión, también de hombre). */
    const val GOOGLE_TTS = "com.google.android.tts"

    private fun initTts() {
        // Si no estaba listo (p. ej. se acaba de instalar el motor o la voz española), se vuelve a probar.
        if (tts != null && (ttsReady || _tts.value == TtsStatus.STARTING)) return
        tts?.let { runCatching { it.shutdown() } }
        tts = null
        ttsReady = false
        // Se pregunta al sistema qué motores hay; antes se abría uno solo para que lo dijera.
        val engines = runCatching { app.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0).mapNotNull { it.serviceInfo?.packageName } }.getOrNull().orEmpty()
        // Sin ningún motor, TextToSpeech no llama nunca al init o falla: se avisa en Diagnóstico.
        _tts.value = if (engines.isEmpty()) TtsStatus.NO_ENGINE else TtsStatus.STARTING
        if (engines.isEmpty()) Log.w(TAG, "No hay motor de voz")
        // Si está el de Google, ese (voces naturales); si no, el que tenga la radio por defecto.
        val engine = engines.firstOrNull { it == GOOGLE_TTS }
        val listener = TextToSpeech.OnInitListener { status ->
            val t = tts ?: return@OnInitListener
            ttsEngine = runCatching { t.defaultEngine }.getOrNull()
            if (status != TextToSpeech.SUCCESS) {
                _tts.value = TtsStatus.NO_ENGINE
                return@OnInitListener
            }
            if (engine != null) ttsEngine = engine
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    ttsLastError = null
                    gapSince = if (utteranceId?.startsWith("$replyId#gap") == true) System.currentTimeMillis() else 0L
                    if (chunkIndex(utteranceId) == 0) markSpeechStarted()
                    chunkIndex(utteranceId)?.let { i -> speechOffsets.getOrNull(i)?.let { spokenPos = maxOf(spokenPos, it); showFrom(utteranceId, it) } }
                }
                // Palabra que está diciendo: para saber dónde seguir tras «pausa» y no confundir su voz con una orden.
                override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                    if (utteranceId?.startsWith(ROBOT_ID) != true) SpeechPulse.word()
                    chunkIndex(utteranceId)?.let { i -> spokenPos = (speechOffsets.getOrNull(i) ?: 0) + start }
                }
                // El audio que va a sonar (copia del que sale por el altavoz): referencia del eco para poder
                // cortarla hablando encima ([EchoRef]). Solo de los trozos de la frase en curso.
                override fun onBeginSynthesis(utteranceId: String?, sampleRateInHz: Int, audioFormat: Int, channelCount: Int) {
                    if (utteranceId == null || chunkIndex(utteranceId) == null) return
                    synthRate[utteranceId] = if (audioFormat == AudioFormat.ENCODING_PCM_16BIT) sampleRateInHz * channelCount.coerceAtLeast(1) else 0
                }
                override fun onAudioAvailable(utteranceId: String?, audio: ByteArray?) {
                    val id = utteranceId ?: return
                    val rate = synthRate[id] ?: return
                    if (rate > 0 && audio != null && chunkIndex(id) != null) echoRef.refBytes(audio, rate, System.currentTimeMillis())
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    ttsLastError = "error $errorCode al hablar"
                    // La voz con Internet ha fallado (red lenta o caída): 10 min con la del coche.
                    if (errorCode == TextToSpeech.ERROR_NETWORK || errorCode == TextToSpeech.ERROR_NETWORK_TIMEOUT ||
                        voices.current?.isNetworkConnectionRequired == true) {
                        netVoiceOffUntil = System.currentTimeMillis() + 10 * 60_000L
                        val i = chunkIndex(utteranceId)
                        // Los trozos que iban detrás también fallan: ya se están diciendo con la otra voz.
                        if (i != null && netRetryId == replyId) return
                        if (i != null) {
                            // Antes la frase que fallaba se perdía entera: se dice con la voz del coche.
                            val rid = replyId
                            netRetryId = rid
                            scope.launch {
                                applyVoice()
                                val t2 = tts
                                if (replyId == rid && t2 != null && i < plainChunks.size) speakPlain(t2, plainChunks, i, if (replyPlain) null else voiceNotice())
                            }
                            return
                        }
                        scope.launch { applyVoice() }
                    }
                    @Suppress("DEPRECATION") onError(utteranceId)
                }
                override fun onDone(utteranceId: String?) {
                    when {
                        utteranceId?.startsWith(ROBOT_ID) == true -> robotReady[utteranceId] = true
                        utteranceId?.startsWith("prep-") == true -> prepared = utteranceId
                        // Solo cuenta el aviso del último trozo de la frase en curso: el de una anterior
                        // (cortada por la nueva) o el de un trozo intermedio daba por terminada la frase a medias.
                        utteranceId != null && utteranceId == lastChunkId -> scope.launch { if (utteranceId == lastChunkId) finishSoon("aviso del motor") }
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (utteranceId?.startsWith(ROBOT_ID) == true) { robotReady[utteranceId] = false; return }
                    scope.launch {
                        // Un trozo que falla no corta los siguientes (ya están en cola); solo el último termina.
                        if (utteranceId != null && utteranceId == lastChunkId) doneSpeaking("error del motor de voz")
                    }
                }
            })
            // Idioma y voces, fuera del hilo de la pantalla: en la radio la dejaba parada de 2 a 4 s al arrancar (1.0.140).
            scope.launch {
                val ok = withContext(voiceThread) {
                    val r = runCatching { t.setLanguage(Locale("es", "ES")) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                    applyVoiceNow(t, settings().assistantVoiceName, reload = true)
                    r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
                }
                if (tts !== t) return@launch
                ttsReady = ok
                _tts.value = if (ok) TtsStatus.READY else TtsStatus.NO_SPANISH
            }
        }
        tts = if (engine != null) TextToSpeech(app, listener, engine) else TextToSpeech(app, listener)
    }

    private fun isInstalled(pkg: String) = runCatching { app.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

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

    private const val ROBOT_ID = "robot-"
    /** Espera máxima a que arranque el motor de voz antes de decir un aviso. */
    private const val TTS_WAIT_MS = 6_000L
    private const val REPLY_ID = "reply-"
    private var replySeq = 0
    /** Id de la frase que se está diciendo: los avisos de otras se ignoran. */
    @Volatile private var replyId = REPLY_ID + 0
    private var robotSeq = 0
    /** Síntesis a archivo de la voz TARS: true = lista, false = falló (por id). */
    private val robotReady = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private var robotJob: Job? = null
    /** Dónde empieza cada trozo de la frase en curso (letra) y el id del último trozo. */
    @Volatile private var speechOffsets: List<Int> = emptyList()
    @Volatile private var lastChunkId: String? = null
    private var speechStartedAt = 0L
    /** Desde cuándo suena de verdad; 0 si aún no. */
    private var voicedAt = 0L
    private var speechEstimateMs = 0L
    /** Cómo acabó la última frase (Diagnóstico): para ver si se corta y por qué. */
    @Volatile var lastSpeechEnd: String? = null; private set

    private fun chunkIndex(id: String?): Int? {
        val p = "$replyId#"
        return if (id != null && id.startsWith(p)) id.substring(p.length).toIntOrNull() else null
    }
    private var player: AudioTrack? = null
    /** Desde cuándo está en la pausa entre dos frases (0 = hablando o callada). */
    @Volatile private var gapSince = 0L
    /** Ruido de fondo del micro con ella callada (media lenta), para oír voz en las pausas. */
    @Volatile private var ambient = 0.02f
    @Volatile private var robotBroken = false

    /**
     * Las voces en español del motor y la que está puesta, apuntadas aquí.
     *
     * Preguntárselo a Android (`tts.voice`, `tts.voices`) parece gratis y no lo es: cada vez el motor manda la lista entera, con
     * cientos de voces en todos los idiomas. Hasta la 1.0.139 se pedía varias veces por frase y en el hilo de la pantalla: el
     * informe del 29-dic daba tirones en la mitad de los fotogramas al hablar y casi ninguno callada.
     */
    private class VoiceList(val spanish: List<android.speech.tts.Voice> = emptyList(), val default: android.speech.tts.Voice? = null, val current: android.speech.tts.Voice? = null)
    @Volatile private var voices = VoiceList()
    /** Un solo hilo para hablar con el motor de voces: las peticiones van en orden y la pantalla no espera. */
    private val voiceThread = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "voces").apply { isDaemon = true } }.asCoroutineDispatcher()

    /** Voces en español del motor de la radio (para elegir en Ajustes). */
    fun spanishVoices(): List<String> = voices.spanish
        .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.locale.country != "ES" }, { it.name })).map { it.name }

    /** Voz actual del motor. */
    fun currentVoice(): String? = voices.current?.name

    /** Elegir voz (null = automática) y aplicar tono y velocidad según el estilo. Con la lista ya apuntada es inmediato. */
    fun applyVoice(name: String? = settings().assistantVoiceName) {
        val t = tts ?: return
        if (voices.spanish.isEmpty()) scope.launch(voiceThread) { applyVoiceNow(t, name) } else applyVoiceNow(t, name)
    }

    /** [reload]: volver a pedir la lista (se acaba de arrancar el motor o se está eligiendo voz); fuera del hilo de la pantalla. */
    private fun applyVoiceNow(t: TextToSpeech, name: String?, reload: Boolean = false) = synchronized(voiceThread) {
        runCatching {
            val robot = settings().assistantRobotVoice
            if (reload || voices.spanish.isEmpty()) voices = VoiceList(
                t.voices.orEmpty().filter { it.locale.language == "es" && !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) },
                runCatching { t.defaultVoice }.getOrNull(),
            )
            val known = voices
            val voices = known.spanish
            // Sin elegir: una voz masculina local si el motor la marca así (TARS es grave), si no la de siempre.
            val chosen = voices.firstOrNull { it.name == name } ?: if (robot) maleVoice(voices) else null
            // Con Internet (y sin voz de robot, que pasa por archivo), la versión de red: más natural y
            // con entonación de pregunta. Sin cobertura, la local. La elegida a mano «de red» se respeta.
            val online = !robot && settings().assistantNetVoice && online() && System.currentTimeMillis() > netVoiceOffUntil
            voiceOnline = online
            val base = chosen ?: known.default?.takeIf { it.locale.language == "es" }
            val pick = if (online) networkTwin(voices, base) ?: chosen
                else if (chosen?.isNetworkConnectionRequired == true && !online()) voices.firstOrNull { !it.isNetworkConnectionRequired && it.name.substringBeforeLast('-') == chosen.name.substringBeforeLast('-') } ?: chosen
                else chosen
            // Si ya es la puesta, nada: cambiarla también le cuesta al motor repasar la lista entera.
            if (known.current == null || pick?.name != known.current.name) {
                if (pick != null) t.voice = pick else t.setLanguage(Locale("es", "ES"))
                this.voices = VoiceList(known.spanish, known.default, pick ?: runCatching { t.voice }.getOrNull())
            }
            val st = settings().assistantRobotStrength
            // Encima del estilo, los ajustes de velocidad y tono del conductor.
            t.setPitch((if (robot) st.pitch else 1f) * settings().assistantPitch / 100f)
            t.setSpeechRate((if (robot) st.rate else 1f) * settings().assistantSpeechRate / 100f)
        }.onFailure { Log.w(TAG, "Voz", it) }
        Unit
    }

    /**
     * Una voz de hombre en español si el motor la marca así («male» en el nombre o las
     * características) o, en el motor de Google, las que suelen ser masculinas (es-ES «eed»/«eef»,
     * es-US «esd»). Si no, null (la voz por defecto). Se prefieren las que no necesitan Internet.
     */
    private fun maleVoice(voices: List<android.speech.tts.Voice>): android.speech.tts.Voice? {
        val male = Regex("(^|[^e])male")
        val local = voices.sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.locale.country != "ES" }))
        return local.firstOrNull { v -> male.containsMatchIn(v.name.lowercase()) || v.features.orEmpty().any { male.containsMatchIn(it.lowercase()) } }
            ?: listOf("es-es-x-eed", "es-es-x-eef", "es-us-x-esd").firstNotNullOfOrNull { id -> local.firstOrNull { it.name.lowercase().startsWith(id) } }
    }

    /** Diagnóstico: pasar a la siguiente voz en español y probarla. Devuelve su nombre. */
    fun nextVoice(context: Context): String? {
        app = context.applicationContext
        val list = spanishVoices()
        if (list.isEmpty()) return null
        val i = list.indexOf(currentVoice())
        val next = list[(i + 1) % list.size]
        settings().assistantVoiceName = next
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
    private fun unknownKey(text: String): String {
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
        afterVoice { say(when {
            voices.current?.isNetworkConnectionRequired == true -> "Esta es la voz con Internet. ¿Te llevo a casa? ¿Pongo la radio?"
            !settings().assistantNetVoice -> "Voz del coche, sin Internet. ¿Te llevo a casa?"
            settings().assistantRobotVoice -> "Con la voz de robot uso la voz del coche. ¿Te llevo a casa?"
            !online() -> "Ahora no hay Internet: uso la voz del coche. ¿Te llevo a casa?"
            else -> "Este motor de voz no tiene voz con Internet en español. ¿Te llevo a casa?"
        }) }
    }

    /** Ajustes: aplica la voz recién elegida y, cuando ya está puesta, [then]. */
    private fun afterVoice(then: () -> Unit) {
        scope.launch {
            withContext(voiceThread) { tts?.let { applyVoiceNow(it, settings().assistantVoiceName, reload = true) } }
            then()
        }
    }

    @Volatile private var cloudReply: String? = null
    @Volatile private var cloudOffUntil = 0L

    /** 1.0.115: avisa cuando se pierde la voz de Google y cuando vuelve. */
    private val voiceWatch = VoiceWatch()
    @Volatile private var replyPlain = false
    @Volatile private var plainChunks: List<String> = emptyList()
    /** Frase que ya se ha vuelto a decir con la voz del coche tras fallar la de red. */
    @Volatile private var netRetryId: String? = null

    private fun wantsCloud() = settings().assistantCloudVoice && settings().assistantCloudKey != null
    private fun netSpeaking() = voices.current?.isNetworkConnectionRequired == true && online()

    private fun voiceNotice(): String? {
        val st = settings()
        if (!st.assistantSpeaks) return null
        val cloud = wantsCloud()
        return voiceWatch.notice(
            wanted = cloud || (st.assistantNetVoice && !st.assistantRobotVoice),
            good = if (cloud) useCloud() else netSpeaking(),
            capped = cloud && st.cloudCharsThisMonth >= st.cloudMonthlyCap,
            now = System.currentTimeMillis(),
            pick = { Personality.recent.choose(it) ?: it.first() },
        )?.also { logState("voz: «${it.take(50)}»") }
    }

    private var probeJob: Job? = null

    /** Prueba la voz en la nube por detrás, sin sonar, para volver a ella en cuanto responda (antes, 5 min fijos). */
    private fun probeCloud() {
        if (probeJob?.isActive == true) return
        probeJob = scope.launch {
            var wait = 20_000L
            while (isActive) {
                delay(wait)
                wait = (wait * 2).coerceAtMost(5 * 60_000L)
                val st = settings()
                val key = st.assistantCloudKey
                if (!st.assistantCloudVoice || key == null || st.cloudCharsThisMonth >= st.cloudMonthlyCap) return@launch
                cloudOffUntil = maxOf(cloudOffUntil, System.currentTimeMillis() + wait + 15_000L)
                if (!online()) continue
                val f = java.io.File(app.cacheDir, "cloudprobe.wav")
                val ok = withContext(Dispatchers.IO) { CloudTts.synthesize(key, "Hola.", st.assistantCloudVoiceName, 1f, f).also { f.delete() } }
                if (ok) { st.addCloudChars(5); cloudOffUntil = 0L; logState("voz en la nube recuperada"); return@launch }
            }
        }
    }

    /** ¿Esta frase con la voz en la nube? Con clave, datos y sin fallo reciente. */
    private fun useCloud(): Boolean = settings().assistantCloudVoice && settings().assistantCloudKey != null &&
        System.currentTimeMillis() > cloudOffUntil && settings().cloudCharsThisMonth < settings().cloudMonthlyCap && online()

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

    /** ¿Hay Internet de verdad (red validada)? */
    private fun online(): Boolean = runCatching {
        val cm = app?.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    /** Hasta cuándo no se prueba la voz con Internet (tras fallar por red). */
    @Volatile private var netVoiceOffUntil = 0L
    /** Con qué estado de red se eligió la voz (para cambiarla si llega o se va la cobertura). */
    @Volatile private var voiceOnline: Boolean? = null

    /** Antes de hablar: si ha cambiado la cobertura, voz con o sin Internet. */
    private fun refreshNetVoice() {
        if (!settings().assistantNetVoice || settings().assistantRobotVoice) return
        val now = online() && System.currentTimeMillis() > netVoiceOffUntil
        if (now != voiceOnline) applyVoice()
    }

    /**
     * La variante con Internet de [base] en el motor de Google («es-es-x-eea-local» → «…-network»),
     * o, si no tiene, una de red del mismo país. Null si el motor no tiene voces de red en español.
     */
    private fun networkTwin(all: List<android.speech.tts.Voice>, base: android.speech.tts.Voice?): android.speech.tts.Voice? {
        val net = all.filter { it.isNetworkConnectionRequired && it.locale.language == "es" }
        if (net.isEmpty()) return null
        if (base?.isNetworkConnectionRequired == true) return base
        val twin = base?.name?.lowercase()?.substringBeforeLast('-')
        // Solo la misma voz en versión de red: otra distinta cambiaba la voz elegida (p. ej. la masculina).
        return net.firstOrNull { twin != null && it.name.lowercase().substringBeforeLast('-') == twin }
    }

    /** Diagnóstico: probar la voz con una frase. */
    fun testVoice(context: Context) {
        app = context.applicationContext
        initTts()
        afterVoice {
            say(
                Personality.spice(
                    "Hola. Soy Athoox, el asistente del coche. Humor al ${humor()} por ciento.", humor(), null,
                    "Todo listo para el despegue.", "Prometo no abrir ninguna escotilla.",
                ),
            )
        }
    }

    /**
     * Lo que hay que hacer cuando termine de hablar: abrir Maps, la música, llamar… Si se abriera
     * antes, Maps se pone delante y corta la frase (la app pasa a segundo plano).
     */
    private var afterSpeech: (() -> Unit)? = null

    private fun afterSpeaking(action: () -> Unit) { afterSpeech = action }

    private fun runAfterSpeech() {
        val a = afterSpeech ?: return
        afterSpeech = null
        runCatching { a() }.onFailure { Log.w(TAG, "Tras hablar", it) }
    }

    /**
     * Sube cada vez que el conductor manda callar («cancela», tocar la tarjeta…): lo que estaba
     * pendiente de decirse después (la explicación turística que aún se descargaba, el resto de una
     * frase cortada por un radar) se descarta en vez de empezar a sonar al momento.
     */
    @Volatile private var hushSeq = 0

    private fun hush(why: String) { hushSeq++; chatInFlight = null; _state.update { it.copy(thinking = false) }; logState("callado: $why") }

    /** Lo último que dijo (para no tomar su eco por una orden). */
    private var lastSaid = ""

    /** Lo que dice por su cuenta (avisos, copiloto): sin tu última frase encima en la burbuja, que ya no viene a cuento. */
    private fun ownSay(phrase: String, listenAfter: Long = 0L, plain: Boolean = false) {
        _state.update { it.copy(heard = null) }
        say(phrase, listenAfter, plain)
    }

    /** [plain]: sin el aviso de que ha cambiado la voz (radares, el «mmm» mientras piensa). */
    private fun say(phrase: String, listenAfter: Long = 0L, plain: Boolean = false) {
        // Por aquí pasa todo lo que dice: en silencio total no sale nada, lo pida quien lo pida.
        if (Silence.total.value) { logState("en silencio total, no digo «${phrase.take(30)}»"); runAfterSpeech(); return }
        replyPlain = plain || Quiz.playing
        refreshNetVoice()
        val text = (if (replyPlain) null else voiceNotice())?.let { "$it $phrase" } ?: phrase
        noteCut("otra frase: «${text.take(40)}»")
        // Al hablar se acaba cualquier escucha. Antes, si la explicación llegaba durante la escucha
        // seguida (p. ej. «información turística» tras «un momento»), el reconocedor de Google seguía
        // abierto mientras hablaba: se oía a sí misma, o se acababa el tiempo, y cortaba la frase.
        listenUntil = 0
        followUp = false
        if (google != null) { stopGoogle(); backToVosk() }
        lastSaid = text
        listenAfterReply = listenAfter
        spokenPos = 0
        replyId = REPLY_ID + (++replySeq)
        _state.update { it.copy(phase = AssistantPhase.ANSWERING, reply = text, replyAt = System.currentTimeMillis(), engine = null, paused = false, speaking = true, replyUntil = 0, thinking = false, readFrom = 0, readTo = 0, voiced = false) }
        SpeechPulse.speaking(true)
        unmuteJob?.cancel()
        stopSpeaking(newSpeech = true)
        echoRef.newSpeech()
        synthRate.clear()
        // Por frases: empieza a sonar antes (no espera a preparar todo el texto, que con poca
        // conexión o la voz TARS tardaba) y una explicación larga no depende de una sola síntesis.
        val written = SpeechChunks.split(text)
        speechOffsets = SpeechChunks.offsets(text, written)
        // «Athoox» se escribe así pero se dice «Átox» (la voz española leería «Ato-ox»).
        val chunks = written.map { it.replace("Athoox", "Átox") }
        lastChunkId = "$replyId#${chunks.size - 1}"
        speechStartedAt = System.currentTimeMillis()
        voicedAt = 0L
        speechEstimateMs = text.length * 75L
        val t = tts
        if (t != null && ttsReady && settings().assistantSpeaks && chunks.isNotEmpty()) {
            // No escuchar mientras habla la radio: se oiría a sí misma.
            muted = true
            plainChunks = chunks
            val filter = settings().assistantRobotVoice && settings().assistantRobotStrength.filter
            if (useCloud() && startRobot(t, chunks, cloud = true)) {
                // Voz en la nube: por el mismo camino de audio que la TARS (con su filtro si toca).
            } else if (filter && !robotBroken && startRobot(t, chunks)) {
                // El final lo marca la reproducción ([playRobotChunks]).
            } else {
                speakPlain(t, chunks, 0)
            }
        } else {
            if (settings().assistantSpeaks) {
                ttsLastError = "no habla: motor de voz ${_tts.value.text}"
                initTts() // por si ya se ha instalado
            }
            _state.update { it.copy(voiced = true) }
            unmuteJob = scope.launch { delay(1_200); doneSpeaking("sin voz") }
        }
    }

    /** Volumen propio del asistente (Ajustes), 0..1 para el motor de voz. */
    private fun volumeFraction(): Float = (settings().assistantVolume / 100f).coerceIn(0.05f, 1f)

    private fun volumeParams(): Bundle = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volumeFraction()) }

    /** Voz TARS por encima de 100 %: se amplifica la señal (recortando picos). */
    private fun gained(samples: ShortArray): ShortArray {
        val g = settings().assistantVolume / 100f
        if (g <= 1.01f) return samples
        return ShortArray(samples.size) { i -> (samples[i] * g).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort() }
    }

    /** Dice con la voz normal los trozos desde [from] (en cola, uno tras otro). */
    private fun speakPlain(t: TextToSpeech, chunks: List<String>, from: Int, lead: String? = null) {
        if (!wantsCloud() && netSpeaking()) voiceWatch.goodSpoken()
        if (lead != null) t.speak(lead, TextToSpeech.QUEUE_FLUSH, volumeParams(), "$replyId#aviso")
        val gaps = chunks.drop(from).sumOf { it.length } >= LONG_REPLY_CHARS
        for (i in from until chunks.size) {
            t.speak(chunks[i], if (i == from && lead == null) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, volumeParams(), "$replyId#$i")
            if (gaps && i < chunks.lastIndex) t.playSilentUtterance(GAP_MS.toLong(), TextToSpeech.QUEUE_ADD, "$replyId#gap$i")
        }
        // El aviso real es onDone del último trozo; esto es solo por si el motor no lo manda.
        val left = chunks.drop(from).sumOf { it.length } + (lead?.length ?: 0)
        unmuteJob?.cancel()
        unmuteJob = finishWhenSilent(4_000L + left * 140L, "tiempo estimado")
    }

    /** Pide al motor cada trozo en un WAV (en cola) y arranca la reproducción con efecto TARS. */
    private fun startRobot(t: TextToSpeech, chunks: List<String>, cloud: Boolean = false): Boolean {
        robotReady.clear()
        robotPreloaded.clear()
        val ids = chunks.map { ROBOT_ID + (++robotSeq) }
        cloudReply = if (cloud) replyId else null
        if (cloud) {
            val key = settings().assistantCloudKey ?: return false
            val voice = settings().assistantCloudVoiceName
            val st = settings().assistantRobotStrength
            val rate = (if (settings().assistantRobotVoice) st.rate else 1f) * settings().assistantSpeechRate / 100f
            for (i in chunks.indices) {
                synchronized(robotCache) { robotCache[robotKey(chunks[i])] }?.let { robotPreloaded[ids[i]] = it; robotReady[ids[i]] = true }
            }
            // En orden, uno tras otro: el primero (frase corta) llega antes y empieza a sonar.
            scope.launch(Dispatchers.IO) {
                for (i in chunks.indices) {
                    if (robotReady[ids[i]] == true) continue
                    val t0 = System.currentTimeMillis()
                    var ok = CloudTts.synthesize(key, chunks[i], voice, rate, robotFile(ids[i]))
                    // Un fallo rápido (microcorte) se reintenta una vez antes de cambiar de voz.
                    if (!ok && System.currentTimeMillis() - t0 < 2_500 && online()) { delay(250); ok = CloudTts.synthesize(key, chunks[i], voice, rate, robotFile(ids[i])) }
                    if (ok) settings().addCloudChars(chunks[i].length)
                    robotReady[ids[i]] = ok
                }
            }
            val rid = replyId
            robotJob = scope.launch { playRobotChunks(rid, ids, chunks) }
            return true
        }
        for (i in chunks.indices) {
            // Frases cortas ya dichas antes («Rendimiento», «Radares en ruta»): sin volver a sintetizar.
            val cached = synchronized(robotCache) { robotCache[robotKey(chunks[i])] }
            if (cached != null) { robotPreloaded[ids[i]] = cached; robotReady[ids[i]] = true; continue }
            val r = runCatching { t.synthesizeToFile(chunks[i], Bundle(), robotFile(ids[i]), ids[i]) }.getOrDefault(TextToSpeech.ERROR)
            if (r != TextToSpeech.SUCCESS) {
                if (i == 0) { robotReady.clear(); return false }
                robotReady[ids[i]] = false
            }
        }
        val rid = replyId
        robotJob = scope.launch { playRobotChunks(rid, ids, chunks) }
        return true
    }

    /**
     * Reproduce los trozos TARS según van estando listos, en un solo AudioTrack en modo stream (antes
     * todo el texto iba a un búfer estático, que en algunas radios/tablets no admite tanto audio).
     */
    private suspend fun playRobotChunks(rid: String, ids: List<String>, chunks: List<String>) {
        var track: AudioTrack? = null
        var rate = 0
        var written = 0L
        try {
            for (i in ids.indices) {
                var w = 0L
                while (robotReady[ids[i]] == null && w < 30_000L) { delay(50); w += 50 }
                if (replyId != rid) return
                val file = robotFile(ids[i])
                val key: String? = robotKey(chunks[i])
                val pcm = robotPreloaded.remove(ids[i]) ?: if (robotReady[ids[i]] == true) withContext(Dispatchers.Default) {
                    val st = settings().assistantRobotStrength
                    val filter = settings().assistantRobotVoice && st.filter
                    RobotVoice.readWav(file)?.let { if (filter) RobotVoice.process(it, st) else it }
                }?.also { p -> if (key != null && chunks[i].length <= ROBOT_CACHE_CHARS && p.samples.isNotEmpty()) synchronized(robotCache) { robotCache[key] = p } } else null
                file.delete()
                if (replyId != rid) return
                if (pcm == null || pcm.samples.isEmpty()) {
                    // La voz TARS no sale: lo que falta, con la voz normal (y no se reintenta hasta reiniciar).
                    if (cloudReply == rid) {
                        // La nube no responde (sin datos, clave…): 5 min con la voz de la radio.
                        Log.w(TAG, "Voz en la nube: ${CloudTts.lastError}")
                        cloudOffUntil = System.currentTimeMillis() + 5 * 60_000L
                        logState("voz en la nube caída (${CloudTts.lastError ?: "?"}): sigo con la de la radio")
                        probeCloud()
                    } else {
                        Log.w(TAG, "Voz robot no disponible en el trozo $i; voz normal")
                        robotBroken = true
                    }
                    track?.let { tr -> waitPlayed(tr, written) }
                    if (replyId != rid) return
                    stopPlayer()
                    val lead = if (replyPlain) null else voiceNotice()
                    tts?.let { speakPlain(it, chunks, i, lead) } ?: doneSpeaking("sin voz TARS")
                    return
                }
                if (track == null || pcm.rate != rate) {
                    track?.let { tr -> waitPlayed(tr, written) }
                    stopPlayer()
                    rate = pcm.rate
                    written = 0
                    val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    track = runCatching {
                        AudioTrack.Builder()
                            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setBufferSizeInBytes(maxOf(minBuf, rate)) // ~0,5 s
                            .setTransferMode(AudioTrack.MODE_STREAM)
                            .build().also { it.setVolume(volumeFraction()); it.play() }
                    }.onFailure { Log.w(TAG, "AudioTrack", it) }.getOrNull()
                    if (track == null) {
                        robotBroken = true
                        tts?.let { speakPlain(it, chunks, i) } ?: doneSpeaking("sin AudioTrack")
                        return
                    }
                    player = track
                    SpeechPulse.robotTrack(track, rate)
                }
                if (i == 0) markSpeechStarted()
                if (cloudReply == rid) voiceWatch.goodSpoken()
                // Mientras suena este trozo, todo él cuenta como «ya dicho» (para no tomar su eco por una orden).
                spokenPos = speechOffsets.getOrNull(i + 1) ?: (_state.value.reply?.length ?: 0)
                val tr = track
                if (replyId == rid) {
                    // Aún suena lo que queda en la pista del trozo anterior: este empieza después.
                    val queued = runCatching { written - (tr.playbackHeadPosition.toLong() and 0xffffffffL) }.getOrDefault(0L).coerceAtLeast(0L)
                    readChunk(i, System.currentTimeMillis() + queued * 1000 / rate, pcm.samples.size * 1000L / rate)
                }
                val hz = rate
                val n = withContext(Dispatchers.IO) {
                    val out = gained(pcm.samples)
                    // Lo que va a sonar, antes de escribirlo (write espera a que haya hueco en la pista). También para el
                    // brillo del cristal: hasta la 1.0.139 se le daba después y solo seguía a la voz en el último medio segundo.
                    echoRef.ref(out, out.size, hz, System.currentTimeMillis())
                    SpeechPulse.robotSamples(out)
                    runCatching { tr.write(out, 0, out.size) }.getOrDefault(-1)
                }
                if (n < 0 || replyId != rid) return
                written += n
                if (i < ids.lastIndex && (_state.value.reply?.length ?: 0) >= LONG_REPLY_CHARS) {
                    // Pausa entre frases (ver GAP_MS): silencio en la pista y se marca cuando empieza a sonar.
                    val gap = ShortArray(rate * GAP_MS / 1000)
                    val g = withContext(Dispatchers.IO) { SpeechPulse.robotSamples(gap); runCatching { tr.write(gap, 0, gap.size) }.getOrDefault(-1) }
                    if (g < 0 || replyId != rid) return
                    val gapStartFrame = written
                    written += g
                    scope.launch {
                        var w = 0L
                        while (w < 20_000 && replyId == rid && player === tr &&
                            runCatching { (tr.playbackHeadPosition.toLong() and 0xffffffffL) < gapStartFrame }.getOrDefault(false)) { delay(50); w += 50 }
                        if (replyId == rid) { gapSince = System.currentTimeMillis(); delay(GAP_MS.toLong()); gapSince = 0L }
                    }
                }
            }
            track?.let { waitPlayed(it, written) }
            if (replyId != rid) return
            stopPlayer()
            doneSpeaking("voz TARS terminada")
        } finally {
            ids.forEach { robotFile(it).delete() }
        }
    }

    /**
     * Espera a que el AudioTrack haya sonado [frames] muestras (o se pare). La pista no empieza hasta tener su búfer lleno
     * (~0,5 s): una frase más corta («Mmm…») no sonaba nunca y se quedaba en pantalla un minuto. Se rellena con silencio.
     */
    private suspend fun waitPlayed(track: AudioTrack, frames: Long) {
        val pad = SpeechChunks.padFrames(frames, runCatching { track.bufferSizeInFrames }.getOrDefault(0))
        if (pad > 0) withContext(Dispatchers.IO) { runCatching { track.write(ShortArray(pad), 0, pad) } }
        var w = 0L
        var head = -1L
        var movedAt = 0L
        while (w < 60_000L && player === track && runCatching { track.playState == AudioTrack.PLAYSTATE_PLAYING }.getOrDefault(false)) {
            val h = runCatching { track.playbackHeadPosition.toLong() and 0xffffffffL }.getOrDefault(frames)
            if (h >= frames) break
            if (h != head) { head = h; movedAt = w }
            // Por si la pista se queda parada por otra cosa: no se espera a un audio que no avanza.
            if (w - movedAt >= TRACK_STUCK_MS) { logState("la voz no avanza ($h de $frames muestras): la doy por dicha"); break }
            delay(40); w += 40
        }
        // Lo que aún está en el altavoz (la cabeza de lectura va por delante de lo que se oye).
        delay(TAIL_MS)
    }

    /**
     * Plan B por si el motor de voz no avisa al terminar (onDone): pasado el tiempo estimado, solo da
     * por terminada la frase cuando el motor ya no está hablando. Antes se cortaba a la hora
     * estimada aunque siguiera hablando (en una tablet, con avisos largos o voz más lenta): se
     * quitaba el texto, subía la radio y se pisaban los audios.
     */
    private fun finishWhenSilent(estimateMs: Long, why: String) = scope.launch {
        delay(estimateMs)
        var waited = 0L
        while (waited < 120_000L && (runCatching { tts?.isSpeaking == true }.getOrDefault(false) ||
                player?.playState == AudioTrack.PLAYSTATE_PLAYING)) {
            delay(50)
            waited += 50
        }
        doneSpeaking(why)
    }

    /**
     * El motor dice que ha terminado. Algunos motores lo avisan al acabar de generar el audio, no al
     * acabar de sonar: si aún suena, se espera a que calle.
     */
    private fun finishSoon(why: String) {
        unmuteJob?.cancel()
        // Margen: algunos motores (tablets Xiaomi) avisan y dejan de decir «hablando» con el final
        // aún en el altavoz; se volvía a escuchar antes de tiempo y se oía a sí misma.
        // Si se sabe lo que suena y con qué retraso vuelve, se espera justo a que acabe (antes 0,5 s fijos).
        val end = echoRef.refEndMs
        // 1.0.86: el motor de Android avisa onDone cuando el audio YA ha sonado (espera a la pista): la
        // cola es solo la latencia del altavoz. Antes 0,5 s fijos + sondeo cada 0,3 s = hasta 0,8 s de
        // silencio antes del pitido en cada turno.
        val margin = if (echoRef.ready && end > 0) (end + echoRef.lag * EchoRef.FRAME_MS + 80 - System.currentTimeMillis()).coerceIn(60L, 800L) else TAIL_MS
        unmuteJob = finishWhenSilent(margin, why)
    }

    /** Voz TARS ya procesada de frases cortas (las confirmaciones de pantalla se repiten mucho). */
    private val robotCache = object : LinkedHashMap<String, Pcm>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pcm>?) = size > 48
    }
    private val robotPreloaded = java.util.concurrent.ConcurrentHashMap<String, Pcm>()
    private const val ROBOT_CACHE_CHARS = 40
    private fun robotKey(chunk: String) = "${if (useCloud()) "cloud:" + settings().assistantCloudVoiceName else "local"}|${settings().assistantSpeechRate}|${settings().assistantPitch}|${settings().assistantRobotVoice && settings().assistantRobotStrength.filter}|${settings().assistantRobotStrength}|${currentVoice()}|$chunk"

    private fun robotFile(id: String) = java.io.File(app.cacheDir, "$id.wav")

    /** ¿Sigue sonando su voz? (motor de voz o el audio de la voz TARS) */
    private fun stillTalking(): Boolean =
        runCatching { tts?.isSpeaking == true }.getOrDefault(false) || runCatching { player?.playState == AudioTrack.PLAYSTATE_PLAYING }.getOrDefault(false) || robotJob?.isActive == true

    private fun stopPlayer() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
    }

    private fun stopSpeaking(newSpeech: Boolean = false) {
        if (!newSpeech) _state.update { it.copy(speaking = false) }
        tts?.stop()
        robotJob?.cancel()
        robotJob = null
        robotReady.clear()
        stopPlayer()
    }

    /**
     * Mientras habla se le puede interrumpir:
     * - «Hola Athos»: corta y escucha una orden nueva.
     * - «para», «cancela», «silencio», «basta»…: corta y se calla.
     * - «pausa»: corta y espera a «sigue» / «continúa» para retomar donde iba.
     * - «espera», «un momento», «a ver»…: corta y escucha sin perder el hilo («sigue» también retoma).
     */
    private fun onBargeIn(text: String) {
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
        if (action == VoiceCommands.Barge.STOP) { cutText = rest.takeIf { !replyPlain }; cutAt = now }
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

    /** Baja su voz un momento ([on]) o la devuelve a su sitio. false si no se puede (voz del motor de Android). */
    private fun duckVoice(on: Boolean): Boolean {
        val p = player ?: return false
        return runCatching { p.setVolume(volumeFraction() * if (on) CHECK_VOLUME else 1f) == AudioTrack.SUCCESS }.getOrDefault(false)
    }
    /** Cuánto se baja, cuánto rato escucha así y cuánto espera para volver a sospechar. */
    private const val CHECK_VOLUME = 0.15f
    /** Lo segura que ha de estar la lista cerrada para callarlo del todo mientras habla. */
    private const val HUSH_OVER_CONF = 0.75
    private const val CHECK_MS = 1_800L
    private const val CHECK_REST_MS = 4_000L

    /** Has hablado encima y se han entendido palabras tuyas ([said]): se calla y escucha el resto. */
    private fun onVoiceOver(said: String) {
        if (_state.value.phase != AssistantPhase.ANSWERING || !muted) return
        val rest = remainingText(_state.value.reply.orEmpty(), spokenPos)
        logState("eres tú («${said.take(40)}»): me callo y escucho")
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
    private fun followMs() = settings().assistantFollowSeconds * 1_000L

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
    private fun saysOwnName(): Boolean {
        val r = VoiceCommands.normalize(_state.value.reply.orEmpty())
        return VoiceCommands.afterWakeWord(r) != null || Regex("\\b(athoox|athos|atox|hola)\\b").containsMatchIn(r)
    }

    /** ¿Está diciendo [word] justo ahora? Mira el trozo de la respuesta alrededor de la palabra en curso. */
    private fun saysItNow(word: String): Boolean {
        val w = VoiceCommands.normalize(word)
        val window = recentReply()
        if (" ${VoiceCommands.normalize(window)} ".contains(" $w ")) return true
        // «Canceló», «vasta», «detenta»…: si en lo que dice sale algo que suena a la misma orden, es su eco.
        return w in VoiceCommands.stopKinds(window)
    }

    /** Lo que acaba de decir y lo que está a punto de decir. */
    private fun recentReply(): String {
        val reply = _state.value.reply.orEmpty()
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
        return reply.substring((at - RECENT_ECHO_CHARS).coerceIn(0, reply.length), (at + 60).coerceIn(0, reply.length))
    }

    /** Lo que falta por decir desde el principio de la frase (o trozo entre comas) en curso; null si nada. */
    /** El subtítulo pasa a la frase [offset] (solo si es de la respuesta en curso). */
    private fun showFrom(utteranceId: String?, offset: Int) {
        if (utteranceId?.startsWith(replyId + "#") != true) return
        readChunk(speechOffsets.indexOf(offset), System.currentTimeMillis(), 0)
    }

    /** Empieza a sonar el trozo [i]; [ms] = 0 si no se sabe cuánto dura (se calcula por letras). */
    private fun readChunk(i: Int, at: Long, ms: Long) {
        val from = speechOffsets.getOrNull(i) ?: return
        _state.update {
            val to = speechOffsets.getOrNull(i + 1) ?: it.reply.orEmpty().length
            it.copy(readFrom = from, readTo = to, readAt = at, readMs = if (ms > 0) ms else (to - from) * 6_500L / settings().assistantSpeechRate.coerceAtLeast(50))
        }
    }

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
    private fun markSpeechStarted() {
        val now = System.currentTimeMillis()
        voicedAt = now
        if (turnEndedAt != 0L && !_state.value.voiced) {
            // Si aquello no tuvo respuesta, esto es otra cosa (un radar): no se mide.
            if (now - turnEndedAt < 20_000) logState("contesta ${now - turnEndedAt} ms después de callarte (${now - speechStartedAt} ms son de la voz): «${_state.value.reply.orEmpty().take(20)}»")
            turnEndedAt = 0L
        }
        if (!_state.value.voiced && now - speechStartedAt > 1_500) logState("la voz ha tardado ${now - speechStartedAt} ms en salir")
        _state.update { it.copy(replyUntil = maxOf(it.replyUntil, now + MIN_SHOWN_MS), voiced = true) }
    }
    private const val MIN_SHOWN_MS = 6_000L

    private fun doneSpeaking(why: String = "?") {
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

/**
 * Si se preguntó a [asked] pero ha contestado otra fuente ([source] de [WebAnswer.Answer]), se dice al
 * principio: así se sabe que Gemini falló y que se ha probado lo siguiente. Vacío si contestó el mismo.
 */
internal fun fallbackLead(asked: String, source: String?): String {
    val said = when (source) {
        "Gemini" -> "Gemini"
        "Google" -> "Google"
        "Wikipedia" -> "la Wikipedia"
        else -> return ""
    }
    return if (said == asked) "" else "$asked no ha contestado; según ${said}: "
}

/** Nada en ninguna fuente: dice que lo ha intentado todo (con una sola fuente, solo esa). */
internal fun noAnswer(asked: String): String =
    if (asked == "la Wikipedia") "No he encontrado una respuesta clara en la Wikipedia. Prueba a preguntarlo de otra forma."
    else "No he encontrado una respuesta clara: ni $asked ni las otras fuentes han contestado. Puede que no haya conexión; prueba en un rato."

/** Nombre del error del reconocedor de Google, para Diagnóstico. */
internal fun googleError(error: Int?): String = when (error) {
    null -> "sin error"
    SpeechRecognizer.ERROR_NO_MATCH -> "no coincide (7)"
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "nadie habló (6)"
    SpeechRecognizer.ERROR_AUDIO -> "fallo de audio (3)"
    SpeechRecognizer.ERROR_NETWORK -> "red (2)"
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "red lenta (1)"
    SpeechRecognizer.ERROR_SERVER -> "servidor (4)"
    SpeechRecognizer.ERROR_CLIENT -> "cliente (5)"
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ocupado (8)"
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "sin permiso (9)"
    else -> "error $error"
}

/**
 * Cuántos trozos de [parts] van en la primera entrega de una explicación larga: hasta 230 letras, pero como
 * poco 120. Antes «Gemini no ha contestado; según Google:» iba en el primer trozo y la respuesta, larga, no
 * cabía detrás: decía solo eso y «¿Quieres que siga?».
 */
internal fun firstInstalment(parts: List<String>, floor: Int = 120, max: Int = 230): Int {
    var i = 0
    var len = 0
    while (i < parts.size && (len < floor || len + parts[i].length <= max)) { len += parts[i].length + 1; i++ }
    return i
}
