package com.cockpitf30.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriverMemoryTest {
    private fun notes(vararg t: String) = t.foldIndexed(emptyList<DriverMemory.Note>()) { i, l, s -> DriverMemory.add(l, s, i.toLong()) }

    @Test
    fun seGuardaYSeLee() {
        val n = notes("Me gusta el flamenco.", "mi hija se llama Ana")
        assertEquals(listOf("Me gusta el flamenco", "mi hija se llama Ana"), n.map { it.text })
        assertEquals(n, DriverMemory.load(DriverMemory.save(n)))
        assertNull(DriverMemory.save(emptyList()))
        assertTrue(DriverMemory.load("basura\n|x").isEmpty())
    }

    @Test
    fun loNuevoSustituyeALoCasiIgual() {
        assertEquals(listOf("ya no me gusta el flamenco"), notes("me gusta el flamenco", "ya no me gusta el flamenco").map { it.text })
        assertEquals(2, notes("me gusta el flamenco", "me gusta el rock").size)
        assertEquals(2, notes("mi hija se llama Ana", "mi hija estudia medicina").size)
        assertEquals(DriverMemory.MAX, notes(*Array(60) { "cosa numero$it distinta$it" }).size)
    }

    @Test
    fun olvidar() {
        val n = notes("me gusta el flamenco", "mi hija se llama Ana")
        assertEquals(listOf("me gusta el flamenco"), DriverMemory.matching(n, "flamenco").map { it.text })
        assertTrue(DriverMemory.matching(n, "el fútbol").isEmpty())
        assertTrue(DriverMemory.matching(n, "eso").isEmpty())
    }

    @Test
    fun ordenesDeMemoria() {
        assertEquals(Command.Remember("me gusta el café solo"), VoiceCommands.parse("Recuerda que me gusta el café solo"))
        assertEquals(Command.Remember("odio los atascos"), VoiceCommands.parse("acuérdate de que odio los atascos"))
        assertEquals(Command.ForgetNote("flamenco"), VoiceCommands.parse("olvida lo del flamenco"))
        assertEquals(Command.ForgetNote(null), VoiceCommands.parse("olvida todo lo que sabes de mí"))
        assertEquals(Command.WhatYouKnow, VoiceCommands.parse("¿Qué sabes de mí?"))
        assertEquals(Command.Cancel, VoiceCommands.parse("olvídalo"))
        assertTrue(VoiceCommands.parse("a partir de ahora háblame como un pirata") is Command.Remember)
        assertFalse(VoiceCommands.parse("a partir de ahora pon el brillo al 50") is Command.Remember)
        assertFalse(VoiceCommands.parse("qué sabes de la Alhambra") == Command.WhatYouKnow)
    }

    @Test
    fun ordenesPropias() {
        val c = VoiceCommands.parse("Cuando diga modo viaje pon la radio") as Command.Teach
        assertEquals(DriverMemory.Shortcut("modo viaje", "pon la radio"), c.shortcut)
        val l = listOf(c.shortcut)
        assertEquals(l, DriverMemory.loadShortcuts(DriverMemory.saveShortcuts(l)))
        assertEquals("pon la radio", DriverMemory.expand("Modo viaje", l))
        assertEquals("otra cosa", DriverMemory.expand("otra cosa", l))
        // Ni frases que cortan ni cosas que no son órdenes.
        assertNull(DriverMemory.teach("cuando diga para pon la radio"))
        assertNull(DriverMemory.teach("cuando diga hola me saludas bonito"))
    }

    @Test
    fun quienHabla() {
        val s = SpeakerTurn()
        val car = listOf("Paco", "José Luis")
        assertEquals(SpeakerTurn.DRIVER, s.current(emptyList(), 0))
        // Con acompañantes y sin presentarse, no se supone que sea el conductor.
        assertEquals(SpeakerTurn.UNKNOWN, s.current(car, 0))
        s.set(SpeakerTurn.Who("Paco", false), 1_000)
        assertEquals("Paco", s.current(car, 2_000).label)
        assertEquals(SpeakerTurn.UNKNOWN, s.current(listOf("Marta"), 2_000))
        assertEquals(SpeakerTurn.UNKNOWN, s.current(car, 1_000 + SpeakerTurn.HOLD_MS))

        assertEquals(SpeakerTurn.Who("Paco", false) to "¿cuánto falta?", SpeakerTurn.introduced("Hola, soy Paco, ¿cuánto falta?", "Capi", car))
        assertEquals(SpeakerTurn.Who("José Luis", false) to "", SpeakerTurn.introduced("soy José Luis", "Capi", car))
        assertEquals(SpeakerTurn.DRIVER to "pon la radio", SpeakerTurn.introduced("habla Capi pon la radio", "Capi", car))
        assertNull(SpeakerTurn.introduced("soy un desastre", "Capi", car))
        assertNull(SpeakerTurn.introduced("soy Paco", "Capi", emptyList()))

        assertEquals("Paco", SpeakerTurn.named("de Paco", "Capi", car)?.name)
        assertEquals(SpeakerTurn.DRIVER, SpeakerTurn.named("es de Capi", "Capi", car))
        assertNull(SpeakerTurn.named("pues mío", "Capi", car))
    }

    @Test
    fun laCharlaNoMezclaConductorYAcompanante() {
        val p = ChatBrain.prompt("me encanta el mar", listOf(ChatBrain.Turn("hola", "Hola, Paco.", "Paco")), 50, "Capi", passengers = listOf("Paco"),
            speaker = "Paco", memory = listOf("me gusta el flamenco"), guests = mapOf("Paco" to listOf("soy del Betis")), learn = true)
        assertTrue(p.contains("Ahora te habla Paco"))
        assertTrue(p.contains("Paco: hola\n"))
        assertTrue(p.endsWith("Paco: me encanta el mar\nAthoox:"))
        assertTrue(p.contains("me gusta el flamenco") && p.contains("Lo que ha contado Paco en este viaje: soy del Betis"))
        assertTrue(ChatBrain.prompt("hola", emptyList(), 50, "Capi", passengers = listOf("Paco"), speaker = SpeakerTurn.UNKNOWN_LABEL).contains("No se sabe quién te habla"))
        assertFalse(ChatBrain.prompt("hola", emptyList(), 50, "Capi").contains("{{recuerda"))
    }

    @Test
    fun loAprendidoNoSeLeeEnVozAlta() {
        val (text, learned) = ChatBrain.splitLearned("{{Flamenco}} {{recuerda|Conductor|me gusta el flamenco}} Buen gusto, Capi.")
        assertEquals(listOf("Conductor" to "me gusta el flamenco"), learned)
        assertEquals("Buen gusto, Capi." to "Flamenco", ChatBrain.splitImage(text))
        assertTrue(ChatBrain.splitLearned("{{}} Hola.").second.isEmpty())
        // Pasa entera por la limpieza de la respuesta de Gemini.
        assertEquals(1, ChatBrain.splitLearned(WebAnswer.clean("{{Flamenco}} {{recuerda|Paco|soy del Betis}} ¡Olé!")).second.size)
    }

    @Test
    fun trasElJuegoUnNoVuelveAlInicio() {
        for (no in listOf("no", "no gracias", "no, ya está bien", "otro día", "nada", "hemos terminado")) {
            val c = Conversation()
            c.ask(Pending.Confirm(Command.QuizStart, no = Command.QuizBye), 1_000)
            assertEquals(no, Command.QuizBye, c.resolve(no, 2_000))
        }
        val c = Conversation()
        c.ask(Pending.Confirm(Command.QuizStart, no = Command.QuizBye), 1_000)
        assertEquals(Command.QuizStart, c.resolve("sí", 2_000))
    }
}
