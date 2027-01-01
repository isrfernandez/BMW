package com.cockpitf30.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnEndTest {
    private fun wait(s: String, chatting: Boolean = false) = TurnEnd.waitMs(s, chatting)

    @Test
    fun `una orden clara no espera el silencio de Google`() {
        for (s in listOf("sí", "no", "sigue", "qué hora es", "cuéntame un chiste", "pon música", "qué tiempo hace", "llévame a Toledo", "qué tiempo hace en Sevilla", "gracias")) {
            val w = wait(s)
            assertTrue("«$s» → ${VoiceCommands.parse(s)}: $w", w != null && w <= TurnEnd.OPEN_MS)
        }
    }

    @Test
    fun `a medias se le deja su tiempo`() {
        for (s in listOf("llévame a", "llévame a la", "qué tiempo hace en", "pon la", "llama a mi", "cuéntame", "quiero", "busca una gasolinera que", "me fui a Roma y", "dime si", "lo que pasa es"))
            for (chatting in listOf(false, true)) assertNull("«$s»", wait(s, chatting))
    }

    @Test
    fun `lo que hay que oir entero, lo decide Google`() {
        for (s in listOf("llama a Ana", "recuerda que mañana tengo dentista", "me llamo Juan")) {
            assertNull("«$s» → ${VoiceCommands.parse(s)}", wait(s))
            assertNull(s, wait(s, chatting = true))
        }
    }

    @Test
    fun `charlando se contesta antes, pero no a una palabra suelta`() {
        assertEquals(TurnEnd.CHAT_MS, wait("ayer estuve cenando con unos amigos", chatting = true))
        assertNull(wait("ayer estuve cenando con unos amigos"))
        assertNull(wait("amigos", chatting = true))
        assertNull(wait("", chatting = true))
    }

    @Test
    fun `mientras suena tu voz la frase no ha acabado`() {
        val l = Loudness()
        var t = 1_000L
        fun hear(db: Float, n: Int) = repeat(n) { t += 50; l.add(db, t) }
        hear(0f, 10)
        assertEquals(0L, l.at)
        hear(9f, 10)
        val end = t
        assertEquals(end, l.at)
        // Te callas: el ruido de fondo no cuenta.
        hear(1f, 20)
        assertEquals(end, l.at)
        hear(8f, 1)
        assertEquals(t, l.at)
    }

    @Test
    fun `con el ruido de la carretera tambien se nota cuando callas`() {
        val l = Loudness()
        var t = 0L
        fun hear(db: Float, n: Int) = repeat(n) { t += 50; l.add(db, t) }
        hear(-2f, 2)
        hear(4f, 60)
        hear(10f, 20)
        val end = t
        hear(4f, 20)
        assertEquals(end, l.at)
    }
}
