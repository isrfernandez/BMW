package com.cockpitf30.system

import kotlin.math.roundToInt

/**
 * 1.0.138: las cuentas de la fluidez por sitio (pantalla, y qué pasaba en ella), sin Android para poder probarlas.
 * Cada fotograma llega con lo que ha tardado y su reparto en fases, así el informe dice qué pantalla va lenta y por qué.
 */
class FrameLog {
    /** Fases de un fotograma, en el orden de Android, dichas para que se entiendan. */
    enum class Phase(val label: String) {
        BUSY("la app estaba ocupada con otra cosa"), INPUT("atender un toque"), COMPOSE("animar y rehacer la pantalla"), LAYOUT("colocar elementos"),
        DRAW("preparar el dibujo"), SYNC("subir imágenes a la gráfica"), GPU("dibujar en la gráfica"), SWAP("esperar turno de la pantalla"),
    }

    class Spot(val name: String) {
        var frames = 0L; var slow = 0L; var frozen = 0L
        var totalMs = 0L
        /** Tiempo con este sitio a la vista (los huecos sin dibujar cuentan como mucho un segundo). */
        var seenMs = 0L
        var worstMs = 0L; var worstAt = 0L
        /** Lo que se ha llevado cada fase en los fotogramas lentos. */
        val slowBy = LongArray(Phase.entries.size)
        /** Milisegundos perdidos por ir tarde: ordena la lista por lo que más se nota. */
        var lostMs = 0L
        var cpuMs = 0L; var cpuWallMs = 0L
    }

    class Worst(val at: Long, val ms: Long, val spot: String, val why: Phase?)

    private val spots = LinkedHashMap<String, Spot>()
    private val worst = ArrayList<Worst>()
    private var last: String? = null
    private var lastAt = 0L

    private fun spot(name: String) = spots.getOrPut(name) { Spot(name) }

    @Synchronized fun frame(at: Long, name: String, ms: Long, phases: LongArray) {
        val s = spot(name)
        if (last == name) s.seenMs += (at - lastAt).coerceIn(0, 1_000)
        last = name; lastAt = at
        s.frames++; s.totalMs += ms
        if (ms <= SLOW_MS) return
        s.slow++; s.lostMs += ms - SLOW_MS
        for (i in s.slowBy.indices) s.slowBy[i] += phases.getOrElse(i) { 0L }
        if (ms > s.worstMs) { s.worstMs = ms; s.worstAt = at }
        if (ms <= FROZEN_MS) return
        s.frozen++
        // Un mismo atasco da varios fotogramas malos seguidos: cuenta el peor de cada par de segundos.
        val near = worst.indexOfFirst { at - it.at in 0..2_000 }
        if (near >= 0) { if (worst[near].ms >= ms) return; worst.removeAt(near) }
        worst += Worst(at, ms, name, phases.indices.maxByOrNull { phases[it] }?.let { Phase.entries.getOrNull(it) })
        if (worst.size > KEEP_WORST) worst.remove(worst.minBy { it.ms })
    }

    @Synchronized fun cpu(name: String, cpuMs: Long, wallMs: Long) { spot(name).let { it.cpuMs += cpuMs; it.cpuWallMs += wallMs } }

    @Synchronized fun lines(clock: (Long) -> String): List<String> {
        val seen = spots.values.filter { it.frames >= MIN_FRAMES }.sortedByDescending { it.lostMs }
        if (seen.isEmpty()) return listOf("Por pantalla: aún no hay bastantes fotogramas.")
        val out = ArrayList<String>()
        val bad = seen.first()
        out += if (bad.slow * 20 < bad.frames) "Ninguna pantalla va lenta: en todas, menos de 1 de cada 20 fotogramas llega tarde."
        else "La que más lo nota: ${bad.name}, sobre todo por ${reasons(bad, 2)}."
        out += "Por pantalla (primero, donde más tiempo se pierde):"
        seen.forEach { s ->
            val fps = if (s.seenMs > 0) (s.frames * 1000f / s.seenMs).roundToInt() else 0
            out += "· ${s.name}: ${duration(s.seenMs)}, $fps por segundo, media ${s.totalMs / s.frames} ms, lentos ${pct(s.slow, s.frames)}, tirones ${pct(s.frozen, s.frames)}" +
                (if (s.worstMs > 0) ", peor ${s.worstMs} ms (${clock(s.worstAt)})" else "") +
                (if (s.cpuWallMs > 0) ", procesador ${pct(s.cpuMs, s.cpuWallMs)} de un núcleo" else "") +
                (if (s.slow > 0) ". Lo que pesa: ${reasons(s, 3)}" else "")
        }
        if (worst.isNotEmpty()) out += "Peores momentos: " + worst.sortedByDescending { it.ms }.joinToString(" · ") {
            "${clock(it.at)} ${it.ms} ms en ${it.spot}" + (it.why?.let { w -> " (${w.label})" } ?: "")
        }
        return out
    }

    private fun reasons(s: Spot, n: Int): String {
        val sum = s.slowBy.sum().coerceAtLeast(1)
        val top = s.slowBy.indices.sortedByDescending { s.slowBy[it] }.take(n).filterIndexed { i, p -> i == 0 || s.slowBy[p] * 10 >= sum }
        return top.joinToString(", ") { "${Phase.entries[it].label} (${pct(s.slowBy[it], sum)})" }
    }

    private fun pct(a: Long, b: Long) = "${(a * 100f / b.coerceAtLeast(1)).roundToInt()} %"
    private fun duration(ms: Long) = if (ms < 90_000) "${ms / 1000} s" else "${(ms / 60_000f).roundToInt()} min"

    companion object {
        /** Se pierde al menos un fotograma a 30 por segundo. */
        const val SLOW_MS = 34L
        /** Tirón claro. */
        const val FROZEN_MS = 100L
        private const val MIN_FRAMES = 30L
        private const val KEEP_WORST = 6
    }
}
