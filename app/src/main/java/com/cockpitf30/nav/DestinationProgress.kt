package com.cockpitf30.nav

import android.content.Context
import android.os.SystemClock
import com.cockpitf30.vehicle.VehicleRepository
import com.cockpitf30.weather.RouteWeather
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

/** De dónde sale lo que falta para llegar. */
enum class ProgressSource(val text: String) {
    /** La notificación de navegación de Google Maps: lo mismo que enseña Maps. */
    MAPS("Google Maps"),
    /** La ruta por carretera (OSRM, OpenStreetMap), recorrida sobre el trazado. */
    ROAD("por carretera"),
    /** Línea recta +25 %: solo sin Internet y sin Maps. */
    LINE("aproximado"),
}

data class DestinationProgressState(
    val name: String? = null,
    val remainingKm: Double? = null,
    val remainingMin: Int? = null,
    val source: ProgressSource? = null,
    /** Sin posición fresca: lo que falta se va descontando con la velocidad del coche. */
    val blind: Boolean = false,
) {
    /** Hora de llegada «14:32». */
    val arrival: String?
        get() = remainingMin?.let { LocalTime.now().plusMinutes(it.toLong()).let { t -> "%d:%02d".format(t.hour, t.minute) } }
}

/**
 * Lo que falta hasta el destino (el elegido en Ruta o el que lleve Google Maps), estable como el de
 * Maps. Antes era la línea recta desde la última posición: con el GPS perdido (Maps delante y la app
 * sin permiso de ubicación en segundo plano) la posición se quedaba atrás y llegó a decir 80 km
 * cuando faltaban 20.
 *
 * Por orden de preferencia:
 * 1. Maps navegando: sus kilómetros y minutos (de su notificación).
 * 2. Ruta por carretera de OSRM (gratis, OpenStreetMap): se pide una vez y se avanza sobre el trazado;
 *    se vuelve a pedir si nos salimos de ella.
 * 3. Línea recta +25 %.
 * Sin GPS se sigue descontando con la velocidad del CAN, sin saltos.
 */
object DestinationProgress {
    private val _state = MutableStateFlow(DestinationProgressState())
    val state: StateFlow<DestinationProgressState> = _state.asStateFlow()

    private var job: Job? = null
    private val stay = DestinationStay()
    private var touchedAt = 0L
    private var touchedNear = false

    /** Sigue hacia el destino, o ya ha llegado y lleva un rato aparcado (entonces se quita). */
    private fun follow(context: Context, scope: CoroutineScope, dest: com.cockpitf30.weather.Place, pos: GeoPoint?, moving: Boolean) {
        val now = System.currentTimeMillis()
        if (stay.step(dest, pos?.let { RouteTracker.distance(it, GeoPoint(dest.lat, dest.lon)) }, moving, now)) {
            com.cockpitf30.assistant.VoiceAssistant.note("destino cumplido (${dest.name}): lo quito")
            scope.launch { RouteWeather.setDestination(context, null) }
        } else if (moving && (now - touchedAt > 60_000 || stay.near != touchedNear)) {
            touchedAt = now; touchedNear = stay.near
            RouteWeather.touch(context, stay.near, now)
        }
    }

    /** Ruta por carretera actual. */
    private class Road(val dest: GeoPoint, val points: List<GeoPoint>, val cum: DoubleArray, val durationS: Double) {
        val totalM get() = cum.last()
        var index = 0
        var offSince = 0L
    }

    @Volatile private var road: Road? = null
    private var lastRequest = 0L
    private var requesting = false

    fun start(context: Context, scope: CoroutineScope) {
        if (job != null) return
        RouteWeather.load(context)
        job = scope.launch {
            var last = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(1_000)
                val now = SystemClock.elapsedRealtime()
                val dt = (now - last) / 1000.0
                last = now
                runCatching { tick(context.applicationContext, scope, now, dt) }
            }
        }
    }

    fun stop() { job?.cancel(); job = null }

    private fun tick(context: Context, scope: CoroutineScope, now: Long, dt: Double) {
        val maps = MapsGuidanceState.current.value
        val rw = RouteWeather.state.value
        val dest = rw.destination
        val here = RouteTracker.state.value.let { r -> r.position?.takeIf { r.live } }
        if (dest != null && !RouteWeather.demo)
            follow(context, scope, dest, here, (VehicleRepository.state.value.speedKmh ?: RouteTracker.state.value.fix?.speedKmh?.roundToInt() ?: 0) >= 5)
        val parsed = maps?.let { parseMaps(it.eta) ?: parseMaps(listOfNotNull(it.title, it.text, it.eta).joinToString(" · ")) }
        if (parsed != null && System.currentTimeMillis() - maps.at < 5 * 60_000) {
            // Maps puede ir a otro sitio (una gasolinera, una ruta puesta a mano): entonces esos kilómetros no llevan el nombre del destino.
            val name = if (dest == null || here == null || Destinations.sameTrip(parsed.first, RouteTracker.distance(here, GeoPoint(dest.lat, dest.lon)) / 1000.0)) rw.name else null
            _state.value = DestinationProgressState(name, parsed.first, parsed.second, ProgressSource.MAPS)
            return
        }
        if (dest == null) {
            road = null
            if (_state.value.remainingKm != null || _state.value.name != rw.wanted) _state.value = DestinationProgressState(rw.wanted)
            return
        }
        val target = GeoPoint(dest.lat, dest.lon)
        val route = RouteTracker.state.value
        val pos = route.position
        val fresh = route.live && pos != null && (route.estimated || route.fix?.let { now - it.elapsedMs < 15_000 } == true)
        val speed = VehicleRepository.state.value.speedKmh ?: route.fix?.speedKmh?.roundToInt()
        val prev = _state.value

        if (!fresh || pos == null) {
            // Sin posición: se descuenta lo recorrido (velocidad del coche), nunca se recalcula a ciegas.
            val km = prev.remainingKm?.takeIf { prev.name == dest.name } ?: return
            val drivenKm = (speed ?: 0) / 3600.0 * dt
            val left = (km - drivenKm).coerceAtLeast(0.0)
            val min = prev.remainingMin?.let { m -> if (km > 0) (m * left / km).roundToInt() else m }
            _state.value = prev.copy(remainingKm = left, remainingMin = min, blind = true)
            return
        }

        var r = road?.takeIf { RouteTracker.distance(it.dest, target) < 200 }
        if (r == null) road = null
        if (r != null) {
            val (idx, off) = nearest(r, pos)
            if (off > OFF_ROUTE_M) {
                if (r.offSince == 0L) r.offSince = now
                if (now - r.offSince > 30_000) { road = null; r = null }
            } else {
                r.offSince = 0L
                r.index = idx
            }
        }
        val straightKm = RouteTracker.distance(pos, target) / 1000.0
        if (r == null) {
            // Más de 2 km: pide la ruta por carretera (como mucho una vez por minuto).
            if (straightKm > 2 && !requesting && now - lastRequest > 60_000) {
                lastRequest = now
                requesting = true
                scope.launch {
                    val got = withContext(Dispatchers.IO) { runCatching { fetchRoad(pos, target) }.getOrNull() }
                    requesting = false
                    if (got != null) road = got
                }
            }
            val km = straightKm * 1.25
            val kmh = (speed?.takeIf { it >= 30 } ?: 80).toDouble().coerceAtMost(110.0)
            val stable = smooth(prev.takeIf { it.name == dest.name && it.source == ProgressSource.LINE }?.remainingKm, km)
            _state.value = DestinationProgressState(dest.name, stable, (stable / kmh * 60).roundToInt(), ProgressSource.LINE)
            return
        }
        val leftM = (r.totalM - r.cum[r.index]).coerceAtLeast(0.0) + RouteTracker.distance(pos, r.points[r.index]).coerceAtMost(OFF_ROUTE_M)
        val leftKm = leftM / 1000.0
        val minutes = (r.durationS * (leftM / r.totalM.coerceAtLeast(1.0)) / 60.0).roundToInt()
        _state.value = DestinationProgressState(dest.name, leftKm, minutes, ProgressSource.ROAD)
    }

    /** Media suave para que la línea recta no baile con cada posición. */
    private fun smooth(prev: Double?, now: Double): Double = if (prev == null || kotlin.math.abs(prev - now) > 5) now else prev * 0.8 + now * 0.2

    /** Punto del trazado más cercano, buscando cerca del último (hacia delante y un poco atrás). */
    private fun nearest(r: Road, p: GeoPoint): Pair<Int, Double> {
        var best = r.index
        var bestD = Double.MAX_VALUE
        val from = (r.index - 20).coerceAtLeast(0)
        val to = (r.index + 400).coerceAtMost(r.points.lastIndex)
        for (i in from..to) {
            val d = RouteTracker.distance(p, r.points[i])
            if (d < bestD) { bestD = d; best = i }
        }
        if (bestD > OFF_ROUTE_M) {
            // Quizá saltó mucho (túnel largo): búsqueda en todo el trazado.
            for (i in r.points.indices) {
                val d = RouteTracker.distance(p, r.points[i])
                if (d < bestD) { bestD = d; best = i }
            }
        }
        return best to bestD
    }

    private const val OFF_ROUTE_M = 350.0

    private fun fetchRoad(from: GeoPoint, to: GeoPoint): Road? {
        val url = "https://router.project-osrm.org/route/v1/driving/" +
            "%.6f,%.6f;%.6f,%.6f".format(Locale.US, from.lon, from.lat, to.lon, to.lat) +
            "?overview=full&geometries=polyline&alternatives=false&steps=false"
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "Athoox/1.0 (car head unit)")
        val body = try {
            if (c.responseCode !in 200..299) return null
            c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
        return parseRoad(body, to)
    }

    private fun parseRoad(json: String, dest: GeoPoint): Road? {
        val o = JSONObject(json)
        if (o.optString("code") != "Ok") return null
        val route = o.getJSONArray("routes").optJSONObject(0) ?: return null
        val pts = decodePolyline(route.getString("geometry"))
        if (pts.size < 2) return null
        val cum = DoubleArray(pts.size)
        for (i in 1 until pts.size) cum[i] = cum[i - 1] + RouteTracker.distance(pts[i - 1], pts[i])
        // Se escala a la distancia que da OSRM (más exacta que sumar tramos rectos).
        val dist = route.optDouble("distance", cum.last())
        if (cum.last() > 0) { val k = dist / cum.last(); for (i in cum.indices) cum[i] *= k }
        return Road(dest, pts, cum, route.optDouble("duration", dist / 22.0))
    }

    /** Polilínea codificada de Google/OSRM (precisión 5). */
    fun decodePolyline(s: String): List<GeoPoint> {
        val out = ArrayList<GeoPoint>()
        var i = 0; var lat = 0; var lon = 0
        while (i < s.length) {
            var shift = 0; var result = 0; var b: Int
            do { b = s[i++].code - 63; result = result or ((b and 0x1f) shl shift); shift += 5 } while (b >= 0x20 && i < s.length)
            lat += if (result and 1 != 0) (result shr 1).inv() else result shr 1
            shift = 0; result = 0
            do { b = s[i++].code - 63; result = result or ((b and 0x1f) shl shift); shift += 5 } while (b >= 0x20 && i < s.length)
            lon += if (result and 1 != 0) (result shr 1).inv() else result shr 1
            out += GeoPoint(lat / 1e5, lon / 1e5)
        }
        return out
    }

    /**
     * Km y minutos de la notificación de Maps: «12 min · 8,4 km · llegada 14:32», «1 h 5 min · 96 km»,
     * «350 m». Devuelve null si no trae distancia.
     */
    fun parseMaps(text: String?): Pair<Double, Int?>? {
        if (text.isNullOrBlank()) return null
        val t = text.replace(' ', ' ')
        val km = Regex("""(\d+(?:[.,]\d+)?)\s?km\b""").find(t)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
            ?: Regex("""(\d+)\s?m\b""").find(t)?.groupValues?.get(1)?.toDoubleOrNull()?.div(1000.0)
            ?: return null
        val h = Regex("""(\d+)\s?h\b""").find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val m = Regex("""(\d+)\s?min\b""").find(t)?.groupValues?.get(1)?.toIntOrNull()
        val minutes = if (h == 0 && m == null) null else h * 60 + (m ?: 0)
        return km to minutes
    }

    /** Frase: «Quedan 20 kilómetros para Chipiona; llegamos sobre las 14:32». */
    fun spoken(s: DestinationProgressState = state.value): String? {
        val km = s.remainingKm ?: return null
        val dist = when {
            km < 1 -> "${(km * 1000 / 50).roundToInt() * 50} metros"
            km < 10 -> "%.1f".format(Locale("es", "ES"), km).replace(",0", "") + " kilómetros"
            else -> "${km.roundToInt()} kilómetros"
        }
        val about = if (s.source == ProgressSource.LINE) "unos " else ""
        val where = s.name?.let { " para $it" } ?: ""
        val eta = s.arrival?.let { "; llegamos sobre las $it" } ?: ""
        return "Quedan $about$dist$where$eta"
    }

    /** Texto corto para la pantalla: «20 km · 14:32». */
    fun short(s: DestinationProgressState = state.value): String? {
        val km = s.remainingKm ?: return null
        val d = if (km < 10) "%.1f km".format(Locale("es", "ES"), km) else "${km.roundToInt()} km"
        return listOfNotNull((if (s.source == ProgressSource.LINE) "≈ " else "") + d, s.arrival?.let { "llegada $it" }).joinToString(" · ")
    }
}
