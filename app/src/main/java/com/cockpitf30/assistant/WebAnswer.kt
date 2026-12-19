package com.cockpitf30.assistant

import com.cockpitf30.nav.Wiki
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * «Pregunta a Google…» sin abrir nada en pantalla: busca la respuesta y la resume en dos o tres
 * frases para leerlas en voz alta (TL;DR).
 *
 * - Con clave de Gemini (Ajustes › Asistente › Preguntas a Google; si no hay, se prueba la de la voz
 *   en la nube): Gemini con búsqueda de Google, para lo actual (horarios, resultados, noticias…).
 *   Si la búsqueda no está en la cuota gratuita, se repite sin ella.
 * - Sin clave o si falla: el resumen de Wikipedia en español (gratis, sin clave).
 */
object WebAnswer {
    data class Answer(val text: String, val source: String)

    const val DEFAULT_MODEL = "gemini-2.5-flash"
    private const val FALLBACK_MODEL = "gemini-flash-latest"
    /** Si el modelo elegido está saturado (503) o sin cuota (429), se prueban estos, más ligeros y con más capacidad libre. */
    private val SPARE_MODELS = listOf(FALLBACK_MODEL, "gemini-flash-lite-latest", "gemini-2.5-flash-lite")
    /**
     * Orden de modelos a probar. Google retira modelos cada pocos meses (404 «no longer available»),
     * así que se pregunta a la API cuáles hay para esta clave y se usan los Flash estables más nuevos.
     * Si el usuario ha elegido un modelo concreto en Ajustes, va el primero.
     */
    private fun models(model: String, key: String): List<String> {
        val found = available(key)
        // El último que contestó va delante: así no se repiten cada vez los intentos que fallan.
        val first = if (model == DEFAULT_MODEL) listOfNotNull(lastModel, suggested) + found + model
            else listOf(model) + listOfNotNull(lastModel, suggested) + found
        return slowLast((first + SPARE_MODELS).distinct().filter { it !in gone }).take(6)
    }

    /**
     * 1.0.107: modelos que se han quedado colgados, y hasta cuándo se dejan para el final. Antes, si el
     * primero no contestaba, se volvía a esperar por él en cada pregunta.
     */
    private val slowUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()
    internal fun markSlow(m: String, now: Long = System.currentTimeMillis()) { slowUntil[m] = now + SLOW_MS }
    internal fun slowLast(names: List<String>, now: Long = System.currentTimeMillis()): List<String> =
        names.sortedBy { if ((slowUntil[it] ?: 0L) > now) 1 else 0 }

    /** Los ligeros (Flash-Lite), que contestan antes: para no quedarse esperando a uno que no llega. */
    private fun liteModels(): List<String> =
        slowLast((listed + SPARE_MODELS).distinct().filter { "lite" in it && it !in gone }).take(3)

    /**
     * Pide a [first] y, si en [hedgeMs] no ha contestado (o ha fallado), también a [second]: vale el primero
     * que llegue. null si ninguno contesta en [totalMs].
     */
    internal fun <T : Any> race(hedgeMs: Long, totalMs: Long, first: () -> T?, second: () -> T?): T? {
        val results = java.util.concurrent.LinkedBlockingQueue<java.util.Optional<T>>()
        val until = System.nanoTime() + totalMs * 1_000_000
        fun left() = (until - System.nanoTime()) / 1_000_000
        fun launch(f: () -> T?) = Thread({ results.put(java.util.Optional.ofNullable(runCatching(f).getOrNull())) }, "gemini").apply { isDaemon = true }.start()
        fun await(ms: Long) = results.poll(ms.coerceAtLeast(0), java.util.concurrent.TimeUnit.MILLISECONDS)
        launch(first)
        val a = await(minOf(hedgeMs, totalMs))
        if (a != null && a.isPresent) return a.get()
        launch(second)
        repeat(if (a == null) 2 else 1) {
            val r = await(left()) ?: return null
            if (r.isPresent) return r.get()
        }
        return null
    }

    /** Modelo que Google sugiere en un 404 («Please update your code to use models/gemini-…»). */
    @Volatile private var suggested: String? = null
    private fun learnFrom(error: String?): String? {
        if (error == null) return null
        return Regex("use models/([a-z0-9.\\-]+[a-z0-9])").find(error)?.groupValues?.get(1)?.also { suggested = it }
    }

    /** Modelos que han dado 404 (retirados o cerrados a claves nuevas): no se vuelven a probar. */
    private val gone = java.util.Collections.synchronizedSet(HashSet<String>())

    @Volatile private var listKey: String? = null
    @Volatile private var listAt = 0L
    @Volatile private var listed: List<String> = emptyList()

    /** Modelos Flash de texto que admite generateContent con esta clave, más nuevos primero (6 h en caché). */
    fun available(key: String): List<String> {
        val now = System.currentTimeMillis()
        if (key == listKey && now - listAt < 6 * 3600_000L) return listed
        val body = runCatching { get(ENDPOINT.removeSuffix("/") + "?pageSize=1000&key=" + URLEncoder.encode(key, "UTF-8")) }.getOrNull()
        val names = body?.let { runCatching { flashModels(JSONObject(it)) }.getOrNull() }
        listKey = key; listAt = if (names == null) now - 5 * 3600_000L else now   // si falla, reintenta en 1 h
        listed = names ?: emptyList()
        return listed
    }

    /** De la respuesta de models.list: «gemini-N(.M)-flash(-lite)», estables, mayor versión primero y Lite detrás. */
    fun flashModels(json: JSONObject): List<String> {
        val arr = json.optJSONArray("models") ?: return emptyList()
        // También las «preview»: los modelos nuevos salen así y los estables viejos se cierran a claves nuevas.
        val re = Regex("^gemini-(\\d+(?:\\.\\d+)?)-flash(-lite)?(?:-(?:latest|\\d{3}|preview(?:-[0-9a-z-]+)?))?$")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").removePrefix("models/")
            val methods = o.optJSONArray("supportedGenerationMethods")
            if (methods != null && (0 until methods.length()).none { methods.optString(it) == "generateContent" }) return@mapNotNull null
            val m = re.find(name) ?: return@mapNotNull null
            if (Regex("tts|image|live|audio|thinking|exp").containsMatchIn(name)) return@mapNotNull null
            Triple(name, m.groupValues[1].toDouble(), m.groupValues[2].isNotEmpty())
        }.sortedWith(compareBy<Triple<String, Double, Boolean>> { it.third }.thenByDescending { it.second }
            .thenBy { "preview" in it.first }.thenBy { it.first.length })
            .map { it.first }.distinct()
    }
    /**
     * Cómo pedirle que piense poco (contestar rápido). 1.0.100: los Gemini 3.x no admiten `thinkingBudget: 0`
     * (dan 400) y antes se repetía SIN límite: pensando a fondo y con búsqueda pasaba de los 12 s y acababa en
     * «HTTP 0: timeout». Ahora a los 3.x (y los «latest», que pueden serlo) se les pide `thinkingLevel`
     * mínimo o bajo; a los 2.x, presupuesto 0. Lo que un modelo rechaza se apunta y no se vuelve a probar.
     */
    internal enum class Think { MINIMAL, LOW, BUDGET0, DEFAULT }
    private val refused = java.util.concurrent.ConcurrentHashMap<String, MutableSet<Think>>()
    internal fun thinkModes(m: String): List<Think> {
        val major = Regex("^gemini-(\\d+)").find(m)?.groupValues?.get(1)?.toIntOrNull()
        val base = if (major == null || major >= 3) listOf(Think.MINIMAL, Think.LOW, Think.BUDGET0, Think.DEFAULT)
            else listOf(Think.BUDGET0, Think.DEFAULT)
        val no = refused[m].orEmpty()
        return base.filter { it !in no }.ifEmpty { listOf(Think.DEFAULT) }
    }
    private fun refuse(m: String, t: Think) { if (t != Think.DEFAULT) refused.getOrPut(m) { java.util.Collections.synchronizedSet(HashSet()) }.add(t) }
    /** Modelos cuyo cupo de búsqueda de Google se agotó: una hora sin búsqueda, directos. */
    private val noGroundingUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private fun groundings(m: String) = if ((noGroundingUntil[m] ?: 0L) > System.currentTimeMillis()) listOf(false) else listOf(true, false)
    /** Tope de espera de una pregunta: pasado, se deja Gemini y se prueba lo siguiente. */
    private const val GEMINI_DEADLINE_MS = 12_000L
    /** De enciclopedia no hay que buscar: si en esto no ha llegado, ya no merece la pena esperar. */
    private const val KNOWN_DEADLINE_MS = 9_000L
    private const val HEDGE_MS = 3_000L
    private const val SEARCH_HEDGE_MS = 5_000L
    private const val CHAT_HEDGE_MS = 2_500L
    private const val SLOW_MS = 10 * 60_000L
    private const val CHAT_DEADLINE_MS = 6_000L
    private const val MAX_CALLS = 3
    /** Espera de una llamada: así, si una se cuelga, aún queda tiempo para otra más ligera (sin búsqueda). */
    private const val CALL_READ_MS = 8_000
    /** Código interno de «no ha contestado a tiempo» (HttpURLConnection no tiene código). */
    private const val TIMEOUT = -1


    /** Saturado o caído: no sirve repetir con otras opciones del mismo modelo, se salta al siguiente. */
    private fun busy(code: Int) = code == 404 || code == 429 || code in 500..599
    private const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/"

    /** Último error de Gemini, para Ajustes. */
    @Volatile var lastError: String? = null
        private set

    /** Último modelo de Gemini que ha contestado, para Ajustes. */
    @Volatile var lastModel: String? = null
        private set

    /** Último error de SerpApi, para Ajustes. */
    @Volatile var serpError: String? = null
        private set

    /**
     * Busca y resume. Bloquea: llamar fuera del hilo principal.
     * [serpKey]: clave de SerpApi (resultados reales de Google); [allowSerp] es false si ya se gastó el
     * tope del mes. [onSerpSearch] se llama por cada búsqueda gastada (para contar).
     */
    fun ask(
        query: String, key: String?, model: String = DEFAULT_MODEL,
        serpKey: String? = null, allowSerp: Boolean = true, onSerpSearch: () -> Unit = {}, serpBudgetLeft: Int = 0,
    ): Answer? {
        val q = query.trim().trimEnd('?', '.', ' ').ifEmpty { return null }
        lastError = null; serpError = null
        serpNote = "no hizo falta"
        // Con clave de Gemini, Gemini con búsqueda de Google va primero: una sola llamada (2–4 s), frente a
        // SerpApi + resumen (dos o tres llamadas seguidas). SerpApi queda de reserva y gasta menos cupo.
        if (key != null) {
            askGemini(q, key, model)?.let { lastError = null; return Answer(it, "Gemini") }
        }
        // A Google y a la Wikipedia, solo el tema: con la frase entera («háblame acerca del Everest»), el
        // filtro de resultados exigía también «háblame» y «acerca» y los tiraba todos (fallo de la 1.0.105).
        val topic = searchText(q)
        if (serpKey != null && allowSerp) {
            val facts = runCatching { serp(topic, serpKey, onSerpSearch, serpBudgetLeft > 10 && key == null) }.getOrElse { serpError = it.message; null }
            if (facts != null) { serpNote = "ha contestado"; return Answer(clean(facts), "Google") }
            serpNote = serpError ?: "buscó, pero nada útil"
        } else serpNote = if (serpKey == null) "sin clave" else "tope del mes gastado"
        return wikipedia(topic)?.let { Answer(it, "Wikipedia") }
    }

    /** Qué pasó con SerpApi en la última pregunta (sin clave, tope gastado, nada útil…), para Diagnóstico. */
    @Volatile var serpNote: String = ""
        private set

    /** Lo que se busca: el tema de «háblame de X» / «información sobre X»; las preguntas, enteras. */
    internal fun searchText(q: String): String = VoiceCommands.infoTopic(q) ?: q

    /**
     * ¿Basta con lo que Gemini ya sabe? «Háblame del Everest» es de enciclopedia: sin búsqueda contesta antes
     * y no gasta el cupo de búsquedas. Si suena a actualidad, o es una pregunta concreta, primero con búsqueda.
     */
    internal fun encyclopedic(q: String): Boolean = VoiceCommands.infoTopic(q) != null && !CURRENT.containsMatchIn(VoiceCommands.normalize(q))
    private val CURRENT = Regex("\\b(?:hoy|ayer|ahora|actual|actuales|actualidad|actualmente|ultim[oa]s?|noticias?|reciente|recientes|semana|mes|temporada|partido|resultados?|elecciones|precios?|horarios?|20[2-9]\\d)\\b")

    /**
     * SerpApi (Google de verdad): la Vista creada con IA si viene, si no el cuadro de respuesta, la ficha
     * de conocimiento o los dos primeros resultados. Devuelve el texto a leer (o a resumir).
     */
    private fun serp(q: String, key: String, onSearch: () -> Unit, allowSecond: Boolean): String? {
        val base = "https://serpapi.com/search.json?hl=es&gl=es&google_domain=google.es&api_key=" + URLEncoder.encode(key, "UTF-8")
        val body = getStrict(base + "&engine=google&q=" + URLEncoder.encode(q, "UTF-8"))
        onSearch()
        val o = JSONObject(body)
        o.optString("error").takeIf { it.isNotBlank() }?.let { serpError = it; if (!it.contains("hasn't returned any results", true)) return null }
        serpError = null
        var overview = o.optJSONObject("ai_overview")
        val token = overview?.optString("page_token")?.takeIf { it.isNotBlank() }
        if (overview != null && overview.optJSONArray("text_blocks") == null && token != null && allowSecond) {
            // La vista de IA completa es una segunda búsqueda (el token caduca en ~4 min).
            overview = runCatching {
                val b = getStrict(base + "&engine=google_ai_overview&page_token=" + URLEncoder.encode(token, "UTF-8"))
                onSearch()
                JSONObject(b).optJSONObject("ai_overview")
            }.getOrNull() ?: overview
        }
        overviewText(overview)?.let { return it }
        o.optJSONObject("answer_box")?.let { box -> answerBoxText(box)?.let { return it } }
        o.optJSONObject("knowledge_graph")?.let { kg ->
            val title = kg.optString("title")
            // Solo si la ficha es de lo que se ha preguntado (si no, hablaba de otra cosa).
            kg.optString("description").takeIf { it.isNotBlank() && relevant(q, "$title $it", 0.5) }?.let { return (title.takeIf { t -> t.isNotBlank() }?.let { t -> "$t: " } ?: "") + it }
        }
        val organic = o.optJSONArray("organic_results") ?: return null
        // Resultados normales: solo los fragmentos que de verdad hablan de la pregunta, como mucho dos.
        val snippets = (0 until minOf(4, organic.length())).mapNotNull { i ->
            val r = organic.optJSONObject(i) ?: return@mapNotNull null
            r.optString("snippet").takeIf { it.isNotBlank() && relevant(q, r.optString("title") + " " + it, 0.5) }
        }.take(2)
        return snippets.joinToString(" ").ifBlank { null }
    }

    /** Texto de los bloques de la Vista creada con IA (párrafos y listas). */
    fun overviewText(o: JSONObject?): String? {
        val blocks = o?.optJSONArray("text_blocks") ?: return null
        val sb = StringBuilder()
        for (i in 0 until blocks.length()) {
            val b = blocks.optJSONObject(i) ?: continue
            b.optString("snippet").takeIf { it.isNotBlank() }?.let { sb.append(it.trim()).append(if (it.trim().endsWith('.')) " " else ". ") }
            b.optJSONArray("list")?.let { l ->
                for (k in 0 until l.length()) {
                    val it = l.optJSONObject(k) ?: continue
                    val line = listOf(it.optString("title"), it.optString("snippet")).filter { s -> s.isNotBlank() }.joinToString(": ")
                    if (line.isNotBlank()) sb.append(line.trim()).append(if (line.trim().endsWith('.')) " " else ". ")
                }
            }
            if (sb.length > 900) break
        }
        return sb.toString().trim().ifBlank { null }
    }

    /** Cuadro de respuesta de Google: respuesta directa, el tiempo o el fragmento destacado. */
    fun answerBoxText(b: JSONObject): String? {
        if (b.has("temperature") && b.has("weather")) {
            return listOfNotNull(b.optString("location").ifBlank { null }, b.optString("weather").ifBlank { null },
                "${b.optString("temperature")} grados").joinToString(", ")
        }
        return listOf("answer", "result", "snippet").firstNotNullOfOrNull { k -> b.optString(k).takeIf { it.isNotBlank() } }
            ?: b.optJSONArray("list")?.let { l -> (0 until minOf(4, l.length())).joinToString(", ") { l.optString(it) }.ifBlank { null } }
    }

    /** Resumen hablado de lo que ha dado Google, con Gemini sin búsqueda (lo barato). */
    private fun summarize(q: String, facts: String, key: String, model: String): String? {
        val text = "Con esta información de Google:\n${facts.take(2500)}\n\n" + prompt(q)
        for (m in models(model, key)) {
            if (m in gone) continue
            for (think in thinkModes(m)) {
                val r = runCatching { call(m, key, text, grounded = false, think = think, raw = true) }.getOrNull() ?: continue
                if (r.code == 400) refuse(m, think)
                if (r.text != null) return clean(r.text)
                if (r.code != 400) break
            }
        }
        return null
    }

    private fun getStrict(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000; c.readTimeout = 20_000
        return try {
            val code = c.responseCode
            if (code !in 200..299) {
                val err = runCatching { c.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull()
                val msg = err?.let { runCatching { JSONObject(it).optString("error") }.getOrNull() }?.ifBlank { null }
                serpError = "HTTP $code" + (msg?.let { ": ${it.take(100)}" } ?: "")
                error(serpError!!)
            }
            c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun prompt(q: String) =
        "Eres el copiloto de voz de un coche en España. Contesta a la pregunta del conductor en español de España, " +
            "como mucho tres frases cortas y unas 60 palabras: primero la respuesta directa y luego el dato clave. " +
            "Se va a leer en voz alta: sin listas, sin asteriscos, sin enlaces, sin citar fuentes y con los números como se dicen. " +
            "Si no lo sabes con seguridad, dilo en una frase.\nPregunta: $q"

    /** El modelo de siempre y, si tarda, a la vez uno ligero: el primero que conteste. */
    private fun askGemini(q: String, key: String, model: String): String? {
        val known = encyclopedic(q)
        val total = if (known) KNOWN_DEADLINE_MS else GEMINI_DEADLINE_MS
        val hedge = if (known) HEDGE_MS else SEARCH_HEDGE_MS
        // El ligero, con búsqueda si la pregunta la necesita: sin ella podría contestar con datos viejos.
        return race(hedge, total,
            { gemini(q, key, models(model, key), total, if (known) listOf(false, true) else listOf(true, false)) },
            { gemini(q, key, liteModels(), total - hedge, listOf(!known)) })?.let { (m, text) -> lastModel = m; text }
    }

    /** Modelo y respuesta, o null. [order]: con búsqueda de Google (true) o sin ella, en el orden en que se prueba. */
    private fun gemini(q: String, key: String, names: List<String>, deadlineMs: Long, order: List<Boolean>): Pair<String, String>? {
        val until = System.currentTimeMillis() + deadlineMs
        val queue = ArrayDeque(names); val tried = HashSet<String>(); var quota429 = 0; var spent = 0
        models@ while (queue.isNotEmpty()) {
            val m = queue.removeFirst()
            if (m in gone || !tried.add(m)) continue
            // Primero con búsqueda de Google (actual); si la cuota o el modelo no la deja, sin ella.
            grounding@ for (grounded in order.filter { it in groundings(m) }) {
                for (think in thinkModes(m)) {
                    val left = until - System.currentTimeMillis()
                    if (left < 2_500) return null
                    // Cada llamada gasta cupo: como mucho 3 por pregunta (los 404 y 400 no cuentan, no gastan).
                    if (spent >= MAX_CALLS) return null
                    val r = runCatching { call(m, key, q, grounded, think, readMs = minOf(CALL_READ_MS.toLong(), left).toInt()) }.getOrElse {
                        Result(if (it is java.net.SocketTimeoutException) TIMEOUT else 0, null, if (it is java.net.SocketTimeoutException) "timeout" else it.message)
                    }
                    if (r.code != 404 && r.code != 400) spent++
                    if (r.text != null) return m to clean(r.text)
                    lastError = (if (r.code == TIMEOUT) "sin respuesta a tiempo" else "HTTP ${r.code}") + " ($m${if (grounded) ", con búsqueda" else ""})${r.error?.let { ": ${it.take(220)}" } ?: ""}"
                    // Se ha colgado: con búsqueda, el mismo modelo sin ella (mucho más rápido); sin ella, el siguiente modelo.
                    if (r.code == TIMEOUT) { if (grounded) continue@grounding else { if (left > 4_000) markSlow(m); continue@models } }
                    // 404 «ya no está disponible… usa models/X»: se apunta y se prueba X enseguida.
                    if (r.code == 404) { gone += m; learnFrom(r.error)?.takeIf { it !in tried }?.let { queue.addFirst(it) } }
                    // 429 con búsqueda: suele ser el cupo de «búsqueda de Google», aparte; se prueba el mismo modelo sin ella.
                    if (r.code == 429 && grounded) { noGroundingUntil[m] = System.currentTimeMillis() + 3600_000L; break }
                    // Cada intento gasta cupo por minuto: tras tres 429 se deja Gemini (pasa a SerpApi/Wikipedia).
                    if (r.code == 429 && ++quota429 >= 3) return null
                    if (busy(r.code)) continue@models
                    when (r.code) {
                        400 -> if (think != Think.DEFAULT) { refuse(m, think); continue } else break   // no admite ese modo de pensar
                        401, 403 -> if (!grounded) return null else break  // clave sin permiso: sin búsqueda o nada
                        404 -> break
                        429 -> break
                        else -> if (r.code == 0) return null else break
                    }
                }
            }
        }
        return null
    }

    private class Result(val code: Int, val text: String?, val error: String?)

    /** Último fallo de la charla con Gemini (Diagnóstico). */
    @Volatile var chatError: String? = null

    /**
     * 1.0.105: charla (no búsqueda): [prompt] ya lleva la personalidad y la conversación. Sin búsqueda
     * de Google y pensando lo mínimo, para que conteste en 1–3 s; null si no llega antes de [deadlineMs].
     */
    fun chat(prompt: String, key: String, model: String = DEFAULT_MODEL, deadlineMs: Long = CHAT_DEADLINE_MS): String? =
        race(CHAT_HEDGE_MS, deadlineMs, { chatWith(prompt, key, models(model, key), deadlineMs) }, { chatWith(prompt, key, liteModels(), deadlineMs - CHAT_HEDGE_MS) })
            ?.also { chatError = null }

    private fun chatWith(prompt: String, key: String, names: List<String>, deadlineMs: Long): String? {
        val until = System.currentTimeMillis() + deadlineMs
        var spent = 0
        for (m in names) {
            if (m in gone) continue
            for (think in thinkModes(m)) {
                val left = until - System.currentTimeMillis()
                if (left < 1_200 || spent >= 2) return null
                val r = runCatching { call(m, key, prompt, grounded = false, think = think, raw = true, readMs = left.toInt(), temperature = 0.8) }.getOrElse {
                    Result(if (it is java.net.SocketTimeoutException) TIMEOUT else 0, null, it.message)
                }
                if (r.code != 400 && r.code != 404) spent++
                if (r.text != null) return clean(r.text)
                if (r.code == TIMEOUT && left > 3_000) markSlow(m)
                chatError = (if (r.code == TIMEOUT) "sin respuesta a tiempo" else "HTTP ${r.code}") + " ($m)${r.error?.let { ": ${it.take(160)}" } ?: ""}"
                if (r.code == 400 && think != Think.DEFAULT) { refuse(m, think); continue }
                if (r.code == 404) gone += m
                break
            }
        }
        return null
    }

    private fun call(model: String, key: String, q: String, grounded: Boolean, think: Think, raw: Boolean = false, readMs: Int = CALL_READ_MS, temperature: Double = 0.3): Result {
        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", if (raw) q else prompt(q))))))
            if (grounded) put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            put("generationConfig", JSONObject().apply {
                put("temperature", temperature)
                // 1.0.105: 400 se quedaba corto con algunos modelos (el «pensar» también gasta) y la respuesta llegaba vacía.
                put("maxOutputTokens", 1024)
                when (think) {
                    Think.MINIMAL -> put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal"))
                    Think.LOW -> put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))
                    Think.BUDGET0 -> put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                    Think.DEFAULT -> Unit
                }
            })
        }
        val c = URL("$ENDPOINT$model:generateContent").openConnection() as HttpURLConnection
        c.connectTimeout = 5_000; c.readTimeout = readMs
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        c.setRequestProperty("x-goog-api-key", key)
        return try {
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) {
                val err = runCatching { c.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull()
                val msg = err?.let { runCatching { JSONObject(it).optJSONObject("error")?.optString("message") }.getOrNull() }
                return Result(code, null, msg)
            }
            Result(code, parse(c.inputStream.bufferedReader().use { it.readText() }), null)
        } finally { c.disconnect() }
    }


    /** Texto de la primera respuesta de generateContent. */
    fun parse(json: String): String? {
        val parts = JSONObject(json).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return null
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val p = parts.optJSONObject(i) ?: continue
            if (p.optBoolean("thought")) continue
            sb.append(p.optString("text"))
        }
        return sb.toString().trim().ifEmpty { null }
    }

    /** Para leer en voz alta: sin markdown, citas ni enlaces, y como mucho ~400 letras. */
    fun clean(text: String): String {
        val t = text
            .replace(Regex("""\[(\d+(,\s*\d+)*)]"""), "")
            .replace(Regex("""https?://\S+"""), "")
            .replace(Regex("""[*_#`>]+"""), "")
            .replace(Regex("""^\s*[-•]\s*""", RegexOption.MULTILINE), "")
            .replace(Regex("""\s+"""), " ")
            .replace(Regex("""\s+([.,;:!?])"""), "$1")
            .trim()
        return Wiki.firstSentences(t, 420)
    }

    /** Sin clave: el artículo de Wikipedia que mejor case con la pregunta, en dos frases. */
    private fun wikipedia(q: String): String? {
        val topic = topicOf(q)
        val search = get("https://es.wikipedia.org/w/api.php?action=query&list=search&srlimit=1&format=json&srsearch=" + URLEncoder.encode(topic, "UTF-8"))
            ?: return null
        val title = JSONObject(search).optJSONObject("query")?.optJSONArray("search")?.optJSONObject(0)?.optString("title")?.ifBlank { null } ?: return null
        val path = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")
        val json = get("https://es.wikipedia.org/api/rest_v1/page/summary/$path") ?: return null
        val (t, extract, _) = Wiki.parseSummary(json) ?: return null
        // Wikipedia devuelve siempre algo: solo vale si el artículo es del tema preguntado.
        if (!relevant(topic, t, 0.6) && !relevant(q, "$t ${extract.take(200)}", 0.7)) return null
        return Wiki.firstSentences(extract, 280)
    }

    private val STOP = setOf("el", "la", "los", "las", "un", "una", "unos", "unas", "de", "del", "al", "a", "en", "y", "o", "que", "como",
        "cual", "cuales", "quien", "donde", "cuando", "cuanto", "cuantos", "cuanta", "cuantas", "es", "son", "fue", "hay", "se", "por",
        "para", "con", "sin", "su", "sus", "lo", "le", "me", "mi", "tu", "dime", "sabes", "busca", "buscame", "google", "pregunta", "si", "no", "mas")

    /** Palabras con contenido (sin tildes ni vacías). */
    fun keywords(text: String): Set<String> = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").split(Regex("[^a-z0-9]+")).filter { it.length > 2 && it !in STOP }.toSet()

    /** ¿Habla [text] de la pregunta [q]? Al menos [share] de sus palabras clave aparecen (por raíz de 5 letras). */
    fun relevant(q: String, text: String, share: Double): Boolean {
        val k = keywords(q)
        if (k.isEmpty()) return true
        val t = keywords(text).map { it.take(5) }.toSet()
        val hits = k.count { it.take(5) in t }
        return hits >= kotlin.math.ceil(k.size * share).coerceAtLeast(1.0)
    }

    /** Quita el «qué es», «quién fue», «dime»… para buscar solo el tema. */
    fun topicOf(q: String): String {
        var t = q.lowercase().trim()
        t = t.replace(Regex("""^(háblame|hablame|cuéntame|cuentame|dime|dame|información|informacion)( un poco| algo| más| mas)?( información| informacion)?\s+(de la historia de|acerca del|acerca de|sobre|del|de)\s+"""), "")
        val lead = Regex("""^(dime|sabes|me puedes decir|puedes decirme|busca|buscame|búscame|cuentame|cuéntame|explicame|explícame)\s+""")
        t = t.replace(lead, "")
        t = t.replace(Regex("""^(que|qué|quien|quién|quienes|quiénes|cual|cuál|cuales|cuáles|como|cómo|donde|dónde|cuando|cuándo|cuanto|cuánto|cuantos|cuántos)\s+(es|son|era|eran|fue|fueron|esta|está|están|estan|se|hay|mide|tiene|vive|nació|nacio|murió|murio)?\s*"""), "")
        t = t.replace(Regex("""^(el|la|los|las|un|una)\s+"""), "")
        return t.trim().ifEmpty { q }
    }

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000; c.readTimeout = 12_000
        c.setRequestProperty("User-Agent", "Athoox/1.0 (car head unit)")
        return try {
            if (c.responseCode !in 200..299) null else c.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Exception) { null } finally { c.disconnect() }
    }
}
