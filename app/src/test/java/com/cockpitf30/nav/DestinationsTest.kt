package com.cockpitf30.nav

import android.content.Context
import com.cockpitf30.assistant.Command
import com.cockpitf30.assistant.Conversation
import com.cockpitf30.assistant.Pending
import com.cockpitf30.assistant.VoiceCommands
import com.cockpitf30.weather.Place
import com.cockpitf30.weather.RouteWeather
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

class DestinationPhrasesTest {
    private fun p(t: String) = VoiceCommands.parse(t)

    @Test fun aCasa() {
        for (t in listOf("nuestro destino es casa", "Nuestro destino es mi casa", "el destino es casa", "no, nuestro destino es casa", "el destino ahora es volver a casa", "vamos a casa", "vamos a mi casa",
            "volvemos a casa", "vamos de vuelta a casa", "voy a casa", "nos vamos a casa", "vamos para casa", "ahora vamos hacia casa", "llévame a casa", "cambia el destino a casa", "pon de destino casa", "de vuelta a casa",
            "queremos volver a casa", "ya no vamos a Chipiona, vamos a casa", "vamos a casa por favor")) assertEquals(t, Command.Navigate("casa"), p(t))
    }

    @Test fun aUnSitio() {
        for (t in listOf("vamos a Sevilla", "nuestro destino es Sevilla", "cambia el destino a Sevilla", "voy a Sevilla", "volvemos a Sevilla", "vamos de Chipiona a Sevilla", "el nuevo destino es Sevilla",
            "pon como destino Sevilla", "no vamos a Chipiona sino a Sevilla", "nuestro destino no es Chipiona".replace("no es Chipiona", "es Sevilla"), "vamos hacia Sevilla", "Vamos camino de Sevilla"))
            assertEquals(t, Command.Navigate("sevilla"), p(t))
        assertEquals(Command.Navigate("casa lucio"), p("vamos a casa Lucio"))
        assertEquals(Command.Navigate("santander"), p("nuestro destino es Santander"))
    }

    @Test fun noEsIrAUnSitio() {
        for (t in listOf("voy a parar un momento", "no vamos a parar", "voy a dormir", "vamos a jugar", "vuelvo a empezar", "volvemos a hablar luego", "voy a echar gasolina", "nuestro destino es disfrutar"))
            assertFalse("$t → ${p(t)}", p(t).let { it is Command.Navigate || it == Command.ClearDestination })
    }

    @Test fun preguntarloYQuitarlo() {
        for (t in listOf("a dónde vamos", "¿cuál es nuestro destino?", "qué destino tenemos", "dime a dónde vamos", "¿cuál es el destino?")) assertEquals(t, Command.WhereTo, p(t))
        for (t in listOf("quita el destino", "cancela el destino", "borra el destino", "sin destino", "ya no vamos a Chipiona")) assertEquals(t, Command.ClearDestination, p(t))
        assertEquals(Command.CloseMaps, p("cancela la ruta"))
    }

    /** Con una pregunta de charla en el aire («¿qué tal el día?»), decir el destino es una orden y no charla. */
    @Test fun conUnaPreguntaEnElAire() {
        for (t in listOf("nuestro destino es casa", "volvemos a casa", "cambia el destino a Sevilla")) {
            val c = Conversation(); c.ask(Pending.Reply, 0)
            assertTrue(t, c.resolve(t, 1_000) is Command.Navigate)
        }
    }

    private val sevilla = GeoPoint(37.39, -5.99)
    private fun city(n: String, r: String, lat: Double, lon: Double) = Place(n, r, null, lat, lon)

    @Test fun elDeAquiYNoElDeAmerica() {
        val cordobas = listOf(city("Córdoba", "Córdoba (Argentina)", -31.41, -64.18), city("Córdoba", "Andalucía", 37.88, -4.77), city("Córdoba", "Veracruz", 18.88, -96.93))
        assertEquals("Andalucía", Destinations.pick(cordobas, "cordoba", sevilla)?.region)
        val lejos = listOf(city("Helsinki", "Uusimaa", 60.17, 24.94))
        assertNull(Destinations.pick(lejos, "helsinki", sevilla))
        assertTrue(Destinations.far(lejos, "helsinki", sevilla)!! > 3_000)
        assertEquals("Helsinki", Destinations.pick(lejos, "helsinki", sevilla, sure = true)?.name)
        assertEquals("sin GPS, el primero", "Córdoba (Argentina)", Destinations.pick(cordobas, "cordoba", null)?.region)
    }

    @Test fun nombresParecidos() {
        assertTrue(Destinations.matches("Jerez de la Frontera", "jerez"))
        assertTrue(Destinations.matches("Chipiona", "chipiona cadiz"))
        assertFalse(Destinations.matches("Puerto Real", "puerto de santa maria"))
        assertFalse(Destinations.matches("Casablanca", "casa"))
    }

    @Test fun losKilometrosDeMapsSonDeOtroSitio() {
        assertTrue(Destinations.sameTrip(110.0, 85.0))
        assertFalse("la gasolinera de al lado", Destinations.sameTrip(4.0, 85.0))
        assertFalse(Destinations.sameTrip(400.0, 85.0))
    }

    @Test fun alAparcarAlliSeCumple() {
        val chipiona = city("Chipiona", "Andalucía", 36.74, -6.43)
        val s = DestinationStay(); var t = 0L
        assertFalse(s.step(chipiona, 60_000.0, true, t))
        t += 30 * 60_000L
        assertFalse("parada a mitad de camino", s.step(chipiona, 60_000.0, false, t))
        assertFalse(s.step(chipiona, 1_500.0, true, t))
        assertFalse(s.step(chipiona, 1_500.0, false, t + 5 * 60_000L))
        assertTrue(s.step(chipiona, null, false, t + 11 * 60_000L))
        val nuevo = DestinationStay()
        assertFalse("recién puesto y sin arrancar", nuevo.step(chipiona, 800.0, false, t + 99 * 60_000L))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class DestinationMemoryTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private val h = 3_600_000L
    private fun saved(name: String, at: Long?, near: Boolean = false) = app.getSharedPreferences("cockpit", Context.MODE_PRIVATE).edit()
        .putString("route_dest_name", name).putString("route_dest_region", "Andalucía").putFloat("route_dest_lat", 36.74f).putFloat("route_dest_lon", -6.43f)
        .apply { if (at == null) remove("route_dest_at") else putLong("route_dest_at", at) }.putBoolean("route_dest_near", near).commit()
    private fun loaded(now: Long): String? { RouteWeather.preview(com.cockpitf30.weather.RouteWeatherState()); RouteWeather.load(app, now); return RouteWeather.state.value.name }

    @After fun limpia() { RouteWeather.preview(com.cockpitf30.weather.RouteWeatherState()) }

    /** Seguía yendo a Chipiona días después de haber llegado. */
    @Test fun elDestinoDeOtroViajeNoVuelve() {
        val now = 1_000 * h
        saved("Chipiona", null); assertNull("guardado por una versión anterior", loaded(now))
        saved("Chipiona", now - 20 * h); assertNull(loaded(now))
        saved("Chipiona", now - h, near = true); assertNull("ya se había llegado", loaded(now))
        saved("Chipiona", now - 2 * h); assertEquals("Chipiona", loaded(now)); assertFalse("no se habla de él sin pedirlo", RouteWeather.state.value.requested)
        saved("Chipiona", now - 10 * 60_000L); assertEquals("Chipiona", loaded(now)); assertTrue("solo era repostar", RouteWeather.state.value.requested)
    }

    @Test fun pedirOtroQuitaElDeAntesAunqueNoSeEncuentre() {
        val now = 1_000 * h
        saved("Chipiona", now); loaded(now)
        RouteWeather.request(app, "Sevilla")
        assertNull(RouteWeather.state.value.destination)
        assertEquals("Sevilla", RouteWeather.state.value.name)
        assertNull("y al reiniciar tampoco vuelve", loaded(now))
    }

    @Test fun casaEsLaGuardada() {
        HomeArrival.set(app, 37.39, -5.99)
        assertEquals(Place("casa", null, null, 37.39, -5.99), Destinations.home(app))
    }
}
