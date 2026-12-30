package com.cockpitf30.assistant

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun `el libre tiene que haber oido la palabra clave`() {
        assertTrue(VoiceCommands.echoesHush("silencio a todos"))
        assertFalse(VoiceCommands.echoesHush("el servicio a todos"))
        assertTrue(VoiceCommands.echoesAwake("despierta a todos"))
        assertTrue(VoiceCommands.echoesAwake("ya puedes volver auto"))
        assertFalse(VoiceCommands.echoesAwake("la puerta de atrás"))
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
