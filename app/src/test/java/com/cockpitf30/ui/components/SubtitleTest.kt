package com.cockpitf30.ui.components

import com.cockpitf30.assistant.AssistantState
import com.cockpitf30.nav.FoodLodging
import com.cockpitf30.nav.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleTest {
    @Test fun elSubtituloAvanzaConLaVoz() {
        val s = AssistantState(readFrom = 100, readTo = 200, readAt = 1_000, readMs = 5_000)
        assertEquals(100f, spokenChar(s, 0), 0.01f) // aún suena el trozo anterior
        assertEquals(150f, spokenChar(s, 3_500), 0.01f)
        assertEquals(200f, spokenChar(s, 60_000), 0.01f)
        assertEquals(0f, spokenChar(AssistantState(), 5_000), 0.01f)
    }

    @Test fun subePocoAPocoYNoSePasaDelFinal() {
        assertEquals(0f, subtitleScroll(0.5f, 8), 0.01f)
        assertEquals(1.5f, subtitleScroll(2.5f, 8), 0.01f)
        assertEquals(5f, subtitleScroll(7.9f, 8), 0.01f)
        assertEquals(0f, subtitleScroll(1.9f, 2), 0.01f) // cabe entero: quieto
    }

    @Test fun sinRestaurantesRepetidos() {
        data class P(val name: String, val at: GeoPoint)
        val list = listOf(
            P("VIPS", GeoPoint(40.4300, -3.6900)), P("Restaurante VIPS", GeoPoint(40.4301, -3.6901)),
            P("Casa Lucio", GeoPoint(40.4310, -3.6910)), P("VIPS", GeoPoint(40.4600, -3.6900)),
        )
        val kept = FoodLodging.nearDistinct(list, { it.name }, { it.at })
        // El mismo VIPS (punto y edificio) una vez; la otra sucursal, lejos, se queda.
        assertEquals(listOf("VIPS", "Casa Lucio", "VIPS"), kept.map { it.name })
        assertEquals(FoodLodging.sameName("Restaurante Casa Lucio"), FoodLodging.sameName("casa lucio"))
    }
}
