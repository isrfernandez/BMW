package com.cockpitf30.ui.components

import com.cockpitf30.nav.FoodLodging
import com.cockpitf30.nav.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleTest {
    @Test fun laBurbujaSigueALaVozSinCortarse() {
        assertEquals("Hola.", subtitle("Hola.", 3))
        val long = "El Museo del Prado es uno de los museos de pintura más importantes del mundo. Abrió en 1819 y guarda obras maestras de Velázquez, Goya y El Greco. ¿Te cuento más?"
        assertEquals(long, subtitle(long, 0))
        val from = long.indexOf("Abrió")
        assertEquals("… Abrió en 1819 y guarda obras maestras de Velázquez, Goya y El Greco. ¿Te cuento más?", subtitle(long, from))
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
