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

    /** Lo que pasó con el monte Athos: «…según Google: ¿Quieres que siga?» sin decir nada. */
    @Test fun laPrimeraEntregaLlevaRespuesta() {
        val answer = "El monte Athos es una montaña y una península del norte de Grecia, en la región de Macedonia Central, " +
            "conocida como la Montaña Sagrada y hogar de veinte monasterios ortodoxos bajo un gobierno propio. " +
            "Forma parte del Patrimonio de la Humanidad desde 1988. La entrada está prohibida a las mujeres desde hace siglos y solo se llega por mar."
        val parts = SpeechChunks.split("Ya está. Gemini no ha contestado; según Google: $answer")
        assertTrue(parts.take(firstInstalment(parts)).joinToString(" ").contains("El monte Athos es una montaña"))
    }

    @Test fun siUnoTardaContestaElOtro() {
        val t0 = System.nanoTime()
        assertEquals("ligero", WebAnswer.race(50, 3_000, { Thread.sleep(2_500); "lento" }, { "ligero" }))
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 2_000)
        assertEquals("primero", WebAnswer.race(1_000, 3_000, { "primero" }, { "ligero" }))
        // El primero falla: se prueba el otro enseguida. Y si falla el ligero, vale el lento.
        assertEquals("ligero", WebAnswer.race(2_000, 3_000, { error("503") }, { "ligero" }))
        assertEquals("lento", WebAnswer.race(50, 3_000, { Thread.sleep(300); "lento" }, { null }))
        assertEquals(null, WebAnswer.race<String>(50, 200, { Thread.sleep(2_000); "tarde" }, { null }))
    }

    @Test fun elModeloColgadoPasaAlFinal() {
        WebAnswer.markSlow("modelo-a", now = 1_000)
        assertEquals(listOf("modelo-b", "modelo-a"), WebAnswer.slowLast(listOf("modelo-a", "modelo-b"), now = 2_000))
        assertEquals(listOf("modelo-a", "modelo-b"), WebAnswer.slowLast(listOf("modelo-a", "modelo-b"), now = 3_600_000))
    }

    @Test fun soloEsperanTurismoYRestaurantes() {
        val r = com.cockpitf30.nav.RouteAlerts
        r.leisureHoldUntil = 10_000
        assertTrue(r.leisureHeld(com.cockpitf30.nav.AlertCategory.TOURISM, 5_000))
        assertTrue(!r.leisureHeld(com.cockpitf30.nav.AlertCategory.SAFETY, 5_000))
        assertTrue(!r.leisureHeld(com.cockpitf30.nav.AlertCategory.TOURISM, 11_000))
        r.leisureHoldUntil = 0
    }

    @Test fun sinRespuestaNoAvisa() {
        assertEquals("", fallbackLead("Gemini", null))
    }

    @Test fun nadaContestaDiceQueLoHaProbadoTodo() {
        assertTrue(noAnswer("Gemini").contains("ni Gemini ni las otras fuentes"))
        assertTrue(noAnswer("la Wikipedia").contains("en la Wikipedia"))
    }
}
