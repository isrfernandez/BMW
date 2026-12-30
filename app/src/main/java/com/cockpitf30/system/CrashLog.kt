package com.cockpitf30.system

import android.content.Context
import android.os.Process
import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * Cierres inesperados: guarda los últimos [KEEP] con su hora, la versión y el error, para Diagnóstico.
 *
 * Hasta la 1.0.138 solo se enteraba de los errores de Java. Ahora también de los del código nativo (vídeo, voz), que Android
 * deja en su registro de fallos, y de los que no dejan rastro (falta de memoria, app bloqueada): un latido cada
 * [BEAT_MS] apunta por dónde iba, y si al arrancar el último es de hace un momento, es que se cerró sola.
 */
object CrashLog {
    private const val FILE = "cierres.txt"
    private const val OLD_FILE = "ultimo_cierre.txt"
    private const val BEAT = "latido.txt"
    private const val SEP = "\n----\n"
    private const val KEEP = 4
    private const val BEAT_MS = 20_000L
    /** Reabierta antes de esto desde el último latido: se cerró sola, no es que se apagara el coche. */
    private const val REOPENED_MS = 150_000L

    @Volatile private var app: Context? = null
    private fun time(at: Long = System.currentTimeMillis()) = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale("es", "ES")).format(Date(at))
    private fun version(c: Context) = runCatching { c.packageManager.getPackageInfo(c.packageName, 0).versionName }.getOrNull()

    fun install(context: Context) {
        val app = context.applicationContext
        this.app = app
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                add(app, "${time()} · v${version(app)} · hilo ${thread.name} · ${where()}\n${trace(e, 25)}")
                File(app.filesDir, BEAT).delete()
            }
            previous?.uncaughtException(thread, e)
        }
        Thread({
            runCatching { lookBack(app) }
            while (true) { runCatching { beat(app) }; Thread.sleep(BEAT_MS) }
        }, "latido").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    /**
     * Para las tareas de fondo: un error suelto en una (un dato raro de Internet, un servicio que no contesta) cerraba la app
     * entera. Ahora se para solo esa tarea y queda apuntado.
     */
    fun guard(name: String) = CoroutineExceptionHandler { _, e ->
        android.util.Log.e("CrashLog", "fallo en $name", e)
        app?.let { c -> runCatching { add(c, "${time()} · v${version(c)} · fallo en «$name», la app siguió · ${where()}\n${trace(e, 14)}") } }
    }

    private fun trace(e: Throwable, lines: Int) = e.stackTraceToString().lineSequence().take(lines).joinToString("\n")

    private fun where(): String {
        val rt = Runtime.getRuntime()
        return "${FrameStats.screen}${FrameStats.page?.takeIf { FrameStats.screen == "Inicio" }?.let { " ($it)" }.orEmpty()} · " +
            "memoria ${(rt.totalMemory() - rt.freeMemory()) shr 20}+${android.os.Debug.getNativeHeapAllocatedSize() shr 20} MB · app abierta ${(SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()) / 1000} s"
    }

    private fun beat(c: Context) = File(c.filesDir, BEAT).writeText("${System.currentTimeMillis()}|${SystemClock.elapsedRealtime()}|${where()}")

    /** Al arrancar: ¿cómo acabó la vez anterior? */
    private fun lookBack(c: Context) {
        val crash = nativeCrash()
        val seen = c.getSharedPreferences("cockpit", Context.MODE_PRIVATE)
        val fresh = crash != null && crash.lineSequence().first() != seen.getString("last_native_crash", null)
        if (fresh) {
            seen.edit().putString("last_native_crash", crash!!.lineSequence().first()).apply()
            add(c, "${time()} · v${version(c)} · cierre del código nativo\n$crash")
        }
        val f = File(c.filesDir, BEAT)
        val b = runCatching { f.readText() }.getOrNull()?.split('|', limit = 3)?.takeIf { it.size == 3 }
        f.delete()
        if (b != null && !fresh) suddenEnd(b[0].toLong(), b[1].toLong(), System.currentTimeMillis(), SystemClock.elapsedRealtime(), installedAt(c))?.let { ago ->
            add(c, "${time(b[0].toLong())} · v${version(c)} · se cerró sin dejar error (memoria, bloqueo o la radio la cerró); reabierta $ago s después · ${b[2]}")
        }
    }

    private fun installedAt(c: Context) = runCatching { c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime }.getOrDefault(0L)

    /** Lógica pura (tests): segundos desde el último latido si la app se cerró sola; null si se apagó la radio o se instaló otra versión. */
    internal fun suddenEnd(beatAt: Long, beatUptime: Long, now: Long, uptime: Long, installedAt: Long): Long? {
        val ago = uptime - beatUptime
        return if (ago in 0..REOPENED_MS && installedAt < beatAt && now >= beatAt) ago / 1000 else null
    }

    /** El último fallo nativo de esta app que guarda Android (cada app ve solo los suyos). */
    private fun nativeCrash(): String? {
        val p = ProcessBuilder("logcat", "-b", "crash", "-d", "-v", "time", "-t", "400").redirectErrorStream(true).start()
        val lines = p.inputStream.bufferedReader().readLines()
        return pickNative(lines)
    }

    /** Lógica pura (tests): el último bloque «*** ***» del registro, sin la morralla. */
    internal fun pickNative(lines: List<String>): String? {
        val from = lines.indexOfLast { "*** *** ***" in it }.takeIf { it >= 0 } ?: return null
        val useful = lines.drop(from + 1).filter { l -> listOf("signal ", "Abort message", "name: ", " #0", " #1").any { it in l } }.take(16)
        return if (useful.isEmpty()) null else useful.joinToString("\n") { it.replace(Regex("""\s+F/DEBUG\s*\(\s*\d+\):"""), "") }
    }

    @Synchronized private fun add(c: Context, entry: String) {
        File(c.filesDir, FILE).writeText((listOf(entry.trim()) + entries(c)).take(KEEP).joinToString(SEP))
        File(c.filesDir, OLD_FILE).delete()
    }

    private fun entries(c: Context): List<String> =
        runCatching { File(c.filesDir, FILE).takeIf { it.exists() }?.readText()?.split(SEP) }.getOrNull().orEmpty().filter { it.isNotBlank() } +
            listOfNotNull(runCatching { File(c.filesDir, OLD_FILE).takeIf { it.exists() }?.readText() }.getOrNull())

    /** Los guardados, el más reciente primero; null si no hay ninguno. */
    @Synchronized fun last(context: Context): String? = entries(context).takeIf { it.isNotEmpty() }?.joinToString("\n\n")

    @Synchronized fun clear(context: Context) { runCatching { File(context.filesDir, FILE).delete(); File(context.filesDir, OLD_FILE).delete() } }
}
