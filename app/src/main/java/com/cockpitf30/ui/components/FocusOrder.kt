package com.cockpitf30.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.cockpitf30.input.NavAction
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Por dónde va el mando del iDrive. Cada [FocusTile] apunta aquí dónde está en la pantalla y de ahí sale el siguiente,
 * en vez de preguntarle a Compose, que sigue el orden del código (1.0.63) y mezcla el menú de la izquierda con la pantalla.
 *
 * - **Girar**: en orden de lectura, primero el menú de arriba abajo y luego la pantalla: por filas si es una cuadrícula y,
 *   si son columnas distintas (las categorías de Ajustes y sus opciones, el teclado y los contactos), una entera y luego otra.
 * - **Arriba / abajo**: un puesto en su columna. En el menú hay tope en Home y en Ajustes: no se sale de él (1.0.139).
 * - **Izquierda / derecha** (mantenido): del menú a la pantalla y al revés, o el vecino de la misma fila.
 */
object FocusOrder {
    class Entry {
        val requester = FocusRequester()
        var rect: Rect = Rect.Zero
        var rootWidth = 0f
        var root: Any? = null
        var focused = false
        var coords: LayoutCoordinates? = null
        /** Es un botón del menú de la izquierda ([LocalKnobMenu]). */
        var menu = false
        /** La ventana de Compose donde está, para saber en qué lista cae. */
        var owner: RootForTest? = null
    }

    enum class Result {
        /** Hecho. */
        MOVED,
        /** Es el tope: no hay que moverse. */
        STOP,
        /** Aquí no se ve nada más en esa dirección: puede ser una lista que aún no ha pintado el resto. */
        EDGE,
        /** Nada de lo apuntado tiene el foco. */
        LOST,
    }

    private val entries = ArrayList<Entry>()

    /** Borde derecho de la barra lateral (px) en su ventana: lo que una fila corra por detrás no se ve. */
    @Volatile var sidebarRight = 0f
    /** La ventana de la barra lateral (un diálogo es otra). */
    var sidebarRoot: Any? = null

    private var lastSide: Entry? = null
    private var lastContent: Entry? = null
    private var lastTurnAt = 0L

    fun add(e: Entry) { entries += e }
    fun remove(e: Entry) { entries -= e; if (lastSide === e) lastSide = null; if (lastContent === e) lastContent = null }

    val current: Entry? get() = entries.firstOrNull { it.focused }
    fun inSidebar(e: Entry) = e.menu

    fun go(e: Entry): Boolean = runCatching { e.requester.requestFocus(); true }.getOrDefault(false)

    /** Mueve el foco desde donde está. [now] en ms, para el tope al girar deprisa. */
    fun move(action: NavAction, now: Long): Result {
        val cur = current ?: return Result.LOST
        val list = entries.filter { it === cur || it.root === cur.root && visible(it) }
        val onSide = cur.menu
        val turning = action == NavAction.NEXT || action == NavAction.PREVIOUS
        val quick = turning && now - lastTurnAt < CROSS_PAUSE_MS
        if (turning) lastTurnAt = now
        val back = if (onSide) lastContent else lastSide
        val lists = scrolls(cur)
        val group = list.associateWith { e -> if (e.menu) null else lists.firstOrNull { e.inside(it.coords) } }
        // Con las flechas solo se va a lo que se ve; de otra lista, lo que tiene corrido fuera no cuenta.
        val near = if (turning) list else list.filter { val g = group[it]; g == null || g === group[cur] || g.view.contains(it.rect.center) }
        val next = target(near, { it.rect }, { it.menu }, cur, action, back?.takeIf { it in near }, { group[it] }, { it.view })
        // Girando deprisa tampoco se cruza al menú por aquí.
        fallback = next?.takeUnless { quick && it.menu != onSide }
        scroller = null
        if (next == null) return if (onSide) Result.STOP else Result.EDGE
        // Las listas solo tienen pintado lo que se ve: girando deprisa, el siguiente podía no estar aún y el mando se salía
        // de la lista (de la tira del Inicio al cuadro). Mientras la lista pueda seguir hacia ahí, no se sale de ella.
        if (!onSide) lists.map { it.takeIf { l -> l.can(action) && cur.inside(l.coords) }?.coords }.lastOrNull { it != null && !next.inside(it) }?.let { scroller = it; return Result.EDGE }
        // Al final del menú hay un tope: girando deprisa se queda en Ajustes; hay que parar un momento para salir de él.
        if (quick && next.menu != onSide) return Result.STOP
        return if (go(next)) Result.MOVED else Result.LOST
    }

    /** Lo apunta [knobStop] cuando algo coge el foco: para volver al mismo sitio al cruzar del menú a la pantalla. */
    internal fun focused(e: Entry) { if (inSidebar(e)) lastSide = e else lastContent = e }

    /** Tras un [Result.EDGE]: a dónde se iría fuera de la lista, y la lista que aún puede seguir. */
    var fallback: Entry? = null
        private set
    private var scroller: LayoutCoordinates? = null

    /** ¿[e] sigue en la lista de la que no había que salir? */
    fun kept(e: Entry): Boolean = scroller?.let { e.inside(it) } ?: true

    private fun Entry.inside(list: LayoutCoordinates) = generateSequence(coords) { it.parentLayoutCoordinates }.any { it === list }

    /** Una lista que se desplaza: [view], lo que se ve de ella. */
    private class Scroll(val coords: LayoutCoordinates, val view: Rect, val v: ScrollAxisRange?, val h: ScrollAxisRange?) {
        /** ¿Aún puede correr hacia ahí? */
        fun can(action: NavAction): Boolean {
            val forward = action == NavAction.NEXT || action == NavAction.DOWN || action == NavAction.RIGHT
            fun ScrollAxisRange.more() = if (forward) value() < maxValue() else value() > 0f
            return action != NavAction.LEFT && action != NavAction.RIGHT && v?.more() == true || action != NavAction.UP && action != NavAction.DOWN && h?.more() == true
        }
    }

    /** Las listas de la ventana de [e], de fuera a dentro. */
    private fun scrolls(e: Entry): List<Scroll> = runCatching {
        val out = ArrayList<Scroll>()
        fun walk(n: SemanticsNode) {
            val v = n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
            val h = n.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
            if (v != null || h != null) out += Scroll(n.layoutInfo.coordinates, n.boundsInRoot, v, h)
            n.children.forEach(::walk)
        }
        e.owner?.semanticsOwner?.unmergedRootSemanticsNode?.let(::walk)
        out
    }.getOrDefault(emptyList())

    /** ¿Ir de [from] a [to] girando hacia [dir] es volver atrás? (Lo enfocado se agranda un poco: un par de píxeles no cuentan.) */
    internal fun wraps(from: Rect, to: Rect, dir: Int): Boolean {
        val down = (to.center.y - from.center.y) * dir
        val row = min(from.height, to.height) * 0.5f
        return if (abs(down) > row) down < 0f else (to.center.x - from.center.x) * dir < 0f
    }

    private fun visible(e: Entry) = e.rect.width > 0f && e.rect.height > 0f && e.rect.left < e.rootWidth &&
        // Lo que una fila ha corrido por detrás del menú no se ve.
        e.rect.right > (if (!e.menu && e.root === sidebarRoot) sidebarRight else 0f)

    /**
     * Lógica pura (tests): barra lateral primero y luego la pantalla en orden de lectura. [group]: la lista donde está cada
     * cosa (null si ninguna), que se recorre entera; [view]: lo que se ve de esa lista.
     */
    internal fun <T, G : Any> order(items: List<T>, rect: (T) -> Rect, menu: (T) -> Boolean, group: (T) -> G?, view: (G) -> Rect): List<T> {
        val (side, content) = items.partition(menu)
        val (loose, listed) = content.partition { group(it) == null }
        val blocks = loose.map { rect(it) to listOf(it) } + listed.groupBy { group(it)!! }.map { (g, l) -> view(g) to rows(l, rect) }
        return side.sortedBy { rect(it).top } + read(blocks) { it.first }.flatMap { it.second }
    }

    /** Parte la pantalla por su hueco más claro: en columnas si a cada lado van filas distintas; si no, de arriba abajo. */
    private fun <B> read(bs: List<B>, rect: (B) -> Rect): List<B> {
        if (bs.size < 2) return bs
        val h = cut(bs, { rect(it).top }, { rect(it).bottom })
        val v = cut(bs, { rect(it).left }, { rect(it).right })
        val columns = v != null && (h == null || v.gap >= h.gap * 1.5f && !sameRows(v.before, v.after, rect))
        val c = (if (columns) v else h) ?: return rows(bs, rect)
        return read(c.before, rect) + read(c.after, rect)
    }

    private class Cut<B>(val gap: Float, val before: List<B>, val after: List<B>)

    /** El hueco más ancho que deja todo a un lado o al otro; null si no hay ninguno. */
    private fun <B> cut(bs: List<B>, from: (B) -> Float, to: (B) -> Float): Cut<B>? {
        val sorted = bs.sortedBy(from)
        var end = to(sorted[0])
        var best: Cut<B>? = null
        for (i in 1 until sorted.size) {
            val gap = from(sorted[i]) - end
            if (gap >= 0f && gap > (best?.gap ?: -1f)) best = Cut(gap, sorted.subList(0, i), sorted.subList(i, sorted.size))
            end = max(end, to(sorted[i]))
        }
        return best
    }

    /** ¿Las filas de un lado siguen en el otro? Entonces es una cuadrícula, no dos columnas. */
    private fun <B> sameRows(a: List<B>, b: List<B>, rect: (B) -> Rect): Boolean {
        fun mid(l: List<B>) = l.map { rect(it).center.y to rect(it).height }
        // De tamaño parecido y más o menos a la altura, o centrados de verdad (un botón pequeño junto a su tarjeta).
        fun level(c: Float, ht: Float, d: Float, hu: Float): Boolean {
            val low = min(ht, hu)
            return abs(c - d) < low * (if (low > max(ht, hu) * 0.6f) 0.35f else 0.1f)
        }
        fun covered(x: List<Pair<Float, Float>>, y: List<Pair<Float, Float>>) = x.all { (c, ht) -> y.any { (d, hu) -> level(c, ht, d, hu) } }
        return covered(mid(a), mid(b)) || covered(mid(b), mid(a))
    }

    /** Filas de arriba abajo y cada fila de izquierda a derecha. */
    private fun <T> rows(content: List<T>, rect: (T) -> Rect): List<T> {
        val out = ArrayList<T>(content.size)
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

    /** Lógica pura (tests): a dónde se va desde [cur]; null si ahí no hay nada. [back]: dónde se estaba al otro lado. */
    internal fun <T, G : Any> target(items: List<T>, rect: (T) -> Rect, menu: (T) -> Boolean, cur: T, action: NavAction, back: T? = null, group: (T) -> G?, view: (G) -> Rect): T? {
        val r = rect(cur)
        val onSide = menu(cur)
        val here = items.filter { it != cur && menu(it) == onSide }
        return when (action) {
            NavAction.NEXT, NavAction.PREVIOUS -> {
                val all = order(items, rect, menu, group, view)
                all.getOrNull(all.indexOf(cur) + if (action == NavAction.NEXT) 1 else -1)
            }
            NavAction.UP, NavAction.DOWN -> {
                val sign = if (action == NavAction.DOWN) 1f else -1f
                here.filter { (rect(it).center.y - r.center.y) * sign > r.height * 0.3f && shareV(rect(it), r) < 0.5f && (gapH(rect(it), r) == 0f || gapV(rect(it), r) > 0f) }
                    .minByOrNull { val o = rect(it); gapV(o, r) + 2f * gapH(o, r) + 0.01f * abs(o.center.x - r.center.x) }
            }
            NavAction.LEFT, NavAction.RIGHT -> {
                val right = action == NavAction.RIGHT
                if (onSide) {
                    if (!right) null
                    else back ?: order(items, rect, menu, group, view).firstOrNull { !menu(it) }
                } else {
                    val sign = if (right) 1f else -1f
                    here.filter { (rect(it).center.x - r.center.x) * sign > 0f && shareV(rect(it), r) >= 0.4f }
                        .minByOrNull { gapH(rect(it), r) + 0.01f * abs(rect(it).center.y - r.center.y) }
                        ?: if (right) null else back ?: items.filter(menu).minByOrNull { abs(rect(it).center.y - r.center.y) }
                }
            }
            NavAction.LONG_PRESS -> null
        }
    }

    /** Cuánto comparten en vertical (1 = el más bajo de los dos cae entero a la altura del otro). */
    private fun shareV(a: Rect, b: Rect) = (min(a.bottom, b.bottom) - max(a.top, b.top)) / min(a.height, b.height).coerceAtLeast(1f)
    private fun gapV(a: Rect, b: Rect) = max(0f, max(a.top - b.bottom, b.top - a.bottom))
    private fun gapH(a: Rect, b: Rect) = max(0f, max(a.left - b.right, b.left - a.right))

    /** Girando más rápido que esto no se cruza del menú a la pantalla ni al revés. */
    const val CROSS_PAUSE_MS = 350L
}

/** true dentro del menú de la izquierda: así se sabe qué botones son suyos, sin deducirlo de dónde caen. */
val LocalKnobMenu = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Apunta la pieza en [FocusOrder] para que el mando la encuentre. Va antes de lo que la hace enfocable. */
internal fun Modifier.knobStop(e: FocusOrder.Entry): Modifier = this
    .onGloballyPositioned { c ->
        val root = c.findRootCoordinates()
        // Desde el centro: lo enfocado se agranda un poco y su esquina se movía.
        val m = c.localToRoot(Offset(c.size.width / 2f, c.size.height / 2f))
        e.rect = Rect(m.x - c.size.width / 2f, m.y - c.size.height / 2f, m.x + c.size.width / 2f, m.y + c.size.height / 2f)
        e.rootWidth = root.size.width.toFloat()
        e.coords = c
        e.root = root
    }
    .focusRequester(e.requester)
    .onFocusChanged { e.focused = it.isFocused; if (it.isFocused) FocusOrder.focused(e) }
