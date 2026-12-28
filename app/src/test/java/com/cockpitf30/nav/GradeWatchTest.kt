package com.cockpitf30.nav

import com.cockpitf30.drive.AheadEvent
import com.cockpitf30.drive.AheadWatch
import com.cockpitf30.drive.DriveLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.0.138: las pendientes que se descubren ya encima también se avisan (el 28/12 una de −9 % a 100 m se calló). */
class GradeWatchTest {
    /** Camino al norte: un punto cada 10 m desde [fromM]. */
    private fun path(fromM: Double) = (0..200).map { GeoPoint(40.0 + (fromM + it * 10) / 111_320.0, -3.7) }
    private fun AheadWatch.grade(now: Long, at: Double, vararg g: GradeAhead) = tick(now, 60f, path(at), emptyList(), g.toList()) as AheadEvent.Grade?

    @Test fun nearOnesAreSaid() {
        for (m in listOf(0f, 40f, 90f, 100f, 300f, 800f)) assertNotNull("a $m m", AheadWatch().grade(0, 0.0, GradeAhead(m, lengthM = 600f, pct = -9f)))
        assertNull(AheadWatch().grade(0, 0.0, GradeAhead(900f, lengthM = 600f, pct = -9f)))
        assertNull("suave", AheadWatch().grade(0, 0.0, GradeAhead(90f, lengthM = 600f, pct = -5f)))
    }

    @Test fun alreadyOnItOnlyIfEnoughIsLeft() {
        val e = AheadWatch().grade(0, 0.0, GradeAhead(-150f, lengthM = 600f, pct = -9f))!!
        assertEquals(0, e.inM)
        assertEquals(450f, e.g.lengthM, 1f)
        assertNull(AheadWatch().grade(0, 0.0, GradeAhead(-450f, lengthM = 600f, pct = -9f)))
    }

    @Test fun oneLongSlopeIsSaidOnce() {
        val w = AheadWatch()
        assertNotNull(w.grade(0, 0.0, GradeAhead(90f, lengthM = 1_500f, pct = -9f)))
        // Bajándola a 60 km/h: cada trozo que se va midiendo es la misma bajada.
        for (s in 1..80) assertNull("a los $s s", w.grade(s * 1000L, s * 16.7, GradeAhead(maxOf(90f - s * 16.7f, -100f), lengthM = 700f, pct = -9f)))
    }

    @Test fun aClimbAfterADropIsAnotherOne() {
        val w = AheadWatch()
        assertNotNull(w.grade(0, 0.0, GradeAhead(50f, lengthM = 300f, pct = -9f)))
        assertNotNull(w.grade(30_000, 500.0, GradeAhead(50f, lengthM = 400f, pct = 8f)))
    }

    @Test fun saidWithoutSillyDistances() {
        val now = DriveLines.grade(GradeAhead(0f, lengthM = 400f, pct = -9f), 0, 0)
        assertTrue(now, "ya mismo" in now && "0 metros," !in now.substringBefore("durante"))
        assertTrue("en 100 metros" in DriveLines.grade(GradeAhead(100f, lengthM = 400f, pct = 9f), 100, 0))
    }

    @Test fun repeatedLinesAreCounted() {
        AlertLog.add("prueba de repetición"); repeat(3) { AlertLog.add("prueba de repetición") }; AlertLog.add("otra cosa")
        val l = AlertLog.recent().filter { "prueba de repetición" in it }
        assertEquals(1, l.size)
        assertTrue(l[0], "(×4, la última " in l[0])
    }
}
