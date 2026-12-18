package com.cockpitf30.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.cockpitf30.ui.screens.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import com.cockpitf30.assistant.VoiceAssistant.TtsStatus

// Voz del asistente: motor TTS, voz de red o Google Cloud, troceado, efecto robot y reproducción.

internal fun VoiceAssistant.initTts() {
    // Si no estaba listo (p. ej. se acaba de instalar el motor o la voz española), se vuelve a probar.
    if (tts != null && (ttsReady || _tts.value == TtsStatus.STARTING)) return
    tts?.let { runCatching { it.shutdown() } }
    tts = null
    ttsReady = false
    val engines = runCatching { TextToSpeech(app, null).let { t -> t.engines.also { t.shutdown() } } }.getOrNull().orEmpty()
    // Sin ningún motor, TextToSpeech no llama nunca al init o falla: se avisa en Diagnóstico.
    _tts.value = if (engines.isEmpty()) TtsStatus.NO_ENGINE else TtsStatus.STARTING
    if (engines.isEmpty()) Log.w(TAG, "No hay motor de voz")
    // Si está el de Google, ese (voces naturales); si no, el que tenga la radio por defecto.
    val engine = engines.firstOrNull { it.name == GOOGLE_TTS }?.name
    val listener = TextToSpeech.OnInitListener { status ->
        val t = tts ?: return@OnInitListener
        ttsEngine = runCatching { t.defaultEngine }.getOrNull()
        if (status != TextToSpeech.SUCCESS) {
            _tts.value = TtsStatus.NO_ENGINE
            return@OnInitListener
        }
        if (engine != null) ttsEngine = engine
        val r = t.setLanguage(Locale("es", "ES"))
        ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
        _tts.value = if (ttsReady) TtsStatus.READY else TtsStatus.NO_SPANISH
        applyVoice()
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                ttsLastError = null
                gapSince = if (utteranceId?.startsWith("$replyId#gap") == true) System.currentTimeMillis() else 0L
                if (chunkIndex(utteranceId) == 0) markSpeechStarted()
                chunkIndex(utteranceId)?.let { i -> speechOffsets.getOrNull(i)?.let { spokenPos = maxOf(spokenPos, it) } }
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
                    runCatching { tts?.voice?.isNetworkConnectionRequired == true }.getOrDefault(false)) {
                    netVoiceOffUntil = System.currentTimeMillis() + 10 * 60_000L
                    scope.launch { applyVoice() }
                }
                @Suppress("DEPRECATION") onError(utteranceId)
            }
            override fun onDone(utteranceId: String?) {
                when {
                    utteranceId?.startsWith(ROBOT_ID) == true -> robotReady[utteranceId] = true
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
    }
    tts = if (engine != null) TextToSpeech(app, listener, engine) else TextToSpeech(app, listener)
}

private fun VoiceAssistant.isInstalled(pkg: String) = runCatching { app.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

private fun VoiceAssistant.chunkIndex(id: String?): Int? {
    val p = "$replyId#"
    return if (id != null && id.startsWith(p)) id.substring(p.length).toIntOrNull() else null
}

/**
 * Una voz de hombre en español si el motor la marca así («male» en el nombre o las
 * características) o, en el motor de Google, las que suelen ser masculinas (es-ES «eed»/«eef»,
 * es-US «esd»). Si no, null (la voz por defecto). Se prefieren las que no necesitan Internet.
 */
internal fun VoiceAssistant.maleVoice(voices: List<android.speech.tts.Voice>): android.speech.tts.Voice? {
    val male = Regex("(^|[^e])male")
    val local = voices.sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.locale.country != "ES" }))
    return local.firstOrNull { v -> male.containsMatchIn(v.name.lowercase()) || v.features.orEmpty().any { male.containsMatchIn(it.lowercase()) } }
        ?: listOf("es-es-x-eed", "es-es-x-eef", "es-us-x-esd").firstNotNullOfOrNull { id -> local.firstOrNull { it.name.lowercase().startsWith(id) } }
}

/** ¿Esta frase con la voz en la nube? Con clave, datos y sin fallo reciente. */
private fun VoiceAssistant.useCloud(): Boolean = settings().assistantCloudVoice && settings().assistantCloudKey != null &&
    System.currentTimeMillis() > cloudOffUntil && settings().cloudCharsThisMonth < settings().cloudMonthlyCap && online()

/** ¿Hay Internet de verdad (red validada)? */
internal fun VoiceAssistant.online(): Boolean = runCatching {
    val cm = app?.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return false
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}.getOrDefault(false)

/** Antes de hablar: si ha cambiado la cobertura, voz con o sin Internet. */
private fun VoiceAssistant.refreshNetVoice() {
    if (!settings().assistantNetVoice || settings().assistantRobotVoice) return
    val now = online() && System.currentTimeMillis() > netVoiceOffUntil
    if (now != voiceOnline) applyVoice()
}

/**
 * La variante con Internet de [base] en el motor de Google («es-es-x-eea-local» → «…-network»),
 * o, si no tiene, una de red del mismo país. Null si el motor no tiene voces de red en español.
 */
internal fun VoiceAssistant.networkTwin(all: List<android.speech.tts.Voice>, base: android.speech.tts.Voice?): android.speech.tts.Voice? {
    val net = all.filter { it.isNetworkConnectionRequired && it.locale.language == "es" }
    if (net.isEmpty()) return null
    if (base?.isNetworkConnectionRequired == true) return base
    val twin = base?.name?.lowercase()?.substringBeforeLast('-')
    // Solo la misma voz en versión de red: otra distinta cambiaba la voz elegida (p. ej. la masculina).
    return net.firstOrNull { twin != null && it.name.lowercase().substringBeforeLast('-') == twin }
}

internal fun VoiceAssistant.afterSpeaking(action: () -> Unit) { afterSpeech = action }

internal fun VoiceAssistant.runAfterSpeech() {
    val a = afterSpeech ?: return
    afterSpeech = null
    runCatching { a() }.onFailure { Log.w(TAG, "Tras hablar", it) }
}

internal fun VoiceAssistant.hush(why: String) { hushSeq++; logState("callado: $why") }

internal fun VoiceAssistant.say(text: String, listenAfter: Long = 0L) {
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
    _state.update { it.copy(phase = AssistantPhase.ANSWERING, reply = text, replyAt = System.currentTimeMillis(), engine = null, paused = false, speaking = true, replyUntil = 0) }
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
    speechEstimateMs = text.length * 75L
    val t = tts
    if (t != null && ttsReady && settings().assistantSpeaks && chunks.isNotEmpty()) {
        // No escuchar mientras habla la radio: se oiría a sí misma.
        muted = true
        refreshNetVoice()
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
        unmuteJob = scope.launch { delay(1_200); doneSpeaking("sin voz") }
    }
}

/** Volumen propio del asistente (Ajustes), 0..1 para el motor de voz. */
private fun VoiceAssistant.volumeFraction(): Float = (settings().assistantVolume / 100f).coerceIn(0.05f, 1f)

private fun VoiceAssistant.volumeParams(): Bundle = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volumeFraction()) }

/** Voz TARS por encima de 100 %: se amplifica la señal (recortando picos). */
private fun VoiceAssistant.gained(samples: ShortArray): ShortArray {
    val g = settings().assistantVolume / 100f
    if (g <= 1.01f) return samples
    return ShortArray(samples.size) { i -> (samples[i] * g).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort() }
}

/** Dice con la voz normal los trozos desde [from] (en cola, uno tras otro). */
private fun VoiceAssistant.speakPlain(t: TextToSpeech, chunks: List<String>, from: Int) {
    val gaps = chunks.drop(from).sumOf { it.length } >= LONG_REPLY_CHARS
    for (i in from until chunks.size) {
        t.speak(chunks[i], if (i == from) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, volumeParams(), "$replyId#$i")
        if (gaps && i < chunks.lastIndex) t.playSilentUtterance(GAP_MS.toLong(), TextToSpeech.QUEUE_ADD, "$replyId#gap$i")
    }
    // El aviso real es onDone del último trozo; esto es solo por si el motor no lo manda.
    val left = chunks.drop(from).sumOf { it.length }
    unmuteJob?.cancel()
    unmuteJob = finishWhenSilent(4_000L + left * 140L, "tiempo estimado")
}

/** Pide al motor cada trozo en un WAV (en cola) y arranca la reproducción con efecto TARS. */
private fun VoiceAssistant.startRobot(t: TextToSpeech, chunks: List<String>, cloud: Boolean = false): Boolean {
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
                val ok = CloudTts.synthesize(key, chunks[i], voice, rate, robotFile(ids[i]))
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
private suspend fun VoiceAssistant.playRobotChunks(rid: String, ids: List<String>, chunks: List<String>) {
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
                } else {
                    Log.w(TAG, "Voz robot no disponible en el trozo $i; voz normal")
                    robotBroken = true
                }
                track?.let { tr -> waitPlayed(tr, written) }
                if (replyId != rid) return
                stopPlayer()
                tts?.let { speakPlain(it, chunks, i) } ?: doneSpeaking("sin voz TARS")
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
            // Mientras suena este trozo, todo él cuenta como «ya dicho» (para no tomar su eco por una orden).
            spokenPos = speechOffsets.getOrNull(i + 1) ?: (_state.value.reply?.length ?: 0)
            val tr = track
            val out = gained(pcm.samples)
            // Lo que va a sonar, antes de escribirlo (write espera a que haya hueco en la pista).
            echoRef.ref(out, out.size, rate, System.currentTimeMillis())
            val n = withContext(Dispatchers.IO) { runCatching { tr.write(out, 0, out.size) }.getOrDefault(-1) }
            if (n < 0 || replyId != rid) return
            SpeechPulse.robotSamples(out, n)
            written += n
            if (i < ids.lastIndex && (_state.value.reply?.length ?: 0) >= LONG_REPLY_CHARS) {
                // Pausa entre frases (ver GAP_MS): silencio en la pista y se marca cuando empieza a sonar.
                val gap = ShortArray(rate * GAP_MS / 1000)
                val g = withContext(Dispatchers.IO) { runCatching { tr.write(gap, 0, gap.size) }.getOrDefault(-1) }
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

/** Espera a que el AudioTrack haya sonado [frames] muestras (o se pare). */
internal suspend fun VoiceAssistant.waitPlayed(track: AudioTrack, frames: Long) {
    var w = 0L
    while (w < 60_000L && player === track &&
        runCatching { track.playState == AudioTrack.PLAYSTATE_PLAYING && (track.playbackHeadPosition.toLong() and 0xffffffffL) < frames }.getOrDefault(false)) {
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
private fun VoiceAssistant.finishWhenSilent(estimateMs: Long, why: String) = scope.launch {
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
internal fun VoiceAssistant.finishSoon(why: String) {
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

private fun VoiceAssistant.robotKey(chunk: String) = "${if (useCloud()) "cloud:" + settings().assistantCloudVoiceName else "local"}|${settings().assistantSpeechRate}|${settings().assistantPitch}|${settings().assistantRobotVoice && settings().assistantRobotStrength.filter}|${settings().assistantRobotStrength}|${runCatching { tts?.voice?.name }.getOrNull()}|$chunk"

private fun VoiceAssistant.robotFile(id: String) = java.io.File(app.cacheDir, "$id.wav")

/** ¿Sigue sonando su voz? (motor de voz o el audio de la voz TARS) */
internal fun VoiceAssistant.stillTalking(): Boolean =
    runCatching { tts?.isSpeaking == true }.getOrDefault(false) || runCatching { player?.playState == AudioTrack.PLAYSTATE_PLAYING }.getOrDefault(false) || robotJob?.isActive == true

private fun VoiceAssistant.stopPlayer() {
    player?.let { runCatching { it.stop() }; it.release() }
    player = null
}

internal fun VoiceAssistant.stopSpeaking(newSpeech: Boolean = false) {
    if (!newSpeech) _state.update { it.copy(speaking = false) }
    tts?.stop()
    robotJob?.cancel()
    robotJob = null
    robotReady.clear()
    stopPlayer()
}
