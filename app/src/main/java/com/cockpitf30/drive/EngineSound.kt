package com.cockpitf30.drive

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process
import com.cockpitf30.assistant.AssistantPhase
import com.cockpitf30.assistant.VoiceAssistant
import com.cockpitf30.system.AppSettings
import com.cockpitf30.vehicle.VehicleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Sonido deportivo por los altavoces (1.0.122), como el «Active Sound Design» de BMW: un motor
 * sintetizado en tiempo real que sigue las revoluciones que manda la caja CAN. No son grabaciones:
 * cada explosión del ciclo (2 vueltas) es un golpe que pasa por las resonancias del escape, así que
 * el tono sale exacto a cualquier régimen y sin saltos.
 *
 * Sincronía: las rpm llegan cada 50–100 ms; entre lectura y lectura se extrapolan con la pendiente
 * (y un poco por delante, lo que tarda el audio en salir), y se suavizan. Al cambiar de marcha la
 * caída de vueltas se sigue rápido. La carga (cuánto pisas) no llega: se estima con lo que suben
 * las vueltas y la velocidad.
 *
 * Seguridad: se calla mientras el asistente escucha, baja mientras habla, y con el coche parado al
 * ralentí no suena. No pide el foco de audio: la música sigue.
 */
object EngineSound {

    /** Estilos de Ajustes › Conducción (el índice se guarda). */
    enum class Style(val label: String) { OFF("Apagado"), SPORT4("Deportivo"), INLINE6("6 en línea"), V8("V8") }

    /**
     * Cómo es cada motor: posición de cada explosión dentro del ciclo de 2 vueltas (0..1) y su
     * fuerza (en el V8 de cigüeñal cruzado, las dos bancadas soplan desiguales: el borboteo),
     * resonancias del escape (Hz base, Hz más por cada 1000 rpm, Q, ganancia) y saturación.
     */
    internal class Engine(
        val events: FloatArray,
        val gains: FloatArray,
        val res: Array<FloatArray>,
        val body: Float,
        val noise: Float,
        val drive: Float,
        val jitter: Float,
    )

    internal val ENGINES = mapOf(
        // El 318d con algo más de garra: 4 en línea con escape grave y un punto de rasgado.
        Style.SPORT4 to Engine(
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f), floatArrayOf(1f, 0.86f, 0.97f, 0.83f),
            arrayOf(floatArrayOf(95f, 14f, 3.2f, 1.0f), floatArrayOf(240f, 30f, 4.5f, 0.55f), floatArrayOf(820f, 60f, 2.4f, 0.22f)),
            body = 0.9f, noise = 0.20f, drive = 2.2f, jitter = 0.06f,
        ),
        // 6 en línea: fino, uniforme y más agudo arriba.
        Style.INLINE6 to Engine(
            FloatArray(6) { it / 6f }, floatArrayOf(1f, 0.95f, 0.99f, 0.96f, 1f, 0.94f),
            arrayOf(floatArrayOf(140f, 22f, 3.5f, 0.9f), floatArrayOf(380f, 55f, 5f, 0.6f), floatArrayOf(1250f, 90f, 3f, 0.30f)),
            body = 0.6f, noise = 0.12f, drive = 1.8f, jitter = 0.03f,
        ),
        // V8 de cigüeñal cruzado: orden de bancadas I D I I D I D D, de ahí el borboteo.
        Style.V8 to Engine(
            FloatArray(8) { it / 8f }, floatArrayOf(1f, 0.68f, 1f, 0.97f, 0.70f, 1f, 0.66f, 0.72f),
            arrayOf(floatArrayOf(72f, 12f, 3f, 1.1f), floatArrayOf(185f, 26f, 4f, 0.65f), floatArrayOf(560f, 45f, 2.6f, 0.25f)),
            body = 1.1f, noise = 0.16f, drive = 2.6f, jitter = 0.08f,
        ),
    )

    // ---------------------------------------------------------------- datos del motor

    private class Sample(val t: Long, val rpm: Float, val kmh: Float)

    @Volatile private var last: Sample? = null
    @Volatile private var prev: Sample? = null
    @Volatile private var lastCan = 0L

    // Cadencia real de las rpm de la caja (para Diagnóstico).
    private val gaps = ArrayDeque<Long>()
    @Volatile var gapAvgMs = 0; private set
    @Volatile var gapMaxMs = 0; private set

    /** Lo llama la caja CAN con cada trama 0x16 (velocidad y rpm). */
    fun feedCan(rpm: Int, kmh: Int) {
        val now = System.currentTimeMillis()
        if (lastCan > 0) synchronized(gaps) {
            gaps.addLast(now - lastCan)
            while (gaps.size > 50) gaps.removeFirst()
            gapAvgMs = gaps.average().toInt()
            gapMaxMs = gaps.max().toInt()
        }
        lastCan = now
        push(Sample(now, rpm.toFloat(), kmh.toFloat()))
    }

    private fun push(s: Sample) {
        prev = last
        last = s
    }

    // ---------------------------------------------------------------- arranque y estado

    private var started = false
    private lateinit var app: Context
    @Volatile private var style = Style.OFF
    @Volatile private var level = 0.5f
    @Volatile private var pops = false
    @Volatile private var testUntil = 0L
    @Volatile private var testStart = 0L

    /** Estado para Diagnóstico. */
    @Volatile var status = "apagado"; private set

    fun start(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        reload()
        // Sin caja CAN (modo demo, tablet), las rpm salen del estado del coche.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            VehicleRepository.state.collect { st ->
                val now = System.currentTimeMillis()
                if (now - lastCan < 1000) return@collect
                val r = st.rpm ?: return@collect
                val l = last
                if (l != null && l.rpm == r.toFloat() && now - l.t < 200) return@collect
                push(Sample(now, r.toFloat(), (st.speedKmh ?: 0).toFloat()))
            }
        }
        Thread(::run, "EngineSound").apply { isDaemon = true; start() }
    }

    /** Relee los ajustes (al cambiarlos en Ajustes). */
    fun reload() {
        if (!::app.isInitialized) return
        val s = AppSettings(app)
        style = Style.entries.getOrElse(s.engineSound) { Style.OFF }
        level = s.engineSoundLevel / 100f
        pops = s.engineSoundPops
    }

    /** «Probar»: un par de acelerones de 7 s aunque el coche esté parado (o apagado). */
    fun test() {
        reload()
        testStart = System.currentTimeMillis()
        testUntil = testStart + TEST_MS
    }

    /** rpm y km/h del acelerón de prueba en el instante [ms] desde que empezó. */
    internal fun testCurve(ms: Long): Pair<Float, Float> {
        val t = ms / 1000f
        fun ramp(a: Float, b: Float, from: Float, to: Float) = a + (b - a) * ((t - from) / (to - from)).coerceIn(0f, 1f)
        val rpm = when {
            t < 0.8f -> 850f
            t < 2.6f -> ramp(850f, 4300f, 0.8f, 2.6f)
            t < 3.9f -> ramp(4300f, 1100f, 2.6f, 3.9f)
            t < 4.4f -> 1100f
            t < 5.6f -> ramp(1100f, 3600f, 4.4f, 5.6f)
            else -> ramp(3600f, 850f, 5.6f, 7.0f)
        }
        val kmh = when {
            t < 2.6f -> ramp(0f, 45f, 0.8f, 2.6f)
            t < 4.4f -> 45f
            else -> ramp(45f, 70f, 4.4f, 5.6f)
        }
        return rpm to kmh
    }

    // ---------------------------------------------------------------- síntesis

    /** Biquad paso banda (RBJ, ganancia de pico constante). */
    internal class Band {
        var b0 = 0f; var b2 = 0f; var a1 = 0f; var a2 = 0f
        var x1 = 0f; var x2 = 0f; var y1 = 0f; var y2 = 0f
        fun set(f: Float, q: Float, sr: Float) {
            val w = 2 * PI.toFloat() * min(f, sr * 0.45f) / sr
            val alpha = sin(w) / (2 * q)
            val a0 = 1 + alpha
            b0 = alpha / a0; b2 = -alpha / a0
            a1 = -2 * kotlin.math.cos(w) / a0; a2 = (1 - alpha) / a0
        }
        fun step(x: Float): Float {
            val y = b0 * x + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return y
        }
    }

    private fun run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val am = app.getSystemService(AudioManager::class.java)
        val sr = am?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()?.takeIf { it in 22050..96000 } ?: 48000
        val block = 256
        var track: AudioTrack? = null
        val buf = FloatArray(block)
        val voice = Voice(sr)
        var slope = 0f          // rpm/s
        var kmhSlope = 0f
        var quietSince = System.currentTimeMillis()
        while (true) {
            val now = System.currentTimeMillis()
            val testing = now < testUntil
            val st = style
            val engine = ENGINES[st]
            // Lo que se quiere sonar ahora: rpm previstas, carga y volumen.
            var targetRpm = 0f
            var targetGain = 0f
            var targetLoad = 0f
            if (engine != null) {
                if (testing) {
                    val (r, k) = testCurve(now - testStart)
                    val (r2, k2) = testCurve(now - testStart + 50)
                    slope = (r2 - r) * 20f; kmhSlope = (k2 - k) * 20f
                    targetRpm = r
                    targetLoad = loadFor(slope, kmhSlope)
                    targetGain = level * gainFor(r, targetLoad, moving = true)
                } else {
                    val l = last; val p = prev
                    if (l != null && now - l.t < STALE_MS && l.rpm >= RUNNING_RPM) {
                        if (p != null && l.t - p.t in 20..400) {
                            val s = (l.rpm - p.rpm) / ((l.t - p.t) / 1000f)
                            slope += (s.coerceIn(-8000f, 8000f) - slope) * 0.5f
                            val ks = (l.kmh - p.kmh) / ((l.t - p.t) / 1000f)
                            kmhSlope += (ks.coerceIn(-30f, 30f) - kmhSlope) * 0.5f
                        }
                        // Extrapola desde la última lectura (como mucho 150 ms) y un poco por delante.
                        val ahead = min((now - l.t) / 1000f, 0.15f) + LEAD_S
                        targetRpm = (l.rpm + slope * ahead).coerceIn(RUNNING_RPM.toFloat(), 7000f)
                        targetLoad = loadFor(slope, kmhSlope)
                        val moving = l.kmh >= 3f || l.rpm > 1300f
                        targetGain = level * gainFor(targetRpm, targetLoad, moving)
                    }
                }
                // El asistente manda: callado mientras escucha, bajo mientras habla.
                val ap = VoiceAssistant.state.value.phase
                if (ap == AssistantPhase.LISTENING) targetGain = 0f
                else if (ap == AssistantPhase.ANSWERING) targetGain *= 0.35f
            }
            if (targetGain < 0.001f && voice.gain < 0.001f) {
                status = if (engine == null) "apagado" else "en espera (sin rpm o parado)"
                if (track != null && now - quietSince > 3000) {
                    runCatching { track!!.pause(); track!!.flush(); track!!.release() }
                    track = null
                }
                Thread.sleep(80)
                continue
            }
            quietSince = now
            if (track == null) {
                track = runCatching { openTrack(sr, block) }.getOrNull()
                if (track == null) { status = "sin salida de audio"; Thread.sleep(1000); continue }
                if (voice.rpm < 1f) voice.rpm = targetRpm
            }
            voice.render(buf, block, engine ?: ENGINES.getValue(Style.SPORT4), targetRpm, targetLoad, targetGain, slope, pops)
            status = "${st.label} · ${voice.rpm.toInt()} rpm · carga ${(voice.load * 100).toInt()} % · volumen ${(voice.gain * 100).toInt()} %" +
                if (testing) " · prueba" else ""
            val t = track ?: continue
            if (t.playState != AudioTrack.PLAYSTATE_PLAYING) runCatching { t.play() }
            val w = t.write(buf, 0, block, AudioTrack.WRITE_BLOCKING)
            if (w < 0) { runCatching { t.release() }; track = null }
        }
    }


    /**
     * El motor sintetizado: guarda su estado (fase del ciclo, filtros, fundidos) y rellena [buf]
     * con [n] muestras siguiendo las rpm, la carga y el volumen pedidos. Sin nada de Android: así se
     * puede renderizar en las pruebas a un WAV.
     */
    internal class Voice(private val sr: Int, seed: Long = System.nanoTime()) {
        private val bands = Array(3) { Band() }
        private val popBand = Band().apply { set(2200f, 1.6f, sr.toFloat()) }
        private val rnd = java.util.Random(seed)
        private var phase = 0f          // posición en el ciclo de 2 vueltas (0..1)
        var rpm = 0f                    // rpm suavizadas que suenan
        var load = 0f
        var gain = 0f                   // volumen actual (con fundidos)
        private var env = 0f            // golpe de la explosión
        private var popEnv = 0f
        private var bodyLp = 0f
        private var dcX = 0f
        private var dcY = 0f

        fun render(buf: FloatArray, block: Int, eng: Engine, targetRpm: Float, targetLoad: Float, targetGain: Float, slope: Float, pops: Boolean) {
            val dt = block / sr.toFloat()
            // Suavizado: rápido si caen las vueltas de golpe (cambio de marcha), suave si no.
            val tau = if (targetRpm < rpm - 250f) 0.018f else 0.045f
            rpm += (targetRpm - rpm) * (1 - exp(-dt / tau))
            load += (targetLoad - load) * (1 - exp(-dt / 0.12f))
            for (i in 0 until 3) {
                val r = eng.res[i]
                bands[i].set(r[0] + r[1] * rpm / 1000f * (0.6f + 0.6f * load), r[2], sr.toFloat())
            }
            val cycleHz = rpm / 120f       // ciclos de 4 tiempos por segundo
            val step = cycleHz / sr
            val decay = exp(-1f / (0.0028f * sr))
            val popDecay = exp(-1f / (0.012f * sr))
            val bodyK = 1 - exp(-2 * PI.toFloat() * min(cycleHz * eng.events.size * 2.2f, 900f) / sr)
            val drive = eng.drive * (0.7f + 0.6f * load)
            val norm = 1f / tanh(drive)
            val overrun = pops && slope < -700f && rpm > 1800f
            val gStep = (targetGain - gain) / block
            for (n in 0 until block) {
                val before = phase
                phase += step
                val wrapped = phase >= 1f
                if (wrapped) phase -= 1f
                // ¿Ha tocado alguna explosión en este paso?
                for (e in eng.events.indices) {
                    val pos = eng.events[e]
                    val hit = if (wrapped) (pos >= before || pos < phase) else (pos >= before && pos < phase)
                    if (hit) {
                        val j = 1f + eng.jitter * (rnd.nextFloat() * 2 - 1)
                        env = eng.gains[e] * j * (0.55f + 0.45f * load)
                        if (overrun && rnd.nextFloat() < 0.05f) popEnv = 0.5f + 0.5f * rnd.nextFloat()
                    }
                }
                val noise = rnd.nextFloat() * 2 - 1
                val x = env * (1f + eng.noise * noise)
                env *= decay
                var y = 0f
                for (i in 0 until 3) y += bands[i].step(x) * eng.res[i][3]
                bodyLp += (x - bodyLp) * bodyK
                y += bodyLp * eng.body
                if (popEnv > 0.001f) { y += popBand.step(noise * popEnv) * 1.4f; popEnv *= popDecay }
                y = tanh(y * drive) * norm
                // Quita la continua.
                val o = y - dcX + 0.995f * dcY
                dcX = y; dcY = o
                gain += gStep
                buf[n] = (o * gain * OUT).coerceIn(-1f, 1f)
            }
            gain = targetGain
        }
    }

    private fun openTrack(sr: Int, block: Int): AudioTrack {
        val min = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(max(min, block * 4 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
    }

    /** Carga estimada 0..1: lo que suben las vueltas o, al cambiar de marcha, lo que sigue subiendo la velocidad. */
    internal fun loadFor(rpmPerS: Float, kmhPerS: Float): Float =
        max((rpmPerS / 1300f).coerceIn(0f, 1f), (kmhPerS / 7f).coerceIn(0f, 1f))

    /**
     * Volumen relativo 0..1: un fondo discreto a velocidad constante, más al pisar y al subir de
     * vueltas. Parado al ralentí, nada.
     */
    internal fun gainFor(rpm: Float, load: Float, moving: Boolean): Float {
        if (!moving) return 0f
        val rev = ((rpm - 800f) / 3200f).coerceIn(0f, 1f)
        return (0.22f + 0.78f * load) * (0.45f + 0.55f * sqrt(rev))
    }

    private const val TEST_MS = 7_000L
    private const val STALE_MS = 600L
    private const val RUNNING_RPM = 450
    /** Lo que se adelanta el sonido a la última lectura: parte de lo que tarda en salir el audio. */
    private const val LEAD_S = 0.05f
    private const val OUT = 0.9f
}
