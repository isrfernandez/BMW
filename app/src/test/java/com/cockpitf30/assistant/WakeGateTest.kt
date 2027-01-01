package com.cockpitf30.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeGateTest {
    @Test
    fun `solo se repasa cuando el nombre ha salido como una palabra corriente`() {
        for (t in listOf("hola patos", "hola datos", "hola gatos", "hola altos", "hola a dos", "ola actos")) assertTrue(t, WakeGate.doubtful(t))
        for (t in listOf("hola atos", "hola a tos", "oye athos", "hola atox", "patos", "hola qué tal")) assertFalse(t, WakeGate.doubtful(t))
    }

    @Test
    fun `lo que escribe el reconocedor libre cuando lo llaman de verdad`() {
        for (t in listOf("hola atos", "hola a todos", "hola datos", "ola a dos", "hola", "hola atrox", "hola auto", "sí hola a tos", "hola atos pon la radio", "")) assertTrue(t, WakeGate.sounds(t))
    }

    @Test
    fun `lo que se dice en el coche o en la radio y no es para el`() {
        for (t in listOf(
            "cola de patos", "los datos del paro", "sola con los gatos", "hola a todos bienvenidos al programa", "hola carlos", "hola buenas",
            "hola qué tal", "la obra tiene tres actos", "hola cariño",
        )) assertFalse(t, WakeGate.sounds(t))
    }

    @Test
    fun `si repite enseguida es que lo estaba llamando`() {
        val g = WakeGate()
        assertFalse(g.insists(9_000))
        assertFalse(g.accept("ahora patos", 10_000))
        assertTrue(g.insists(13_000))
        assertTrue(g.accept("ahora patos", 13_000))
        assertFalse(g.insists(13_500))
        // Aceptado: la cuenta empieza de cero, y pasado un rato tampoco vale.
        assertFalse(g.accept("ahora patos", 14_000))
        assertFalse(g.accept("ahora patos", 14_000 + WakeGate.INSIST_MS + 1))
    }

    @Test
    fun `el nombre tal como ha salido escrito`() {
        assertEquals("patos", VoiceCommands.wakeName("hola patos"))
        assertEquals("ados", VoiceCommands.wakeName("hola a dos"))
        assertEquals(null, VoiceCommands.wakeName("le dije a atos que viniera"))
    }
}
