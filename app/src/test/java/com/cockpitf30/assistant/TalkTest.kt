package com.cockpitf30.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TalkTest {
    private val answer = Command.Chat("chat.answer")
    private fun reply(text: String) = Conversation().apply { ask(Pending.Reply, 0) }.resolve(text, 1)

    @Test fun loQueContestasNoEsUnaOrden() {
        for (t in listOf("sí", "no", "nada", "claro que sí", "me gustaría ir a Japón", "mi primer coche fue un Renault Clio", "se llamaba Toby",
            "un viaje a Noruega", "dormir la siesta", "comer en un restaurante", "escuchar la radio", "música de los ochenta", "hace mucho calor",
            "muy bien gracias", "ir a casa", "mañana", "otra"))
            assertEquals(t, answer, reply(t))
    }

    @Test fun lasOrdenesSiguenSiendoOrdenes() {
        for (t in listOf("llévame a Cuenca", "vamos a Cuenca", "pon la radio", "qué tiempo hace", "dónde hay una gasolinera", "cállate", "silencio",
            "cancela", "para", "cuéntame un chiste", "no me interesa", "gracias"))
            assertFalse("$t → ${reply(t)}", reply(t) == answer)
        // Sin pregunta de por medio no cambia nada.
        assertEquals(Command.Cancel, Conversation().resolve("no", 1))
        assertTrue(Conversation().resolve("me gustaría ir a Japón", 1) is Command.Navigate)
    }

    @Test fun queEsperaRespuesta() {
        assertTrue(Talk.asks("¿Qué tal vas?"))
        assertTrue(Talk.asks("¿Cuál fue tu primer coche? Los primeros coches nunca se olvidan."))
        assertTrue(Talk.asks("Si este viaje tuviera banda sonora, ¿qué canción sería? Yo diría algo de rock tranquilo."))
        assertFalse(Talk.asks("¿Sabes qué me gusta de viajar contigo? Que nunca me pides que conduzca yo."))
        assertFalse(Talk.asks("Interesante, ¿verdad? Bueno, un poco."))
        assertFalse(Talk.asks("Vamos bien."))
    }

    @Test fun laPeticionLlevaLaPregunta() {
        val p = ChatBrain.prompt("un Clio", emptyList(), 50, null, answering = "¿Cuál fue tu primer coche?", trip = "tiempo: nublado")
        assertTrue(p.contains("Acabas de preguntar: «¿Cuál fue tu primer coche?»"))
        assertTrue(p.contains("tiempo: nublado"))
        assertTrue(p.endsWith("Conductor: un Clio\nAthoox:"))
    }

    @Test fun avisaUnaVezAlPerderLaVozYAlRecuperarla() {
        val w = VoiceWatch()
        var now = 0L
        fun n(good: Boolean, wanted: Boolean = true, capped: Boolean = false) = w.notice(wanted, good, capped, now) { it.first() }
        assertNull("al arrancar sin datos no dice nada", n(false))
        assertNull(n(true)); w.goodSpoken()
        assertTrue(n(false)!!.contains("Google"))
        assertNull("solo una vez", n(false))
        assertNotNull(n(true)); w.goodSpoken()
        assertNull(n(true))
        now += 60_000
        assertNull("va y viene: no insiste", n(false))
        assertNull(n(true)); w.goodSpoken()
        now += VoiceWatch.QUIET_MS
        assertNotNull(n(false))
        assertNull("voz buena desactivada en Ajustes", n(false, wanted = false))
        now += VoiceWatch.QUIET_MS
        w.goodSpoken()
        assertEquals(VoiceWatch.CAPPED, n(false, capped = true))
        assertNull(n(true))
    }

    /** Lo que dice no puede sonar a una orden de corte: se cortaría a sí misma. */
    @Test fun lasFrasesNuevasNoLaCortan() {
        val all = Talk.THINKING + Talk.NO_ANSWER + Talk.AGAIN + VoiceWatch.LOST + VoiceWatch.FIXING + VoiceWatch.MEANWHILE +
            VoiceWatch.BACK + VoiceWatch.BACK_TAIL + VoiceWatch.CAPPED
        for (l in all) {
            assertTrue(l, VoiceCommands.stopKinds(l).isEmpty())
            assertFalse(l, Regex("\\b(para|espera|pausa|hola|athoox|un momento)\\b").containsMatchIn(VoiceCommands.normalize(l)))
        }
        for (l in Talk.AGAIN) assertTrue(l, Talk.asks(l))
    }

    @Test fun fotoDeLoQueSeHabla() {
        assertEquals("Ah, el Clio. ¿De qué color era?" to "Renault Clio", ChatBrain.splitImage("{{Renault Clio}} Ah, el Clio. ¿De qué color era?"))
        assertEquals("Me alegro." to null, ChatBrain.splitImage("{{}} Me alegro."))
        assertEquals("Me alegro." to null, ChatBrain.splitImage("Me alegro."))
        // La limpieza de Gemini no se come la etiqueta.
        assertEquals("Roma", ChatBrain.splitImage(WebAnswer.clean("{{Roma}}\n**Roma** en primavera es otra cosa.")).second)
        assertTrue(ChatBrain.prompt("un Clio", emptyList(), 50, null).contains("{{Renault Clio}}"))
        assertTrue(com.cockpitf30.nav.Wiki.matches("Renault Clio", "Renault Clio"))
        assertTrue(com.cockpitf30.nav.Wiki.matches("Roma", "Roma"))
        assertTrue(com.cockpitf30.nav.Wiki.matches("El Padrino", "El padrino (película)"))
        assertFalse(com.cockpitf30.nav.Wiki.matches("Renault Clio", "Renault"))
    }

    @Test fun laSeguridadMandaYLuegoRetoma() {
        // Lo que dice al cortarse y al retomar no puede contener órdenes: su eco la pararía.
        for (l in Talk.CUT_IN + Talk.allResumeLines + com.cockpitf30.ui.components.DemoTour.CHAT_REPLY + com.cockpitf30.ui.components.DemoTour.CHAT_QUESTION) {
            assertTrue(l, VoiceCommands.stopKinds(l).isEmpty())
            assertNull(l, VoiceCommands.bargePhraseAtEnd(l))
            assertFalse(l, Regex("\\b(para|espera|pausa|hola|athoox|un momento|sigue|continua)\\b").containsMatchIn(VoiceCommands.normalize(l)))
        }
        assertEquals(Talk.Resume.TOURISM, Talk.resumeKind(false, null, "TOURISM", false))
        assertEquals(Talk.Resume.CHAT, Talk.resumeKind(false, "Charla", "TOURISM", false))
        assertEquals(Talk.Resume.FOOD, Talk.resumeKind(false, null, "FOOD", false))
        assertEquals(Talk.Resume.QUESTION, Talk.resumeKind(false, null, "TOURISM", true))
        assertEquals(Talk.Resume.QUIZ, Talk.resumeKind(true, null, null, true))
        assertEquals(Talk.Resume.OTHER, Talk.resumeKind(false, null, "SAFETY", false))
        assertEquals("Retomo la información turística.", Talk.resumeLine(Talk.Resume.TOURISM) { it.first() })
        assertEquals("¿cuál fue tu primer coche?", Talk.lastQuestion("Por cierto, ¿cuál fue tu primer coche? Los primeros nunca se olvidan."))
        assertEquals("Y tú, ¿qué ciudad te gustaría ver?".substringAfter(", "), Talk.lastQuestion("Me encanta viajar. Y tú, ¿qué ciudad te gustaría ver?"))
        assertEquals("Qué tal vas?", Talk.lastQuestion("Hola. Qué tal vas?"))
        assertNull(Talk.lastQuestion("Sin preguntas."))
    }

    // «Umm» tiraba la respuesta que ya venía y volvía a preguntar (1.0.145).
    @Test fun unUmmNoEsUnaFrase() {
        for (s in listOf("umm", "Um", "mmm", "eh", "ehh", "em", "hum", "hmm", "ah", "uf", "eh… umm")) {
            assertTrue(s, Talk.isHesitation(s, false)); assertTrue(s, Talk.isHesitation(s, true))
        }
        // Mientras piensa, asentir tampoco es otra frase; con la pregunta en el aire, sí que contesta.
        for (s in listOf("ajá", "vale", "sí", "ya", "a ver", "claro", "sí, claro", "bueno, eh")) {
            assertTrue(s, Talk.isHesitation(s, true)); assertFalse(s, Talk.isHesitation(s, false))
        }
        for (s in listOf("no", "para", "vale ya", "ya vale", "vale vale", "cancela", "silencio", "ya está bien", "hola", "a Roma", "me encantó", "un helado", "", "eh para"))
            assertFalse(s, Talk.isHesitation(s, true))
    }

    @Test fun frasesSeguidasSeJuntan() {
        assertEquals("Fui a Roma, y a Florencia", Talk.join("Fui a Roma", "y a Florencia"))
        assertEquals("Fui a Roma. Me encantó", Talk.join("Fui a Roma", "Me encantó"))
        assertEquals("Fui a Roma. Bueno, también a Nápoles", Talk.join("Fui a Roma.", "Bueno, también a Nápoles"))
        assertEquals("Hola", Talk.join(null, "Hola"))
        assertEquals("Fui a Roma, pero llovía", Talk.join("Fui a Roma", "Pero llovía"))
    }
}
