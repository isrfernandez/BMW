package com.cockpitf30.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cuando Gemini no contesta y responde otra fuente, se tiene que notar en lo que dice. */
class WebFallbackTest {
    @Test fun mismaFuenteNoAvisa() {
        assertEquals("", fallbackLead("Gemini", "Gemini"))
        assertEquals("", fallbackLead("Google", "Google"))
        assertEquals("", fallbackLead("la Wikipedia", "Wikipedia"))
    }

    @Test fun geminiFallaYContestaOtra() {
        assertEquals("Gemini no ha contestado; según Google: ", fallbackLead("Gemini", "Google"))
        assertEquals("Gemini no ha contestado; según la Wikipedia: ", fallbackLead("Gemini", "Wikipedia"))
        assertEquals("Google no ha contestado; según la Wikipedia: ", fallbackLead("Google", "Wikipedia"))
    }

    @Test fun sinRespuestaNoAvisa() {
        assertEquals("", fallbackLead("Gemini", null))
    }

    @Test fun nadaContestaDiceQueLoHaProbadoTodo() {
        assertTrue(noAnswer("Gemini").contains("ni Gemini ni las otras fuentes"))
        assertTrue(noAnswer("la Wikipedia").contains("en la Wikipedia"))
    }
}
