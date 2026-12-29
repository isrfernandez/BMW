package com.cockpitf30.assistant

import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** Lo que se contesta a «¿a qué altitud estamos?» y «¿cuál ha sido la cota más alta del viaje?». */
object AltitudeTalk {
    private val ABOUT = Regex("\\b(?:altitud|altitudes|altura|cota|cotas|nivel del mar)\\b")
    private val OURS = Regex("\\b(?:estamos|estoy|vamos|voy|tenemos|tengo|hemos|he|llevamos|llevo|trayecto|viaje|ruta|recorrido|camino|aqui|ahora|actual)\\b")
    private val ALONE = Regex("^(?:(?:dime|y|cual es|cual ha sido|cual fue|que|a que) )*(?:la |el )?(?:altitud|cota|altura)(?: (?:actual|hay|maxima|minima|mas alta|mas baja))*$")
    /** «¿A qué altura de la A-6 estamos?» pregunta por el sitio, no por los metros. */
    private val PLACE = Regex("\\baltura de(?:l| la| las| los)?\\b")

    /** ¿Pregunta por nuestra altitud? [t], ya normalizado. La del Everest no es nuestra. */
    fun asked(t: String): Boolean = ABOUT.containsMatchIn(t) && !PLACE.containsMatchIn(t) && (OURS.containsMatchIn(t) || t.contains(' ') && ALONE.matches(t))

    /**
     * [nowM]: altitud de ahora, y [checked] si está corregida con el mapa del terreno. [maxM] y [minM]: las del viaje,
     * que es el de ahora ([current]) o el último.
     */
    fun line(nowM: Float?, checked: Boolean, maxM: Float?, maxAt: Long?, minM: Float?, current: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
        val here = nowM?.let { "Estamos a unos ${it.roundToInt()} metros" + if (checked) "" else ", según el GPS y sin contrastar con el mapa" }
        val top = maxM?.let {
            val at = maxAt?.let { ms -> Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().let { t -> ", a las ${t.hour}:${"%02d".format(t.minute)}" } } ?: ""
            val low = minM?.takeIf { lo -> it - lo >= 20f }?.let { lo -> ", y la más baja, ${lo.roundToInt()}" } ?: ""
            "La cota más alta ${if (current) "de este viaje" else "del último viaje"} ha sido de ${it.roundToInt()} metros$at$low"
        }
        return listOfNotNull(here, top).joinToString(". ").ifEmpty { "Todavía no sé la altitud: me falta una buena señal del GPS" }
    }
}
