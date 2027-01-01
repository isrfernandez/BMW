package com.cockpitf30.assistant

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El botón del pánico: «¡silencio, Athoox!» y cómo se sale de ahí. */
class HushTest {
    @After fun reset() { Silence.hush(false) }

    private fun phrases(grammar: String) = Regex("\"([^\"]+)\"").findAll(grammar).map { it.groupValues[1] }.filter { it != "[unk]" }.toList()

    @Test fun `silencio con su nombre es callarse del todo`() {
        for (s in listOf("silencio Athoox", "¡Silencio, Athoox!", "silencio atos", "silencio a tos", "silencio a todos", "silencio átox", "silencio atrox",
            "silencio ya Athoox", "que silencio athoox", "silencio [unk] patos", "silencio total", "botón del pánico", "modo pánico")) {
            assertTrue(s, VoiceCommands.hushes(s))
            assertEquals(s, Command.Hush, VoiceCommands.parse(s))
        }
    }

    @Test fun `silencio a secas o con tiempo sigue como siempre`() {
        for (s in listOf("silencio", "silencio por favor", "silencio 20 minutos", "silencio media hora", "silencio un rato", "cállate", "hola Athoox",
            "me gusta el silencio de la noche", "héroes del silencio", "silencio en la sala", "silencio todo el mundo", "Athoox")) assertFalse(s, VoiceCommands.hushes(s))
        assertEquals(Command.Quiet, VoiceCommands.parse("silencio"))
        assertEquals(Command.Shutdown(20, law = false), VoiceCommands.parse("silencio 20 minutos"))
    }

    @Test fun `solo lo despiertan sus dos frases, y con su nombre`() {
        for (s in listOf("despierta Athoox", "¡Despierta, Athoox!", "ya puedes volver Athoox", "ya puedes volver a tos", "puedes volver atos", "despierta datos", "[unk] despierta a dos"))
            assertTrue(s, VoiceCommands.awakes(s))
        for (s in listOf("despierta", "ya puedes volver", "hola Athoox", "Athoox", "vuelve", "volver a casa", "quiero volver a tos", "despierta a los niños", "ya puedes volver a llamar", "silencio Athoox"))
            assertFalse(s, VoiceCommands.awakes(s))
    }

    @Test fun `cada lista cerrada lleva sus frases y no las de la otra`() {
        val awake = phrases(VoiceCommands.AWAKE_GRAMMAR)
        val wake = phrases(VoiceCommands.WAKE_GRAMMAR)
        assertTrue(awake.any { it.startsWith("despierta") && VoiceCommands.awakes(it) })
        assertTrue(awake.any { it.startsWith("ya puedes volver") && VoiceCommands.awakes(it) })
        assertTrue(awake.none(VoiceCommands::hushes))
        assertTrue(wake.any(VoiceCommands::hushes))
        assertTrue(wake.none(VoiceCommands::awakes))
        // Ninguna de las nuevas se confunde con «Hola Athoox».
        assertTrue(wake.filter { it.startsWith("silencio") }.none { VoiceCommands.afterWakeWord(it) != null })
        assertTrue(awake.filter { !it.startsWith("hola") }.none { VoiceCommands.afterWakeWord(it) != null })
    }

    // Lo que escribe el modelo de la radio con frases dichas por tres voces, en limpio y con ruido de coche.
    @Test fun `callarse pide que la frase acabe en su nombre`() {
        for (s in listOf("silencio a todos", "silencio", "silencio a tours", "silencio athos", "vale silencio todos", "silencio ya a todos", "silencio ya", "silencio ya a tu ex")) assertTrue(s, VoiceCommands.meantIt(false, 0.7, s))
        for (s in listOf("hay que guardar silencio a toda costa", "el silencio de los datos es muy elocuente", "héroes del silencio en el estadio", "el servicio a todos", ""))
            assertFalse(s, VoiceCommands.meantIt(false, 0.95, s))
        assertFalse(VoiceCommands.meantIt(false, 0.4, "silencio a todos"))
    }

    @Test fun `despertar tambien, pero muy seguro le basta`() {
        for (s in listOf("despierta a todos", "despierta atrás", "despierta", "ya puedes volver a todos", "ya puedes volver aquí", "ya puedes volver a", "ya pueden volver al", "despierta a tu ex", "despierta ya a todos")) assertTrue(s, VoiceCommands.meantIt(true, 0.7, s))
        for (s in listOf("despierta a los niños", "despierta los niños", "despierta a los niños que llegamos", "cuando quieras volver a casa me lo dices", "puedes volver a casa",
            "despierta tu hermano", "despierta a tu hijo", "despierta tu curiosidad", "puedes volver al cole"))
            assertFalse(s, VoiceCommands.meantIt(true, 0.95, s))
        // El libre no se ha enterado de nada: manda lo segura que esté la lista cerrada.
        assertTrue(VoiceCommands.meantIt(true, 0.9, "es cierto"))
        assertFalse(VoiceCommands.meantIt(true, 0.7, "es cierto"))
    }

    @Test fun `se empieza a repasar con la primera palabra que lo llama`() {
        for (s in listOf("hola", "[unk] hola a", "silencio", "silencio a")) assertTrue(s, VoiceCommands.mayCall(s, hushed = false))
        for (s in listOf("despierta", "ya puedes", "puedes volver a")) assertTrue(s, VoiceCommands.mayCall(s, hushed = true))
        for (s in listOf("", "[unk]", "despierta")) assertFalse(s, VoiceCommands.mayCall(s, hushed = false))
        for (s in listOf("", "[unk]", "hola", "ya")) assertFalse(s, VoiceCommands.mayCall(s, hushed = true))
    }

    @Test fun `solo se oye otra vez si el libre no se ha enterado`() {
        assertTrue(VoiceCommands.settled(false, 0.7, "silencio a todos"))
        assertTrue(VoiceCommands.settled(false, 0.7, "hay que guardar silencio a toda costa"))
        assertFalse(VoiceCommands.settled(false, 0.95, "el servicio a todos"))
        assertFalse(VoiceCommands.settled(true, 0.7, "es cierto"))
        // Para despertar ya basta con lo segura que está la lista cerrada.
        assertTrue(VoiceCommands.settled(true, 0.9, "es cierto"))
    }

    @Test fun `al despertar sigue donde estaba, si no ha pasado mucho`() {
        val ask = Pending.Confirm(Command.Joke)
        val p = SleepPoint("y luego a la derecha.", ask, 1_000)
        assertEquals("y luego a la derecha.", p.rest(1_000 + 9 * 60_000))
        assertEquals(ask, p.pending(1_000 + 60_000))
        // Un «sí» media hora después no puede ser la respuesta a aquello.
        assertNull(p.pending(1_000 + 3 * 60_000))
        assertNull(p.rest(1_000 + 11 * 60_000))
        assertNull(SleepPoint(null, null, 1_000).rest(1_001))
    }

    @Test fun `al despertar se ve que escucha y por donde se sigue`() {
        assertEquals("Te escucho", Silence.awakeHint(false, null))
        assertTrue(Silence.awakeHint(true, null).contains("«sigue»"))
        assertEquals("Te escucho. ¿Te llevo?", Silence.awakeHint(true, "¿Te llevo?"))
    }

    @Test fun `el silencio total no caduca y anula al que tenia hora`() {
        val now = 1_000_000L
        Silence.start(30, now)
        Silence.hush(true)
        assertTrue(Silence.active(now + 365L * 86_400_000L))
        assertEquals(0, Silence.minutesLeft(now))
        // «Vuelve» y lo que acaba el silencio con hora no lo toca.
        Silence.stop()
        assertTrue(Silence.total.value)
        Silence.hush(false)
        assertFalse(Silence.active(now))
    }
}
