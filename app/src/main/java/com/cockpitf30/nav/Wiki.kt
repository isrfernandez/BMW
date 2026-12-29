package com.cockpitf30.nav

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Resumen de un artículo de Wikipedia, con su foto pequeña si la tiene. */
data class WikiSummary(
    val title: String,
    val extract: String,
    /** JPEG/PNG de la miniatura (unos 320 px), ya descargada. */
    val image: ByteArray? = null,
)

/**
 * Resúmenes de Wikipedia para los puntos turísticos: con la etiqueta «wikipedia» de OSM, o con la
 * de Wikidata se busca el artículo en español. Gratis y sin clave. Se guardan en memoria.
 */
object Wiki {
    private const val UA = "CockpitF30/1.0 (Android head unit)"
    private val cache = HashMap<String, WikiSummary?>()

    @Synchronized fun cached(p: Poi): WikiSummary? = cache[p.id]
    @Synchronized fun isCached(p: Poi) = cache.containsKey(p.id)

    /** Deja puesto el resumen y la popularidad de un punto (los de la demo): no se busca en Internet. */
    @Synchronized fun seed(id: String, s: WikiSummary, popularity: Int) { cache[id] = s; fame[id] = popularity }

    /** La foto del artículo [title] de la Wikipedia en español (bloqueante, en IO). */
    fun articleImage(title: String): ByteArray? = summary("es", title)?.image

    /** Descarga (bloqueante, llamar en IO) el resumen del punto; null si no hay artículo. */
    fun load(p: Poi): WikiSummary? {
        if (isCached(p)) return cached(p)
        val s = runCatching {
            val (lang, title) = article(p) ?: return@runCatching null
            summary(lang, title)
        }.getOrNull()
        synchronized(this) { cache[p.id] = s }
        return s
    }

    /** («es», «Alcázar de Segovia») a partir de las etiquetas del punto. */
    private fun article(p: Poi): Pair<String, String>? {
        p.wikipedia?.let { parseTag(it) }?.let { if (it.first == "es") return it }
        p.wikidata?.let { id -> esTitle(id)?.let { return "es" to it } }
        return p.wikipedia?.let { parseTag(it) }
    }

    /** «es:Alcázar de Segovia» → (es, Alcázar de Segovia). */
    fun parseTag(tag: String): Pair<String, String>? {
        val i = tag.indexOf(':')
        if (i !in 2..3) return null
        val title = tag.substring(i + 1).trim()
        return if (title.isEmpty()) null else tag.substring(0, i).lowercase() to title
    }

    private val fame = HashMap<String, Int>()

    /** Popularidad ya sabida de un Wikidata (nº de Wikipedias con artículo), o null. */
    @Synchronized fun fame(qid: String?): Int? = qid?.let { fame[it] }

    /**
     * Cuántas Wikipedias tienen artículo de cada sitio (lo «emblemático» que es): el Acueducto de
     * Segovia sale en más de 80, una ermita de pueblo en 1 o 2. De 50 en 50 (bloqueante, en IO).
     */
    fun loadFame(qids: Collection<String>) {
        val todo = synchronized(this) { qids.filter { it.matches(Regex("Q\\d+")) && it !in fame }.distinct() }
        todo.chunked(50).forEach { chunk ->
            val json = runCatching {
                get("https://www.wikidata.org/w/api.php?action=wbgetentities&props=sitelinks&format=json&ids=" + URLEncoder.encode(chunk.joinToString("|"), "UTF-8"))
            }.getOrNull() ?: return@forEach
            val counts = runCatching { parseFame(json) }.getOrNull() ?: return@forEach
            synchronized(this) { chunk.forEach { fame[it] = counts[it] ?: 0 } }
        }
    }

    /** Wikidata → nº de sitelinks que son Wikipedias («…wiki», sin commons ni wikivoyage…). */
    fun parseFame(json: String): Map<String, Int> {
        val ents = JSONObject(json).optJSONObject("entities") ?: return emptyMap()
        val out = HashMap<String, Int>()
        ents.keys().forEach { id ->
            val links = ents.optJSONObject(id)?.optJSONObject("sitelinks")
            out[id] = links?.keys()?.asSequence()?.count { it.endsWith("wiki") && it != "commonswiki" && it != "specieswiki" && it != "metawiki" && it != "wikidatawiki" } ?: 0
        }
        return out
    }

    /** Miniatura de 640 px de un archivo de Wikimedia Commons («Casa Pepe.jpg»). */
    fun commonsThumb(file: String): String =
        "https://commons.wikimedia.org/wiki/Special:FilePath/" + URLEncoder.encode(file.trim().replace(' ', '_'), "UTF-8").replace("+", "%20") + "?width=640"

    /** Archivo de la imagen principal (P18) de un Wikidata, o el logotipo (P154) si no hay. */
    fun wikidataImage(qid: String): String? {
        val json = get("https://www.wikidata.org/w/api.php?action=wbgetclaims&format=json&entity=" + URLEncoder.encode(qid, "UTF-8")) ?: return null
        val claims = JSONObject(json).optJSONObject("claims") ?: return null
        for (prop in listOf("P18", "P154")) {
            val v = claims.optJSONArray(prop)?.optJSONObject(0)?.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.optString("value")
            if (!v.isNullOrBlank()) return v
        }
        return null
    }

    /**
     * 1.0.116: la foto del tema de una charla («Renault Clio», «Roma»): busca el artículo en la Wikipedia en
     * español y devuelve su resumen con la miniatura. null si no hay artículo que case o no tiene foto (bloqueante, en IO).
     */
    fun topic(name: String): WikiSummary? = runCatching {
        val search = get("https://es.wikipedia.org/w/api.php?action=query&list=search&srlimit=3&format=json&srsearch=" + URLEncoder.encode(name, "UTF-8"))
            ?: return@runCatching null
        val hits = JSONObject(search).optJSONObject("query")?.optJSONArray("search") ?: return@runCatching null
        val titles = (0 until hits.length()).mapNotNull { hits.optJSONObject(it)?.optString("title")?.ifBlank { null } }
        val title = titles.firstOrNull { matches(name, it) } ?: return@runCatching null
        summary("es", title)?.takeIf { it.image != null }
    }.getOrNull()

    /** ¿El artículo [title] es del tema [name]? Comparten casi todas las palabras con contenido. */
    fun matches(name: String, title: String): Boolean {
        fun words(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .split(Regex("[^a-z0-9]+")).filter { it.length > 1 && it !in setOf("el", "la", "los", "las", "de", "del", "y") }.toSet()
        val n = words(name)
        val t = words(title)
        if (n.isEmpty() || t.isEmpty()) return false
        return n.count { it in t } * 10 >= n.size * 6
    }

    /** Descarga una imagen (bloqueante, en IO). */
    fun download(url: String): ByteArray? = bytes(url)

    private fun esTitle(qid: String): String? {
        val json = get("https://www.wikidata.org/w/api.php?action=wbgetentities&props=sitelinks&sitefilter=eswiki&format=json&ids=" + URLEncoder.encode(qid, "UTF-8"))
            ?: return null
        return JSONObject(json).optJSONObject("entities")?.optJSONObject(qid)?.optJSONObject("sitelinks")?.optJSONObject("eswiki")?.optString("title")?.ifBlank { null }
    }

    private fun summary(lang: String, title: String): WikiSummary? {
        val path = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20").replace("%2F", "/")
        val json = get("https://$lang.wikipedia.org/api/rest_v1/page/summary/$path") ?: return null
        return parseSummary(json)?.let { (t, text, img) ->
            WikiSummary(t, text, img?.let { url -> runCatching { bytes(url) }.getOrNull() })
        }
    }

    /** (título, texto, url de la miniatura) de la respuesta REST «page/summary». */
    fun parseSummary(json: String): Triple<String, String, String?>? {
        val o = JSONObject(json)
        if (o.optString("type") == "disambiguation") return null
        val extract = o.optString("extract").trim().ifEmpty { return null }
        val img = o.optJSONObject("thumbnail")?.optString("source")?.ifBlank { null }
        return Triple(o.optString("title"), extract, img)
    }

    /**
     * Las primeras frases de [text] sin pasar de [max] letras (para decirlo en voz alta). Siempre
     * acaba en un final de frase: si la primera ya es muy larga se corta en la última coma o punto y
     * coma y se cierra con punto. Antes se cortaba en una palabra cualquiera con «…», y en voz alta
     * sonaba a que el asistente se callaba a media explicación.
     */
    fun firstSentences(text: String, max: Int = 300): String {
        // Quita lo que va entre paréntesis (pronunciación, fechas…), que suena mal leído.
        val clean = text.replace(Regex("\\s*\\([^)]*\\)"), "").replace(Regex("\\s*\\[[^\\]]*\\]"), "")
            .replace(Regex("\\s+"), " ").replace(" ,", ",").trim()
        val sentences = Regex("(?<=[.!?])\\s+(?=[A-ZÁÉÍÓÚÑ¿¡])").split(clean)
        val sb = StringBuilder()
        for (s in sentences) {
            if (sb.isNotEmpty() && sb.length + s.length + 1 > max) break
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(s)
        }
        if (sb.length <= max + 60) return close(sb.toString())
        // Una sola frase larguísima: hasta la última pausa natural antes del límite.
        val head = sb.substring(0, max + 60)
        val cut = maxOf(head.lastIndexOf(", "), head.lastIndexOf("; "), head.lastIndexOf(": "))
        val part = if (cut >= max / 3) head.substring(0, cut) else head.substringBeforeLast(' ')
        return close(part.trimEnd(',', ';', ':', ' ', '-', '—'))
    }

    private fun close(s: String) = if (s.isEmpty() || s.last() in ".!?…") s else "$s."

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000; c.readTimeout = 10_000
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept", "application/json")
        return try {
            if (c.responseCode !in 200..299) null else c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun bytes(url: String): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000; c.readTimeout = 10_000
        c.setRequestProperty("User-Agent", UA)
        return try {
            if (c.responseCode !in 200..299) null else c.inputStream.use { it.readBytes() }.takeIf { it.size < 2_000_000 }
        } finally {
            c.disconnect()
        }
    }
}
