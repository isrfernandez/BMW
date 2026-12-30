package com.cockpitf30.ui

import androidx.compose.ui.geometry.Rect
import com.cockpitf30.input.NavAction
import com.cockpitf30.ui.components.FocusOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class FocusOrderTest {
    @Test
    fun sidebarFirstThenRowsLeftToRight() {
        val items = mapOf(
            "card2" to Rect(600f, 400f, 900f, 600f), "side2" to Rect(10f, 120f, 130f, 220f),
            "card1" to Rect(200f, 405f, 500f, 600f), "top" to Rect(300f, 20f, 600f, 80f),
            "side1" to Rect(10f, 10f, 130f, 110f), "card3" to Rect(200f, 620f, 500f, 700f),
        )
        val out = FocusOrder.order(items.keys.toList(), { items.getValue(it) }, { it.startsWith("side") }, { null as String? }, { Rect.Zero })
        assertEquals(listOf("side1", "side2", "top", "card1", "card2", "card3"), out)
    }

    /** El menú de seis botones y una pantalla con una fila de tres y otra de dos. */
    private val menu = listOf("Home", "Nav", "Rend", "Musica", "Apps", "Ajustes").mapIndexed { i, n -> n to Rect(10f, 20f + i * 110f, 120f, 120f + i * 110f) }.toMap()
    private val page = mapOf(
        "a1" to Rect(200f, 40f, 500f, 200f), "a2" to Rect(520f, 40f, 820f, 200f), "a3" to Rect(840f, 40f, 1140f, 200f),
        "b1" to Rect(200f, 240f, 660f, 400f), "b2" to Rect(680f, 240f, 1140f, 400f),
    )
    private val all = menu + page
    private fun to(from: String, a: NavAction, back: String? = null) = FocusOrder.target(all.keys.toList(), { all.getValue(it) }, { it in menu }, from, a, back, { null as String? }, { Rect.Zero })

    @Test
    fun `girar baja por el menu hasta Ajustes y luego entra en la pantalla`() {
        val path = generateSequence("Home") { to(it, NavAction.NEXT) }.toList()
        assertEquals(listOf("Home", "Nav", "Rend", "Musica", "Apps", "Ajustes", "a1", "a2", "a3", "b1", "b2"), path)
        assertEquals(path.reversed(), generateSequence("b2") { to(it, NavAction.PREVIOUS) }.toList())
    }

    @Test
    fun `arriba y abajo no se salen del menu`() {
        assertEquals(menu.keys.toList(), generateSequence("Home") { to(it, NavAction.DOWN) }.toList())
        assertEquals(menu.keys.toList().reversed(), generateSequence("Ajustes") { to(it, NavAction.UP) }.toList())
    }

    @Test
    fun `arriba y abajo en la pantalla van a la fila de al lado, a lo que queda debajo`() {
        assertEquals("b1", to("a1", NavAction.DOWN))
        assertEquals("b2", to("a3", NavAction.DOWN))
        assertEquals("a1", to("b1", NavAction.UP))
        assertEquals(null, to("b1", NavAction.DOWN))
        assertEquals(null, to("a2", NavAction.UP))
    }

    @Test
    fun `izquierda y derecha cruzan entre el menu y la pantalla volviendo al mismo sitio`() {
        assertEquals("a1", to("a2", NavAction.LEFT))
        assertEquals("Home", to("a1", NavAction.LEFT))
        assertEquals("Apps", to("a1", NavAction.LEFT, back = "Apps"))
        assertEquals("a1", to("Ajustes", NavAction.RIGHT))
        assertEquals("b2", to("Ajustes", NavAction.RIGHT, back = "b2"))
        assertEquals(null, to("a3", NavAction.RIGHT))
        assertEquals(null, to("Home", NavAction.LEFT))
    }

    @Test
    fun `volver a empezar no es seguir, y agrandarse un poco no es otra fila`() {
        val cur = Rect(165.4f, 552.7f, 465.4f, 704.7f)
        val before = Rect(-148f, 554f, 152f, 706f)
        assertEquals(false, FocusOrder.wraps(cur, before, -1))
        assertEquals(true, FocusOrder.wraps(cur, before, 1))
        assertEquals(true, FocusOrder.wraps(page.getValue("b2"), page.getValue("a1"), 1))
        assertEquals(false, FocusOrder.wraps(page.getValue("a3"), page.getValue("b1"), 1))
    }

    private fun read(items: Map<String, Rect>, list: String, view: Rect) =
        FocusOrder.order(items.keys.toList(), { items.getValue(it) }, { false }, { list.takeIf { _ -> it.startsWith(list) } }, { view })

    @Test
    fun `Ajustes - primero todas las categorias y luego las opciones`() {
        val cats = (0..7).associate { "cat$it" to Rect(164f, 75f + it * 78f, 564f, 145f + it * 78f) }
        val opts = mapOf(
            "op1" to Rect(1746f, 180f, 1868f, 226f), "op2" to Rect(1774f, 238f, 1868f, 284f), "op3-" to Rect(1626f, 296f, 1690f, 340f),
            "op3+" to Rect(1800f, 296f, 1866f, 340f), "op4" to Rect(606f, 420f, 1874f, 510f), "op5" to Rect(610f, 1500f, 730f, 1550f),
        )
        assertEquals(cats.keys.toList() + opts.keys, read(opts + cats, "op", Rect(588f, 60f, 1888f, 700f)))
    }

    @Test
    fun `Telefono - el teclado entero, los botones y al final los contactos`() {
        val keys = linkedMapOf("borrar" to Rect(620f, 84f, 724f, 164f))
        for (r in 0..3) for (c in 0..2) keys["t${r * 3 + c + 1}"] = Rect(164f + c * 190f, 176f + r * 110f, 344f + c * 190f, 276f + r * 110f)
        val right = linkedMapOf(
            "llamar" to Rect(764f, 84f, 1888f, 184f), "google" to Rect(764f, 194f, 1318f, 280f), "voz" to Rect(1332f, 194f, 1888f, 280f),
            "actualizar" to Rect(1746f, 294f, 1888f, 346f), "contacto1" to Rect(764f, 358f, 1888f, 452f), "contacto2" to Rect(764f, 464f, 1888f, 558f),
        )
        assertEquals(keys.keys.toList() + right.keys, read(right + keys, "contacto", Rect(764f, 356f, 1888f, 716f)))
    }

    @Test
    fun `una cuadricula con cabecera va por filas aunque sobren huecos`() {
        val grid = linkedMapOf("az" to Rect(1482f, 20f, 1562f, 74f), "pers" to Rect(1580f, 20f, 1770f, 74f))
        for (r in 0..2) for (c in 0..7) if (r < 2 || c < 4) grid["app$r$c"] = Rect(164f + c * 218f, 100f + r * 176f, 366f + c * 218f, 260f + r * 176f)
        assertEquals(grid.keys.toList(), read(grid, "app", Rect(150f, 90f, 1900f, 700f)))
        assertEquals("sin lista", grid.keys.toList(), read(grid, "nada", Rect.Zero))
        val pairs = linkedMapOf("a" to Rect(200f, 100f, 400f, 180f), "b" to Rect(1500f, 100f, 1700f, 180f), "c" to Rect(200f, 190f, 400f, 270f), "d" to Rect(1500f, 190f, 1700f, 270f))
        assertEquals(pairs.keys.toList(), read(pairs, "nada", Rect.Zero))
    }
}
