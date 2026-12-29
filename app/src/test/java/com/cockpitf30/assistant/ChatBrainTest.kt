package com.cockpitf30.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class ChatBrainTest {
    /** «¿Qué humor tienes?» → «baja a 75 %»: antes era una frase de relleno. */
    @Test
    fun ajusteSinDecirDeQueSigueLaConversacion() {
        val c = Conversation()
        val t0 = 1_000_000L
        c.record("confirma tu nivel de humor", Command.Humor(), "Mi nivel de humor está al 100 por ciento", t0)
        assertEquals(Command.Humor(set = 75), c.resolve("baja a 75%", t0 + 5_000))
        c.record("baja a 75", Command.Humor(set = 75), "Humor al 75 por ciento.", t0 + 6_000)
        assertEquals(Command.Humor(set = 50), c.resolve("ponlo al cincuenta por ciento", t0 + 10_000))
        assertEquals(Command.Humor(delta = 25), c.resolve("súbelo un poco", t0 + 12_000))
        assertEquals(Command.Humor(delta = -25), c.resolve("un poco menos", t0 + 14_000))
    }

    @Test
    fun ajusteSinContextoOConOtraOrdenNoSeToca() {
        val c = Conversation()
        val t0 = 1_000_000L
        // Sin nada antes, «baja a 75» es lo que fuera antes (no humor).
        assertFalse(c.resolve("baja a 75", t0) is Command.Humor)
        c.record("qué humor tienes", Command.Humor(), "Al 100 por ciento", t0)
        // Una orden con su propio tema manda: no es ajustar el humor.
        assertFalse(c.resolve("baja el volumen de la radio", t0 + 2_000) is Command.Humor)
        assertFalse(c.resolve("pon la radio", t0 + 3_000) is Command.Humor)
        // Pasados más de dos minutos ya no hay contexto.
        val c2 = Conversation()
        c2.record("qué humor tienes", Command.Humor(), "Al 100 por ciento", t0)
        assertFalse(c2.resolve("baja a 75", t0 + 3 * 60_000L) is Command.Humor)
    }

    @Test
    fun brilloYVolumenTambien() {
        val c = Conversation()
        val t0 = 1_000_000L
        c.record("brillo al 60", Command.Setting(VoiceSetting.BRIGHTNESS, SettingOp.SET, 60), "Brillo al 60", t0)
        assertEquals(Command.Setting(VoiceSetting.BRIGHTNESS, SettingOp.SET, 80), c.resolve("ponlo a 80", t0 + 3_000))
        val r = Conversation()
        r.record("volumen al 30", Command.RadioVolume(set = 30), "Volumen al 30", t0)
        assertEquals(Command.RadioVolume(delta = 10), r.resolve("un poco más", t0 + 3_000))
    }

    @Test
    fun queVaALaCharla() {
        assertTrue(ChatBrain.wants(Command.Chat("chat.answer"), 5, inFollowUp = true))
        assertTrue(ChatBrain.wants(Command.Unknown("me encanta conducir de noche por la costa"), 8, inFollowUp = false))
        assertTrue(ChatBrain.wants(Command.Unknown("pues no sé qué decirte"), 5, inFollowUp = true))
        // Lo corto fuera de una conversación sigue siendo «no te he entendido».
        assertFalse(ChatBrain.wants(Command.Unknown("patata frita"), 2, inFollowUp = false))
        // Lo que tiene su propia lógica o es la personalidad fija se queda como está.
        assertFalse(ChatBrain.wants(Command.Chat("riddle"), 3, inFollowUp = false))
        assertFalse(ChatBrain.wants(Command.Chat("law.harm"), 3, inFollowUp = false))
        assertFalse(ChatBrain.wants(Command.Chat("tired"), 3, inFollowUp = false))
        assertFalse(ChatBrain.wants(Command.Info(InfoTopic.WEATHER), 4, inFollowUp = false))
    }

    @Test
    fun peticionConPersonalidadYConversacion() {
        val p = ChatBrain.prompt(
            "pues la verdad es que bien",
            listOf(ChatBrain.Turn("qué tal", "Todo en orden por aquí. ¿Qué tal tu día?")),
            humor = 75, name = "Capi", now = LocalTime.of(9, 5),
        )
        assertTrue(p.contains("humor está al 75 por ciento"))
        assertTrue(p.contains("se llama Capi"))
        assertTrue(p.contains("Son las 09:05"))
        assertTrue(p.contains("Conductor: qué tal\nAthoox: Todo en orden por aquí. ¿Qué tal tu día?\n"))
        assertTrue(p.endsWith("Conductor: pues la verdad es que bien\nAthoox:"))
        assertEquals("Me alegro.", ChatBrain.tidy("Athoox: «Me alegro.»"))
        assertNull(ChatBrain.prompt("x", emptyList(), 50, null).let { if (it.contains("se llama")) it else null })
    }
}
