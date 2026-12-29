package com.cockpitf30.nav

import com.cockpitf30.drive.CoverageEvent
import com.cockpitf30.drive.CoverageWatch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** 1.0.137: avisos que se perdían sin decir nada. */
class AlertLossTest {
    @After fun clean() { SpeedCameras.onAlert = null; SpeedCameras.preview(CameraState()) }

    @Test
    fun unaConsultaFallidaNoEsQueNoHayaRadares() {
        val bad = """{"elements":[],"remark":"runtime error: Query timed out"}"""
        assertThrows(IllegalStateException::class.java) { SpeedCameras.parse(bad) }
        assertThrows(IllegalStateException::class.java) { RoadAhead.parse(bad) }
        assertEquals(0, SpeedCameras.parse("""{"elements":[]}""").size)
    }

    @Test
    fun sinGpsAvisaDelRadarCercanoAunqueNoSepaElRumbo() {
        val pos = GeoPoint(40.0, -3.0)
        // Unos 330 m al norte, con el rumbo (falso) al sur.
        SpeedCameras.preview(CameraState(cameras = listOf(SpeedCamera(id = 7, lat = 40.003, lon = -3.0, maxspeed = 90, kind = null, direction = null))))
        val said = ArrayList<Boolean>()
        SpeedCameras.onAlert = { _, rough -> said += rough }
        SpeedCameras.update(pos, 180f)
        SpeedCameras.update(pos, 180f, rough = true, speedKmh = 0)
        assertEquals(0, said.size)
        SpeedCameras.update(pos, 180f, rough = true, speedKmh = 60)
        SpeedCameras.update(pos, 180f, rough = true, speedKmh = 60)
        assertEquals(listOf(true), said)
    }

    @Test
    fun enMarchaYSinGpsLoDiceUnaVez() {
        val w = CoverageWatch()
        assertNull(w.tick(1_000, null, 60f, true))
        assertNull(w.tick(60_000, null, 60f, true))
        assertEquals(CoverageEvent.NO_GPS, w.tick(95_000, null, 60f, true))
        assertNull(w.tick(300_000, null, 60f, true))
        assertEquals(CoverageEvent.GPS_FOUND, w.tick(301_000, 500, 60f, true))
        assertNull(w.tick(302_000, 500, 60f, true))
        // Aparcado en un garaje no dice nada.
        assertNull(CoverageWatch().run { tick(1_000, null, 0f, true); tick(500_000, null, 0f, true) })
    }
}
