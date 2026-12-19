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

    /** 1.0.105: con la frase entera se descartaban los resultados buenos de Google. */
    @Test fun aGoogleVaSoloElTema() {
        val everest = "Monte Everest: la montaña más alta de la Tierra, con 8848 metros"
        for (f in listOf("háblame acerca del Everest", "dame información sobre el Everest")) {
            assertTrue(f, WebAnswer.relevant(WebAnswer.searchText(f), everest, 0.5))
        }
        assertEquals("qué altura tiene el Everest", WebAnswer.searchText("qué altura tiene el Everest"))
    }

    @Test fun enciclopediaSinBusqueda() {
        assertTrue(WebAnswer.encyclopedic("háblame acerca del Everest"))
        assertTrue(!WebAnswer.encyclopedic("háblame de las últimas elecciones"))
        assertTrue(!WebAnswer.encyclopedic("a qué hora cierra el Prado"))
    }

    @Test fun sinRespuestaNoAvisa() {
        assertEquals("", fallbackLead("Gemini", null))
    }

    @Test fun nadaContestaDiceQueLoHaProbadoTodo() {
        assertTrue(noAnswer("Gemini").contains("ni Gemini ni las otras fuentes"))
        assertTrue(noAnswer("la Wikipedia").contains("en la Wikipedia"))
    }
}
