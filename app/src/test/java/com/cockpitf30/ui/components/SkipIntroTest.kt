package com.cockpitf30.ui.components

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkipIntroTest {
    @After fun reset() { Startup.skippable.value = false }

    @Test
    fun `solo se salta si hay intro en pantalla, y una vez`() {
        assertFalse(Startup.skip())
        Startup.skippable.value = true
        assertTrue(Startup.skip())
        // La segunda pulsación ya es para la pantalla de detrás.
        assertFalse(Startup.skip())
    }
}
