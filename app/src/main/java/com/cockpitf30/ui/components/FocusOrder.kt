package com.cockpitf30.ui.components

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect

/**
 * Orden de lectura para la ruleta del iDrive (1.0.63). Antes el giro usaba el «siguiente» de Compose,
 * que sigue el orden en que se escribieron las piezas en el código y no el de la pantalla: saltaba de
 * un sitio a otro. Ahora cada [FocusTile] apunta aquí dónde está, y girar va siempre igual: primero la
 * barra lateral de arriba abajo y luego el contenido por filas, de izquierda a derecha.
 */
object FocusOrder {
    class Entry {
        val requester = FocusRequester()
        var rect: Rect = Rect.Zero
        var rootWidth = 0f
        var root: Any? = null
        var focused = false
    }

    private val entries = ArrayList<Entry>()

    /** Borde derecho de la barra lateral (px); lo que quede a su izquierda va antes que el contenido. */
    @Volatile var sidebarRight = 0f

    fun add(e: Entry) { entries += e }
    fun remove(e: Entry) { entries -= e }

    /** Gira [dir] (+1 / −1) desde el elemento con el foco. false si no se puede (se usa lo de antes). */
    fun step(dir: Int): Boolean {
        val cur = entries.firstOrNull { it.focused } ?: return false
        val list = ordered(entries.filter { it.root === cur.root && visible(it) || it === cur })
        val i = list.indexOf(cur)
        if (i < 0) return false
        val next = list.getOrNull(i + dir) ?: return false
        return runCatching { next.requester.requestFocus(); true }.getOrDefault(false)
    }

    private fun visible(e: Entry) = e.rect.width > 0f && e.rect.height > 0f && e.rect.right > 0f && e.rect.left < e.rootWidth

    /** Lógica pura (tests): barra lateral primero, luego filas de arriba abajo y cada fila de izquierda a derecha. */
    internal fun <T> order(items: List<T>, rect: (T) -> Rect, sidebar: Float): List<T> {
        val (side, content) = items.partition { sidebar > 0f && rect(it).center.x < sidebar }
        val out = ArrayList<T>(items.size)
        out += side.sortedBy { rect(it).top }
        val byTop = content.sortedWith(compareBy({ rect(it).top }, { rect(it).left }))
        var row = ArrayList<T>()
        var rowTop = 0f
        var rowTol = 0f
        for (it in byTop) {
            val r = rect(it)
            if (row.isNotEmpty() && r.top > rowTop + rowTol) {
                out += row.sortedBy { x -> rect(x).left }; row = ArrayList()
            }
            if (row.isEmpty()) { rowTop = r.top; rowTol = r.height * 0.5f }
            row += it
        }
        out += row.sortedBy { x -> rect(x).left }
        return out
    }

    private fun ordered(list: List<Entry>) = order(list, { it.rect }, sidebarRight)
}
