package com.cockpitf30.vehicle

/** Un sí o no de la caja CAN o del servicio del coche; null si no lo dice. */
internal fun yesNo(raw: String?): Boolean? = when (raw?.trim()?.lowercase()) { "true", "1" -> true; "false", "0" -> false; else -> null }

/** El contacto (ACC) según lo que mande la radio; null si no se sabe. */
internal fun ignition(values: Map<String, String>): Boolean? = yesNo(values["can.acc"] ?: values["state.main.acc"])

/** Aparcado, y no parado en un semáforo: quieto y con el freno de mano puesto o el contacto quitado. Sin esos datos, no. */
internal fun isParked(values: Map<String, String>, speedKmh: Int?): Boolean =
    (speedKmh ?: 0) <= 2 && (ignition(values) == false || yesNo(values["can.handbrake"]) == true)
