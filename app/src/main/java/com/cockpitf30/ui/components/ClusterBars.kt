package com.cockpitf30.ui.components

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.DriveMode
import com.cockpitf30.ui.theme.DriveModes
import kotlin.math.sin

// Barras de velocidad y rpm: colores metálicos por modo, marcas de la escala y barra de combustible Lux.

/**
 * Colores de un marcador en metal: [dark]/[mid]/[bright] forman el brillo cilíndrico del relleno,
 * [tip] la punta encendida y [light] la luz que se derrama hacia el centro del cuadro.
 */
internal class MetalLook(val dark: Color, val mid: Color, val bright: Color, val tip: Color, val light: Color)

/** Relleno de velocidad y rpm en cobre rosado metalizado, como en el cuadro del iDrive 8.5. */
private val CopperRose = MetalLook(Color(0xFF4E2418), Color(0xFFC07A5C), Color(0xFFF5C8AE), Color(0xFFFFF0E4), Color(0xFFE59A78))
/** Franja vacía en azul hielo metalizado suave. */
private val IceSteel = MetalLook(Color(0xFF1F3549), Color(0xFF6489AE), Color(0xFFC0D8EE), Color.White, Color(0xFFA9C8E4))
/** Sport: relleno rojo metalizado sobre titanio. */
private val RedMetal = MetalLook(Color(0xFF4A0A06), Color(0xFFC8261A), Color(0xFFFF8070), Color(0xFFFFE8E2), Color(0xFFFF5A46))
private val Titanium = MetalLook(Color(0xFF26292E), Color(0xFF7C838D), Color(0xFFCDD2D9), Color.White, Color(0xFFB8BEC8))
/** Night: ámbar sobre bronce oscuro. */
private val AmberMetal = MetalLook(Color(0xFF4A2A04), Color(0xFFC8841A), Color(0xFFFFD27A), Color(0xFFFFF4DC), Color(0xFFF0A838))
private val Bronze = MetalLook(Color(0xFF2C2212), Color(0xFF7A6446), Color(0xFFC8B28A), Color(0xFFFFF3DA), Color(0xFFB89E76))

internal val SpeedMetal: MetalLook get() = when (DriveModes.current) {
    DriveMode.NORMAL -> CopperRose
    DriveMode.SPORT -> RedMetal
    DriveMode.NIGHT -> AmberMetal
}




/** Tono (0..1, como las rpm) de una altura de la barra de velocidad: acero, cobre hacia 115, rojo desde 135. */
internal fun speedTone(fraction: Float): Float {
    val kmh = speedFromFraction(fraction.coerceIn(0f, 1f)).toFloat()
    return when {
        kmh <= 80f -> kmh / 80f * 0.38f
        kmh <= 115f -> 0.38f + (kmh - 80f) / 35f * 0.24f
        kmh <= 135f -> 0.62f + (kmh - 115f) / 20f * 0.16f
        else -> 0.78f + ((kmh - 135f) / 115f).coerceAtMost(1f) * 0.22f
    }
}

internal val SteelMetal: MetalLook get() = when (DriveModes.current) {
    DriveMode.NORMAL -> IceSteel
    DriveMode.SPORT -> Titanium
    DriveMode.NIGHT -> Bronze
}



/** Geometría en píxeles y trazados fijos del cuadro: se calculan una vez por tamaño, no por fotograma. */
internal class GeoCache {
    private var geo: GeoPx? = null
    fun get(g: Geometry, scope: DrawScope): GeoPx {
        val cur = geo
        if (cur != null && cur.w == scope.size.width && cur.h == scope.size.height && cur.density == scope.density && cur.soft == softness()) return cur
        return g.px(scope).also { geo = it }
    }
}

/** Cuánto más ancha es la franja arriba (y más estrecha abajo) que a media altura. */
internal const val BAND_TAPER = 0.16f
/** Hueco entre el borde interior de la franja y el panel (1.0.87: 20 dp, antes 14): lo ocupa el marco. */
internal const val PANEL_GAP = 20f

/** Máscara de bits con las marcas de [fractions] que el relleno ([level], 0..1) ya ha cubierto. */
internal fun engravedMask(fractions: List<Float>, level: Float): Int {
    var mask = 0
    for (i in fractions.indices) if (fractions[i] <= level) mask = mask or (1 shl i)
    return mask
}









private val LabelShadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 2f), 8f)

/**
 * Cifra de escala fuera de la barra, a la altura de su marca: a la izquierda del marco (velocidad) o
 * a su derecha (rpm), sin tocarlo. Las ya alcanzadas ([engraved]) en cobre, las demás en plata.
 */
internal fun DrawScope.drawMark(g: GeoPx, tm: TextMeasurer, text: String, fraction: Float, mirrored: Boolean, style: TextStyle, engraved: Boolean) {
    val label = tm.measure(text, style)
    val y = g.y1 - (g.y1 - g.y0) * fraction
    val cy = y.coerceIn(g.y0 + label.size.height / 2f, g.y1 - label.size.height / 2f)
    // El borde más cercano en todo el alto de la cifra (el marco va inclinado: mirando solo el
    // centro, una esquina de la cifra tocaba el marco).
    val hh = label.size.height / 2f
    val right = listOf(cy - hh, cy, cy + hh).mapNotNull { yy -> g.fm.frameEdge(yy, mirrored)?.let { if (mirrored) g.w - it else it } }
        .minOrNull() ?: return
    val cx = right - g.dp(16f) - label.size.width / 2f
    val day = Cockpit.Light
    val c = when {
        engraved -> if (day) Color(0xFFA8741F) else Color(0xFFE2A855)
        day -> Color(0xFF3A4352)
        else -> Color(0xFFC3CBD6)
    }
    val center = g.mirror(cx, mirrored)
    drawText(label, color = c, topLeft = Offset(center - label.size.width / 2f, cy - hh), shadow = if (day) null else LabelShadow)
}

/**
 * iDrive Lux: combustible dentro del panel, paralelo al borde interior de la franja (sigue su
 * ángulo) y acabando por encima del borde inferior del panel, sin salirse de ninguna línea.
 */
internal fun DrawScope.drawLuxFuelBar(g: GeoPx, fraction: Float?) {
    val yTop = g.ym + g.dp(34f)
    // Con la imagen fija va dentro de la pantalla interior, paralela a su borde y sin tocar el marco.
    val yBottom = g.fm.panelBox.bottom - g.dp(30f)
    val x = { y: Float -> (g.fm.at(FrameImageData.panelLeft, y) ?: g.fm.panelBox.left) + g.dp(16f) }
    val w = g.dp(7f)
    fun seg(from: Float, to: Float) = Path().also { g.trace(it, from, to, true, x) { px, py -> Offset(px, py) } }
    drawPath(seg(yBottom, yTop), Color.White.copy(alpha = 0.14f), style = Stroke(w, cap = StrokeCap.Round))
    if (fraction != null && fraction > 0f) {
        val f = fraction.coerceIn(0f, 1f)
        val yFill = yBottom - (yBottom - yTop) * f
        val low = f < 0.15f
        drawPath(
            seg(yBottom, yFill),
            Brush.verticalGradient(
                if (low) listOf(Color(0xFFFFB347), Color(0xFFE5533D)) else listOf(Color.White, Color(0xFFBFD6EE)),
                startY = yFill, endY = yBottom,
            ),
            style = Stroke(w, cap = StrokeCap.Round),
        )
    }
}
