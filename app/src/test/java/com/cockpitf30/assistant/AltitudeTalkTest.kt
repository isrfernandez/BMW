package com.cockpitf30.assistant

import com.cockpitf30.vehicle.trip.Trip
import com.cockpitf30.vehicle.trip.TripInput
import com.cockpitf30.vehicle.trip.TripMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AltitudeTalkTest {
    private val altitude = Command.Info(InfoTopic.ALTITUDE)

    @Test fun understandsTheQuestion() {
        for (q in listOf(
            "¿Cuál ha sido la cota más alta en cuanto a altitud durante el trayecto?", "cuál ha sido la cota más alta del viaje",
            "¿a qué altitud estamos?", "a qué altura estamos", "dime la altitud", "qué altitud hay aquí", "¿cuál es la altitud máxima del viaje?",
            "¿a cuántos metros sobre el nivel del mar vamos?", "cuál ha sido la altitud mínima del recorrido", "¿qué altitud tenemos ahora?",
        )) assertEquals(q, altitude, VoiceCommands.parse(q))
    }

    @Test fun otherHeightsAreNotOurs() {
        for (q in listOf("¿cuál es la altitud del Everest?", "¿a qué altura de la A-6 estamos?", "¿qué altura tiene la torre Eiffel?", "altitud", "llévame a la cota 2000"))
            assertNotEquals(q, altitude, VoiceCommands.parse(q))
    }

    @Test fun answers() {
        val at = 12 * 3_600_000L + 5 * 60_000L
        assertEquals(
            "Estamos a unos 720 metros. La cota más alta de este viaje ha sido de 1042 metros, a las 12:05, y la más baja, 611",
            AltitudeTalk.line(720.4f, true, 1041.6f, at, 611f, true, ZoneOffset.UTC),
        )
        assertTrue("sin contrastar" in AltitudeTalk.line(720f, false, null, null, null, true))
        assertEquals("La cota más alta del último viaje ha sido de 700 metros", AltitudeTalk.line(null, false, 700f, null, 695f, false))
        assertTrue("GPS" in AltitudeTalk.line(null, false, null, null, null, false))
    }

    @Test fun theTripRemembersItsHighestPoint() {
        var t = TripMath.begin(TripInput(0, 50))
        listOf(null, 600f, 900f, 850f, 580f, null).forEachIndexed { i, a -> t = TripMath.step(t, TripInput((i + 1) * 1000L, 50, altitudeM = a)) }
        val back = Trip.fromJson(t.toJson())!!
        assertEquals(900f, back.altMaxM!!, 0.01f)
        assertEquals(3000L, back.altMaxAt)
        assertEquals(580f, back.altMinM!!, 0.01f)
        // Los viajes guardados antes no la traen.
        assertEquals(null, Trip.fromJson("""{"start":1,"last":2}""")!!.altMaxM)
    }
}
