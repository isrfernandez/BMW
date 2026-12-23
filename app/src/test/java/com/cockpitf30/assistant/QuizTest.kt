package com.cockpitf30.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QuizTest {
    @Test fun laFinalDeLaDemoAcabaConGanadoraYLogro() {
        for (seed in 0..20) {
            val (g, text) = Quiz.demoFinal("Capi", "Lourdes", kotlin.random.Random(seed))
            assertEquals("Capi", g.who)
            assertEquals(listOf(2, 3), g.players.indices.map { p -> g.answersOf(p).count { it } })
            assertTrue(g.question in text && g.options.all { it in text })
            val (n, _) = Quiz.answer(g, g.right)
            assertEquals("Lourdes", n.who)
            assertEquals(listOf(3, 3), n.scores)
            assertTrue(n.question != g.question && !n.over)
            val (end, last) = Quiz.answer(n, n.right)
            assertTrue(end.over && "Gana Lourdes" in last)
            assertEquals("Racha imparable", Quiz.award(end).title)
        }
    }

    @Test fun todasLasPreguntasSeEntienden() {
        val items = QuizBank.ITEMS + QuizBankMore.ITEMS
        assertTrue("${items.size}", items.size >= 600 && items.size == Quiz.size)
        assertTrue(items.all { it.options.size == 3 && it.q.startsWith("¿") && it.q.endsWith("?") })
        assertEquals("preguntas repetidas", items.size, items.map { it.q }.distinct().size)
        val bad = ArrayList<String>()
        for (it in items) for (shift in 0..2) {
            val o = List(3) { i -> it.options[(i + shift) % 3] }
            assertEquals(it.q, 3, o.distinct().size)
            o.forEachIndexed { i, text ->
                for (heard in listOf(text, text.lowercase(), "creo que es $text", "$text por favor")) if (Quiz.match(o, heard) != i) bad += "${it.q} «$heard» en $o"
            }
            for ((i, forms) in listOf(listOf("uno", "la uno", "1", "la primera", "la a"), listOf("dos", "la dos", "2", "la segunda", "la b", "creo que la dos"), listOf("tres", "la tres", "3", "la tercera", "la c")).withIndex())
                for (f in forms) if (Quiz.match(o, f) != i) bad += "${it.q} «$f» en $o"
        }
        assertTrue(bad.map { it.substringBefore("?") }.distinct().size.toString() + " · " + bad.distinctBy { it.substringBefore("?") }.joinToString(" ## "), bad.isEmpty())
    }

    @Test fun respuestasParcialesYRaras() {
        val o = listOf("Neil Armstrong", "Buzz Aldrin", "Yuri Gagarin")
        assertEquals(0, Quiz.match(o, "Armstrong"))
        assertNull(Quiz.match(o, "Napoleón"))
        assertNull(Quiz.match(o, "la dos o la tres"))
        assertNull(Quiz.match(o, "vamos a la playa"))
        assertEquals(0, Quiz.match(listOf("Ocho", "Siete", "Nueve"), "8"))
        assertEquals(1, Quiz.match(listOf("206", "156", "306"), "156 huesos"))
    }

    @Test fun ordenesDelJuego() {
        val p = VoiceCommands::parse
        for (t in listOf("vamos a jugar", "juguemos", "jugamos a algo", "jugar a las preguntas", "trivial", "preguntas y respuestas", "otra partida", "venga, vamos a jugar otra vez")) assertEquals(t, Command.QuizStart, p(t))
        for (t in listOf("termina el juego", "se acabó el juego", "fin del juego", "para el juego", "dejamos de jugar", "quita la partida")) assertEquals(t, Command.QuizStop, p(t))
        for (t in listOf("seguimos jugando", "continúa el juego", "sigue con el juego")) assertEquals(t, Command.QuizResume, p(t))
        for (t in listOf("marcador", "quién va ganando", "cuántos puntos llevo")) assertEquals(t, Command.QuizScore, p(t))
        for (t in listOf("pon la radio", "para", "adivinanza", "quién ganó la liga", "cuéntame algo", "cancela la ruta")) assertFalse(t, p(t).javaClass.simpleName.startsWith("Quiz"))
    }

    @Test fun contestarConUnaPreguntaEnElAire() {
        fun heard(t: String, o: List<String> = listOf("Sevilla", "Granada", "Córdoba")) = Conversation().let { it.ask(Pending.Quiz(o), 0); it.resolve(t, 1_000) }
        assertEquals(Command.QuizAnswer(1), heard("la dos"))
        assertEquals(Command.QuizAnswer(0), heard("Sevilla"))
        for (t in listOf("no lo sé", "ni idea", "paso")) assertEquals(t, Command.QuizAnswer(null), heard(t))
        assertEquals(Command.QuizRepeat, heard("repite la pregunta"))
        assertEquals(Command.QuizScore, heard("cómo vamos"))
        assertEquals(Command.QuizPause, heard("cancela"))
        assertEquals(Command.QuizStop, heard("termina el juego"))
        assertEquals(Command.QuizUnclear, heard("Alicante"))
        // Lo demás sigue funcionando en plena partida.
        assertTrue(heard("llévame a Sevilla por la autovía") is Command.Navigate)
        assertEquals(VoiceCommands.parse("pon la radio"), heard("pon la radio"))
        // Respuestas que sueltas serían otra cosa.
        assertEquals(Command.QuizAnswer(0), heard("gasolina", listOf("Gasolina", "Diésel", "Gas")))
        assertEquals(Command.QuizAnswer(2), heard("la temperatura", listOf("Las vueltas del motor", "La velocidad", "La temperatura")))
    }

    /** «Vamos a jugar…» acabó poniendo ruta a un sitio llamado Jugar, a 8000 km. */
    @Test fun jugarNoEsUnDestino() {
        for (t in listOf("vamos a jugar un poco", "venga vamos a jugar con Pablo", "Athoox vamos a jugar a un juego", "ahora queremos jugar", "vamos a jugar al juego de preguntas"))
            assertEquals(t, Command.QuizStart, VoiceCommands.parse(t))
        for (t in listOf("vamos a comer", "vamos a jugar al fútbol", "vamos a ver", "vamos a descansar", "ir a trabajar")) assertFalse(t, VoiceCommands.parse(t) is Command.Navigate)
        for (d in listOf("Cádiz", "Santander", "Gibraltar", "Jerez")) assertEquals(Command.Navigate(VoiceCommands.normalize(d)), VoiceCommands.parse("vamos a $d"))
    }

    @Test fun noRepiteEntrePartidas() {
        Personality.recent.clear()
        val seen = HashSet<String>()
        repeat(40) { k ->
            var g = Quiz.start(listOf("Capi", "Marta"), Random(k)).first
            while (!g.over) { assertTrue("repetida: ${g.question}", seen.add(g.question)); g = Quiz.answer(g, 0, Random(k * 100 + g.asked)).first }
            // Como al apagar y encender la radio: se guarda y se vuelve a leer.
            Personality.recent.load(Personality.recent.save())
        }
        assertEquals(400, seen.size)
    }

    @Test fun logros() {
        fun game(a: String, b: String) = QuizGame(listOf("Capi", "Marta"), listOf(a.count { it == '1' }, b.count { it == '1' }), 10, 10, "", listOf("a", "b", "c"), 0, null, over = true,
            log = a.indices.flatMap { listOf(a[it] == '1', b[it] == '1') })
        fun title(a: String, b: String) = Quiz.award(game(a, b)).let { "${it.title}/${it.headline}" }
        assertEquals("Pleno/Capi", title("11111", "11011"))
        assertEquals("Remontada/Marta", title("11000", "00111"))
        assertEquals("Paliza/Capi", title("11101", "10000"))
        assertEquals("Racha imparable/Capi", title("11100", "10000"))
        assertEquals("Por los pelos/Marta", title("01010", "11010"))
        assertEquals("Empate técnico/Capi y Marta", title("11000", "00011"))
        assertEquals("Carretera cortada/Nadie ha puntuado", title("00000", "00000"))
        assertTrue(Quiz.finalText(game("11000", "00111")).contains("Logro: remontada"))
        assertEquals(listOf(true, true, false, false, false), game("11000", "00111").answersOf(0))
    }

    @Test fun partidaCompleta() {
        var (g, text) = Quiz.start(listOf("Capi", "Marta"), Random(1))
        assertTrue(text, text.contains("Capi y Marta") && text.contains("Capi, te toca") && text.contains("Uno, ") && text.contains("Tres, "))
        val seen = HashSet<String>()
        while (!g.over) {
            assertTrue("repetida: ${g.question}", seen.add(g.question))
            assertEquals(g.options.size, 3)
            val marta = g.turn == 1
            val r = Quiz.answer(g, if (marta) g.right else (g.right + 1) % 3, Random(g.asked))
            if (!marta) assertTrue(r.second, r.second.contains("Era la "))
            g = r.first; text = r.second
        }
        assertEquals(10, seen.size)
        assertEquals(listOf(0, 5), g.scores)
        assertTrue(text, text.contains("Gana Marta, con 5 puntos") && text.endsWith("¿Otra partida?"))
        assertNotEquals(true, Quiz.playing)
    }

    @Test fun soloYEmpate() {
        var (g, text) = Quiz.start(listOf("Capi"), Random(2))
        assertTrue(g.solo && "te toca" !in text)
        while (!g.over) Quiz.answer(g, null, Random(g.asked)).let { g = it.first; text = it.second }
        assertTrue(text, text.contains("0 de 8"))
        val tie = QuizGame(listOf("Ana", "Inés"), listOf(1, 1), 10, 10, "", listOf("a", "b", "c"), 0, null)
        assertTrue(Quiz.finalText(tie), Quiz.finalText(tie).contains("Empate entre Ana e Inés, con un punto"))
    }
}
