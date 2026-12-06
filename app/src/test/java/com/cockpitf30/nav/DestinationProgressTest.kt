package com.cockpitf30.nav

import com.cockpitf30.assistant.WebAnswer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DestinationProgressTest {
    @Test fun parsesMapsEta() {
        assertEquals(20.0 to 17, DestinationProgress.parseMaps("17 min · 20 km · 14:32 llegada"))
        assertEquals(96.0 to 65, DestinationProgress.parseMaps("1 h 5 min · 96 km"))
        assertEquals(8.4 to 12, DestinationProgress.parseMaps("12 min · 8,4 km"))
        assertEquals(0.35 to null, DestinationProgress.parseMaps("350 m"))
        assertNull(DestinationProgress.parseMaps("Llegada 14:32"))
    }

    @Test fun decodesPolyline() {
        // Ejemplo de la documentación de Google.
        val p = DestinationProgress.decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, p.size)
        assertEquals(38.5, p[0].lat, 1e-6); assertEquals(-120.2, p[0].lon, 1e-6)
        assertEquals(43.252, p[2].lat, 1e-6); assertEquals(-126.453, p[2].lon, 1e-6)
    }

    @Test fun topicStripsQuestion() {
        assertEquals("torre de hércules", WebAnswer.topicOf("qué es la torre de Hércules"))
        assertEquals("miguel de cervantes", WebAnswer.topicOf("quién fue Miguel de Cervantes"))
    }

    @Test fun cleansForSpeech() {
        assertEquals("El Prado cierra a las 20:00 hoy.", WebAnswer.clean("**El Prado** cierra a las 20:00 hoy [1]."))
    }
}
