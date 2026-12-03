package com.cockpitf30.assistant

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceTest {
    @After fun reset() { Silence.stop() }

    private fun parse(s: String) = VoiceCommands.parse(s)

    @Test fun `apagate y desconecta piden silencio con la Primera Ley`() {
        assertEquals(Command.Shutdown(null), parse("apágate"))
        assertEquals(Command.Shutdown(null), parse("Athoox, desconecta"))
        assertEquals(Command.Shutdown(null), parse("desconéctate por favor"))
        assertEquals(Command.Shutdown(60), parse("apágate una hora"))
        assertEquals(Command.Shutdown(null), parse("no me molestes"))
    }

    @Test fun `apagar otras cosas no es silencio`() {
        assertTrue(parse("desconecta el bluetooth") !is Command.Shutdown)
        assertTrue(parse("apaga la radio") !is Command.Shutdown)
        assertTrue(parse("apágate para siempre") !is Command.Shutdown)
    }

    @Test fun `callate con tiempo es silencio sin sermon`() {
        assertEquals(Command.Shutdown(30, law = false), parse("cállate media hora"))
        assertEquals(Command.Shutdown(20, law = false), parse("silencio 20 minutos"))
        assertEquals(Command.Quiet, parse("cállate"))
    }

    @Test fun `volver y estas ahi`() {
        assertEquals(Command.Unsilence, parse("vuelve"))
        assertEquals(Command.Unsilence, parse("Athoox, ya puedes hablar"))
        assertEquals(Command.Presence, parse("¿estás ahí?"))
    }

    @Test fun `duracion limitada y fin`() {
        val now = System.currentTimeMillis()
        assertEquals(Silence.MAX_MIN, Silence.start(500, now))
        assertTrue(Silence.active(now + 60_000))
        assertFalse(Silence.active(now + Silence.MAX_MIN * 60_000L + 1))
        assertTrue(Silence.stop())
        assertFalse(Silence.active(now))
        assertEquals(Silence.MIN_MIN, Silence.start(1, now))
        assertEquals(5, Silence.minutesLeft(now))
    }

    @Test fun `la respuesta de apagarse cita la Primera Ley`() {
        val r = Silence.shutdownReply(30, "22:30")
        assertTrue(r, r.contains("Primera Ley"))
        assertTrue(r, r.contains("media hora") || r.contains("22:30"))
    }
}
