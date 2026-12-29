package com.cockpitf30.drive

import com.cockpitf30.nav.CurveAhead
import com.cockpitf30.nav.GeoPoint
import com.cockpitf30.nav.GradeAhead
import com.cockpitf30.nav.RouteTracker
import kotlin.math.abs
import kotlin.math.roundToInt

/** Lo que hay que avisar de la carretera por delante. */
sealed interface AheadEvent {
    data class Curve(val c: CurveAhead, val inM: Int) : AheadEvent
    data class Grade(val g: GradeAhead, val inM: Int) : AheadEvent
}

/**
 * Decide cuándo avisar de una curva cerrada o una pendiente fuerte que viene: con tiempo (unos
 * 12 s antes, nunca a menos de 80 m), solo si vamos más rápido de lo cómodo para esa curva, y
 * una vez por sitio. Una pendiente sí se avisa encima, y hasta recién empezada, mientras quede un buen trozo:
 * hasta la 1.0.137 lo que se descubría a menos de 100 m (lo normal en ciudad) se callaba.
 */
class AheadWatch(private val repeatMs: Long = 10 * 60_000L) {
    companion object {
        const val MIN_CURVE_KMH = 40
        const val LEAD_S = 12f
        const val MIN_LEAD_M = 200f
        const val TOO_CLOSE_M = 80f
        const val SAID_RADIUS_M = 120.0
        const val GRADE_FAR_M = 800f
        /** Lo que tiene que quedar de una pendiente ya empezada para que valga la pena decirlo. */
        const val GRADE_LEFT_M = 200f
    }

    private val said = ArrayList<Pair<GeoPoint, Long>>()
    /** La pendiente de la que ya se ha avisado (true, subida) y la última vez que se vio: en una larga no se repite cada poco. */
    private var told: Boolean? = null
    private var toldAt = 0L

    fun reset() { said.clear(); told = null }

    /** [path] es el camino por delante (de donde salen las distancias de [curves] y [grades]). */
    fun tick(now: Long, speedKmh: Float, path: List<GeoPoint>, curves: List<CurveAhead>, grades: List<GradeAhead>): AheadEvent? {
        said.removeAll { now - it.second > repeatMs }
        if (path.isEmpty()) return null
        val lead = maxOf(MIN_LEAD_M, speedKmh / 3.6f * LEAD_S)
        fun at(m: Float) = path[(m / 10f).roundToInt().coerceIn(0, path.lastIndex)]
        fun fresh(p: GeoPoint) = said.none { RouteTracker.distance(it.first, p) < SAID_RADIUS_M }
        if (speedKmh >= MIN_CURVE_KMH) {
            curves.firstOrNull { it.startM in TOO_CLOSE_M..(lead + 50f) }?.let { c ->
                val p = at(c.startM)
                val fast = speedKmh > c.adviceKmh + 10 || c.minRadiusM < 40f
                if (fast && fresh(p)) { said += p to now; return AheadEvent.Curve(c, round50(c.startM)) }
            }
        }
        if (speedKmh >= 30f) {
            grades.firstOrNull { it.startM <= GRADE_FAR_M && it.startM + it.lengthM >= GRADE_LEFT_M && abs(it.pct) >= 7f }?.let { g ->
                val from = g.startM.coerceAtLeast(0f)
                val p = at(from)
                // Empezada: lo que queda, no lo que medía entera. Se marca su comienzo, para no repetirla mientras se recorre.
                val left = g.copy(startM = from, lengthM = g.lengthM + minOf(g.startM, 0f))
                val up = g.pct > 0
                val near = g.startM < SAME_M
                val same = near && told == up && now - toldAt < SAME_MS
                if (same || !fresh(p)) { if (near) { told = up; toldAt = now } }
                else { said += p to now; told = up; toldAt = now; return AheadEvent.Grade(left, if (from < NOW_M) 0 else round50(from)) }
            }
        }
        return null
    }

    /** Más cerca que esto se dice «ya mismo», no una distancia. */
    private val NOW_M = 60f
    private val SAME_M = 250f
    private val SAME_MS = 90_000L

    private fun round50(m: Float) = maxOf(50, (m / 50f).roundToInt() * 50)
}
