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
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Sonido deportivo por los altavoces (1.0.122; síntesis por armónicos y estilo eléctrico en la 1.0.123), como el «Active Sound Design» de BMW: un motor
 * sintetizado en tiempo real que sigue las revoluciones que manda la caja CAN. No son grabaciones:
 * es la suma de los armónicos del ciclo del motor con la forma de las resonancias del escape (ver
 * [Engine]), así que el tono sale exacto a cualquier régimen y sin saltos.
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

    /** Estilos de Ajustes › Conducción (el índice se guarda: los nuevos van al final). */
    enum class Style(val label: String) { OFF("Apagado"), SPORT4("Deportivo"), INLINE6("6 en línea"), V8("V8"), ELECTRIC("Eléctrico"), LEGEND("Leyenda") }

    /**
     * Cómo suena cada motor (1.0.123). El sonido es la suma de los armónicos del ciclo de 4 tiempos
     * (rpm/120 Hz): pesan los múltiplos de la frecuencia de explosión ([cylinders]); los de media
     * explosión ([half]) dan el retumbe (en el V8 de cigüeñal cruzado, el borboteo) y el resto
     * ([rough]) la aspereza. La forma la dan las resonancias del escape ([formants]: Hz, Hz más por
     * cada 1000 rpm, anchura en octavas, ganancia), casi todo entre 100 y 500 Hz: ahí está el gruñido
     * y ahí lo reproduce cualquier altavoz (antes eran chasquidos regulares: por un altavoz sin
     * graves sonaba a mosquito).
     */
    internal class Engine(
        val cylinders: Int,
        val half: Float,
        val rough: Float,
        val formants: Array<FloatArray>,
        val bass: Float,
        val breath: Float,
        val drive: Float,
        val electric: Boolean = false,
        val music: Boolean = false,
    )

    internal val ENGINES = mapOf(
        // El 318d con algo más de garra: 4 en línea, gruñido grave y algo áspero.
        Style.SPORT4 to Engine(
            4, half = 0.40f, rough = 0.10f,
            formants = arrayOf(floatArrayOf(150f, 14f, 0.75f, 1.0f), floatArrayOf(420f, 30f, 0.45f, 0.30f)),
            bass = 0.55f, breath = 0.22f, drive = 1.5f,
        ),
        // 6 en línea: suave y redondo, más metálico arriba.
        Style.INLINE6 to Engine(
            6, half = 0.22f, rough = 0.05f,
            formants = arrayOf(floatArrayOf(210f, 20f, 0.7f, 1.0f), floatArrayOf(640f, 45f, 0.45f, 0.40f)),
            bass = 0.40f, breath = 0.15f, drive = 1.3f,
        ),
        // V8 de cigüeñal cruzado: mucho retumbe a media explosión.
        Style.V8 to Engine(
            8, half = 0.75f, rough = 0.20f,
            formants = arrayOf(floatArrayOf(125f, 10f, 0.8f, 1.0f), floatArrayOf(360f, 25f, 0.5f, 0.35f)),
            bass = 0.70f, breath = 0.25f, drive = 1.7f,
        ),
        // Eléctrico: silbido que sube con la velocidad; solo al acelerar de bajas a medias vueltas.
        Style.ELECTRIC to Engine(0, 0f, 0f, emptyArray(), 0f, 0.05f, 1.1f, electric = true),
        // Leyenda: no imita un motor; es música que sube con la velocidad y se abre al acelerar.
        Style.LEGEND to Engine(0, 0f, 0f, emptyArray(), 0f, 0f, 1.2f, music = true),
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

    /** Milisegundos desde la última trama de rpm y velocidad de la caja. */
    fun sampleAgeMs(): Long = System.currentTimeMillis() - lastCan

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
        CoroutineScope(SupervisorJob() + Dispatchers.Default + com.cockpitf30.system.CrashLog.guard("sonido del motor")).launch {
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
            var targetKmh = 0f
            var targetGain = 0f
            var targetLoad = 0f
            if (engine != null) {
                if (testing) {
                    val (r, k) = testCurve(now - testStart)
                    val (r2, k2) = testCurve(now - testStart + 50)
                    slope = (r2 - r) * 20f; kmhSlope = (k2 - k) * 20f
                    targetRpm = r
                    targetKmh = k
                    targetLoad = loadFor(slope, kmhSlope)
                    targetGain = level * styleGain(engine, r, targetLoad, moving = true)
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
                        targetKmh = max(0f, l.kmh + kmhSlope * ahead)
                        targetLoad = loadFor(slope, kmhSlope)
                        val moving = l.kmh >= 3f || l.rpm > 1300f
                        targetGain = level * styleGain(engine, targetRpm, targetLoad, moving)
                    }
                }
                // El asistente manda: callado mientras escucha, bajo mientras habla.
                val ap = VoiceAssistant.state.value.phase
                if (ap == AssistantPhase.LISTENING) { targetGain = 0f; voice.gain *= 0.8f }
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
            voice.render(buf, block, engine ?: ENGINES.getValue(Style.SPORT4), targetRpm, targetKmh, targetLoad, targetGain, slope, pops)
            status = "${st.label} · ${voice.rpm.toInt()} rpm · carga ${(voice.load * 100).toInt()} % · volumen ${(voice.gain * 100).toInt()} %" +
                if (testing) " · prueba" else ""
            val t = track ?: continue
            if (t.playState != AudioTrack.PLAYSTATE_PLAYING) runCatching { t.play() }
            val w = t.write(buf, 0, block, AudioTrack.WRITE_BLOCKING)
            if (w < 0) { runCatching { t.release() }; track = null }
        }
    }


    /**
     * El motor sintetizado: guarda su estado (fase del ciclo, armónicos, filtros, fundidos) y rellena
     * [buf] con [block] muestras siguiendo las rpm, la velocidad, la carga y el volumen pedidos. Sin
     * nada de Android: así se puede renderizar en las pruebas a un WAV.
     */
    internal class Voice(private val sr: Int, seed: Long = System.nanoTime()) {
        private val rnd = java.util.Random(seed)
        private var phase = 0.0                 // posición en el ciclo de 2 vueltas (0..1)
        private var ePhase = 0.0                // fase del silbido eléctrico
        private var t = 0.0
        var rpm = 0f                            // rpm suavizadas que suenan
        var kmh = 0f
        var load = 0f
        var gain = 0f                           // volumen actual (con fundidos)
        private val amp = FloatArray(MAX_H + 1)       // amplitud de cada armónico (la que suena)
        private val target = FloatArray(MAX_H + 1)
        private val walk = FloatArray(MAX_H + 1)      // deriva lenta de cada armónico: lo hace vivo
        private val offset = FloatArray(MAX_H + 1) { rnd.nextFloat() }
        private var wobble = 0f
        private var lastFire = -1
        private var popEnv = 0f
        private var nHp = 0f; private var nLp = 0f; private var nLp2 = 0f
        private var pLp = 0f; private var pHp = 0f
        private var dcX = 0f; private var dcY = 0f

        fun render(buf: FloatArray, block: Int, eng: Engine, targetRpm: Float, targetKmh: Float, targetLoad: Float, targetGain: Float, slope: Float, pops: Boolean) {
            val dt = block / sr.toFloat()
            // Suavizado: rápido si caen las vueltas de golpe (cambio de marcha), suave si no.
            val tau = if (targetRpm < rpm - 250f) 0.018f else 0.045f
            rpm += (targetRpm - rpm) * (1 - exp(-dt / tau))
            kmh += (targetKmh - kmh) * (1 - exp(-dt / 0.08f))
            load += (targetLoad - load) * (1 - exp(-dt / 0.12f))
            // Fundidos: sube en unos 80 ms y baja en 250 (antes saltaba en un bloque de 5 ms y chascaba).
            val g0 = gain
            val g1 = gain + (targetGain - gain) * (1 - exp(-dt / (if (targetGain > gain) (if (eng.music) 0.35f else 0.08f) else if (eng.music) 1.8f else 0.25f)))
            val gStep = (g1 - g0) / block
            if (eng.music) renderMusic(buf, block, g0, gStep)
            else if (eng.electric) renderElectric(buf, block, eng, g0, gStep)
            else renderEngine(buf, block, eng, g0, gStep, slope, pops)
            gain = if (targetGain == 0f && g1 < 0.0005f) 0f else g1
        }

        private fun renderEngine(buf: FloatArray, block: Int, eng: Engine, g0: Float, gStep: Float, slope: Float, pops: Boolean) {
            wobble = (wobble + (rnd.nextFloat() * 2 - 1) * 0.25f) * 0.92f
            val cycleHz = rpm / 120f * (1f + 0.004f * wobble)
            val n = eng.cylinders
            val halfN = max(1, n / 2)
            val top = min(MAX_H, (MAX_F / max(cycleHz, 1f)).toInt())
            val cut = 420f + 650f * load + 0.06f * rpm
            var sum = 0f
            for (m in 1..MAX_H) {
                if (m > top) { target[m] = 0f; continue }
                val f = m * cycleHz
                val w = when { m % n == 0 -> 1f; m % halfN == 0 -> eng.half; else -> eng.rough }
                var env = eng.bass / sqrt(1f + (f / 85f).let { it * it * it * it })
                for (fo in eng.formants) {
                    val center = fo[0] + fo[1] * rpm / 1000f
                    val o = (ln(f / center) / LN2) / fo[2]
                    env += fo[3] * exp(-0.5f * o * o)
                }
                val hi = 1f / (1f + (f / cut).let { it * it * it * it })
                walk[m] = (walk[m] + (rnd.nextFloat() * 2 - 1) * 0.2f) * 0.9f
                val a = w * env * hi * (1f + (if (m % n == 0) 0.15f else 0.45f) * walk[m])
                target[m] = max(0f, a)
                sum += target[m] * target[m]
            }
            val norm = if (sum > 0f) 0.42f / sqrt(sum) else 0f
            for (m in 1..MAX_H) target[m] *= norm
            val step = cycleHz / sr
            val drive = eng.drive * (0.8f + 0.5f * load)
            val dnorm = 1f / tanh(drive)
            val overrun = pops && slope < -700f && rpm > 1800f
            val popDecay = exp(-1f / (0.015f * sr))
            val nA = 1 - exp(-2 * PI.toFloat() * 520f / sr)
            val nH = 1 - exp(-2 * PI.toFloat() * 110f / sr)
            val pA = 1 - exp(-2 * PI.toFloat() * 2600f / sr)
            val pH = 1 - exp(-2 * PI.toFloat() * 700f / sr)
            val top2 = min(MAX_H, top + 1)
            for (i in 0 until block) {
                val k = (i + 1).toFloat() / block
                phase += step
                if (phase >= 1.0) phase -= 1.0
                var y = 0f
                for (m in 1..top2) {
                    val a = amp[m] + (target[m] - amp[m]) * k
                    if (a < 1e-5f) continue
                    val p = m * phase + offset[m]
                    y += a * SIN[((p - kotlin.math.floor(p)) * TABLE).toInt() and (TABLE - 1)]
                }
                // Soplido del escape: ruido grave que late con cada explosión.
                val fireAngle = phase * n
                val pulse = kotlin.math.cos(2 * PI * (fireAngle - kotlin.math.floor(fireAngle))).toFloat().let { if (it > 0) it * it else 0f }
                val noise = rnd.nextFloat() * 2 - 1
                nLp += (noise - nLp) * nA
                nLp2 += (nLp - nLp2) * nA
                nHp += (nLp2 - nHp) * nH
                y += (nLp2 - nHp) * 3f * pulse * eng.breath * (0.4f + 0.6f * load)
                // Petardeo: en alguna explosión al soltar gas desde arriba.
                val fire = fireAngle.toInt()
                if (fire != lastFire) {
                    lastFire = fire
                    if (overrun && rnd.nextFloat() < 0.05f) popEnv = 0.5f + 0.5f * rnd.nextFloat()
                }
                if (popEnv > 0.001f) {
                    pLp += (noise - pLp) * pA
                    pHp += (pLp - pHp) * pH
                    y += (pLp - pHp) * 2.2f * popEnv
                    popEnv *= popDecay
                }
                y = tanh(y * drive) * dnorm
                val o = y - dcX + 0.995f * dcY
                dcX = y; dcY = o
                buf[i] = (o * (g0 + gStep * (i + 1)) * OUT).coerceIn(-1f, 1f)
            }
            for (m in 1..MAX_H) amp[m] = target[m]
        }

        // ------------------------------------------------------------ Leyenda (1.0.124)

        private val padPhase = DoubleArray(8)          // 4 notas × 2 osciladores algo desafinados
        private val padHz = FloatArray(4)
        private var subPhase = 0.0
        private var chord = -1
        private var padLp1 = 0f; private var padLp2 = 0f
        private val bellHz = FloatArray(4)
        private val bellEnv = FloatArray(4)
        private val bellPhase = DoubleArray(4)
        private var bellNext = 0
        private var bellTimer = 0f
        private var arpStep = 0
        private val combs by lazy { COMB.map { FloatArray((it * sr / 44100f).toInt()) } }
        private val combPos = IntArray(4)
        private val combLp = FloatArray(4)
        private val aps by lazy { ALLPASS.map { FloatArray((it * sr / 44100f).toInt()) } }
        private val apPos = IntArray(2)

        /**
         * Banda sonora que se compone sola al conducir: un colchón de cuerdas que sube de acorde con
         * la velocidad (re menor, si bemol, fa, do: la progresión épica de las bandas sonoras), con
         * deslizamiento lento entre acordes; al pisar se abre y brilla, y caen notas de campana en
         * arpegio, más seguidas cuanto más aceleras. Todo con reverberación de sala grande.
         */
        private fun renderMusic(buf: FloatArray, block: Int, g0: Float, gStep: Float) {
            val dt = block / sr.toFloat()
            // Acorde según la velocidad (cada 18 km/h el siguiente), con un margen para no ir y volver.
            val want = ((kmh / 18f).toInt()) % CHORDS.size
            if (chord < 0) { chord = want; for (v in 0 until 4) padHz[v] = noteHz(CHORDS[chord][v]) }
            else if (want != chord && abs(kmh - (kmh / 18f).toInt() * 18f) > 2f) chord = want
            // Cambio de acorde ligado (150 ms): más lento sonaba a sirena.
            val glide = 1 - exp(-dt / 0.15f)
            for (v in 0 until 4) padHz[v] += (noteHz(CHORDS[chord][v]) - padHz[v]) * glide
            val cut = 380f + 2300f * load + 6f * kmh
            val a1 = 1 - exp(-2 * PI.toFloat() * cut / sr)
            // Arpegio de campanas: de 1,5 a 6 notas por segundo según lo que pisas.
            if (load > 0.25f) {
                bellTimer -= dt
                if (bellTimer <= 0f) {
                    bellTimer = 1f / (1.5f + 4.5f * load)
                    val seq = ARP[arpStep++ % ARP.size]
                    bellHz[bellNext] = noteHz(CHORDS[chord][seq] + 12)
                    bellEnv[bellNext] = 0.5f + 0.5f * load
                    bellPhase[bellNext] = 0.0
                    bellNext = (bellNext + 1) % 4
                }
            } else bellTimer = 0f
            val bellDecay = exp(-1f / (0.8f * sr))
            for (i in 0 until block) {
                // Colchón: dientes de sierra suaves (5 armónicos) con dos osciladores por nota.
                var pad = 0f
                for (v in 0 until 4) for (d in 0 until 2) {
                    val k = v * 2 + d
                    padPhase[k] += padHz[v] * (if (d == 0) 0.9985 else 1.0015) / sr
                    val p = padPhase[k]
                    var s = 0f
                    for (h in 1..5) s += tab(h * p) / h
                    pad += s
                }
                padLp1 += (pad * 0.11f - padLp1) * a1
                padLp2 += (padLp1 - padLp2) * a1
                subPhase += padHz[0] * 0.5 / sr
                var y = padLp2 + 0.22f * tab(subPhase)
                for (b in 0 until 4) {
                    if (bellEnv[b] < 0.0005f) continue
                    bellPhase[b] += bellHz[b].toDouble() / sr
                    y += bellEnv[b] * 0.22f * (tab(bellPhase[b]) + 0.3f * tab(2.76 * bellPhase[b]))
                    bellEnv[b] *= bellDecay
                }
                // Reverberación (Schroeder: 4 peines con amortiguación y 2 pasatodos).
                var wet = 0f
                for (c in 0 until 4) {
                    val line = combs[c]; val pos = combPos[c]
                    val out = line[pos]
                    combLp[c] += (out - combLp[c]) * 0.35f
                    line[pos] = y + combLp[c] * 0.84f
                    combPos[c] = (pos + 1) % line.size
                    wet += out
                }
                wet *= 0.25f
                for (a in 0 until 2) {
                    val line = aps[a]; val pos = apPos[a]
                    val d = line[pos]
                    val o = -0.5f * wet + d
                    line[pos] = wet + 0.5f * d
                    apPos[a] = (pos + 1) % line.size
                    wet = o
                }
                val mix = tanh((0.7f * y + 0.55f * wet) * 1.2f)
                buf[i] = (mix * (g0 + gStep * (i + 1)) * OUT).coerceIn(-1f, 1f)
            }
        }

        private fun tab(p: Double): Float = SIN[((p - kotlin.math.floor(p)) * TABLE).toInt() and (TABLE - 1)]

        /** Silbido eléctrico: el tono sube con la velocidad (sin escalones al cambiar de marcha). */
        private fun renderElectric(buf: FloatArray, block: Int, eng: Engine, g0: Float, gStep: Float) {
            val f0 = 150f + 10.5f * kmh
            val air = 1 - exp(-2 * PI.toFloat() * 3500f / sr)
            for (i in 0 until block) {
                t += 1.0 / sr
                val vib = 1.0 + 0.004 * sin(2 * PI * 5.5 * t)
                ePhase += f0 * vib / sr
                val p = ePhase
                fun s(k: Double): Float = SIN[(((k * p) - kotlin.math.floor(k * p)) * TABLE).toInt() and (TABLE - 1)]
                var y = 0.55f * s(1.0) + (0.12f + 0.15f * load) * s(2.0) + 0.08f * s(3.0) + 0.30f * s(0.5) + 0.06f * s(2.73)
                val noise = rnd.nextFloat() * 2 - 1
                nLp += (noise - nLp) * air
                y += nLp * eng.breath
                y = tanh(y * eng.drive) / tanh(eng.drive)
                buf[i] = (y * 0.8f * (g0 + gStep * (i + 1)) * OUT).coerceIn(-1f, 1f)
            }
        }
    }

    private const val MAX_H = 48
    private const val MAX_F = 1500f
    private const val TABLE = 4096
    private val LN2 = ln(2f)
    private val SIN = FloatArray(TABLE) { sin(2 * PI * it / TABLE).toFloat() }

    /**
     * Volumen del eléctrico: solo al acelerar y de bajas a medias vueltas (unas 1000 a 3200 rpm);
     * a velocidad constante o arriba, nada.
     */
    internal fun electricGain(rpm: Float, load: Float, moving: Boolean): Float {
        if (!moving || load <= 0f) return 0f
        fun smooth(a: Float, b: Float, x: Float) = ((x - a) / (b - a)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        return Math.pow(load.toDouble(), 0.7).toFloat() * smooth(900f, 1300f, rpm) * (1f - smooth(2800f, 3400f, rpm))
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

    internal fun styleGain(e: Engine, rpm: Float, load: Float, moving: Boolean) = when {
        e.music -> musicGain(rpm, load, moving)
        e.electric -> electricGain(rpm, load, moving)
        else -> gainFor(rpm, load, moving)
    }

    /** Volumen de Leyenda: crece al acelerar (desde unas 1000 rpm) y se apaga despacio al soltar. */
    internal fun musicGain(rpm: Float, load: Float, moving: Boolean): Float {
        if (!moving || load <= 0f) return 0f
        val on = ((rpm - 900f) / 400f).coerceIn(0f, 1f)
        return Math.pow(load.toDouble(), 0.6).toFloat() * on * on * (3 - 2 * on)
    }

    /** Hz de la nota a [semi] semitonos de re 3. */
    private fun noteHz(semi: Int): Float = (146.83 * Math.pow(2.0, semi / 12.0)).toFloat()

    /** Re menor, si bemol, fa y do: cada acorde en 4 notas (semitonos desde re 3). */
    private val CHORDS = arrayOf(intArrayOf(0, 7, 12, 15), intArrayOf(-4, 3, 8, 12), intArrayOf(3, 10, 15, 19), intArrayOf(-2, 5, 10, 14))
    private val ARP = intArrayOf(0, 1, 2, 3, 2, 1)
    private val COMB = intArrayOf(1557, 1617, 1491, 1422)
    private val ALLPASS = intArrayOf(556, 441)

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
