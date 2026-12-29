package com.cockpitf30.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.0.65: conversación local ampliada (más temas y frases, sin Internet). */
class ConvExpansionTest {
    private fun p(s: String) = VoiceCommands.parse(s)

    @Test fun newChatTopicsAreRecognised() {
        assertEquals(Command.Chat("story"), p("cuéntame una historia"))
        assertEquals(Command.Chat("story"), p("cuéntame una batallita"))
        // 1.0.111: ahora empieza el juego de preguntas; los demás juegos siguen siendo charla.
        assertEquals(Command.QuizStart, p("juguemos a algo"))
        assertEquals(Command.QuizStart, p("quiero jugar"))
        assertEquals(Command.Chat("games"), p("jugamos al veo veo"))
        assertEquals(Command.Chat("tonguetwister"), p("dime un trabalenguas"))
        assertEquals(Command.Chat("holiday"), p("feliz navidad"))
        assertEquals(Command.Chat("holiday"), p("hoy es mi cumpleaños"))
        assertEquals(Command.Chat("musictalk"), p("recomiéndame música"))
        assertEquals(Command.Chat("musictalk"), p("¿qué pongo de música?"))
        assertEquals(Command.Chat("story"), p("cuéntame una anécdota"))
        assertEquals(Command.Chat("season"), p("¿te gusta el verano?"))
        assertEquals(Command.Chat("boringrobot"), p("siempre dices lo mismo"))
        assertEquals(Command.Chat("whereweare"), p("¿dónde estamos?"))
    }

    @Test fun newKeysHaveLinesAndDontLeakTheKey() {
        val keys = listOf(
            "story", "games", "holiday", "tonguetwister",
            "musictalk", "season", "boringrobot", "whereweare", "chat.answer", "question",
        )
        for (k in keys) {
            val list = Lines.CHAT[k]
            assertTrue("falta la lista de $k", list != null && list.isNotEmpty())
            val said = Personality.chat(k, 75)
            assertNotEquals("la clave $k se dice tal cual", k, said)
            assertTrue("$k vacío", said.isNotBlank())
        }
    }

    @Test fun existingTopicsGotRicher() {
        // Las frases nuevas se suman a las que ya había (no las sustituyen).
        assertTrue(Lines.CHAT["howareyou"]!!.size >= 14)
        assertTrue(Lines.CHAT["chat.answer"]!!.size >= 20)
        assertTrue(Lines.CHAT.getValue("question").size >= 28)
        // Sin claves duplicadas dentro de una misma lista.
        for ((k, v) in Lines.CHAT) assertEquals("duplicados en $k", v.size, v.toSet().size)
    }

    @Test fun oldChatStillWorks() {
        assertEquals(Command.Chat("howareyou"), p("¿qué tal estás?"))
        assertEquals(Command.Chat("bored"), p("me aburro"))
        assertEquals(Command.Joke, p("cuéntame un chiste"))
        // Una pregunta de cultura general sigue ofreciendo Google, no charla.
        assertTrue(p("¿quién inventó la bombilla?") is Command.Unknown)
    }
}
