package com.cockpitf30.nav

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 1.0.137: qué ha pasado con cada aviso en ruta (visto, dicho o no dicho, y por qué), para el informe de Diagnóstico.
 * Se guarda en disco: el informe se saca al aparcar, a veces con la radio ya reiniciada.
 */
object AlertLog {
    private const val MAX = 90
    private val lines = ArrayDeque<String>()
    private var prefs: SharedPreferences? = null
    private val format = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")
    private var last = ""

    @Synchronized fun load(c: Context) {
        if (prefs != null) return
        val p = c.getSharedPreferences("avisos_log", Context.MODE_PRIVATE)
        prefs = p
        val old = p.getString("lineas", null).orEmpty().split('\n').filter { it.isNotBlank() }
        lines.addAll(0, old)
        trim()
    }

    /** Apunta [what]; lo mismo dos veces seguidas se apunta una. Sin coordenadas: el informe se comparte. */
    @Synchronized fun add(what: String) {
        if (what == last) return
        last = what
        lines.addLast("${LocalDateTime.now().format(format)} · ${what.replace('\n', ' ')}")
        trim()
        prefs?.edit()?.putString("lineas", lines.joinToString("\n"))?.apply()
    }

    private fun trim() { while (lines.size > MAX) lines.removeFirst() }

    /** Lo más nuevo, arriba. */
    @Synchronized fun recent(): List<String> = lines.reversed()
}
