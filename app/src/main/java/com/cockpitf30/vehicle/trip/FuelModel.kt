package com.cockpitf30.vehicle.trip

import com.cockpitf30.vehicle.telemetry.TelemetryMath

/**
 * Lo que gasta el coche, litro a litro (1.0.148).
 *
 * La caja del coche no manda el consumo, solo los litros del depósito y de uno en uno. Antes se dividían esos litros entre
 * los kilómetros: en un trayecto de 26 km, que el número baje 2 en vez de 1 son 7,7 l/100 en vez de 3,8. Con 30 km no hay
 * forma de saberlo así. Ahora se calcula segundo a segundo con lo que le cuesta al motor mover el coche (velocidad,
 * acelerones, ralentí) y el depósito corrige ese cálculo tanto más cuanto más largo es el viaje ([fuse]) y, sumando
 * viajes, para siempre ([FuelCal]).
 *
 * Números de un 320d: con ellos salen unos 4 l/100 a 90 km/h y 5,3 a 120, como en la realidad.
 */
object FuelModel {
    /** Rozamientos del motor: W por cada vuelta por minuto (dos litros, 1,2 bar). */
    private const val FRICTION_W_RPM = 2.0
    /** Alternador, dirección, clima. */
    private const val EXTRAS_W = 500.0
    private const val EFFICIENCY = 0.42
    /** Energía de un litro de gasóleo, en julios. */
    private const val J_PER_L = 35.86e6
    private const val IDLE_RPM = 800
    /** Retiene sin gastar por encima de estas vueltas; por debajo, el motor se mantiene al ralentí. */
    private const val CUTOFF_RPM = 1_100

    /** Litros por hora a [kmh] acelerando [accel] m/s². [rpm] null si no se sabe; 0 = motor parado (arranque y parada). */
    fun litersPerHour(kmh: Double, accel: Double, rpm: Int?): Double {
        if (rpm == 0) return 0.0
        val turns = rpm ?: if (kmh < 5) IDLE_RPM else maxOf(1_600.0, kmh * 16.7).toInt()
        val push = TelemetryMath.enginePowerW((kmh / 3.6).toFloat(), accel.toFloat()).toDouble()
        val own = FRICTION_W_RPM * turns + EXTRAS_W
        val idle = FRICTION_W_RPM * IDLE_RPM + EXTRAS_W
        val watts = if (turns > CUTOFF_RPM) (push + own).coerceAtLeast(0.0) else (push.coerceAtLeast(0.0) + own).coerceAtLeast(idle)
        return watts / EFFICIENCY / J_PER_L * 3600
    }

    /** Lo que se puede equivocar el cálculo (12 %) y el depósito (un litro, da igual lo largo que sea el viaje). */
    private const val MODEL_ERROR = 0.12
    private const val TANK_ERROR_L = 1.0

    /** Los litros más probables: manda el que menos se puede equivocar. A 30 km, el cálculo; a 300, el depósito. */
    fun fuse(model: Double, tank: Double?): Double {
        if (tank == null) return model
        val m = (MODEL_ERROR * model).let { it * it }
        val t = TANK_ERROR_L * TANK_ERROR_L
        return (model * t + tank.coerceAtLeast(0.0) * m) / (m + t)
    }
}

/**
 * Corrige el cálculo con el depósito real, sumando viajes: cuando hay kilómetros de sobra para que el redondeo de los litros
 * no importe, se compara lo calculado con lo gastado. [factor] es por lo que se multiplica el cálculo.
 */
data class FuelCal(val factor: Double = 1.0, val km: Double = 0.0, val model: Double = 0.0, val tank: Double = 0.0) {
    fun add(trip: Trip, tankLiters: Float): FuelCal {
        val used = trip.tankDrop(tankLiters) ?: return this
        if (trip.modelLiters <= 0 || trip.distanceKm < 3) return this
        val n = copy(km = km + trip.distanceKm, model = model + trip.modelLiters, tank = tank + used)
        if (n.km < ENOUGH_KM || n.model <= 0) return n
        val seen = (n.tank / n.model).coerceIn(MIN, MAX)
        return FuelCal((factor + (seen - factor) * GAIN).coerceIn(MIN, MAX))
    }

    fun save() = listOf(factor, km, model, tank).joinToString("|")

    companion object {
        private const val ENOUGH_KM = 250.0
        private const val GAIN = 0.5
        private const val MIN = 0.75
        private const val MAX = 1.35
        fun load(saved: String?): FuelCal = runCatching { saved!!.split("|").map { it.toDouble() }.let { FuelCal(it[0], it[1], it[2], it[3]) } }.getOrDefault(FuelCal())
    }
}
