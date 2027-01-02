package com.cockpitf30.vehicle.trip

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Un viaje: desde que el coche empieza a moverse hasta que lleva un rato parado
 * ([TripMath.PAUSE_MS]). Todo se calcula en la app con la velocidad (o el GPS si no llega
 * la velocidad), salvo el consumo del ordenador de a bordo si el coche lo manda.
 */
data class Trip(
    val startMillis: Long,
    /** Última actualización; mientras dura el viaje es "ahora". */
    val lastMillis: Long = startMillis,
    /** Último instante en movimiento: la hora de fin cuando se cierra el viaje. */
    val lastMoveMillis: Long = startMillis,
    val finished: Boolean = false,
    val distanceM: Double = 0.0,
    /** Tiempo con el coche en movimiento (sin contar semáforos ni atascos parados). */
    val movingMillis: Long = 0,
    val maxSpeedKmh: Int = 0,
    /** Nivel de depósito (0..1) al empezar y ahora, para estimar el consumo. */
    val fuelStart: Float? = null,
    val fuelNow: Float? = null,
    /** Consumo medio que manda el ordenador de a bordo (l/100 km), si llega. */
    val carConsumption: Float? = null,
    /** Velocidad media de cada tramo de [sampleMs], para la gráfica. */
    val speedSamples: List<Int> = emptyList(),
    val sampleMs: Long = TripMath.FIRST_SAMPLE_MS,
    /** Acumulado del tramo en curso de la gráfica. */
    val bucketSum: Double = 0.0,
    val bucketMs: Long = 0,
    /** Dónde empezó y dónde va (o acabó), si el GPS lo sabía: para el destino habitual. */
    val startLat: Double? = null,
    val startLon: Double? = null,
    val endLat: Double? = null,
    val endLon: Double? = null,
    /** Altitud más alta (y cuándo) y más baja del viaje, en metros; solo con el GPS fino y corregido. */
    val altMaxM: Float? = null,
    val altMaxAt: Long? = null,
    val altMinM: Float? = null,
    /** Litros calculados segundo a segundo ([FuelModel]), sin corregir; [modelFactor], la corrección aprendida del depósito. */
    val modelLiters: Double = 0.0,
    val modelFactor: Double = 1.0,
    /** Velocidad suavizada: la del coche va de 1 en 1 km/h y sus saltos parecerían acelerones. */
    val modelKmh: Double = 0.0,
    /** Lo más bajo que ha estado el depósito y si luego ha subido (se ha repostado: ya no dice lo que se ha gastado). */
    val fuelLow: Float? = null,
    val refuelled: Boolean = false,
) {
    val endMillis: Long get() = if (finished) lastMoveMillis else lastMillis
    val durationMillis: Long get() = (endMillis - startMillis).coerceAtLeast(0)
    val distanceKm: Double get() = distanceM / 1000.0

    /**
     * Velocidad media sobre la duración total, como el ordenador de a bordo de BMW. Nunca puede
     * pasar de la máxima; si aun así sale disparatada (viajes guardados antes de filtrar los saltos
     * del GPS) no se muestra.
     */
    val avgSpeedKmh: Int?
        get() {
            if (durationMillis < 60_000) return null
            val avg = (distanceKm / (durationMillis / 3_600_000.0)).roundToInt()
            if (avg > TripMath.MAX_KMH) return null
            return if (maxSpeedKmh > 0) minOf(avg, maxSpeedKmh) else avg
        }

    /** Litros que ha bajado el depósito (el coche los manda de uno en uno); null si no se sabe o se ha repostado. */
    fun tankDrop(tankLiters: Float): Double? {
        val a = fuelStart ?: return null
        val b = fuelNow ?: return null
        return if (refuelled) null else (a - b).toDouble() * tankLiters
    }

    /**
     * Consumo medio en l/100 km: el del coche si lo manda; si no, el calculado, corregido con lo que ha bajado el depósito
     * ([FuelModel.fuse]). En un viaje sin cálculo (guardado por una versión anterior) solo queda el depósito, y hace falta
     * mucho recorrido para que su redondeo no engañe.
     */
    fun avgConsumption(tankLiters: Float): Float? {
        carConsumption?.let { return it }
        val drop = tankDrop(tankLiters)
        val liters = when {
            modelLiters > 0 -> if (distanceKm < TripMath.MIN_KM_FOR_FUEL) return null else FuelModel.fuse(modelLiters * modelFactor, drop)
            drop == null || distanceKm < TripMath.MIN_KM_TANK_ONLY -> return null
            else -> drop
        }
        return (liters / distanceKm * 100).toFloat().takeIf { it in 1f..40f }
    }

    val consumptionFromCar: Boolean get() = carConsumption != null

    fun toJson(): String = JSONObject().apply {
        put("start", startMillis)
        put("last", lastMillis)
        put("lastMove", lastMoveMillis)
        put("finished", finished)
        put("dist", distanceM)
        put("moving", movingMillis)
        put("max", maxSpeedKmh)
        fuelStart?.let { put("fuelStart", it.toDouble()) }
        fuelNow?.let { put("fuelNow", it.toDouble()) }
        carConsumption?.let { put("carCons", it.toDouble()) }
        put("samples", JSONArray(speedSamples))
        put("sampleMs", sampleMs)
        put("bucketSum", bucketSum)
        put("bucketMs", bucketMs)
        startLat?.let { put("sla", it) }; startLon?.let { put("slo", it) }
        endLat?.let { put("ela", it) }; endLon?.let { put("elo", it) }
        altMaxM?.let { put("altMax", it.toDouble()) }; altMaxAt?.let { put("altMaxAt", it) }; altMinM?.let { put("altMin", it.toDouble()) }
        put("mL", modelLiters); put("mF", modelFactor); put("mV", modelKmh); fuelLow?.let { put("fuelLow", it.toDouble()) }; put("refuel", refuelled)
    }.toString()

    companion object {
        fun fromJson(json: String?): Trip? = json?.let {
            runCatching {
                val o = JSONObject(it)
                val samples = o.optJSONArray("samples")
                Trip(
                    startMillis = o.getLong("start"),
                    lastMillis = o.getLong("last"),
                    lastMoveMillis = o.optLong("lastMove", o.getLong("last")),
                    finished = o.optBoolean("finished"),
                    distanceM = o.optDouble("dist", 0.0),
                    movingMillis = o.optLong("moving"),
                    maxSpeedKmh = o.optInt("max"),
                    fuelStart = if (o.has("fuelStart")) o.getDouble("fuelStart").toFloat() else null,
                    fuelNow = if (o.has("fuelNow")) o.getDouble("fuelNow").toFloat() else null,
                    carConsumption = if (o.has("carCons")) o.getDouble("carCons").toFloat() else null,
                    speedSamples = if (samples == null) emptyList() else List(samples.length()) { i -> samples.getInt(i) },
                    sampleMs = o.optLong("sampleMs", TripMath.FIRST_SAMPLE_MS),
                    bucketSum = o.optDouble("bucketSum", 0.0),
                    bucketMs = o.optLong("bucketMs"),
                    startLat = if (o.has("sla")) o.getDouble("sla") else null,
                    startLon = if (o.has("slo")) o.getDouble("slo") else null,
                    endLat = if (o.has("ela")) o.getDouble("ela") else null,
                    endLon = if (o.has("elo")) o.getDouble("elo") else null,
                    altMaxM = if (o.has("altMax")) o.getDouble("altMax").toFloat() else null,
                    altMaxAt = if (o.has("altMaxAt")) o.getLong("altMaxAt") else null,
                    altMinM = if (o.has("altMin")) o.getDouble("altMin").toFloat() else null,
                    modelLiters = o.optDouble("mL", 0.0), modelFactor = o.optDouble("mF", 1.0), modelKmh = o.optDouble("mV", 0.0),
                    fuelLow = if (o.has("fuelLow")) o.getDouble("fuelLow").toFloat() else null, refuelled = o.optBoolean("refuel"),
                )
            }.getOrNull()
        }
    }
}

/** Lo que llega del coche en cada paso del cálculo. */
data class TripInput(
    val now: Long,
    val speedKmh: Int?,
    /** Metros recorridos según el GPS desde el paso anterior (se usa si no hay velocidad). */
    val gpsMeters: Double = 0.0,
    val fuelLevel: Float? = null,
    val carConsumption: Float? = null,
    /** Metros sobre el nivel del mar, si se saben bien. */
    val altitudeM: Float? = null,
    /** Vueltas del motor, si se saben (0 = parado). */
    val rpm: Int? = null,
)

/** Cálculo puro del viaje, sin Android, para poder probarlo. */
object TripMath {
    /** Parado más de este tiempo (o la radio apagada) = fin del viaje. */
    const val PAUSE_MS = 10 * 60_000L
    /** Un hueco entre lecturas mayor que esto no suma distancia (la radio estaba dormida). */
    const val MAX_STEP_MS = 5_000L
    const val MOVING_KMH = 3
    const val FIRST_SAMPLE_MS = 15_000L
    const val MAX_SAMPLES = 240
    const val MIN_KM_FOR_FUEL = 5.0
    /** Solo con el depósito: un litro de más o de menos tiene que pesar poco. */
    const val MIN_KM_TANK_ONLY = 150.0
    /** El depósito ha subido esto (unos 3 litros): se ha repostado. Menos es el gasóleo moviéndose. */
    private const val REFUEL = 0.055f
    private const val SMOOTH_S = 3.0
    /** Velocidad que un F30 no supera: tope para lo que se deduce del GPS. */
    const val MAX_KMH = 260

    fun isMoving(input: TripInput) = (input.speedKmh ?: 0) >= MOVING_KMH || (input.speedKmh == null && input.gpsMeters > 3.0)

    /** Empieza un viaje nuevo en este instante. */
    fun begin(input: TripInput, modelFactor: Double = 1.0) = Trip(
        startMillis = input.now,
        fuelStart = input.fuelLevel,
        fuelNow = input.fuelLevel,
        fuelLow = input.fuelLevel,
        carConsumption = input.carConsumption,
        modelFactor = modelFactor,
        modelKmh = (input.speedKmh ?: 0).toDouble(),
    )

    /** true si el viaje ya debería darse por terminado. */
    fun isOver(trip: Trip, now: Long) = !trip.finished && now - trip.lastMoveMillis > PAUSE_MS

    fun finish(trip: Trip) = trip.copy(finished = true)

    /** Suma un paso al viaje en curso. */
    fun step(trip: Trip, input: TripInput): Trip {
        val dt = (input.now - trip.lastMillis).coerceIn(0, MAX_STEP_MS)
        val speed = input.speedKmh
        // La distancia del GPS se limita a lo que se puede recorrer en dt a [MAX_KMH]: un salto de
        // la posición no puede convertirse en kilómetros.
        val meters = if (speed != null) speed / 3.6 * dt / 1000.0 else minOf(input.gpsMeters, MAX_KMH / 3.6 * dt / 1000.0)
        val shownSpeed = speed ?: if (dt > 0) (meters / dt * 3600.0).toInt() else 0
        val moving = isMoving(input)
        var t = trip.copy(
            lastMillis = input.now,
            lastMoveMillis = if (moving) input.now else trip.lastMoveMillis,
            distanceM = trip.distanceM + meters,
            movingMillis = trip.movingMillis + if (moving) dt else 0,
            maxSpeedKmh = maxOf(trip.maxSpeedKmh, shownSpeed),
            fuelStart = trip.fuelStart ?: input.fuelLevel,
            fuelNow = input.fuelLevel ?: trip.fuelNow,
            carConsumption = input.carConsumption ?: trip.carConsumption,
            bucketSum = trip.bucketSum + shownSpeed * dt,
            bucketMs = trip.bucketMs + dt,
        )
        if (dt > 0) {
            val s = dt / 1000.0
            val kmh = t.modelKmh + (shownSpeed - t.modelKmh) * (s / (SMOOTH_S + s))
            t = t.copy(modelKmh = kmh, modelLiters = t.modelLiters + FuelModel.litersPerHour(kmh, (kmh - t.modelKmh) / 3.6 / s, input.rpm) * s / 3600)
        }
        input.fuelLevel?.let { f ->
            val low = minOf(t.fuelLow ?: f, f)
            t = t.copy(fuelLow = low, refuelled = t.refuelled || f - low > REFUEL)
        }
        input.altitudeM?.let { a ->
            if (t.altMaxM.let { it == null || a > it }) t = t.copy(altMaxM = a, altMaxAt = input.now)
            if (t.altMinM.let { it == null || a < it }) t = t.copy(altMinM = a)
        }
        // Cierra los tramos completos de la gráfica.
        while (t.bucketMs >= t.sampleMs) {
            val avg = (t.bucketSum / t.bucketMs).roundToInt()
            t = t.copy(speedSamples = t.speedSamples + avg, bucketSum = 0.0, bucketMs = 0)
            if (t.speedSamples.size >= MAX_SAMPLES) t = halve(t)
        }
        return t
    }

    /** Une los tramos de dos en dos: la gráfica sigue cubriendo todo el viaje con menos puntos. */
    private fun halve(t: Trip) = t.copy(
        speedSamples = t.speedSamples.chunked(2).map { it.average().roundToInt() },
        sampleMs = t.sampleMs * 2,
    )
}
