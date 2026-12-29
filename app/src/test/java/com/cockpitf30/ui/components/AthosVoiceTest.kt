package com.cockpitf30.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AthosVoiceTest {
    /** Hasta la 1.0.137 se quedaba en 0,14 para siempre y se dibujaba sin parar. */
    @Test fun goesFullyDarkAfterTalking() {
        val v = AthosVoice()
        var t = 0L
        repeat(60) { t += 33; v.step(t, if (it % 4 < 2) 0.7f else 0.3f) }
        assertTrue(v.lit); assertTrue(v.level.floatValue > 0.4f)
        var steps = 0
        while (v.lit && steps < 200) { t += 33; steps++; v.step(t, 0f) }
        assertFalse(v.lit)
        assertTrue("se apaga en $steps pasos", steps in 10..45)
        assertEquals(0f, v.level.floatValue, 0f)
        assertEquals(0f, v.loud.floatValue, 0f)
    }

    @Test fun aSoftVoiceShinesToo() {
        val soft = AthosVoice(); val strong = AthosVoice()
        repeat(60) { soft.step(it * 33L, 0.3f); strong.step(it * 33L, 0.9f) }
        assertEquals(strong.level.floatValue, soft.level.floatValue, 0.01f)
        assertTrue(soft.loud.floatValue < strong.loud.floatValue)
    }
}
