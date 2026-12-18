package com.cockpitf30.ui

import androidx.compose.ui.geometry.Rect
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
        val out = FocusOrder.order(items.keys.toList(), { items.getValue(it) }, 140f)
        assertEquals(listOf("side1", "side2", "top", "card1", "card2", "card3"), out)
    }
}
