package com.cockpitf30.radio

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes as SysAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.cockpitf30.system.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lo que enseña la pantalla de radio y la tarjeta del Inicio. */
data class RadioState(
    val source: RadioSource = RadioSource.INTERNET,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    /** Internet. */
    val station: StreamStation? = null,
    val nowPlaying: String? = null,
    val stations: List<StreamStation> = emptyList(),
    val favorites: List<StreamStation> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    /** Bajado porque habla el asistente, Maps u otra app. */
    val ducked: Boolean = false,
    /** Por qué está bajada (para la pantalla), o null. */
    val duckReason: String? = null,
    /** Volumen propio de la radio (0–100), aparte del volumen general y del asistente. */
    val volume: Int = RadioLogic.DEFAULT_VOLUME,
)

/**
 * Radio por Internet con ExoPlayer en un servicio multimedia ([RadioService]). La unidad no tiene
 * sintonizador FM accesible (comprobado en el coche), así que no hay FM.
 *
 * Volumen: la radio tiene su propio volumen base ([RadioState.volume]) y el que suena se calcula
 * siempre desde él ([RadioLogic.effectiveVolume]): bajada fuerte mientras el asistente escucha (para
 * que no se oiga a la radio como si fuera una orden), media mientras habla y suave con las
 * indicaciones de Maps. Al volver, se vuelve exactamente al volumen base: no se acumulan bajadas.
 */
@SuppressLint("StaticFieldLeak") // solo guarda el contexto de la aplicación
object Radio {
    private const val TAG = "Radio"

    private val _state = MutableStateFlow(RadioState())
    val state: StateFlow<RadioState> = _state.asStateFlow()

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + com.cockpitf30.system.CrashLog.guard("radio"))
    private var player: ExoPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var started = false
    /** Lo que hace el asistente ahora (ver [RadioLogic.effectiveVolume]). */
    private var assistant = AssistantActivity.IDLE
    /** Otra app (Maps) tiene el foco un momento y nos pide bajar. */
    private var focusDucked = false
    /** Suena una indicación de navegación (lo ve [NavDuck] aunque no llegue el aviso de foco). */
    private var navGuidance = false
    private var focusWatchdog: Job? = null
    private var rampJob: Job? = null

    private fun settings() = AppSettings(app)

    /** Solo para capturas de pantalla (Paparazzi). */
    internal fun previewState(s: RadioState) { _state.value = s }

    /** Otro conductor ([com.cockpitf30.system.Profiles]): sus favoritos y su volumen. */
    fun reloadProfile() {
        if (!started) return
        val s = settings()
        _state.update {
            it.copy(
                favorites = RadioLogic.favoritesFromJson(s.radioFavorites),
                volume = s.radioVolume,
            )
        }
    }

    /** Se llama al arrancar la app: carga favoritos y comprueba el sintonizador en segundo plano. */
    fun init(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        val s = settings()
        _state.update {
            it.copy(
                favorites = RadioLogic.favoritesFromJson(s.radioFavorites),
                volume = s.radioVolume,
                station = RadioLogic.favoritesFromJson(s.radioLastStation).firstOrNull(),
            )
        }
        // El asistente manda directamente sobre el volumen (no depende de que llegue el aviso de foco).
        scope.launch {
            com.cockpitf30.assistant.VoiceAssistant.state
                .map { st ->
                    when (st.phase) {
                        com.cockpitf30.assistant.AssistantPhase.LISTENING -> AssistantActivity.LISTENING
                        com.cockpitf30.assistant.AssistantPhase.ANSWERING -> AssistantActivity.SPEAKING
                        else -> if (st.thinking) AssistantActivity.LISTENING else AssistantActivity.IDLE
                    }
                }
                .distinctUntilChanged()
                .collect { a -> assistant = if (settings().radioDuckAssistant) a else AssistantActivity.IDLE; applyVolume() }
        }
        scope.launch {
            NavDuck.guidance.collect { g -> navGuidance = g && settings().radioDuckNav; applyVolume() }
        }
        scope.launch {
            autoPlay()
        }
    }

    /**
     * Al arrancar sigue con la emisora que sonaba al apagar, si así está en Ajustes. Hasta la 1.0.138 ponía la última
     * que se hubiera oído alguna vez, aunque se hubiera parado: aparecía sola. Es lo último que se carga: después de la
     * intro y del saludo. No pisa otra música que ya suene (Bluetooth, Spotify…). Internet se reintenta unas veces: al encender la radio los datos
     * móviles tardan en llegar.
     */
    private suspend fun autoPlay() {
        val s = settings()
        if (!s.radioAutoPlay || !s.radioOn || _state.value.playing) return
        val last = RadioLogic.autoPlaySource(s.radioLastPlayed, s.radioSource, _state.value.station != null) ?: return
        kotlinx.coroutines.withTimeoutOrNull(60_000) { com.cockpitf30.ui.components.Startup.splashDone.first { it } } // 1.0.101: la intro Avanzado dura 16,6 s y lleva música
        // Después del barrido de agujas y del saludo: arrancar la emisora a la vez daba tirones y retrasaba la voz.
        delay(3_500)
        kotlinx.coroutines.withTimeoutOrNull(45_000) {
            com.cockpitf30.assistant.StartupBriefing.over.first { it }
            com.cockpitf30.assistant.VoiceAssistant.state.first { !it.speaking && it.phase != com.cockpitf30.assistant.AssistantPhase.ANSWERING }
        }
        delay(1_500)
        if (_state.value.playing) return
        val am = app.getSystemService(AudioManager::class.java)
        if (am?.isMusicActive == true) {
            Log.i(TAG, "arranque: ya suena otra música, no pongo la radio")
            return
        }
        Log.i(TAG, "arranque: vuelvo a poner $last")
        when (last) {
            RadioSource.INTERNET -> {
                val station = _state.value.station ?: return
                for (attempt in 1..5) {
                    playStream(station)
                    delay(8_000)
                    val st = _state.value
                    // Ya suena, o el conductor ha cambiado/parado la radio mientras tanto.
                    if (st.playing || st.station?.id != station.id || st.source != RadioSource.INTERNET || st.error == null) return
                    Log.i(TAG, "arranque: reintento $attempt (${st.error})")
                    delay(4_000L * attempt)
                    if (_state.value.playing) return
                }
            }
        }
    }

    // ------------------------------------------------------------------ fuente

    fun togglePlay() = if (_state.value.playing) stop() else play()

    fun play() {
        _state.value.station?.let(::playStream) ?: _state.update { it.copy(error = "Elige una emisora") }
    }

    fun stop() {
        settings().radioOn = false
        silence()
    }

    /** Deja de sonar sin apuntar que la ha parado el conductor. */
    private fun silence() {
        player?.let { it.stop(); it.clearMediaItems() }
        abandonFocus()
        focusDucked = false
        focusWatchdog?.cancel()
        _state.update { it.copy(playing = false, buffering = false) }
        applyVolume()
    }

    // ------------------------------------------------------------------ Internet

    fun loadStations(query: String? = null) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null) }
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { if (query.isNullOrBlank()) RadioBrowser.popular() else RadioBrowser.search(query) } }
            _state.update {
                it.copy(
                    loading = false,
                    stations = r.getOrNull() ?: it.stations,
                    error = r.exceptionOrNull()?.let { e -> "Sin conexión con el listado de emisoras (${e.message})" }
                        ?: if (r.getOrNull().isNullOrEmpty()) "No hay emisoras con ese nombre" else null,
                )
            }
        }
    }

    fun playStream(station: StreamStation) {
        val p = ensurePlayer()
        if (requestFocus()) focusDucked = false
        val item = MediaItem.Builder()
            .setUri(station.url)
            .setMediaId(station.id.ifBlank { station.url })
            .setMediaMetadata(MediaMetadata.Builder().setTitle(station.name).setStation(station.name).setArtist("Radio por Internet").build())
            .build()
        p.setMediaItem(item)
        applyVolume(ramp = false)
        p.prepare()
        p.play()
        settings().radioLastStation = RadioLogic.favoritesToJson(listOf(station))
        settings().radioSource = RadioSource.INTERNET.name
        settings().radioLastPlayed = RadioSource.INTERNET.name
        settings().radioOn = true
        _state.update { it.copy(source = RadioSource.INTERNET, station = station, playing = true, buffering = true, nowPlaying = null, error = null) }
        scope.launch(Dispatchers.IO) { RadioBrowser.click(station.id) }
        // El servicio mantiene viva la reproducción con la app de fondo (Maps delante).
        runCatching { app.startService(Intent(app, RadioService::class.java)) }.onFailure { Log.w(TAG, "servicio", it) }
    }

    fun toggleFavorite(station: StreamStation) {
        val cur = _state.value.favorites
        val next = if (cur.any { it.id == station.id }) cur.filterNot { it.id == station.id } else cur + station
        settings().radioFavorites = RadioLogic.favoritesToJson(next)
        _state.update { it.copy(favorites = next) }
    }

    /** Siguiente / anterior dentro de favoritos (o del listado si no hay favoritos). */
    fun next(dir: Int) {
        val s = _state.value
        val list = s.favorites.ifEmpty { s.stations }
        if (list.isEmpty()) return
        val i = list.indexOfFirst { it.id == s.station?.id }
        playStream(list[((if (i < 0) -1 else i) + dir).mod(list.size)])
    }

    /** Para el asistente: «pon la radio», «pon los 40». Devuelve lo que contestar. */
    fun playByVoice(query: String?): String {
        val s = _state.value
        if (query.isNullOrBlank()) {
            play()
            return when {
                s.station != null -> "Pongo ${s.station.name}"
                else -> "Elige una emisora en la pantalla de radio"
            }
        }
        val spoken = RadioLogic.digitize(query)
        RadioLogic.matchName(query, s.favorites + s.stations) { it.name }?.let {
            playStream(it); return "Pongo ${it.name}"
        }
        // No está en la lista: primero entre las populares de España y, si no, en el buscador
        // (probando versiones más cortas: «los 40 principales» → «los40»).
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                val popular = if (s.stations.isEmpty()) runCatching { RadioBrowser.popular() }.getOrNull().orEmpty() else emptyList()
                RadioLogic.matchName(query, popular) { it.name }?.let { return@withContext listOf(it) + popular.filter { p -> p.id != it.id } }
                for (v in RadioLogic.searchVariants(query)) {
                    val r = runCatching { RadioBrowser.search(v) }.getOrNull().orEmpty()
                    if (r.isEmpty()) continue
                    // Con una búsqueda recortada solo vale si encaja con lo dicho (si no, «cadena» pondría la SER).
                    val best = RadioLogic.matchName(query, r) { it.name }
                    if (best != null) return@withContext listOf(best) + r.filter { it.id != best.id }
                    if (v == spoken.trim()) return@withContext r
                }
                emptyList()
            }
            if (found.isNotEmpty()) {
                _state.update { it.copy(stations = found) }
                playStream(found.first())
            } else _state.update { it.copy(error = "No encuentro «$spoken»") }
        }
        return "Busco $spoken"
    }

    private fun ensurePlayer(): ExoPlayer = player ?: ExoPlayer.Builder(app)
        // El foco lo gestionamos nosotros (ver requestFocus) para bajar también la FM.
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
        .setHandleAudioBecomingNoisy(false)
        .build().also { p ->
            p.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    _state.update { it.copy(buffering = state == Player.STATE_BUFFERING) }
                }
                override fun onMediaMetadataChanged(m: MediaMetadata) {
                    // Muchas emisoras mandan "artista - canción" en los metadatos ICY.
                    val t = m.title?.toString()?.takeIf { t -> t.isNotBlank() && t != _state.value.station?.name }
                    _state.update { it.copy(nowPlaying = t) }
                }
                override fun onPlayerError(error: PlaybackException) {
                    Log.w(TAG, "reproductor", error)
                    _state.update { it.copy(playing = false, buffering = false, error = "No se puede reproducir esta emisora (${error.errorCodeName})") }
                    abandonFocus()
                }
            })
            player = p
        }

    /** El servicio multimedia usa el mismo reproductor. */
    internal fun playerFor(context: Context): ExoPlayer {
        if (!::app.isInitialized) app = context.applicationContext
        return ensurePlayer()
    }

    // ------------------------------------------------------------------ foco de audio

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        scope.launch {
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    focusDucked = true
                    startFocusWatchdog()
                    applyVolume()
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    focusDucked = false
                    focusWatchdog?.cancel()
                    applyVolume()
                }
                // Otra app de música (Spotify…) se queda el audio: la radio por Internet se para.
                // (La FM no tiene foco: de eso se encarga el servicio del coche.)
                AudioManager.AUDIOFOCUS_LOSS -> if (_state.value.playing && _state.value.source == RadioSource.INTERNET) {
                    silence()
                    // Al quitar el contacto la radio también se queda el audio, y entonces sí toca seguir al volver. Si un
                    // minuto después la app sigue viva y la emisora parada, es que se puso otra música.
                    scope.launch { delay(60_000); if (!_state.value.playing) settings().radioOn = false }
                }
            }
        }
    }

    /**
     * Por si Android no nos devuelve el foco (pasa en algunas ROM): a los 20 s se pide otra vez;
     * si lo da, se vuelve al volumen base, y si no (p. ej. una llamada), se reintenta cada 10 s.
     */
    private fun startFocusWatchdog() {
        focusWatchdog?.cancel()
        focusWatchdog = scope.launch {
            delay(20_000)
            while (isActive && focusDucked && _state.value.playing && _state.value.source == RadioSource.INTERNET) {
                if (requestFocus()) {
                    focusDucked = false
                    applyVolume()
                    break
                }
                delay(10_000)
            }
        }
    }

    private fun requestFocus(): Boolean {
        val am = app.getSystemService(AudioManager::class.java) ?: return false
        val req = focus ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(SysAttributes.Builder().setUsage(SysAttributes.USAGE_MEDIA).setContentType(SysAttributes.CONTENT_TYPE_MUSIC).build())
            // Bajamos nosotros el volumen (si no, Android lo baja solo y no nos enteramos para la FM).
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(focusListener)
            .build().also { focus = it }
        return runCatching { am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED }.getOrDefault(false)
    }

    private fun abandonFocus() {
        val am = app.getSystemService(AudioManager::class.java) ?: return
        focus?.let { runCatching { am.abandonAudioFocusRequest(it) } }
    }

    /** Cambia el volumen propio de la radio (0–100) y lo guarda. */
    fun setVolume(v: Int) {
        val nv = v.coerceIn(0, 100)
        settings().radioVolume = nv
        _state.update { it.copy(volume = nv) }
        applyVolume(ramp = false)
    }

    fun changeVolume(delta: Int) = setVolume(_state.value.volume + delta)

    /**
     * Pone en el reproductor el volumen que toca, calculado siempre desde el volumen base (nunca
     * desde el anterior: así no se pierde volumen entre bajadas y subidas). Con una rampa corta para
     * que no pegue saltos. FM: el audio no pasa por Android; lo baja la propia radio con su "mezcla
     * de navegación" (data.set.gps_mix_level). Desde aquí no hay una orden de volumen conocida.
     */
    private fun applyVolume(ramp: Boolean = true) {
        val st = _state.value
        val nav = focusDucked || navGuidance
        val target = RadioLogic.effectiveVolume(st.volume, assistant, nav)
        val reason = RadioLogic.duckReason(assistant, nav)
        _state.update { it.copy(ducked = reason != null, duckReason = reason) }
        val p = player ?: return
        rampJob?.cancel()
        if (!ramp) { p.volume = target; return }
        // Bajar rápido (que no se oiga la radio al empezar a escuchar) y subir suave.
        val from = p.volume
        val steps = if (target < from) 4 else 10
        rampJob = scope.launch {
            for (i in 1..steps) {
                p.volume = from + (target - from) * i / steps
                delay(25)
            }
            p.volume = target
        }
    }
}
