package com.cockpitf30.system

import android.app.Activity
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import com.cockpitf30.assistant.AssistantPhase
import com.cockpitf30.assistant.VoiceAssistant
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Fluidez medida en la propia radio (Diagnóstico › Fluidez): cuántos fotogramas tardan más de lo
 * que permite la pantalla, en el último minuto y desde que arrancó la app, y la memoria usada.
 * Usa los FrameMetrics de Android: solo cuenta los fotogramas que se dibujan, en su propio
 * hilo, sin coste apreciable.
 *
 * 1.0.138: además, por pantalla y por causa ([FrameLog]), el procesador que gasta la app y en qué estaba el hilo
 * principal cuando se quedaba parado (dos miradas por segundo, solo con la app dibujando).
 */
object FrameStats {
    @Volatile var frames = 0L; private set
    @Volatile var slow = 0L; private set   // > 34 ms (se pierde al menos un fotograma a 30 fps)
    @Volatile var frozen = 0L; private set // > 100 ms (tirón claro)
    @Volatile var worstMs = 0L; private set
    private val minute = ArrayDeque<Pair<Long, Long>>() // (hora, duración ms) de los lentos
    @Volatile var installed = false; private set

    /** Pantalla a la vista (la pone MainActivity) y, en el Inicio, la página del cuadro. */
    @Volatile var screen = "Inicio"
    @Volatile var page: String? = null

    private val log = FrameLog()
    private val stuck = HashMap<String, Int>()
    @Volatile private var lastFrameAt = 0L
    private val phases = intArrayOf(
        FrameMetrics.UNKNOWN_DELAY_DURATION, FrameMetrics.INPUT_HANDLING_DURATION, FrameMetrics.ANIMATION_DURATION, FrameMetrics.LAYOUT_MEASURE_DURATION,
        FrameMetrics.DRAW_DURATION, FrameMetrics.SYNC_DURATION, FrameMetrics.COMMAND_ISSUE_DURATION, FrameMetrics.SWAP_BUFFERS_DURATION,
    )

    private fun where(): String {
        val what = when {
            VoiceAssistant.state.value.phase == AssistantPhase.ANSWERING -> ", hablando"
            VoiceAssistant.state.value.phase == AssistantPhase.LISTENING -> ", escuchando"
            else -> ""
        }
        val card = if (com.cockpitf30.nav.RouteAlerts.current.value != null) ", con tarjeta" else ""
        return screen + (page?.takeIf { screen == "Inicio" }?.let { " ($it)" } ?: "") + what + card
    }

    fun install(activity: Activity) {
        if (installed) return
        installed = true
        val thread = HandlerThread("fluidez").apply { start() }
        val handler = Handler(thread.looper)
        val split = LongArray(phases.size)
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ ->
            val ms = m.getMetric(FrameMetrics.TOTAL_DURATION) / 1_000_000
            val now = System.currentTimeMillis()
            lastFrameAt = now
            frames++
            // El primero de cada ventana incluye montarla entera: no dice nada de la fluidez.
            if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) != 1L) {
                for (i in phases.indices) split[i] = m.getMetric(phases[i]) / 1_000_000
                log.frame(now, where(), ms, split)
            }
            if (ms > FrameLog.SLOW_MS) {
                slow++
                if (ms > FrameLog.FROZEN_MS) frozen++
                if (ms > worstMs) worstMs = ms
                synchronized(minute) {
                    minute.addLast(now to ms)
                    while (minute.isNotEmpty() && now - minute.first().first > 60_000) minute.removeFirst()
                }
            }
        }
        runCatching { activity.window.addOnFrameMetricsAvailableListener(listener, handler) }
        handler.post(object : Runnable {
            var cpu = android.os.Process.getElapsedCpuTime()
            var wall = SystemClock.elapsedRealtime()
            override fun run() {
                val c = android.os.Process.getElapsedCpuTime(); val w = SystemClock.elapsedRealtime()
                if (w > wall && drawing()) log.cpu(where(), c - cpu, w - wall)
                cpu = c; wall = w
                handler.postDelayed(this, CPU_EVERY_MS)
            }
        })
        Thread({ watchMain() }, "fluidez-vigia").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    private fun drawing() = System.currentTimeMillis() - lastFrameAt < 2_000

    /** Dos veces por segundo mira si el hilo principal contesta; si tarda, apunta qué estaba haciendo. */
    private fun watchMain() {
        val main = Looper.getMainLooper()
        val h = Handler(main)
        while (true) {
            Thread.sleep(LOOK_EVERY_MS)
            if (!drawing()) continue
            val done = CountDownLatch(1)
            h.post { done.countDown() }
            if (done.await(STUCK_MS, TimeUnit.MILLISECONDS)) continue
            val at = place(main.thread.stackTrace)
            synchronized(stuck) { if (at in stuck || stuck.size < 60) stuck[at] = (stuck[at] ?: 0) + 1 }
            done.await(5, TimeUnit.SECONDS)
        }
    }

    /** Lo que hacía el hilo principal: la espera a la gráfica, o la línea de la app (y si no hay, la de Android). */
    internal fun place(stack: Array<StackTraceElement>): String {
        if (stack.any { it.methodName == "nSyncAndDrawFrame" }) return "esperando a la gráfica"
        if (stack.firstOrNull()?.methodName == "nativePollOnce") return "libre al mirar"
        val top = stack.firstOrNull() ?: return "?"
        val own = stack.firstOrNull { it.className.startsWith("com.cockpitf30") }
        fun name(e: StackTraceElement) = "${e.className.substringAfterLast('.')}.${e.methodName}:${e.lineNumber}"
        return if (own == null || own === top) name(top) else "${name(own)} › ${name(top)}"
    }

    /** Hilos que más procesador llevan gastado desde que arrancó la app, juntando los que se llaman igual. */
    private fun threads(): String = runCatching {
        val tick = android.system.Os.sysconf(android.system.OsConstants._SC_CLK_TCK).coerceAtLeast(1)
        val by = HashMap<String, Long>()
        java.io.File("/proc/self/task").listFiles()?.forEach { t ->
            val s = runCatching { java.io.File(t, "stat").readText() }.getOrNull() ?: return@forEach
            val name = s.substringAfter('(').substringBeforeLast(')').trimEnd { it.isDigit() || it in "-_:# " }
            val f = s.substringAfterLast(')').trim().split(' ')
            by[name] = (by[name] ?: 0) + (f[11].toLong() + f[12].toLong())
        }
        val all = android.os.Process.getElapsedCpuTime().coerceAtLeast(1)
        by.entries.sortedByDescending { it.value }.take(7).joinToString(" · ") { "${it.key} ${it.value * 1000 / tick * 100 / all} %" }
    }.getOrDefault("?")

    /** [full]: también el reparto entre hilos, que cuesta leerlo (solo para el informe). */
    fun summary(full: Boolean = false): List<String> {
        val now = System.currentTimeMillis()
        val last = synchronized(minute) { minute.filter { now - it.first <= 60_000 } }
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        val maxMb = rt.maxMemory() / (1024 * 1024)
        val pct = if (frames > 0) slow * 100.0 / frames else 0.0
        val time = java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val held = synchronized(stuck) { stuck.entries.sortedByDescending { it.value }.take(8).map { "${it.value} × ${it.key}" } }
        return listOf(
            "Último minuto: ${last.size} fotogramas lentos" + (last.maxOfOrNull { it.second }?.let { " (peor $it ms)" } ?: ""),
            "Desde el arranque: $frames fotogramas · lentos $slow (${"%.1f".format(pct)} %) · tirones >100 ms $frozen · peor $worstMs ms",
        ) + log.lines { time.format(Date(it)) } + listOfNotNull(
            held.takeIf { it.isNotEmpty() }?.let { "Hilo principal parado más de $STUCK_MS ms: " + it.joinToString(" · ") },
            if (full) "Reparto del procesador entre hilos: ${threads()}" else null,
            "Memoria de la app: $usedMb MB de $maxMb MB",
        )
    }

    private const val CPU_EVERY_MS = 10_000L
    private const val LOOK_EVERY_MS = 500L
    private const val STUCK_MS = 120L
}
