package com.cockpitf30.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.channels.Channel
import kotlin.math.abs

/**
 * 1.0.127: aguja continua con datos espaciados. La caja del coche da las rpm y la velocidad cada
 * ~137 ms aunque se le pidan más deprisa; con un muelle rápido la aguja llegaba a cada dato, se
 * paraba y volvía a saltar. Esto calcula hacia dónde van ([slope]) y sigue moviéndose hasta el dato
 * siguiente, con un tope ([MAX_LEAD]) para no pasarse en un cambio de marcha.
 * Valores en fracción de la escala (0..1) y tiempos en segundos.
 */
internal class NeedleMotion(start: Float) {
    var pos = start; private set
    private var vel = 0f
    private var value = start
    private var at = Double.NEGATIVE_INFINITY
    private var slope = 0f

    /** Dato nuevo [v] medido en [t]. */
    fun sample(t: Double, v: Float) {
        val gap = (t - at).toFloat()
        val s = if (gap > MAX_GAP) 0f else (v - value) / gap.coerceAtLeast(MIN_GAP)
        // Media con la anterior, que las horas de llegada bailan; al cambiar de sentido, solo la nueva.
        slope = if (s * slope > 0f) (s + slope) / 2 else s
        value = v
        at = t
    }

    private fun target(t: Double): Float {
        val age = (t - at).toFloat().coerceAtLeast(0f)
        // Si el dato siguiente no llega (valor quieto o corte), vuelve poco a poco al último de verdad.
        val trust = (1f - (age - HOLD) / FADE).coerceIn(0f, 1f)
        val lead = (slope * (age.coerceAtMost(HOLD) + LAG) * trust).coerceIn(-MAX_LEAD, MAX_LEAD)
        return (value + lead).coerceIn(0f, 1f)
    }

    /** Avanza hasta [t] (muelle sin rebote). */
    fun step(t: Double, dt: Float) {
        var left = dt.coerceIn(0f, 0.25f)
        while (left > 0f) {
            val h = minOf(left, 0.008f)
            left -= h
            vel += (OMEGA * OMEGA * (target(t - left) - pos) - 2 * OMEGA * vel) * h
            pos += vel * h
        }
        pos = pos.coerceIn(0f, 1f)
    }

    /** Quieta en el último dato: no hace falta dibujar más hasta el siguiente. */
    fun settled(t: Double) = t - at > HOLD + FADE && abs(pos - value) < 0.0005f && abs(vel) < 0.002f

    companion object {
        private const val OMEGA = 28f
        /** Retraso propio del muelle (2/ω), que se compensa adelantando el objetivo. */
        private const val LAG = 2f / OMEGA
        private const val MIN_GAP = 0.05f
        /** Más separado que esto no es un movimiento seguido: no se adelanta nada. */
        private const val MAX_GAP = 0.45f
        private const val HOLD = 0.17f
        private const val FADE = 0.15f
        const val MAX_LEAD = 0.07f
    }
}

private const val SHOWS = 0.001f

/** La aguja que sigue a [value]. Solo pide fotogramas mientras se mueve. */
@Composable
internal fun rememberNeedle(value: Float): State<Float> {
    val out = remember { mutableFloatStateOf(value) }
    val motion = remember { NeedleMotion(value) }
    val wake = remember { Channel<Unit>(Channel.CONFLATED) }
    LaunchedEffect(value) {
        // La hora a la que llegó la trama, no la de este fotograma, que puede ir con retraso.
        val late = com.cockpitf30.drive.EngineSound.sampleAgeMs().takeIf { it in 0..150 } ?: 0
        motion.sample(System.nanoTime() / 1e9 - late / 1000.0, value)
        wake.trySend(Unit)
    }
    LaunchedEffect(Unit) {
        while (true) {
            wake.receive()
            var before = System.nanoTime() / 1e9
            do {
                withFrameNanos { }
                val now = System.nanoTime() / 1e9
                motion.step(now, (now - before).toFloat())
                before = now
                // Menos de medio píxel de barra no se ve: ni un repintado por eso (las rpm de crucero tiemblan sin parar).
                if (abs(motion.pos - out.floatValue) >= SHOWS || motion.settled(now)) out.floatValue = motion.pos
            } while (!motion.settled(now))
        }
    }
    return out
}
