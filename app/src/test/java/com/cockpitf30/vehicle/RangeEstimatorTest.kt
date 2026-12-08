package com.cockpitf30.vehicle

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RangeEstimatorTest {
    @Test fun sloshingLitresDoNotMoveRange() {
        val r = RangeEstimator(ApplicationProvider.getApplicationContext())
        var t = 0L
        val first = r.update(40.0, 100, null, t)
        val seen = mutableSetOf<Int>()
        // 10 minutos con el nivel saltando entre 38 y 42 litros cada segundo.
        repeat(600) { i -> t += 1000; seen += r.update(if (i % 2 == 0) 38.0 else 42.0, 100, null, t) }
        assertTrue("valores vistos: $seen (inicio $first)", seen.size <= 2)
        assertTrue(seen.all { kotlin.math.abs(it - first) <= 10 })
    }

    @Test fun refuelJumpsQuickly() {
        val r = RangeEstimator(ApplicationProvider.getApplicationContext())
        var t = 0L
        r.update(10.0, 0, null, t)
        var last = 0
        repeat(30) { t += 1000; last = r.update(55.0, 0, null, t) }
        assertEquals(1000, last) // 55 l a 5,5 l/100 km
    }
}
