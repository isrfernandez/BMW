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
    private const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/"

    /** Último error de Gemini, para Ajustes. */
    @Volatile var lastError: String? = null
        private set

    /** Busca y resume. Bloquea: llamar fuera del hilo principal. */
    fun ask(query: String, key: String?, model: String = DEFAULT_MODEL): Answer? {
        val q = query.trim().trimEnd('?', '.', ' ').ifEmpty { return null }
        if (key != null) {
            gemini(q, key, model)?.let { return Answer(it, "Google") }
        }
        return wikipedia(q)?.let { Answer(it, "Wikipedia") }
    }

    private fun prompt(q: String) =
        "Eres el copiloto de voz de un coche en España. Contesta a la pregunta del conductor en español de España, " +
            "como mucho tres frases cortas y unas 60 palabras: primero la respuesta directa y luego el dato clave. " +
            "Se va a leer en voz alta: sin listas, sin asteriscos, sin enlaces, sin citar fuentes y con los números como se dicen. " +
            "Si no lo sabes con seguridad, dilo en una frase.\nPregunta: $q"

    private fun gemini(q: String, key: String, model: String): String? {
        val models = listOf(model, FALLBACK_MODEL).distinct()
        for (m in models) {
            // Primero con búsqueda de Google (actual); si la cuota o el modelo no la deja, sin ella.
            for (grounded in listOf(true, false)) {
                for (thinkingOff in listOf(true, false)) {
                    val r = runCatching { call(m, key, q, grounded, thinkingOff) }.getOrElse { Result(0, null, it.message) }
                    if (r.text != null) { lastError = null; return clean(r.text) }
                    lastError = "HTTP ${r.code}${r.error?.let { ": ${it.take(120)}" } ?: ""}"
                    when (r.code) {
                        400 -> if (thinkingOff) continue else break   // quizá no admite thinkingBudget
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

    private fun call(model: String, key: String, q: String, grounded: Boolean, thinkingOff: Boolean): Result {
        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt(q))))))
            if (grounded) put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.3)
                put("maxOutputTokens", 400)
                if (thinkingOff) put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            })
        }
        val c = URL("$ENDPOINT$model:generateContent").openConnection() as HttpURLConnection
        c.connectTimeout = 8_000; c.readTimeout = 20_000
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
        val (_, extract, _) = Wiki.parseSummary(json) ?: return null
        return Wiki.firstSentences(extract, 280)
    }

    /** Quita el «qué es», «quién fue», «dime»… para buscar solo el tema. */
    fun topicOf(q: String): String {
        var t = q.lowercase().trim()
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
