package com.cockpitf30.nav

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Las altitudes salen de Open-Meteo y, si falla (el 28/12 daba «503»), de la reserva. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ElevationsTest {
    private val pts = listOf(GeoPoint(40.1, -3.7), GeoPoint(40.2, -3.8))
    private val asked = ArrayList<String>()
    private var now = 0L

    @Before fun setUp() { Elevations.reset(); Elevations.clock = { now } }
    @After fun tearDown() = Elevations.reset()

    private fun answers(meteo: () -> String, topo: () -> String) {
        Elevations.get = { url -> asked += url; if ("open-meteo" in url) meteo() else topo() }
    }

    @Test fun firstServiceIsEnough() {
        answers({ """{"elevation":[650.0,712.5]}""" }, { error("no hacía falta") })
        assertEquals(listOf(650f, 712.5f), Elevations.of(pts))
        assertEquals(1, asked.size)
    }

    @Test fun fallsBackAndStopsAskingTheBrokenOneForAWhile() {
        answers({ error("HTTP 503") }, { """{"results":[{"elevation":650.2},{"elevation":700.0}],"status":"OK"}""" })
        assertEquals(listOf(650.2f, 700f), Elevations.of(pts))
        assertTrue(asked[1], "eudem25m?locations=40.10000,-3.70000%7C40.20000,-3.80000" in asked[1])
        asked.clear(); now += 60_000
        Elevations.of(pts)
        assertTrue(asked.toString(), asked.single().contains("opentopodata"))
        // Pasado el rato se vuelve a probar el primero.
        asked.clear(); now += 90_000
        Elevations.of(pts)
        assertEquals(2, asked.size)
    }

    @Test fun oneMissingPointTakesItsNeighbour() {
        answers({ error("caído") }, { """{"results":[{"elevation":null},{"elevation":12.0}]}""" })
        assertEquals(listOf(12f, 12f), Elevations.of(pts))
    }

    @Test fun saysWhyWhenNobodyAnswers() {
        answers({ error("HTTP 503") }, { error("HTTP 429") })
        val e = runCatching { Elevations.of(pts) }.exceptionOrNull()!!
        assertTrue(e.message!!, "503" in e.message!! && "429" in e.message!!)
    }

    @Test fun aShortAnswerIsNotUsed() {
        answers({ """{"elevation":[650.0]}""" }, { """{"results":[{"elevation":1.0},{"elevation":2.0}]}""" })
        assertEquals(listOf(1f, 2f), Elevations.of(pts))
    }
}
