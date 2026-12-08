package com.cockpitf30.vehicle

import android.content.Context
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Autonomía estable. Antes era «litros ÷ consumo medio del viaje actual» y bailaba mucho:
 * - los litros del CAN van de uno en uno y se mueven con las curvas y frenadas;
 * - el consumo del viaje sale de esos litros: con 15 km, gastar 1 o 2 litros es 6,7 o 13 l/100 km,
 *   y la autonomía se partía por la mitad de golpe.
 *
 * Ahora:
 * 1. Litros suavizados (media exponencial de ~3 min; si se reposta, salta enseguida).
 * 2. Consumo aprendido a largo plazo, guardado: cada tramo de ≥ 40 km y ≥ 3 l gastados lo corrige
 *    un 25 %. Empieza en 5,5 l/100 km (320d) o el del ordenador del coche si llega.
 * 3. Histéresis: lo que se enseña solo cambia si se aleja 8 km (2 km por debajo de 60 km) y en pasos de 5 km.
 */
class RangeEstimator(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("cockpit", Context.MODE_PRIVATE)

    private var liters: Double? = null
    private var lastAt = 0L
    private var refuelSince = 0L

    /** Tramo en curso para aprender el consumo. */
    private var segStartLiters: Double? = null
    private var segKm = 0.0

    private var shown: Int? = null

    /** Consumo aprendido (l/100 km). */
    var learned: Float
        get() = prefs.getFloat(KEY_LEARNED, DEFAULT_L_100KM).takeIf { it in MIN_CONS..MAX_CONS } ?: DEFAULT_L_100KM
        private set(v) = prefs.edit().putFloat(KEY_LEARNED, v).apply()

    /**
     * Una lectura: [rawLiters] del CAN, [speedKmh] del coche y, si lo hay, el consumo medio del propio
     * ordenador del coche ([carConsumption]). Devuelve la autonomía a enseñar (km).
     */
    fun update(rawLiters: Double, speedKmh: Int?, carConsumption: Float?, nowMs: Long): Int {
        val dt = if (lastAt == 0L) 0.0 else ((nowMs - lastAt) / 1000.0).coerceIn(0.0, 10.0)
        lastAt = nowMs
        val prev = liters
        var refuelled = false
        liters = when {
            prev == null -> rawLiters
            // Repostaje: subida clara y mantenida 20 s (con el coche parado o casi).
            rawLiters > prev + REFUEL_L -> {
                if (refuelSince == 0L) refuelSince = nowMs
                if (nowMs - refuelSince > 20_000) { refuelled = true; refuelSince = 0L; rawLiters } else prev
            }
            else -> {
                refuelSince = 0L
                val k = 1 - exp(-dt / TAU_S)
                prev + (rawLiters - prev) * k
            }
        }
        val l = liters!!

        // Aprendizaje del consumo por tramos largos.
        if (refuelled || segStartLiters == null) { segStartLiters = l; segKm = 0.0 }
        segKm += (speedKmh ?: 0) / 3600.0 * dt
        val used = (segStartLiters ?: l) - l
        if (segKm >= SEG_KM && used >= SEG_L) {
            val c = (used / segKm * 100).toFloat()
            if (c in MIN_CONS..MAX_CONS) learned = learned * 0.75f + c * 0.25f
            segStartLiters = l; segKm = 0.0
        }

        val cons = carConsumption?.takeIf { it in MIN_CONS..MAX_CONS } ?: learned
        val raw = (l * 100 / cons).roundToInt().coerceAtLeast(0)
        val cur = shown
        val band = if (raw < 60) 2 else 8
        shown = when {
            cur == null || refuelled -> step(raw)
            abs(raw - cur) >= band -> step(raw)
            else -> cur
        }
        return shown!!
    }

    private fun step(km: Int) = if (km < 60) km else (km / 5.0).roundToInt() * 5

    companion object {
        const val DEFAULT_L_100KM = 5.5f
        private const val KEY_LEARNED = "range_learned_l100"
        private const val MIN_CONS = 3f
        private const val MAX_CONS = 15f
        private const val TAU_S = 180.0
        private const val REFUEL_L = 4.0
        private const val SEG_KM = 40.0
        private const val SEG_L = 3.0
    }
}
