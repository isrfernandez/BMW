package com.cockpitf30.assistant

import com.cockpitf30.drive.Rhythm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PassengersTest {
    private val min = 60_000L

    @Test fun alta() {
        for (t in listOf("mi acompañante es Marta", "Mi acompañante se llama Marta", "viene conmigo Marta", "hoy voy con Marta", "te presento a Marta", "hoy me acompaña Marta", "Marta viene conmigo"))
            assertEquals(t, Command.Passenger(listOf("Marta")), VoiceCommands.parse(t))
        assertEquals(Command.Passenger(listOf("Marta", "José")), VoiceCommands.parse("mis acompañantes son Marta y José"))
        assertEquals(Command.Passenger(listOf("Marta", "Luis", "Ana")), VoiceCommands.parse("vienen conmigo Marta, Luis y Ana"))
        assertEquals(Command.Passenger(listOf("María José")), VoiceCommands.parse("mi acompañante es María José"))
        assertEquals(Command.Passenger(emptyList()), VoiceCommands.parse("llevo un acompañante"))
        assertEquals(Command.AskPassengers, VoiceCommands.parse("quién viene conmigo"))
    }

    /** Lo que pasó en el coche: «Pablo Lourdes Inés» acabó siendo una sola persona. */
    @Test fun nombresSeguidosSinComas() {
        fun names(t: String) = (VoiceCommands.parse(t) as Command.Passenger).names
        assertEquals(listOf("Lourdes", "Pablo", "Inés"), names("ahora me acompañan Lourdes Pablo e Inés"))
        assertEquals(listOf("Lourdes", "Pablo", "Inés"), names("me acompañan Lourdes Pablo Inés"))
        assertEquals(listOf("José Luis", "Lourdes", "Pablo"), names("me acompañan José Luis Lourdes Pablo"))
        assertEquals(listOf("Lourdes", "María José"), names("mis acompañantes son Lourdes María José"))
        assertEquals(listOf("María Carmen", "Luis"), names("vienen conmigo María del Carmen y Luis"))
        assertEquals(listOf("Marta García"), names("mi acompañante es Marta García"))
    }

    @Test fun losNuevosSustituyenALosDeAntes() {
        var s = Passengers.set(Passengers.Session(), listOf("Lourdes"), 1_000)
        s = Passengers.set(s, listOf("Pablo", "Inés"), 2_000)
        assertEquals(listOf("Pablo", "Inés"), s.names)
        assertEquals(Command.Passenger(listOf("Ana"), add = true), VoiceCommands.parse("también viene Ana"))
        assertEquals(listOf("Pablo", "Inés", "Ana"), Passengers.set(s, listOf("Ana"), 3_000, keep = true).names)
        assertEquals(1_000L, s.since)
    }

    @Test fun noSonNombres() {
        for (t in listOf("voy con prisa", "voy con gasolina justa", "voy con mucho sueño", "voy con el coche lleno", "soy Luis", "copiloto", "pon la radio", "la ventanilla se baja"))
            assertFalse(t, VoiceCommands.parse(t).let { it is Command.Passenger || it is Command.PassengerLeft })
    }

    @Test fun baja() {
        for (t in listOf("Marta se ha bajado", "se baja Marta", "Marta se queda aquí", "dejamos a Marta aquí")) assertEquals(t, Command.PassengerLeft(listOf("Marta")), VoiceCommands.parse(t))
        assertEquals(Command.PassengerLeft(listOf("Lourdes", "Pablo")), VoiceCommands.parse("se bajan Lourdes y Pablo"))
        for (t in listOf("ya voy solo", "voy sola", "mi acompañante se ha bajado", "ya no llevo acompañante")) assertEquals(t, Command.PassengerLeft(emptyList()), VoiceCommands.parse(t))
        val s = Passengers.set(Passengers.Session(), listOf("Marta", "Luis"), 0)
        assertEquals(listOf("Luis"), Passengers.remove(s, listOf("marta")).names)
        assertTrue(Passengers.remove(s, emptyList()).names.isEmpty())
    }

    /** Lo del coche: se despidió de ellos y al arrancar al día siguiente seguían «dentro». */
    @Test fun noPasanDeUnViajeAlSiguiente() {
        val ayer = 1_000 * min
        var s = Passengers.moved(Passengers.set(Passengers.Session(), listOf("Marta", "Luis"), ayer), ayer + 40 * min)
        assertFalse("mismo viaje", s.fromOtherTrip(ayer - 5 * min))
        assertFalse("sin viaje en marcha no se sabe", s.fromOtherTrip(null))
        assertFalse("parada corta", s.fromOtherTrip(ayer + 48 * min))
        val hoy = ayer + 20 * 60 * min
        assertTrue(s.fromOtherTrip(hoy))
        // El coche ya se está moviendo cuando se mira: antes eso bastaba para darlos por presentes.
        assertFalse(Passengers.moved(s, hoy + min).over(hoy + min))
        // Dichos antes de arrancar: valen para el viaje que empieza enseguida, no para el de mañana.
        s = Passengers.set(Passengers.Session(), listOf("Ana"), ayer)
        assertFalse(s.fromOtherTrip(ayer + 10 * min))
        assertTrue(s.fromOtherTrip(hoy))
        assertFalse(Passengers.Session().fromOtherTrip(hoy))
    }

    @Test fun despedirseDeTodos() {
        for (t in listOf("despídete de ellos", "despídete de mis acompañantes", "di adiós a todos", "ya se han ido", "ya se han ido todos", "ya se han bajado los dos", "se bajan todos", "ya no están"))
            assertEquals(t, Command.PassengerLeft(emptyList()), VoiceCommands.parse(t))
        assertEquals(Command.PassengerLeft(listOf("Marta")), VoiceCommands.parse("despídete de Marta"))
        assertEquals(Command.PassengerLeft(listOf("Marta")), VoiceCommands.parse("Marta ya no viene"))
        for (t in listOf("el GPS ya no va", "se ha ido la cobertura", "ya no está la canción")) assertFalse(t, VoiceCommands.parse(t) is Command.PassengerLeft)
    }

    @Test fun preguntaElNombreSiNoLoDices() {
        for (t in listOf("Marta", "se llama Marta", "mi acompañante es Marta")) {
            val c = Conversation()
            c.ask(Pending.PassengerName, 0)
            assertEquals(t, Command.Passenger(listOf("Marta")), c.resolve(t, 1_000))
        }
    }

    @Test fun soloEsteViaje() {
        var s = Passengers.set(Passengers.Session(), listOf("Marta"), 1_000)
        assertFalse("antes de arrancar", s.over(30 * min))
        assertTrue("nunca se arrancó", s.over(2 * 60 * min))
        s = Passengers.moved(s, 20 * min)
        // Repostar con la radio apagada: se guarda y sigue a los 8 minutos; a los 11, ya no.
        val loaded = Passengers.load(s.save())
        assertEquals(s, loaded)
        assertFalse(loaded.over(28 * min))
        assertTrue(loaded.over(31 * min))
        // Un movimiento anterior a presentarlo no cuenta.
        assertEquals(0L, Passengers.moved(Passengers.set(Passengers.Session(), listOf("Ana"), 50 * min), 20 * min).moved)
        // Quien venía en un viaje terminado no vuelve al añadir a otra persona.
        assertEquals(listOf("Ana"), Passengers.set(loaded, listOf("Ana"), 60 * min, keep = true).names)
        assertTrue(Passengers.load(null).names.isEmpty() && Passengers.load("basura").names.isEmpty())
    }

    @Test fun frasesCompletasYSinRepetirTipo() {
        val snap = CopilotSnapshot(now = 0, hour = 12, destName = "Cádiz", destKm = 80.0, sightsNear = listOf("el castillo"))
        var last: String? = null
        val seen = HashSet<String>()
        repeat(300) { i ->
            val l = Passengers.line("Marta", snap, 75, last, Random(i))
            assertTrue(l.text, l.text.startsWith("Marta,") && "{" !in l.text)
            assertTrue(l.kind != last)
            last = l.kind; seen += l.kind
        }
        assertEquals(setOf("fact", "errand", "talk", "riddle", "joke", "sights", "dest"), seen)
        repeat(60) { i ->
            for (names in listOf(listOf("Marta"), listOf("Marta", "Inés"))) for (d in listOf("Capi", null)) {
                val all = Passengers.hello(names, d, 75, Random(i)) + Passengers.bye(names, Random(i)) + Passengers.arrived(names, d, 120.0, 90 * min, Random(i))
                assertTrue(all, "{" !in all && "Marta" in all)
            }
            assertTrue("Capi" in Passengers.arrived(listOf("Marta"), "Capi", null, null, Random(i)))
        }
        assertEquals("Marta, Luis e Inés", Passengers.joined(listOf("Marta", "Luis", "Inés")))
    }

    @Test fun llegada() {
        val w = ArrivalWatch()
        assertFalse(w.step(0.1, 0, 0)); assertFalse("aparcado junto al destino", w.step(0.1, 0, 10_000))
        assertFalse(w.step(12.0, 90, 20_000))
        assertFalse("semáforo a 400 m", w.step(0.4, 0, 30_000)); assertFalse(w.step(0.4, 0, 40_000))
        assertFalse(w.step(0.1, 20, 50_000))
        // Maps quita su aviso al llegar: sin kilómetros también vale.
        assertFalse(w.step(null, 0, 60_000)); assertTrue(w.step(null, 0, 66_000))
        assertFalse("solo una vez", w.step(null, 0, 72_000))
    }

    @Test fun loUrgenteVaPrimero() {
        val mem = Copilot.Memory()
        assertTrue(Copilot.hasUrgent(CopilotSnapshot(now = 0, hour = 12, rangeKm = 40), mem))
        assertFalse(Copilot.hasUrgent(CopilotSnapshot(now = 0, hour = 12, rangeKm = 400, rhythm = Rhythm.AUTOPISTA), mem))
    }

    @Test fun geminiSabeQuienViene() {
        val p = ChatBrain.prompt("hola", emptyList(), 50, "Capi", passengers = listOf("Marta"))
        assertTrue(p.contains("también va Marta de acompañante"))
        assertNull(Regex("acompañante").find(ChatBrain.prompt("hola", emptyList(), 50, "Capi")))
    }
}
