package com.cockpitf30.nav

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.zip.GZIPInputStream

/**
 * «¿Hay atasco en la A-4?»: incidencias en tiempo real de la DGT (punto de acceso nacional, DATEX II,
 * gratis y sin clave). Cubre la red del Estado salvo Cataluña y el País Vasco. Una búsqueda en Google
 * contesta mal a esto; la DGT dice retenciones, obras y accidentes con su kilómetro.
 */
object TrafficInfo {
    private const val FEED = "https://nap.dgt.es/datex2/v3/dgt/SituationPublication/datex2_v36.xml"
    private const val CACHE_MS = 5 * 60_000L

    data class Incident(
        val road: String,
        val type: String,
        val detail: String?,
        val km: String?,
        val place: String?,
        val direction: String?,
    )

    @Volatile private var cache: List<Incident>? = null
    @Volatile private var cacheAt = 0L
    @Volatile var lastError: String? = null
        private set

    private val TRAFFIC_WORDS = listOf("atasco", "atascos", "trafico", "retencion", "retenciones", "caravana", "caravanas",
        "incidencia", "incidencias", "cortada", "cortado", "corte", "obras", "accidente", "accidentes", "como esta la", "como va la")

    private val PREFIXES = listOf("ap", "a", "n", "m", "r", "ma", "se", "ca", "cv", "ex", "cm", "cl", "gr", "co", "mu", "ac", "ag", "ib", "z", "b", "c", "v")

    /** ¿Es una pregunta de tráfico sobre una carretera? Devuelve la carretera («A-4») o null. */
    fun roadQuestion(text: String): String? {
        val t = norm(text)
        if (TRAFFIC_WORDS.none { w -> if (' ' in w) t.contains(w) else t.split(' ').contains(w) }) return null
        return roadOf(t)
    }

    /** «la a cuatro» / «a4» / «AP-7» / «la n cuatrocientos uno» → «A-4», «AP-7», «N-401». */
    fun roadOf(text: String): String? {
        val words = norm(text).replace(Regex("""\b(ap|a|n|m|r|ma|se|ca|cv|ex|cm|cl|gr|co|mu|ac|ag|ib|z|b|c|v)(\d+)\b"""), "$1 $2").split(' ')
        for (i in words.indices) {
            val p = words[i]
            if (p !in PREFIXES) continue
            // «a» suelta es casi siempre preposición: solo vale si le sigue un número.
            val rest = words.drop(i + 1)
            val (n, used) = number(rest)
            if (n == null || used == 0 || n <= 0 || n > 999) continue
            if (p.length == 1 && p != "a" && p != "n" && p != "m" && p != "r") continue
            // «a cinco kilómetros», «a diez minutos»: distancia, no carretera.
            if (rest.getOrNull(used) in setOf("km", "kilometros", "kilometro", "metros", "minutos", "minuto", "horas", "hora", "grados")) continue
            return "${p.uppercase()}-$n"
        }
        return null
    }

    /** Número al principio de [w], en cifras o en palabras («treinta y uno», «cuatrocientos uno»). */
    fun number(w: List<String>): Pair<Int?, Int> {
        if (w.isEmpty()) return null to 0
        w[0].toIntOrNull()?.let { return it to 1 }
        var total = 0; var used = 0; var i = 0
        while (i < w.size) {
            val word = w[i]
            val v = HUNDREDS[word] ?: TENS[word] ?: UNITS[word]
            if (v == null) {
                if (word == "y" && used > 0 && i + 1 < w.size && UNITS[w[i + 1]] != null) { i++; continue }
                break
            }
            total += v; used = i + 1; i++
        }
        return (if (used == 0) null else total) to used
    }

    private val UNITS = mapOf("uno" to 1, "un" to 1, "una" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6, "siete" to 7,
        "ocho" to 8, "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12, "trece" to 13, "catorce" to 14, "quince" to 15,
        "dieciseis" to 16, "diecisiete" to 17, "dieciocho" to 18, "diecinueve" to 19, "veinte" to 20, "veintiuno" to 21, "veintiun" to 21,
        "veintidos" to 22, "veintitres" to 23, "veinticuatro" to 24, "veinticinco" to 25, "veintiseis" to 26, "veintisiete" to 27,
        "veintiocho" to 28, "veintinueve" to 29)
    private val TENS = mapOf("treinta" to 30, "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60, "setenta" to 70, "ochenta" to 80, "noventa" to 90)
    private val HUNDREDS = mapOf("cien" to 100, "ciento" to 100, "doscientos" to 200, "trescientos" to 300, "cuatrocientos" to 400,
        "quinientos" to 500, "seiscientos" to 600, "setecientos" to 700, "ochocientos" to 800, "novecientos" to 900)

    fun norm(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9 ]+"), " ").trim().replace(Regex("\\s+"), " ")

    /** Clave para comparar carreteras: «A-4», «A 4», «a4» → «A4». */
    fun roadKey(s: String) = s.uppercase().replace(Regex("[^A-Z0-9]"), "")

    /** Frase para leer: lo que pasa en [road] según la DGT. Bloquea (red). */
    fun spokenFor(road: String): String {
        val all = incidents() ?: return "No he podido consultar la DGT ahora mismo."
        val key = roadKey(road)
        val mine = all.filter { roadKey(it.road) == key }
        if (mine.isEmpty()) return "La DGT no da retenciones ni incidencias ahora mismo en la $road."
        val sorted = mine.sortedBy { priority(it.type) }
        val jams = mine.count { priority(it.type) == 0 }
        val head = when {
            jams > 0 -> "En la $road hay ${if (jams == 1) "una retención" else "$jams retenciones"}" +
                (if (mine.size > jams) " y ${mine.size - jams} ${if (mine.size - jams == 1) "incidencia más" else "incidencias más"}" else "")
            mine.size == 1 -> "En la $road no hay atascos; hay una incidencia"
            else -> "En la $road no hay atascos; hay ${mine.size} incidencias"
        }
        val items = sorted.take(3).joinToString("; ") { describe(it) }
        return "$head. $items."
    }

    private fun describe(i: Incident): String {
        val what = typeText(i.type, i.detail)
        val where = listOfNotNull(i.place?.let { "en $it" }, i.km?.let { "kilómetro ${it.substringBefore('.')}" }).joinToString(", ")
        val dir = i.direction?.let { if (it == "ambos sentidos") ", en ambos sentidos" else ", sentido $it" } ?: ""
        return listOf(what, where).filter { it.isNotBlank() }.joinToString(" ") + dir
    }

    private fun priority(type: String): Int {
        val t = type.lowercase()
        return when {
            "abnormaltraffic" in t || "congestion" in t || "queu" in t || "stationary" in t || "slow" in t -> 0
            "accident" in t -> 1
            "closure" in t || "roadorcarriagewayorlanemanagement" in t -> 2
            "obstruction" in t || "weather" in t || "conditions" in t -> 3
            "roadworks" in t || "maintenance" in t -> 4
            else -> 5
        }
    }

    private fun typeText(type: String, detail: String?): String {
        val d = detail?.lowercase().orEmpty()
        val t = type.lowercase()
        return when {
            "stationary" in d -> "tráfico detenido"
            "queu" in d -> "retención"
            "slow" in d -> "circulación lenta"
            "heavy" in d -> "tráfico denso"
            "abnormaltraffic" in t -> "retención"
            "accident" in t -> "accidente"
            "roadworks" in t || "maintenance" in t -> "obras"
            "closure" in d || "closed" in d -> "corte"
            "roadorcarriagewayorlanemanagement" in t -> if ("lane" in d) "carril cortado" else "restricción"
            "weather" in t || "conditions" in t -> "mal estado de la vía"
            "obstruction" in t -> "obstáculo en la vía"
            else -> "incidencia"
        }
    }

    /** Todas las incidencias (caché de 5 min). */
    fun incidents(): List<Incident>? {
        cache?.takeIf { System.currentTimeMillis() - cacheAt < CACHE_MS }?.let { return it }
        val got = runCatching {
            val c = URL(FEED).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 30_000
            c.setRequestProperty("Accept-Encoding", "gzip")
            c.setRequestProperty("User-Agent", "Athoox/1.0 (car head unit)")
            try {
                if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
                val raw = c.inputStream
                val input = if (c.contentEncoding?.contains("gzip") == true) GZIPInputStream(raw) else raw
                input.use { parse(it) }
            } finally { c.disconnect() }
        }
        got.onSuccess { cache = it; cacheAt = System.currentTimeMillis(); lastError = null }
            .onFailure { lastError = it.message ?: it.javaClass.simpleName }
        return got.getOrNull() ?: cache
    }

    /**
     * DATEX II tolerante: por cada «situationRecord» se guardan el tipo (xsi:type), la carretera
     * (roadName / roadNumber), el kilómetro, el municipio o provincia y el sentido; el resto se ignora.
     */
    fun parse(input: InputStream): List<Incident> {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, null)
        val out = ArrayList<Incident>()
        var inRecord = false
        var depth = 0
        var type = ""; var road: String? = null; var km: String? = null; var place: String? = null
        var dir: String? = null; var detail: String? = null
        var tag = ""
        while (true) {
            when (p.next()) {
                XmlPullParser.END_DOCUMENT -> break
                XmlPullParser.START_TAG -> {
                    tag = p.name.substringAfter(':')
                    if (!inRecord && tag == "situationRecord") {
                        inRecord = true; depth = p.depth
                        type = (0 until p.attributeCount).firstOrNull { p.getAttributeName(it).endsWith("type") }?.let { p.getAttributeValue(it).substringAfter(':') } ?: ""
                        road = null; km = null; place = null; dir = null; detail = null
                    }
                }
                XmlPullParser.TEXT -> if (inRecord) {
                    val v = p.text?.trim().orEmpty()
                    if (v.isNotEmpty()) {
                        val l = tag.lowercase()
                        when {
                            (l == "roadnumber" || l == "roadname" || l == "roadidentifier") && (road == null || l == "roadnumber") ->
                                if (Regex("""^[A-Za-z]{1,3}-?\d""").containsMatchIn(v)) road = v
                            l == "kilometrepoint" || l == "kilometerpoint" || l == "pk" -> if (km == null) km = v
                            (l.contains("municipality") || l.contains("town") || l == "areaname" || l.contains("province")) && place == null -> place = v.takeIf { it.length > 1 && it.any(Char::isLetter) }
                            l.contains("tpegdirection") || l == "direction" || l.contains("directionrelative") || l == "carriageway" -> if (dir == null) dir = directionText(v)
                            l.contains("abnormaltraffictype") || l.contains("trafficconstrictiontype") || l.contains("roadorcarriagewayorlanemanagementtype") ||
                                l.contains("roadmaintenancetype") || l.contains("accidenttype") || l.contains("obstructiontype") -> if (detail == null) detail = v
                        }
                    }
                }
                XmlPullParser.END_TAG -> if (inRecord && p.name.substringAfter(':') == "situationRecord" && p.depth == depth) {
                    inRecord = false
                    road?.let { out += Incident(it.uppercase().replace(' ', '-'), type, detail, km, place, dir) }
                }
            }
        }
        return out
    }

    /** Sentido legible si se puede («creciente», «hacia Madrid»…); null si no aporta. */
    private fun directionText(v: String): String? = when (v.lowercase()) {
        "positive", "increasing", "creciente" -> "creciente"
        "negative", "decreasing", "decreciente" -> "decreciente"
        "both", "bothways", "ambos", "allDirections".lowercase() -> "ambos sentidos"
        "northbound", "north" -> "norte"
        "southbound", "south" -> "sur"
        "eastbound", "east" -> "este"
        "westbound", "west" -> "oeste"
        else -> null
    }
}
