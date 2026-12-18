package com.cockpitf30.assistant

import android.annotation.SuppressLint
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.cockpitf30.ui.screens.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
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
import java.util.Locale
import kotlin.math.sqrt
import com.cockpitf30.assistant.VoiceAssistant.MicLost

// Escucha del asistente: micrófono y Vosk (palabra de activación, órdenes rápidas, barge-in) y reconocedor de Google.

internal fun VoiceAssistant.startAudio(quiet: Boolean = false) {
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

internal fun VoiceAssistant.stopAudio() {
    audioJob?.cancel()
    audioJob = null
}

@SuppressLint("MissingPermission") // Se comprueba en refresh().
internal suspend fun VoiceAssistant.listen(m: Model, onAudio: () -> Unit) {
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
    val wakeRec = Recognizer(m, RATE.toFloat(), VoiceCommands.WAKE_GRAMMAR).apply { setWords(true) }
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
    // Lo dicho hasta ahora en la orden: Vosk corta en cada pausa corta, y se espera a que el
    // conductor termine de verdad (END_SILENCE_MS sin hablar) antes de entenderla.
    val utterance = StringBuilder()
    var utteranceAt = 0L
    var speaking = false
    val voiceOver = settings().assistantVoiceOver
    /** Lo último que oyó (bloques de 100 ms), para no perder el principio al cortarla. */
    val preroll = ArrayDeque<ShortArray>()
    try {
        audio.startRecording()
        // Justo después de usar el reconocedor de Google el micrófono puede seguir ocupado unos
        // instantes: antes esto paraba Vosk para siempre (no se podía cortar ni seguir hablando).
        if (audio.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw MicLost("el micrófono está ocupado")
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
            if (n == buf.size) { preroll.addLast(buf.copyOf()); while (preroll.size > PREROLL_BLOCKS + 1) preroll.removeFirst() }
            // Ceros exactos durante mucho rato (sin estar callado) = el micrófono se ha quedado mudo.
            var allZero = true
            for (i in 0 until n) if (buf[i].toInt() != 0) { allZero = false; break }
            if (!allZero) { silentSince = 0L; if (!heardSomething) { heardSomething = true; onAudio() } }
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
                resetRecognizer = false; wakeRec.reset(); cmdRec.reset(); bargeRec.reset(); freeRec.reset(); lastPartial = ""
                utterance.clear(); speaking = false
            }
            // Por si no llega el aviso de fin de la voz: nunca más de 30 s sordo.
            // Una explicación larga (con la voz TARS, lenta) pasa de 30 s: solo se da por perdido si ya no suena.
            if (muted) { if (mutedSince == 0L) mutedSince = now else if (now - mutedSince > 30_000 && (now - mutedSince > 180_000 || !stillTalking())) { muted = false; resetRecognizer = true } }
            else mutedSince = 0L
            if (muted) {
                // El eco conocido aprende también durante la gracia (lo que suena frente a lo que oye).
                val overRef = echoRef.mic(buf, n, now)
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
                // Pausa entre frases: su voz no suena, así que lo que se oiga por encima del ruido eres tú.
                val gapAt = gapSince
                if (gapAt != 0L && now - gapAt > 200) {
                    gapVoice = if (rms(buf, n) > maxOf(ambient * 3f, 0.08f)) gapVoice + 1 else 0
                    if (gapVoice >= GAP_VOICE_BLOCKS) {
                        gapVoice = 0; gapSince = 0L
                        bargeRec.reset(); freeRec.reset()
                        withContext(Dispatchers.Main) { safely("voz en la pausa") { onVoiceOver(-2f) } }
                        continue
                    }
                } else gapVoice = 0
                val wordHit = strong ?: (VoiceCommands.bargePhraseAtEnd(tail) ?: VoiceCommands.fuzzyStop(tail))?.takeIf { VoiceCommands.afterWakeWord(it) == null }
                // El parcial libre crece sin parar mientras suena la voz: se reinicia de vez en cuando.
                if (fRaw.length > 120) freeRec.reset()
                if (gFinal && wakeHit == null) bargeRec.reset()
                val hit = wakeHit ?: wordHit
                if (hit != bargeHit) { bargeHit = hit; bargeSince = now }
                val stableMs = if (wakeHit == null && strong != null) STRONG_STABLE_MS else BARGE_STABLE_MS
                if (hit != null && (gFinal && wakeHit != null || fFinal && wordHit != null || now - bargeSince >= stableMs)) {
                    bargeHit = null
                    bargeRec.reset(); freeRec.reset()
                    val ratio = voiceOverEcho(echoLevels).second
                    _state.update { it.copy(lastText = "(hablando) $hit") }
                    withContext(Dispatchers.Main) { safely("interrupción") { logState("oído mientras habla: «$hit» (micro ${"%.1f".format(ratio)}× su eco; libre: «${fRaw.takeLast(40)}»)"); onBargeIn(hit) } }
                } else if (hit == null && !voiceOver && (_state.value.reply?.length ?: 0) >= LONG_REPLY_CHARS &&
                    echoLevels.size >= VOICE_OVER_MIN_BLOCKS && now - mutedSince > VOICE_OVER_GRACE_MS) {
                    // Explicación larga: gritarle encima la corta (ver [LONG_REPLY_CHARS]).
                    val ratio = voiceOverEcho(echoLevels).second
                    overCount = if (ratio >= SHOUT_RATIO) overCount + 1 else 0
                    if (overCount >= SHOUT_BLOCKS) {
                        overCount = 0
                        bargeRec.reset(); freeRec.reset()
                        withContext(Dispatchers.Main) { safely("voz encima") { onVoiceOver(ratio) } }
                    }
                } else if (hit == null && !voiceOver) {
                    // Sin «callarse al hablarle encima» (por defecto): solo cortan «Hola Athoox», las
                    // palabras de corte, tocar la tarjeta o el botón de voz del volante. En la radio su
                    // propia voz por los altavoces del coche la cortaba sola.
                } else if (hit == null && echoRef.active) {
                    // Se sabe lo que está sonando y cuánto vuelve al micro: si se oye bastante más de lo
                    // previsto ~0,3 s (tu voz, sobre todo en los huecos entre sus palabras), se calla.
                    if (overRef && now - mutedSince > VOICE_OVER_REF_GRACE_MS) {
                        bargeRec.reset(); freeRec.reset()
                        withContext(Dispatchers.Main) { safely("voz encima") { onVoiceOver(-1f) } }
                    }
                } else if (hit == null && echoLevels.size >= VOICE_OVER_MIN_BLOCKS && now - mutedSince > VOICE_OVER_GRACE_MS) {
                    // Con su voz sonando, el micro apenas entiende las palabras (el eco las tapa):
                    // si se oye a alguien claramente por encima de ella un rato, se calla y escucha
                    // limpio. «Cancela», «para», «detente» se entienden entonces; si nadie dice
                    // nada, sigue donde iba.
                    val ratio = voiceOverEcho(echoLevels).second
                    overCount = if (ratio >= VOICE_OVER_RATIO) overCount + 1 else 0
                    if (overCount >= VOICE_OVER_BLOCKS) {
                        overCount = 0
                        bargeRec.reset(); freeRec.reset()
                        withContext(Dispatchers.Main) { safely("voz encima") { onVoiceOver(ratio) } }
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
                lastPartial = ""
                utterance.clear(); speaking = false
            }
            if (feedPreroll && usingCmd) {
                // Se calló porque hablabas encima: lo que ya habías dicho entra también en la orden.
                feedPreroll = false
                for (b in preroll.toList().dropLast(1)) if (cmdRec.acceptWaveForm(b, b.size)) {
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
                    } else if (wakeAccepted(json, clean, settings().wakeSensitivity)) {
                        // ¿Ha seguido hablando tras «Hola Athoox» sin esperar al pitido? (palabras [unk] detrás del nombre)
                        val trailing = text.substringAfterLast(clean.substringAfterLast(' '), "")
                        spokeAfterWake = trailing.split(' ').count { it == "[unk]" } >= 2
                        withContext(Dispatchers.Main) { safely("onFinal") { onFinal(clean) } }
                    }
                }
            } else {
                val partial = JSONObject(rec.partialResult).optString("partial")
                if (partial != lastPartial) {
                    lastPartial = partial
                    partialAt = now
                    if (listenUntil > 0) listenUntil = maxOf(listenUntil, now + 2_500)
                    val clean = partial.replace("[unk]", "").trim()
                    speaking = clean.isNotBlank()
                    if (speaking) utteranceAt = now
                    val shown = listOf(utterance.toString(), clean).filter { it.isNotBlank() }.joinToString(" ")
                    if (shown.isNotBlank()) withContext(Dispatchers.Main) { safely("onPartial") { onPartial(shown) } }
                } else if (!usingCmd && partial.isNotBlank() && now - partialAt >= WAKE_EARLY_MS &&
                    VoiceCommands.afterWakeWord(partial.replace("[unk]", "").trim())?.isBlank() == true) {
                    // «Hola Athoox» y se ha callado: no se espera al fin de frase de Vosk (medio
                    // segundo o más de silencio); se cierra ya la frase y se mira su confianza.
                    val json = JSONObject(rec.finalResult)
                        val clean = json.optString("text").replace("[unk]", "").trim()
                    lastPartial = ""
                    speaking = false
                    if (clean.isNotBlank() && wakeAccepted(json, clean, settings().wakeSensitivity)) {
                        logState("«$clean» aceptado sin esperar al fin de frase")
                        withContext(Dispatchers.Main) { safely("onFinal") { onFinal(clean) } }
                    }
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
        wakeRec.close()
        cmdRec.close()
        bargeRec.close()
        freeRec.close()
    }
}

/**
 * ¿Vale esta frase de activación? Mira la confianza de cada palabra que da Vosk y, en sensibilidad
 * baja, exige la sigla entera («be eme uve doble»). 0 = baja, 1 = normal, 2 = alta.
 */
private fun VoiceAssistant.wakeAccepted(json: JSONObject, text: String, sensitivity: Int): Boolean {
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

/** ¿Están las últimas palabras (la orden [hit]) reconocidas con confianza alta? */
private fun VoiceAssistant.bargeConfident(json: JSONObject, hit: String): Boolean {
    val words = json.optJSONArray("result") ?: return true
    val n = hit.split(' ').size
    if (words.length() < n) return true
    return (words.length() - n until words.length()).all { words.getJSONObject(it).optDouble("conf", 1.0) >= BARGE_MIN_CONF }
}

private suspend fun VoiceAssistant.coroutineScopeActive() = kotlin.coroutines.coroutineContext.isActive

private fun VoiceAssistant.voiceOverEcho(levels: List<Float>) = EchoGate.voiceOverEcho(levels)

private fun VoiceAssistant.rms(buf: ShortArray, n: Int): Float {
    var sum = 0.0
    for (i in 0 until n) sum += buf[i].toDouble() * buf[i]
    // ~3000 de RMS es voz alta cerca del micro.
    return (sqrt(sum / n) / 3000.0).toFloat().coerceIn(0f, 1f)
}

/** Ajustes: órdenes con Google, y la radio tiene su reconocedor. */
internal fun VoiceAssistant.useGoogle(): Boolean = settings().commandsWithGoogle && googleAvailable()

/**
 * Escucha una orden con el reconocedor de Google (entiende el habla normal mucho mejor que el
 * modelo pequeño de Vosk). El micrófono de Vosk se suelta mientras tanto y se vuelve a abrir al
 * acabar, para oír «Hola Athos» y las interrupciones. [followUp]: conversación seguida, sin pitido
 * ni «No te he oído» si no se dice nada.
 */
internal fun VoiceAssistant.listenWithGoogle(followUp: Boolean = false, timeoutMs: Long = LISTEN_MS) {
    if (demoHold) return
    if (!SpeechRecognizer.isRecognitionAvailable(app)) {
        if (!followUp && !openGoogleAssistant(null)) say("Aún no tengo el modelo de voz y la radio no tiene el reconocedor de Google")
        return
    }
    this.followUp = followUp
    listenUntil = 0
    heardBeganAt = 0L
    googleAskedAt = System.currentTimeMillis()
    _state.update { it.copy(phase = AssistantPhase.LISTENING, heard = null, reply = if (followUp) it.reply else null, engine = "Google", followUp = followUp, paused = false) }
    val vosk = audioJob
    audioJob = null
    stopGoogle()
    scope.launch {
        // Hasta que Vosk suelta el micrófono, Google no puede abrirlo (error «ocupado»).
        vosk?.cancelAndJoin()
        if (_state.value.phase != AssistantPhase.LISTENING || _state.value.engine != "Google") { backToVosk(); return@launch }
        startGoogle(followUp, timeoutMs)
    }
}

/** Se puede seguir escuchando: con Google o con el micrófono de Vosk abierto. */
internal fun VoiceAssistant.canListen() = resumed && (useGoogle() || audioJob?.isActive == true)

/** Vuelve a abrir el micrófono de Vosk sin tocar la fase (puede estar respondiendo). */
internal fun VoiceAssistant.backToVosk() {
    if (!resumed || audioJob?.isActive == true || !VoiceModel.isReady(app) || !settings().assistantEnabled) return
    logState("vuelve Vosk")
    startAudio(quiet = true)
}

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
private fun VoiceAssistant.startGoogle(followUp: Boolean, timeoutMs: Long, attempt: Int = 0, cueOnReady: Boolean = true) {
    val r = recognizer()
    if (r == null) { _state.update { it.copy(engine = "Vosk") }; settingsFallback(); return }
    google = r
    val session = ++googleSession
    var started = false
    var ready = false
    // 1.0.102: para Diagnóstico, cuánto sonido le llega a Google y si llegó a darnos algo.
    var peakDb = -99f
    var partials = 0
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
    fun finish(text: String?, error: Int?) {
        if (!live()) return
        if (text.isNullOrBlank()) logState(
            "Google sin texto: ${googleError(error)} · nivel máx ${peakDb.toInt()} dB · " +
                (if (started) "oyó empezar a hablar" else "no oyó voz") + " · $partials parciales · ${System.currentTimeMillis() - readyAt} ms",
        )
        quickJob?.cancel()
        stopGoogle()
        this.followUp = false
        if (_state.value.phase == AssistantPhase.LISTENING) set(if (VoiceModel.isReady(app)) AssistantPhase.WAITING else AssistantPhase.NO_MODEL)
        when {
            !text.isNullOrBlank() -> {
                val cmd = VoiceCommands.afterWakeWord(text)?.ifBlank { null } ?: text
                execute(cmd, followUp)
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
        if (cueOnReady) { if (followUp) cue() else beep() }
    }
    r.setRecognitionListener(object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = onReady()
        override fun onBeginningOfSpeech() {
            onReady(); started = true
            if (heardBeganAt == 0L && live()) heardBeganAt = System.currentTimeMillis()
        }
        override fun onRmsChanged(rmsdB: Float) {
            if (!live()) return
            onReady()
            if (rmsdB > peakDb) peakDb = rmsdB
            val l = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            if (kotlin.math.abs(l - _state.value.level) >= 0.04f) _state.update { it.copy(level = l) }
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onError(error: Int) {
            if (!live()) return
            val now = System.currentTimeMillis()
            // Falla al abrirse (antes de oír nada y enseguida): reconocedor nuevo y otra vez, sin pitar de nuevo.
            val glitch = !started && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT &&
                error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS && (!ready || now - readyAt < 1_500)
            if (glitch && attempt < GOOGLE_RETRIES) {
                again("error $error al abrirse", fresh = true, ms = if (ready) left().coerceAtLeast(3_000L) else timeoutMs, cue = !ready && cueOnReady)
                return
            }
            // Conversación seguida: ha oído algo sin palabras (ruido, la cola de su voz) y queda tiempo.
            if (followUp && error == SpeechRecognizer.ERROR_NO_MATCH && left() > 1_500 && attempt < GOOGLE_RETRIES) {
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
            if (heardBeganAt == 0L) heardBeganAt = System.currentTimeMillis()
            _state.update { it.copy(heard = t) }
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
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_200L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_200L)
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
        delay(timeoutMs + 1_000)
        if (live() && !started) finish(null, SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
    }
}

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

/** Google no ha podido arrancar: se sigue con Vosk. */
private fun VoiceAssistant.settingsFallback() {
    followUp = false
    set(AssistantPhase.WAITING)
    backToVosk()
}

/** Acaba la escucha de Google en curso (suelta el micrófono) sin desconectar el reconocedor. */
internal fun VoiceAssistant.stopGoogle() {
    google?.let { runCatching { it.cancel() } }
    google = null
    googleSession++
}

/** Desconecta el reconocedor de Google (la app sale de pantalla o falla): se creará otro. */
internal fun VoiceAssistant.dropRecognizer() {
    stopGoogle()
    recognizer?.let { runCatching { it.destroy() } }
    recognizer = null
}

/** Tras un error del servicio: se desconecta en cuanto acabe lo que está pasando. */
private fun VoiceAssistant.dropRecognizerLater() = scope.launch { delay(50); if (google == null) dropRecognizer() }

// ---------------------------------------------------------------- órdenes y respuestas
