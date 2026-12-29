package com.cockpitf30.nav

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

/** Radar fijo de OpenStreetMap. */
data class SpeedCamera(
    val id: Long,
    val lat: Double,
    val lon: Double,
    /** Límite en km/h si el mapa lo dice. */
    val maxspeed: Int? = null,
    /** "Tramo" (velocidad media), "Semáforo" o null para el radar normal. */
    val kind: String? = null,
    /** Rumbo que vigila en grados, si el mapa lo dice. */
    val direction: Float? = null,
) {
    val point get() = GeoPoint(lat, lon)
}

/** Radar cercano visto desde el coche. */
data class CameraView(
    val camera: SpeedCamera,
    val meters: Double,
    /** Ángulo respecto al rumbo del coche: 0 = de frente, + a la derecha. */
    val relBearing: Float,
)

data class CameraState(
    val cameras: List<SpeedCamera> = emptyList(),
    /** Radares a menos de 3 km, del más cercano al más lejano. */
    val near: List<CameraView> = emptyList(),
    /** Radar que tenemos delante y al que nos acercamos (aviso). */
    val ahead: CameraView? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val updatedAt: Long = 0,
)

/**
 * Radares fijos de OpenStreetMap (Overpass): se descargan los de 40 km alrededor, se guardan en
 * disco y se vuelven a pedir al alejarse 25 km o pasada una semana. Cada segundo se mira cuál
 * queda delante (dentro de ±35° del rumbo) y a qué distancia, para avisar sin llevar Maps abierto.
 */
object SpeedCameras {
    private const val RADIUS_M = 40_000
    private const val REFETCH_M = 25_000.0
    private const val MAX_AGE_MS = 7L * 24 * 3600 * 1000
    private const val NEAR_M = 3000.0
    private const val AHEAD_M = 1200.0
    private const val AHEAD_DEG = 35f
    private const val ROUGH_M = 500.0
    private const val ROUGH_MIN_KMH = 25
    private val ENDPOINTS = listOf("https://overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter", "https://overpass.kumi.systems/api/interpreter")

    private val _state = MutableStateFlow(CameraState())
    val state: StateFlow<CameraState> = _state.asStateFlow()

    /** Se llama con el radar que acaba de entrar en zona de aviso (para decirlo en voz alta); true = sin GPS, distancia a ojo. */
    @Volatile var onAlert: ((CameraView, Boolean) -> Unit)? = null

    private var job: Job? = null
    private var fetchJob: Job? = null
    /** Durante la demo, lo de verdad se guarda aquí (null = no hay demo). */
    private var real: CameraState? = null

    /** Cambia los datos de verdad, los esté viendo la app o los tape la demo. */
    @Synchronized private fun edit(f: (CameraState) -> CameraState) {
        val r = real
        if (r != null) real = f(r) else _state.update(f)
    }

    /** 1.0.125: la demo enseña radares inventados (sin aviso hablado); al acabar vuelven los de verdad. */
    @Synchronized fun setDemo(on: Boolean) {
        if (on == (real != null)) return
        if (on) {
            real = _state.value.copy(near = emptyList(), ahead = null)
            _state.value = CameraState(cameras = DemoData.cameras, updatedAt = System.currentTimeMillis())
        } else {
            _state.value = real ?: CameraState()
            real = null
        }
    }

    private var center: GeoPoint? = null
    private var lastFail = 0L
    private val alerted = HashSet<Long>()

    fun start(context: Context, scope: CoroutineScope) {
        if (job != null) return
        val ctx = context.applicationContext
        job = scope.launch {
            // Leer y descifrar el JSON guardado fuera del hilo principal (antes, en onCreate del servicio).
            loadCache(ctx)
            while (isActive) {
                val route = RouteTracker.state.value
                val pos = route.position
                if (pos != null) {
                    // Aparte: la descarga puede tardar y no debe parar los avisos.
                    if (real == null && fetchJob?.isActive != true) fetchJob = scope.launch { runCatching { maybeFetch(ctx, pos) } }
                    val rough = route.live && !route.estimated && route.fix?.fromGps == false
                    update(pos, route.bearing, rough, com.cockpitf30.vehicle.VehicleRepository.state.value.speedKmh ?: 0)
                }
                delay(1000)
            }
        }
    }

    fun stop() {
        job?.cancel(); job = null
        fetchJob?.cancel(); fetchJob = null
        edit { it.copy(loading = false) }
    }

    private suspend fun maybeFetch(ctx: Context, pos: GeoPoint) {
        val s = _state.value
        val c = center
        val stale = System.currentTimeMillis() - s.updatedAt > MAX_AGE_MS
        val far = c == null || RouteTracker.distance(c, pos) > REFETCH_M
        if (!(stale || far) || s.loading) return
        if (System.currentTimeMillis() - lastFail < 120_000) return
        edit { it.copy(loading = true) }
        val result = withContext(Dispatchers.IO) { runCatching { fetch(pos) } }
        result.onSuccess { cams ->
            center = pos
            AlertLog.add("radares descargados: ${cams.size}")
            edit { it.copy(cameras = cams, loading = false, error = null, updatedAt = System.currentTimeMillis()) }
            saveCache(ctx, pos, cams)
        }.onFailure {
            lastFail = System.currentTimeMillis()
            AlertLog.add("radares: no se han podido descargar (${it.message ?: it.javaClass.simpleName}); sigo con ${s.cameras.size} guardados")
            edit { s -> s.copy(loading = false, error = it.message ?: it.javaClass.simpleName) }
        }
    }

    /**
     * Distancias y aviso con la posición y el rumbo actuales. [rough]: solo hay posición de la red (decenas de metros
     * de error y sin rumbo): se avisa de los radares cercanos estén donde estén, si el coche se mueve ([speedKmh]).
     */
    fun update(pos: GeoPoint, bearing: Float, rough: Boolean = false, speedKmh: Int = 0) {
        val s = _state.value
        val near = s.cameras.asSequence()
            .map { CameraView(it, RouteTracker.distance(pos, it.point), relative(RouteTracker.bearingBetween(pos, it.point), bearing)) }
            .filter { it.meters < NEAR_M }
            .sortedBy { it.meters }
            .toList()
        val ahead = near.firstOrNull { v ->
            v.meters < AHEAD_M && abs(v.relBearing) < AHEAD_DEG &&
                // Si el mapa dice hacia dónde mira, solo cuenta si vamos en ese sentido.
                (v.camera.direction?.let { abs(relative(it, bearing)) < 60f } ?: true)
        }
        val due = if (rough) near.firstOrNull()?.takeIf { speedKmh >= ROUGH_MIN_KMH && it.meters < ROUGH_M } else ahead?.takeIf { it.meters < 600 }
        if (real == null && due != null && alerted.add(due.camera.id)) onAlert?.invoke(due, rough)
        // Olvida los avisos de los radares que ya quedan lejos, para volver a avisar otro día.
        if (alerted.size > 0) alerted.retainAll(near.filter { it.meters < 1500 }.map { it.camera.id }.toSet())
        // Si entretanto ha cambiado la lista (descarga o demo), en un segundo se vuelve a medir.
        _state.update { if (it.cameras === s.cameras) it.copy(near = near, ahead = ahead) else it }
    }

    private fun relative(target: Float, heading: Float): Float {
        var d = target - heading
        while (d > 180) d -= 360
        while (d < -180) d += 360
        return d
    }

    private fun fetch(pos: GeoPoint): List<SpeedCamera> {
        val lat = "%.5f".format(Locale.US, pos.lat)
        val lon = "%.5f".format(Locale.US, pos.lon)
        val q = """
            [out:json][timeout:30];
            rel["enforcement"](around:$RADIUS_M,$lat,$lon)->.r;
            (node["highway"="speed_camera"](around:$RADIUS_M,$lat,$lon); node(r.r:"device"););
            out body;
            .r out body;
        """.trimIndent()
        var last: Exception? = null
        for (endpoint in ENDPOINTS) {
            try {
                return parse(post(endpoint, "data=" + URLEncoder.encode(q, "UTF-8")))
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IllegalStateException("sin respuesta")
    }

    private fun post(url: String, body: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 40_000
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.setRequestProperty("User-Agent", "CockpitF30/1.0")
        return try {
            c.outputStream.use { it.write(body.toByteArray()) }
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** Respuesta de Overpass: nodos radar y relaciones «enforcement» que los nombran como device. */
    fun parse(json: String): List<SpeedCamera> {
        val root = JSONObject(json)
        // Si la consulta se pasa de tiempo, Overpass contesta 200 con un «remark» y sin elementos: antes se guardaba
        // como «aquí no hay radares» y valía una semana.
        root.optString("remark").takeIf { it.contains("error", ignoreCase = true) }?.let { error("Overpass: " + it.take(80)) }
        val elements = root.optJSONArray("elements") ?: return emptyList()
        val nodes = LinkedHashMap<Long, JSONObject>()
        val relInfo = HashMap<Long, JSONObject>()
        for (i in 0 until elements.length()) {
            val e = elements.getJSONObject(i)
            when (e.optString("type")) {
                "node" -> nodes[e.getLong("id")] = e
                "relation" -> {
                    val tags = e.optJSONObject("tags") ?: continue
                    val members = e.optJSONArray("members") ?: continue
                    for (k in 0 until members.length()) {
                        val m = members.getJSONObject(k)
                        if (m.optString("type") == "node" && m.optString("role") == "device") relInfo[m.getLong("ref")] = tags
                    }
                }
            }
        }
        return nodes.values.mapNotNull { n ->
            val id = n.getLong("id")
            val tags = n.optJSONObject("tags") ?: JSONObject()
            val rel = relInfo[id]
            val enforcement = rel?.optString("enforcement").orEmpty()
            if (rel != null && enforcement !in setOf("maxspeed", "average_speed", "traffic_signals", "mindistance")) {
                if (tags.optString("highway") != "speed_camera") return@mapNotNull null
            }
            SpeedCamera(
                id = id, lat = n.getDouble("lat"), lon = n.getDouble("lon"),
                maxspeed = speedOf(tags.optString("maxspeed")) ?: speedOf(rel?.optString("maxspeed").orEmpty()),
                kind = when (enforcement) {
                    "average_speed" -> "Tramo"
                    "traffic_signals" -> "Semáforo"
                    else -> null
                },
                direction = tags.optString("direction").toFloatOrNull() ?: tags.optString("camera:direction").toFloatOrNull(),
            )
        }
    }

    private fun speedOf(s: String): Int? = Regex("\\d+").find(s)?.value?.toIntOrNull()?.takeIf { it in 10..200 }

    private fun cacheFile(ctx: Context) = File(ctx.filesDir, "radares.json")

    private fun saveCache(ctx: Context, at: GeoPoint, cams: List<SpeedCamera>) = runCatching {
        val arr = JSONArray()
        cams.forEach { c ->
            arr.put(JSONObject().put("id", c.id).put("lat", c.lat).put("lon", c.lon).putOpt("max", c.maxspeed).putOpt("kind", c.kind).putOpt("dir", c.direction?.toDouble()))
        }
        cacheFile(ctx).writeText(JSONObject().put("lat", at.lat).put("lon", at.lon).put("time", System.currentTimeMillis()).put("cams", arr).toString())
    }

    private fun loadCache(ctx: Context) = runCatching {
        val o = JSONObject(cacheFile(ctx).readText())
        val arr = o.getJSONArray("cams")
        val cams = (0 until arr.length()).map { i ->
            val c = arr.getJSONObject(i)
            SpeedCamera(
                c.getLong("id"), c.getDouble("lat"), c.getDouble("lon"),
                if (c.has("max")) c.getInt("max") else null, c.optString("kind").ifEmpty { null },
                if (c.has("dir")) c.getDouble("dir").toFloat() else null,
            )
        }
        // Una lista vacía guardada puede ser de una descarga fallida (hasta la 1.0.136): se vuelve a pedir.
        if (cams.isEmpty()) return@runCatching
        center = GeoPoint(o.getDouble("lat"), o.getDouble("lon"))
        edit { it.copy(cameras = cams, updatedAt = o.getLong("time")) }
    }

    /** Para capturas y pruebas. */
    fun preview(state: CameraState) { _state.value = state }
}
