package com.cockpitf30.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.0.100: frases bien oídas (salían escritas) que acababan en «no te he oído bien», y preguntas que
 * se tragaba la charla. También el modo de «pensar poco» de cada generación de Gemini.
 */
class UnderstandTest {
    private fun about(t: String) = (VoiceCommands.parse(t) as? Command.InfoAbout)?.topic

    @Test fun hablameAcercaDel() {
        assertEquals("everest", about("háblame acerca del Everest"))
        assertEquals("la alhambra", about("Háblame acerca de la Alhambra"))
        assertEquals("cervantes", about("háblame de Cervantes"))
        assertEquals("everest", about("háblame un poco del Everest"))
        assertEquals("los romanos", about("cuéntame algo sobre los romanos"))
        assertEquals("la torre eiffel", about("dame información sobre la torre Eiffel"))
        assertEquals("everest", about("oye, ¿qué sabes del Everest?"))
        assertEquals("napoleon", about("háblame de la historia de Napoleón"))
    }

    @Test fun noRobaOtrasOrdenes() {
        // Sobre él, el coche, la zona o «eso»: lo de siempre, no una búsqueda.
        assertNull(about("háblame de ti"))
        assertNull(about("háblame de eso"))
        assertNull(about("cuéntame algo de la zona"))
        assertNull(about("háblame del coche"))
        // El tema es una orden por sí mismo: manda la orden.
        assertFalse(VoiceCommands.parse("dime algo del tiempo de mañana") is Command.InfoAbout)
        assertFalse(VoiceCommands.parse("dime de dónde sopla el viento") is Command.InfoAbout)
        assertEquals(Command.Info(InfoTopic.WIND), VoiceCommands.parse("dime de dónde sopla el viento"))
    }

    @Test fun preguntaTrasCharlaNoEsCharla() {
        val c = Conversation()
        val now = 1_000_000L
        c.ask(Pending.Reply, now)
        assertFalse(c.resolve("¿quién ganó el mundial de 2010?", now + 1_000) == Command.Chat("chat.answer"))
        c.ask(Pending.Reply, now)
        assertEquals(Command.Chat("chat.answer"), c.resolve("pues bastante bien la verdad", now + 1_000))
    }

    @Test fun temaParaWikipedia() {
        assertEquals("everest", WebAnswer.topicOf("háblame acerca del everest"))
        assertEquals("alhambra", WebAnswer.topicOf("información sobre la alhambra"))
        assertEquals("cervantes", WebAnswer.topicOf("cuéntame algo de cervantes"))
    }

    @Test fun geminiPiensaPoco() {
        // Los 3.x no admiten thinkingBudget 0: primero thinkingLevel.
        assertEquals(WebAnswer.Think.MINIMAL, WebAnswer.thinkModes("gemini-3.8-flash").first())
        assertTrue(WebAnswer.Think.BUDGET0 in WebAnswer.thinkModes("gemini-3.8-flash"))
        // Los 2.x, presupuesto 0 (no conocen thinkingLevel).
        assertEquals(listOf(WebAnswer.Think.BUDGET0, WebAnswer.Think.DEFAULT), WebAnswer.thinkModes("gemini-2.5-flash"))
        // «latest» puede ser cualquiera: se prueban todos.
        assertEquals(WebAnswer.Think.MINIMAL, WebAnswer.thinkModes("gemini-flash-latest").first())
    }
}
