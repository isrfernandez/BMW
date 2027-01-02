package com.cockpitf30.vehicle.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.floor

class FuelModelTest {
    private fun steady(kmh: Double) = FuelModel.litersPerHour(kmh, 0.0, null) / kmh * 100

    @Test fun aVelocidadConstanteComoUn320d() {
        assertEquals(4.1, steady(90.0), 0.4)
        assertEquals(5.3, steady(120.0), 0.4)
        assertEquals(6.6, steady(140.0), 0.6)
        assertEquals("ralentí, l/h", 0.5, FuelModel.litersPerHour(0.0, 0.0, 800), 0.15)
        assertEquals("motor parado", 0.0, FuelModel.litersPerHour(0.0, 0.0, 0), 0.0)
        assertEquals("reteniendo no gasta", 0.0, FuelModel.litersPerHour(80.0, -1.0, 2000), 0.0)
    }

    /** Un viaje con velocidad [v] (km/h enteros, como llegan del coche) y el depósito de litro en litro, gastando de verdad [real] l/100. */
    private fun trip(km: Double, real: Double, tank: Double = 40.0, factor: Double = 1.0, v: (Int) -> Int): Trip {
        fun level(done: Double) = (floor(tank - done * real / 100) / 57).toFloat()
        var t = TripMath.begin(TripInput(0, v(0), fuelLevel = level(0.0)), factor)
        var i = 0
        while (t.distanceKm < km) { i++; t = TripMath.step(t, TripInput(i * 1000L, v(i), fuelLevel = level(t.distanceKm))) }
        return t
    }
    private fun road(i: Int) = 95 + (12 * kotlin.math.sin(i / 40.0)).toInt() + i % 2

    /** Lo del coche: 26 km y el depósito baja 2 litros → decía 7,7. */
    @Test fun unLitroDeMasNoDisparaLaMedia() {
        val t = trip(26.0, real = 4.6, tank = 40.15, v = ::road)
        assertEquals("el depósito baja 2 litros enteros", 2.0, t.tankDrop(57f)!!, 0.01)
        assertEquals("lo que decía", 7.7, t.tankDrop(57f)!! / t.distanceKm * 100, 0.1)
        val c = t.avgConsumption(57f)!!
        assertTrue("$c", c in 4.0f..5.4f)
        // Y con suerte al revés (baja uno solo) tampoco se queda corto.
        val u = trip(26.0, real = 4.6, tank = 40.95, v = ::road)
        assertEquals(1.0, u.tankDrop(57f)!!, 0.01)
        assertTrue(abs(u.avgConsumption(57f)!! - c) < 0.4f)
    }

    @Test fun enUnViajeLargoMandaElDeposito() {
        val t = trip(400.0, real = 6.2, tank = 50.5, v = ::road)
        assertEquals(6.2, t.avgConsumption(57f)!!.toDouble(), 0.4)
    }

    @Test fun losSaltosDeUnKilometroPorHoraNoSonAcelerones() {
        val fijo = trip(30.0, 5.0) { 110 }.modelLiters
        val baila = trip(30.0, 5.0) { 110 + it % 2 }.modelLiters
        assertEquals(fijo, baila, fijo * 0.04)
    }

    @Test fun ciudadGastaMasQueCarretera() {
        fun city(i: Int) = when (val s = i % 75) { in 0..11 -> s * 4; in 12..45 -> 48; in 46..57 -> 48 - (s - 45) * 4; else -> 0 }.coerceAtLeast(0)
        val c = trip(12.0, 7.0, v = ::city).let { it.modelLiters / it.distanceKm * 100 }
        assertTrue("$c", c in 5.5..8.5)
    }

    @Test fun repostandoEnMitadNoCuentaElDeposito() {
        var t = TripMath.begin(TripInput(0, 100, fuelLevel = 0.2f))
        for (i in 1..3_600) t = TripMath.step(t, TripInput(i * 1000L, 100, fuelLevel = if (i < 1_800) 0.18f else 0.95f))
        assertTrue(t.refuelled)
        assertNull(t.tankDrop(57f))
        assertEquals(t.modelLiters / t.distanceKm * 100, t.avgConsumption(57f)!!.toDouble(), 0.01)
    }

    @Test fun aprendeDelDepositoSumandoViajes() {
        var cal = FuelCal()
        // Doce viajes de 30 km gastando un 15 % más de lo calculado.
        val model = trip(30.0, 5.0, v = ::road).let { it.modelLiters / it.distanceKm * 100 }
        var left = 52.3
        repeat(12) { val t = trip(30.0, model * 1.15, tank = left, v = ::road); left -= t.distanceKm * model * 1.15 / 100; cal = cal.add(t, 57f) }
        assertTrue("${cal.factor}", cal.factor in 1.02..1.15)
        assertEquals(cal, FuelCal.load(cal.save()))
        assertEquals(FuelCal(), FuelCal.load("roto"))
    }
}
