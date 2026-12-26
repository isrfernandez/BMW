package com.cockpitf30.overlay

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.cockpitf30.testing.withComponentActivity
import com.cockpitf30.ui.theme.CockpitOverlayTheme
import com.cockpitf30.vehicle.VehicleRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** En la radio, al pasar de 99 a 110 km/h la barra se comía el micrófono y el botón de volver. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h720dp-land-mdpi")
class MiniCockpitWidthTest {
    private val rule = createComposeRule()
    @get:Rule val chain = withComponentActivity(rule)

    @Test fun mismoAnchoConDosOTresCifrasYSinRecortarse() {
        var size = IntSize.Zero
        rule.mainClock.autoAdvance = false
        rule.setContent {
            // Una ventana demasiado estrecha, como la que daba Android: la barra pide su ancho de verdad.
            CockpitOverlayTheme { Box(Modifier.width(200.dp)) { MiniCockpitBar(onSize = { size = it }) } }
        }
        val widths = listOf(8, 99, 110, 210).map { v ->
            VehicleRepository.updateState { it.copy(speedKmh = v, rangeKm = 640) }
            rule.mainClock.advanceTimeBy(200)
            rule.runOnIdle { size.width }
        }
        assertEquals(widths.toString(), 1, widths.distinct().size)
        assertTrue("más ancha que el hueco: $widths", widths[0] > 200)
        VehicleRepository.updateState { it.copy(speedKmh = null, rangeKm = null) }
    }
}
