package com.cockpitf30.nav

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import com.cockpitf30.weather.WeatherRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class GeoPoint(val lat: Double, val lon: Double)

/** Posición actual y el recorrido hecho desde que arrancó la app. */
data class RouteState(
    val position: GeoPoint? = null,
    /** Rumbo en grados, 0 = norte, en sentido horario. */
    val bearing: Float = 0f,
    val track: List<GeoPoint> = emptyList(),
    /** true mientras llegan posiciones reales (no la simulación del modo Demo). */
    val live: Boolean = false,
    val time: Long = 0,
    /** Datos de la última posición real, para el ordenador de viaje. */
    val fix: GpsFix? = null,
    /** La posición es estimada a ciegas (túnel, sin GPS) con la velocidad del coche y el último rumbo. */
    val estimated: Boolean = false,
)

/**
 * Una posición real: de qué proveedor viene, su precisión, la velocidad que mide el propio GPS
 * (efecto Doppler, mucho más fiable que derivarla de dos posiciones) y cuándo llegó según el reloj
 * de arranque, que no salta cuando la radio pone en hora el reloj del sistema.
 */
data class GpsFix(
    val fromGps: Boolean,
    val accuracyM: Float?,
    val speedKmh: Float?,
    val elapsedMs: Long,
)

/**
 * Sigue la posición con el GPS de la radio (LocationManager, sin Google Play Services) y guarda
 * la ruta por la que se va circulando para dibujarla sobre el mapa del Inicio.
 */
object RouteTracker {
    private const val MAX_POINTS = 4000
    private const val MIN_STEP_M = 4.0

    private val _state = MutableStateFlow(RouteState())
    val state: StateFlow<RouteState> = _state

    private var started = false
    private val listener = com.cockpitf30.system.locationListener { onLocation(it) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + com.cockpitf30.system.CrashLog.guard("ruta"))
    private var watchdog: Job? = null
    private var lastKnownNanos = 0L
    /** Última posición del GPS de verdad (reloj de arranque); 0 = ninguna desde que arrancó la app. */
    @Volatile var lastGpsMs = 0L
        private set
    private const val GPS_LOST_MS = 30_000L

    /** Veces que se ha vuelto a pedir el GPS porque no llegaban posiciones (para Diagnóstico). */
    val retries = MutableStateFlow(0)

    /**
     * Empieza a escuchar el GPS. Se puede llamar varias veces (p. ej. tras conceder el permiso).
     *
     * Al arrancar la radio el GPS a veces aún no está listo (proveedor apagado o sin servicio) y
     * antes la petición se perdía: el mapa y las gasolineras se quedaban sin posición hasta cerrar
     * la app. Ahora se pide siempre y un vigilante la repite mientras no lleguen posiciones.
     */
    fun start(context: Context) {
        if (started || !WeatherRepository.hasLocationPermission(context)) return
        val app = context.applicationContext
        app.getSystemService(LocationManager::class.java) ?: return
        started = true
        WeatherRepository.lastKnownLocation(app)?.let { lastKnownNanos = it.elapsedRealtimeNanos; onLocation(it) }
        register(app)
        watchdog = scope.launch {
            var wait = 15_000L
            while (true) {
                delay(wait)
                val now = SystemClock.elapsedRealtime()
                val fix = _state.value.fix
                val any = fix != null && now - fix.elapsedMs <= GPS_LOST_MS
                val gps = lastGpsMs > 0 && now - lastGpsMs <= GPS_LOST_MS
                if (gps) { wait = 15_000L; continue }
                // 1.0.137: con posición de la red pero sin GPS también se vuelve a pedir. Antes la de la red valía y
                // el GPS no se reintentaba nunca: ni radares fiables, ni curvas, ni pendientes en todo el viaje.
                // Más espaciado, para no cortarle la búsqueda de satélites a un GPS que está arrancando.
                if (any && wait < 60_000L) { wait = 60_000L; continue }
                AlertLog.add("GPS: sin señal${if (any) " (solo posición de la red)" else ""}, se vuelve a pedir")
                // Sin posiciones: lo último que sepa el sistema (si es nuevo) y volver a pedir.
                WeatherRepository.lastKnownLocation(app)?.takeIf { it.elapsedRealtimeNanos > lastKnownNanos }?.let {
                    lastKnownNanos = it.elapsedRealtimeNanos
                    onLocation(it)
                }
                register(app)
                com.cockpitf30.vehicle.telemetry.Telemetry.restartGps(app)
                retries.update { it + 1 }
                // Cada vez un poco más espaciado: hasta un intento por minuto, o cada dos si la red va dando posición.
                wait = (wait + 15_000L).coerceAtMost(if (any) 120_000L else 60_000L)
            }
        }
    }

    /**
     * (Re)pide posiciones al GPS y a la red. Sin mirar si el proveedor está encendido: si aún no
     * lo está, Android las manda en cuanto se encienda.
     */
    @SuppressLint("MissingPermission")
    private fun register(context: Context) {
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        runCatching { lm.removeUpdates(listener) }
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            runCatching {
                if (lm.allProviders.contains(provider)) lm.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
            }
        }
    }

    /**
     * Modo demo de Diagnóstico: manda la ruta de ejemplo (Madrid) aunque la radio tenga GPS, y
     * empieza desde el principio (Atocha). Al quitarlo vuelven las posiciones reales.
     */
    @Volatile var demoOverride = false
        private set

    private var beforeDemo: RouteState? = null
    /** Recién acabada la demo, sus últimas posiciones (mientras se cambia de fuente) no cuentan. */
    @Volatile private var simulateAfter = 0L

    fun setDemoOverride(on: Boolean) {
        if (on == demoOverride) return
        if (on) beforeDemo = _state.value
        demoOverride = on
        if (!on) {
            // 1.0.125: vuelve la posición de antes. Aparcado sin GPS se quedaba en Madrid, y se
            // descargaban (y guardaban) los sitios de allí como si fueran los de aquí.
            simulateAfter = System.currentTimeMillis() + 5_000
            beforeDemo?.let { _state.value = it }
            beforeDemo = null
        } else {
            demoMeters = 0.0
            val (p, bearing) = DemoRoute.at(0.0)
            push(p, bearing, live = false, time = System.currentTimeMillis(), reset = true)
        }
    }

    private fun onLocation(loc: Location) {
        if (demoOverride) return
        // El GPS manda frente a la red: si hay un GPS reciente, ignoramos las posiciones de red.
        // Se compara con el reloj de arranque: loc.time del GPS viene de los satélites y el de la red
        // del reloj de la radio, que puede ir desfasado; antes eso dejaba pasar posiciones de red
        // entre las del GPS y el recorrido iba dando saltos.
        val s = _state.value
        val now = SystemClock.elapsedRealtime()
        val fromGps = loc.provider == LocationManager.GPS_PROVIDER
        // La última conocida que guarda Android puede ser del GPS pero de hace horas: no es señal.
        if (fromGps && now - loc.elapsedRealtimeNanos / 1_000_000L < 10_000L) {
            if (lastGpsMs == 0L) AlertLog.add("GPS: primera posición")
            else if (now - lastGpsMs > GPS_LOST_MS) AlertLog.add("GPS: vuelve tras ${(now - lastGpsMs) / 1000} s")
            lastGpsMs = now
        }
        val lastGps = s.fix?.takeIf { it.fromGps }
        if (!fromGps && s.live && lastGps != null && now - lastGps.elapsedMs < 10_000) return
        val p = GeoPoint(loc.latitude, loc.longitude)
        val acc = if (loc.hasAccuracy()) loc.accuracy else null
        // Red muy imprecisa (antena a kilómetros) con una posición reciente: mejor seguir estimando.
        val lastAny = s.fix
        if (!fromGps && s.live && lastAny != null && now - lastAny.elapsedMs < 180_000 && (acc == null || acc > 1500f)) return
        // Saltos imposibles (más de 300 km/h desde la última posición real): una posición mala del GPS.
        if (s.live && !s.estimated && lastAny != null && s.position != null) {
            val dtS = ((now - lastAny.elapsedMs) / 1000.0).coerceAtLeast(1.0)
            val jump = distance(s.position, p)
            if (jump > 200 && jump / dtS > 85.0 && (acc == null || acc > 20f || !fromGps)) {
                rejected++
                if (rejected < 5) return
            }
        }
        rejected = 0
        val bearing = when {
            loc.hasBearing() && loc.hasSpeed() && loc.speed > 1.5f -> loc.bearing
            else -> s.position?.takeIf { distance(it, p) > 8 }?.let { bearingBetween(it, p) } ?: s.bearing
        }
        // Al pasar de la simulación a datos reales se empieza un recorrido nuevo.
        val fix = GpsFix(
            fromGps = fromGps,
            accuracyM = if (loc.hasAccuracy()) loc.accuracy else null,
            speedKmh = if (fromGps && loc.hasSpeed()) loc.speed * 3.6f else null,
            elapsedMs = now,
        )
        push(p, bearing, live = true, time = loc.time, reset = !s.live, fix = fix)
    }

    /** Modo Demo: avanza por un recorrido de ejemplo mientras no haya GPS real. */
    fun simulate(speedKmh: Int, dtSeconds: Double) {
        val s = _state.value
        if (!demoOverride && System.currentTimeMillis() < simulateAfter) return
        if (!demoOverride && s.live && System.currentTimeMillis() - s.time < 15_000) return
        demoMeters += speedKmh / 3.6 * dtSeconds
        val (p, bearing) = DemoRoute.at(demoMeters)
        push(p, bearing, live = false, time = System.currentTimeMillis(), reset = s.live)
    }

    private var demoMeters = 0.0
    /** Posiciones seguidas descartadas por salto imposible (a la quinta se acepta: igual la mala era la anterior). */
    private var rejected = 0

    /** Metros recorridos a ciegas desde la última posición real. */
    @Volatile var blindMeters = 0.0
        private set
    /** Tope de la estimación a ciegas: más allá el error ya no compensa. */
    private const val MAX_BLIND_M = 8000.0

    /**
     * Túnel o sin GPS: avanza la posición con la velocidad del coche ([speedKmh], del CAN) por el
     * último rumbo conocido. Lo llama [com.cockpitf30.drive.DriveCoach] cada segundo mientras va a
     * ciegas. Devuelve false si ya no se estima (sin posición previa o demasiado lejos).
     */
    fun deadReckon(speedKmh: Float, dtSeconds: Double): Boolean {
        val s = _state.value
        val p = s.position ?: return false
        if (!s.live || demoOverride || blindMeters >= MAX_BLIND_M) return false
        val d = speedKmh / 3.6 * dtSeconds
        if (d <= 0) return true
        blindMeters += d
        val r = 6_371_000.0
        val b = Math.toRadians(s.bearing.toDouble())
        val lat = p.lat + Math.toDegrees(d * cos(b) / r)
        val lon = p.lon + Math.toDegrees(d * sin(b) / (r * cos(Math.toRadians(p.lat))))
        push(GeoPoint(lat, lon), s.bearing, live = true, time = System.currentTimeMillis(), reset = false, estimated = true)
        return true
    }

    private fun push(p: GeoPoint, bearing: Float, live: Boolean, time: Long, reset: Boolean, fix: GpsFix? = null, estimated: Boolean = false) {
        if (!estimated) blindMeters = 0.0
        val s = _state.value
        val base = if (reset) emptyList() else s.track
        val track = if (base.isEmpty() || distance(base.last(), p) >= MIN_STEP_M) {
            (base + p).let { if (it.size > MAX_POINTS) it.drop(it.size - MAX_POINTS) else it }
        } else base
        _state.value = RouteState(p, bearing, track, live, time, fix ?: s.fix.takeIf { live }, estimated)
    }

    fun distance(a: GeoPoint, b: GeoPoint): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon) * cos(Math.toRadians((a.lat + b.lat) / 2))
        return r * kotlin.math.sqrt(dLat * dLat + dLon * dLon)
    }

    fun bearingBetween(a: GeoPoint, b: GeoPoint): Float {
        val dLon = Math.toRadians(b.lon - a.lon)
        val la = Math.toRadians(a.lat); val lb = Math.toRadians(b.lat)
        val y = sin(dLon) * cos(lb)
        val x = cos(la) * sin(lb) - sin(la) * cos(lb) * cos(dLon)
        return ((Math.toDegrees(atan2(y, x)) + 360) % 360).toFloat()
    }
}

/**
 * Recorrido de ejemplo para el modo Demo, en Madrid: de Atocha por el paseo del Prado, Cibeles,
 * Recoletos y la Castellana hasta la plaza de Castilla, ida y vuelta. Pasa junto al Prado, Neptuno,
 * Cibeles, Colón y el Bernabéu, así Turismo, gasolineras (precios reales del Ministerio) y los
 * avisos salen sobre sitios conocidos.
 */
private object DemoRoute {
    private val points = listOf(
        GeoPoint(40.40790, -3.69190), // Atocha (glorieta del Emperador Carlos V)
        GeoPoint(40.41120, -3.69300), // Jardín Botánico
        GeoPoint(40.41380, -3.69330), // Museo del Prado
        GeoPoint(40.41530, -3.69400), // Neptuno
        GeoPoint(40.41930, -3.69310), // Cibeles
        GeoPoint(40.42250, -3.69240), // Recoletos
        GeoPoint(40.42530, -3.69050), // Colón
        GeoPoint(40.43000, -3.68980), // Castellana · Rubén Darío
        GeoPoint(40.43380, -3.68960), // Emilio Castelar
        GeoPoint(40.43790, -3.69090), // Gregorio Marañón
        GeoPoint(40.44560, -3.69180), // Nuevos Ministerios
        GeoPoint(40.45250, -3.69140), // Santiago Bernabéu
        GeoPoint(40.45900, -3.68980), // Cuzco
        GeoPoint(40.46660, -3.68870), // Plaza de Castilla
    )
    private val legs = points.zipWithNext { a, b -> RouteTracker.distance(a, b) }
    private val total = legs.sum()

    fun at(meters: Double): Pair<GeoPoint, Float> {
        val m = meters % (2 * total)
        val forward = m < total
        var d = if (forward) m else 2 * total - m
        for (i in legs.indices) {
            if (d <= legs[i] || i == legs.lastIndex) {
                val f = (d / legs[i]).coerceIn(0.0, 1.0)
                val a = points[i]; val b = points[i + 1]
                val p = GeoPoint(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
                val bearing = if (forward) RouteTracker.bearingBetween(a, b) else RouteTracker.bearingBetween(b, a)
                return p to bearing
            }
            d -= legs[i]
        }
        return points.first() to 0f
    }
}
