package com.cockpitf30.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Aguja con datos cada ~137 ms (lo medido en el coche), en fracción de una escala de 7000 rpm. */
class NeedleMotionTest {
    private val dt = 1 / 60f
    private val gaps = listOf(0.137, 0.110, 0.165, 0.140, 0.125, 0.150)

    /** Recorre [curve] con datos espaciados y devuelve (hora, aguja) por fotograma. Con [spring], el muelle de antes. */
    private fun run(seconds: Double, spring: Boolean = false, curve: (Double) -> Float): List<Pair<Double, Float>> {
        val m = NeedleMotion(curve(0.0))
        var p = curve(0.0); var v = 0f; var target = p
        val out = ArrayList<Pair<Double, Float>>()
        var next = 0.0; var i = 0; var t = 0.0
        while (t < seconds) {
            if (t >= next) { target = curve(t); m.sample(t, target); next += gaps[i++ % gaps.size] }
            if (spring) repeat(4) { val h = dt / 4; v += (1500f * (target - p) - 2 * 38.73f * v) * h; p += v * h } else { m.step(t, dt); p = m.pos }
            out += t to p
            t += dt
        }
        return out
    }

    /** Cuánto varía la velocidad de la aguja respecto a la media, en plena subida (0 = perfectamente continua). */
    private fun jerk(r: List<Pair<Double, Float>>): Float {
        val d = r.filter { it.first in 0.6..1.8 }.zipWithNext { a, b -> b.second - a.second }
        val mean = d.average().toFloat()
        return kotlin.math.sqrt(d.map { (it - mean) * (it - mean) }.average()).toFloat() / mean
    }

    private val ramp = { t: Double -> ((1000 + 1500 * t) / 7000).toFloat() }

    @Test fun subeContinuaYSinRetraso() {
        val new = run(2.0, curve = ramp)
        val old = run(2.0, spring = true, curve = ramp)
        fun lag(r: List<Pair<Double, Float>>) = r.filter { it.first in 0.6..1.8 }.map { ramp(it.first) - it.second }.average() * 7000
        println("tirones: antes ${jerk(old)}, ahora ${jerk(new)} · retraso rpm: antes ${lag(old)}, ahora ${lag(new)}")
        assertTrue("antes ${jerk(old)}, ahora ${jerk(new)}", jerk(new) < jerk(old) / 3)
        assertTrue("retraso ${lag(new)}", abs(lag(new)) < abs(lag(old)) / 2)
    }

    @Test fun enUnCambioDeMarchaCasiNoSePasa() {
        val shift = { t: Double -> (when { t < 1.0 -> 1500 + 2500 * t; t < 1.3 -> 4000 - 5000 * (t - 1.0); else -> 2500 + 800 * (t - 1.3) } / 7000).toFloat() }
        val r = run(2.5, curve = shift)
        val over = (r.maxOf { it.second } - 4000f / 7000) * 7000
        println("se pasa por arriba $over rpm")
        assertTrue("se pasa $over rpm", over < 400)
    }

    @Test fun alPararseQuedaEnElDatoExactoYDejaDeDibujar() {
        val m = NeedleMotion(0.1f)
        m.sample(0.0, 0.1f); m.sample(0.137, 0.2f)
        var t = 0.137
        while (!m.settled(t) && t < 3) { t += dt; m.step(t, dt) }
        assertTrue("tarda $t s", t < 1.2)
        assertEquals(0.2f, m.pos, 0.001f)
    }
}
