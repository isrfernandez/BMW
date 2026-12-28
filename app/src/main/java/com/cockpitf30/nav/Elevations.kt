package com.cockpitf30.nav

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * 1.0.138: altitud del terreno, para las pendientes que vienen y para corregir la del GPS. Primero Open-Meteo; si falla
 * (el 28/12 contestó «503»), OpenTopoData, que es más fino pero solo deja mil consultas al día: por eso va de reserva.
 */
object Elevations {
    /** Tras un fallo del primero se va directo a la reserva durante este rato. */
    private const val SKIP_MS = 2 * 60_000L
    private const val MAX_POINTS = 100

    @Volatile private var skipUntil = 0L
    @Volatile private var okMeteo = 0
    @Volatile private var okTopo = 0
    @Volatile private var failed = 0

    /** Para las pruebas. */
    internal var get: (String) -> String = ::download
    internal var clock: () -> Long = System::currentTimeMillis
    internal fun reset() { get = ::download; clock = System::currentTimeMillis; skipUntil = 0L; okMeteo = 0; okTopo = 0; failed = 0 }

    /** Metros sobre el nivel del mar de cada punto. Bloquea: llamar desde un hilo de red. Falla si no contesta ninguno. */
    fun of(points: List<GeoPoint>): List<Float> {
        val pts = points.take(MAX_POINTS)
        if (pts.isEmpty()) return emptyList()
        var first: Throwable? = null
        if (clock() >= skipUntil) {
            runCatching { check(meteo(JSONObject(get(meteoUrl(pts)))), pts.size) }
                .onSuccess { okMeteo++; return it }
                .onFailure { first = it; skipUntil = clock() + SKIP_MS }
        }
        return runCatching { check(topo(JSONObject(get(topoUrl(pts)))), pts.size) }
            .onSuccess { okTopo++ }
            .getOrElse { e -> failed++; error((first?.let { "Open-Meteo: ${why(it)}, " } ?: "") + "reserva: ${why(e)}") }
    }

    /** Para el informe de Diagnóstico. */
    fun status(): String = "altitudes: $okMeteo de Open-Meteo, $okTopo de la reserva, $failed sin respuesta"

    private fun why(e: Throwable) = e.message ?: e.javaClass.simpleName
    private fun check(l: List<Float>, n: Int) = l.also { if (it.size != n) error("faltan altitudes") }

    private fun meteoUrl(p: List<GeoPoint>) =
        "https://api.open-meteo.com/v1/elevation?latitude=${p.joinToString(",") { f(it.lat) }}&longitude=${p.joinToString(",") { f(it.lon) }}"

    // El separador «|» va codificado: HttpURLConnection no lo hace solo.
    private fun topoUrl(p: List<GeoPoint>) =
        "https://api.opentopodata.org/v1/eudem25m?locations=${p.joinToString("%7C") { "${f(it.lat)},${f(it.lon)}" }}"

    private fun f(v: Double) = "%.5f".format(Locale.US, v)

    private fun meteo(o: JSONObject): List<Float> = fill(o.getJSONArray("elevation")) { a, i -> a.optDouble(i) }
    private fun topo(o: JSONObject): List<Float> = fill(o.getJSONArray("results")) { a, i -> a.getJSONObject(i).optDouble("elevation") }

    /** Un punto suelto sin dato (el mar, un hueco del mapa) toma el del anterior; si no hay ninguno, falla. */
    private fun fill(a: JSONArray, at: (JSONArray, Int) -> Double): List<Float> {
        val raw = List(a.length()) { at(a, it) }
        var last = raw.firstOrNull { !it.isNaN() } ?: error("sin datos aquí")
        return raw.map { if (!it.isNaN()) last = it; last.toFloat() }
    }

    private fun download(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "CockpitF30/1.0")
        return try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }
}
