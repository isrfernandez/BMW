package com.cockpitf30.nav

import android.content.Context
import android.location.Geocoder
import com.cockpitf30.assistant.VoiceCommands
import com.cockpitf30.vehicle.trip.TripMath
import com.cockpitf30.weather.Place
import com.cockpitf30.weather.WeatherRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 1.0.148: a dónde vamos, uno solo para todos (la voz, «Radares y ruta», el copiloto y lo que falta para llegar).
 *
 * En el coche se le dijo «vamos a casa», «vamos a Sevilla» y «nuestro destino es casa», y siguió pensando que íbamos a
 * Chipiona: «casa» se buscaba en un mapa de ciudades, un nombre repetido en América («Córdoba», «Mérida») se descartaba por
 * lejano, «nuestro destino es…» no lo entendía, y en todos esos casos dejaba puesto el destino de antes. Tampoco lo quitaba
 * al llegar. Ahora el de antes se va en cuanto se pide otro, aunque del nuevo solo se sepa el nombre.
 */
object Destinations {
    /** Un sitio que se llama igual a más de esto no es a donde se va en coche, si hay otro más cerca. */
    private const val DRIVE_KM = 1_500.0
    /** Solo hay sitios con ese nombre a más de esto: casi siempre es algo mal entendido, se pregunta. */
    const val FAR_KM = 3_000

    private val HOME = Regex("^(?:a |para )?(?:(?:mi|nuestra|la|tu) )?(?:casa|casita|hogar)(?: (?:ya|ahora|por favor|otra vez|de nuevo|directos?|nuestra|mia))*(?: con .+)?$")
    /** «Casa», «mi casa» (no «casa Lucio» ni «casa de Pedro»). */
    fun isHome(said: String) = HOME.matches(VoiceCommands.normalize(said))

    /** La casa guardada (o aprendida), o null si aún no se sabe dónde está. */
    fun home(context: Context): Place? {
        HomeArrival.load(context)
        return HomeArrival.home.value?.let { Place("casa", null, null, it.lat, it.lon) }
    }

    /** [place]: dónde está, si se sabe. [farKm]: todos los que se llaman así están lejísimos. */
    class Found(val place: Place?, val farKm: Int? = null)

    /** Busca [q]. Falla (excepción) solo si no hay conexión: entonces se puede volver a probar. */
    suspend fun find(context: Context, q: String, sure: Boolean = false): Found {
        val here = RouteTracker.state.value.position
            ?: WeatherRepository.lastKnownLocation(context)?.let { GeoPoint(it.latitude, it.longitude) }
        val cities = runCatching { WeatherRepository.search(q) }
        pick(cities.getOrDefault(emptyList()), q, here, sure)?.let { return Found(it) }
        // Una calle, un hotel, un restaurante: eso no lo sabe el buscador de ciudades. Si hay una ciudad que se llama así pero
        // está lejísimos («Helsinki»), no vale cualquier calle con su nombre: solo lo primero que diga Google.
        val far = far(cities.getOrDefault(emptyList()), q, here)
        address(context, q, here, firstOnly = far != null)?.let { return Found(it) }
        cities.getOrThrow()
        return Found(null, far)
    }

    private fun km(from: GeoPoint?, p: Place) = if (from == null) 0.0 else RouteTracker.distance(from, GeoPoint(p.lat, p.lon)) / 1000.0

    private fun words(s: String) = VoiceCommands.normalize(s).split(' ').filter { it.length >= 4 }.toSet()

    /** «Jerez» vale por «Jerez de la Frontera» y «Chipiona Cádiz» por «Chipiona»; «Puerto Real» no vale por «Puerto de Santa María». */
    fun matches(place: String, q: String): Boolean {
        if (VoiceCommands.normalize(place) == VoiceCommands.normalize(q)) return true
        val a = words(place); val b = words(q)
        return a.isNotEmpty() && b.isNotEmpty() && (a.containsAll(b) || b.containsAll(a))
    }

    /** El que se llama así y está a una distancia de ir en coche; primero los que se llaman exactamente igual. */
    fun pick(found: List<Place>, q: String, here: GeoPoint?, sure: Boolean = false): Place? {
        val named = found.filter { matches(it.name, q) }
        val order = named.filter { VoiceCommands.normalize(it.name) == VoiceCommands.normalize(q) }.let { exact -> exact + (named - exact.toSet()) }
        return order.firstOrNull { km(here, it) <= DRIVE_KM } ?: order.firstOrNull { km(here, it) < FAR_KM || sure }
    }

    fun far(found: List<Place>, q: String, here: GeoPoint?): Int? =
        found.filter { VoiceCommands.normalize(it.name) == VoiceCommands.normalize(q) }.minOfOrNull { km(here, it).toInt() }?.takeIf { it >= FAR_KM }

    private suspend fun address(context: Context, q: String, here: GeoPoint?, firstOnly: Boolean): Place? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        @Suppress("DEPRECATION")
        runCatching { Geocoder(context, Locale("es", "ES")).getFromLocationName(q, 5) }.getOrNull().orEmpty()
            .filter { it.hasLatitude() && it.hasLongitude() }.let { if (firstOnly) it.take(1) else it }
            .map { Place(q.replaceFirstChar { c -> c.uppercase() }, null, null, it.latitude, it.longitude) }
            .filter { km(here, it) <= DRIVE_KM }.minByOrNull { km(here, it) }
    }

    /**
     * ¿Los kilómetros que dice Maps son para llegar a [straightKm] en línea recta? Si Maps va a otro sitio (una gasolinera, una
     * ruta puesta a mano), no se le pone el nombre de nuestro destino.
     */
    fun sameTrip(mapsKm: Double, straightKm: Double) = mapsKm >= straightKm * 0.9 - 1 && mapsKm <= straightKm * 3 + 20

    // ------------------------------------------------------------------ hasta cuándo vale

    /** Sin moverse hacia él en este tiempo, un destino guardado ya no vale: era de otro viaje. */
    const val KEEP_MS = 8 * 3_600_000L
    /** Tras una parada corta (repostar con la radio apagada) se sigue hablando de él; más tarde, hasta que se pida otra vez, no. */
    const val RESUME_MS = 60 * 60_000L

    /** Una ciudad es su centro: se llega sin pasar por él. De un sitio concreto se sabe el punto. */
    fun nearM(p: Place) = if (p.region.isNullOrBlank()) 500.0 else 5_000.0

    /** Al arrancar: [at], la última vez que se iba hacia él; [near], ya estaba allí. */
    fun stale(now: Long, at: Long, near: Boolean) = at <= 0 || now - at > KEEP_MS || near && now - at > TripMath.PAUSE_MS
}

/** Se ha llegado y el coche lleva un rato aparcado: el destino ya está cumplido y se quita. */
internal class DestinationStay {
    private var dest: Place? = null
    private var movedAt = 0L
    var near = false
        private set

    fun step(d: Place, meters: Double?, moving: Boolean, now: Long): Boolean {
        if (d != dest) { dest = d; movedAt = 0L; near = false }
        if (moving) { movedAt = now; if (meters != null) near = meters < Destinations.nearM(d) }
        return near && movedAt != 0L && now - movedAt > TripMath.PAUSE_MS
    }
}
