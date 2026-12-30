package com.cockpitf30.ui.components

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IntroEndTest {
    /** Un vídeo que va a [speed] de su velocidad y empieza en [from]; se para en [stopAt]. */
    private fun wait(from: Long, speed: Double, stopAt: Long = Long.MAX_VALUE): Long = runBlocking {
        var clock = 0L
        IntroEnd.await(17_400, { (from + clock * speed).toLong().coerceAtMost(stopAt) }) { clock += it }
    }

    @Test
    fun `si el video va a su hora no espera nada`() = assertEquals(0L, wait(17_400, 1.0))

    @Test
    fun `si va retrasado espera a que llegue a su final`() {
        assertEquals(2_000L, wait(15_400, 1.0))
        assertTrue(wait(14_400, 0.7) in 4_250..4_350)
    }

    @Test
    fun `si se queda parado o ya no esta, sigue`() {
        assertTrue(wait(9_000, 1.0, stopAt = 9_000) <= IntroEnd.STUCK_MS + 80)
        assertTrue(wait(1_000, 0.1) <= IntroEnd.LATE_MAX_MS)
        assertEquals(0L, runBlocking { IntroEnd.await(17_400, { null }) { } })
    }
}
