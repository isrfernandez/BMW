package com.cockpitf30.nav

import com.cockpitf30.fuel.FuelRepository
import com.cockpitf30.fuel.FuelStation
import com.cockpitf30.weather.Place
import com.cockpitf30.weather.RouteWeather
import com.cockpitf30.weather.RouteWeatherState
import com.cockpitf30.weather.WeatherRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** 1.0.125: la demo no depende del GPS ni de Internet, y al acabar vuelve lo de verdad. */
class DemoDataTest {
    @After fun off() { RouteTracker.setDemoOverride(false); DemoData.install(false); RoutePois.preview(PoiState()); RouteWeather.preview(RouteWeatherState()) }

    private val cadiz = GeoPoint(36.53, -6.29)

    @Test fun enTodoElRecorridoHayDondeComerYDormirDeEjemplo() {
        RouteTracker.setDemoOverride(true)
        DemoData.install(true)
        val eat = setOf(StayKind.EAT)
        val sleep = setOf(StayKind.SLEEP, StayKind.CAMP)
        repeat(60) {
            val r = RouteTracker.state.value
            val st = FoodLodging.state.value
            val near = FoodLodging.views(r.position!!, r.bearing, st.stays)
            for (kinds in listOf(eat, sleep)) {
                val (text, first) = FoodLodging.answer(kinds, near, st, true)
                assertTrue(text, first != null && first.stay.id.startsWith(DemoData.PREFIX) && first.meters < 5_000)
                assertFalse(text, "buscando" in text)
            }
            RouteTracker.simulate(100, 5.0)
        }
        // Preguntar no descarga nada.
        FoodLodging.maybeFetch(null, RouteTracker.state.value.position!!, force = true)
        assertFalse(FoodLodging.state.value.loading)
    }

    @Test fun losSitiosDeAquiNoSalenEnLaDemoYVuelvenAlAcabar() {
        val local = Poi("n1", 36.53, -6.29, AlertCategory.TOURISM, "museum", "Museo de Cádiz")
        RoutePois.preview(PoiState(pois = listOf(local), updatedAt = 5, position = cadiz))
        val home = RouteWeatherState(destination = Place("Sevilla", null, null, 37.39, -5.99))
        RouteWeather.preview(home)
        RouteTracker.setDemoOverride(true)
        DemoData.install(true)
        assertTrue(RoutePois.state.value.pois.all { it.id.startsWith(DemoData.PREFIX) })
        assertTrue(RoutePois.state.value.near.isNotEmpty())
        assertEquals("Plaza de Castilla", RouteWeather.state.value.destination?.name)
        assertEquals("Madrid", WeatherRepository.state.value.placeName)
        assertTrue(SpeedCameras.state.value.cameras.all { it.id < 0 })
        val real = listOf(FuelStation("9", "REAL", "", "", 40.43, -3.69, "", 1.5, 1.6))
        assertTrue(FuelRepository.demoList(real, GeoPoint(40.43, -3.69)).none { it.brand == "REAL" })
        DemoData.install(false)
        RouteTracker.setDemoOverride(false)
        assertEquals(listOf(local), RoutePois.state.value.pois)
        assertEquals(home, RouteWeather.state.value)
        assertTrue(FoodLodging.state.value.stays.isEmpty())
        // La posición tampoco se queda en Madrid.
        assertEquals(null, RouteTracker.state.value.position)
        RouteTracker.simulate(100, 5.0)
        assertEquals(null, RouteTracker.state.value.position)
    }

    @Test fun elTiempoDeEjemploEstaCompletoACualquierHora() {
        for (h in 0..23) {
            val f = DemoData.forecast(LocalDateTime.of(2026, 12, 23, h, 30))
            assertEquals(7, f.days.size)
            assertEquals(168, f.hours.size)
            assertTrue(f.tempC in f.days[0].minC..f.days[0].maxC)
        }
        assertEquals("Sin lluvia en ruta", RouteWeather.summarize(DemoData.routePoints))
    }

    @Test fun losIdentificadoresNoSeRepiten() {
        val ids = DemoData.sights.map { it.id } + DemoData.stays.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(DemoData.stays.all { "inventado" in it.description!! })
    }
}
