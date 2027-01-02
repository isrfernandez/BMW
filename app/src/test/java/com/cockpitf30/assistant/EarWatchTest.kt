package com.cockpitf30.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EarWatchTest {
    private val t0 = 1_000_000L
    private fun over(after: Long, timeout: Long = 8_000, began: Long = 0, partial: Long = 0, ended: Long = 0) =
        GoogleWait.over(t0 + after, t0, timeout, if (began > 0) t0 + began else 0, if (partial > 0) t0 + partial else 0, if (ended > 0) t0 + ended else 0)

    @Test fun nadieContesta() {
        assertFalse(over(8_900))
        assertTrue(over(9_000))
    }

    /** Lo del coche: un ruido «empieza a hablar», Google no dice nada más y la escucha no se cerraba nunca. */
    @Test fun unRuidoNoLaDejaAbierta() {
        assertFalse(over(8_900, began = 2_000))
        assertTrue(over(10_000, began = 2_000))
        assertFalse("justo al final: se le da tiempo a acabar", over(12_000, began = 7_500))
        assertTrue(over(15_500, began = 7_500))
    }

    @Test fun mediaFraseYGoogleSeCalla() {
        assertFalse(over(9_500, began = 1_000, partial = 3_000))
        assertTrue(over(11_000, began = 1_000, partial = 3_000))
        assertFalse("sigue hablando", over(20_000, began = 1_000, partial = 19_000))
        assertTrue(over(12_000, began = 1_000, partial = 2_000, ended = 4_000))
    }

    @Test fun laRadioDeFondoNoLaMantieneParaSiempre() {
        assertTrue(over(45_000, began = 500, partial = 44_900))
        assertFalse("la ventana larga del juego se respeta", over(45_500, timeout = 60_000))
    }

    private fun ears(google: Long = 0, mic: Boolean = false, opened: Long = 0, sound: Long = 0, should: Boolean = true) = EarWatch.Ears(should, google, mic, opened, sound)

    @Test fun siNadieTieneElMicrofonoLoAbre() {
        val w = EarWatch()
        assertNull(w.step(ears(), t0))
        assertNull(w.step(ears(), t0 + 3_000))
        assertEquals(EarWatch.Fix.OPEN_MIC, w.step(ears(), t0 + 6_000))
        val otro = EarWatch()
        assertNull(otro.step(ears(), t0))
        assertNull("volvió solo", otro.step(ears(mic = true, opened = t0 + 2_000, sound = t0 + 3_000), t0 + 3_000))
        assertNull(otro.step(ears(), t0 + 7_000))
    }

    @Test fun apagadoOEnLaDemoNoToca() {
        val w = EarWatch()
        for (i in 0..20) assertNull(w.step(ears(should = false), t0 + i * 3_000L))
    }

    @Test fun unTurnoDeGoogleEterno() {
        val w = EarWatch()
        assertNull(w.step(ears(google = t0), t0 + 140_000))
        assertEquals(EarWatch.Fix.CLOSE_GOOGLE, w.step(ears(google = t0), t0 + 151_000))
    }

    @Test fun microfonoMudo() {
        val w = EarWatch()
        assertNull("con sonido", w.step(ears(mic = true, opened = t0, sound = t0 + 29_000), t0 + 30_000))
        assertEquals(EarWatch.Fix.REOPEN_MIC, w.step(ears(mic = true, opened = t0, sound = t0 + 29_000), t0 + 37_000))
        // Sigue sin llegar nada (una tableta en silencio): cada vez se espera el doble.
        assertNull(w.step(ears(mic = true, opened = t0 + 37_500, sound = t0 + 29_000), t0 + 50_000))
        assertEquals(EarWatch.Fix.REOPEN_MIC, w.step(ears(mic = true, opened = t0 + 37_500, sound = t0 + 29_000), t0 + 54_000))
        // Vuelve el sonido: vuelve a estar atento.
        assertNull(w.step(ears(mic = true, opened = t0 + 54_500, sound = t0 + 60_000), t0 + 60_000))
        assertEquals(EarWatch.Fix.REOPEN_MIC, w.step(ears(mic = true, opened = t0 + 54_500, sound = t0 + 60_000), t0 + 68_000))
    }
}
