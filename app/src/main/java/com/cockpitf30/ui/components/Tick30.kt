package com.cockpitf30.ui.components

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.mutableLongStateOf

/**
 * Reloj común de los adornos que se mueven sin parar (la onda de la voz, el barrido del radar, los rayos al hablar, el
 * subtítulo): uno de cada dos fotogramas, y todos en el mismo. Hasta la 1.0.137 cada uno llevaba el suyo, varios a 60 por
 * segundo, y bastaba uno para que la radio redibujara la ventana en todos los fotogramas aunque no pasara nada.
 */
internal object Tick30 {
    private val state = mutableLongStateOf(0L)
    /** Hora del último paso, en ms del reloj de fotogramas. Leerla al dibujar repinta solo esa capa. */
    val ms: LongState get() = state

    /**
     * Espera al siguiente paso y devuelve su hora. Quien llega primero en cada fotograma lo da para todos.
     *
     * Lo que se pinta hay que cambiarlo en [onTick], no al volver: la corrutina sigue cuando el fotograma ya se ha dibujado, y
     * ese cambio pediría otro más (así se seguían dibujando 60 por segundo).
     */
    suspend fun next(onTick: (Long) -> Unit = {}): Long {
        val from = state.longValue
        while (true) {
            val now = withInfiniteAnimationFrameMillis { t ->
                // Más de un segundo de diferencia: es otro reloj (una ventana nueva, las pruebas) y se empieza con él.
                if (t - state.longValue >= STEP_MS || state.longValue - t > 1_000) state.longValue = t
                state.longValue.also { if (it != from) onTick(it) }
            }
            if (now != from) return now
        }
    }

    /** A 60 por segundo, dos fotogramas. */
    private const val STEP_MS = 28L
}

/** [Tick30] andando mientras [active]; leer el valor al dibujar, no al componer. */
@Composable
internal fun rememberTick30(active: Boolean = true): LongState {
    if (active) LaunchedEffect(Unit) { while (true) Tick30.next() }
    return Tick30.ms
}
