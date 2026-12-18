package com.cockpitf30.ui.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import com.cockpitf30.ui.theme.Cockpit
import kotlin.math.abs
import kotlin.math.sin

// Contenido del panel central: vista Athoox, puntos de página, coche en 3/4 y sus marcadores.

/** Vista Athos dentro del panel: entra por la izquierda (página −1). */
internal fun DrawScope.drawAthosPanel(g: GeoPx, page: Float, feed: AthosFeed, tm: TextMeasurer, st: AthosText, focused: Boolean) {
    val (panel, bounds, pw) = panelShape(g)
    clipPath(panel) {
        translate(left = (-1f - page) * pw) {
            // Lo que entra la esquina de arriba (recortada en diagonal) respecto al borde del panel.
            val edgeInset = (g.fm.at(FrameImageData.panelLeft, bounds.top + g.dp(2f)) ?: bounds.left) - bounds.left
            clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) { drawAthos(bounds, feed, tm, st, edgeInset) }
        }
    }
    val edge = if (focused) Cyan.copy(alpha = 0.9f) else Color.Transparent
    drawPath(panel, edge, style = Stroke(g.dp(if (focused) 2f else 1.2f)))
    drawPageDots(g, bounds.bottom, page)
}

internal fun DrawScope.drawPageDots(g: GeoPx, bottom: Float, page: Float) {
    val y = bottom - g.dp(12f)
    val w = g.dp(26f)
    val gap = g.dp(8f)
    // Tres páginas: Athos, coche y mapa.
    listOf((-page).coerceIn(0f, 1f), 1f - abs(page).coerceIn(0f, 1f), page.coerceIn(0f, 1f)).forEachIndexed { i, on ->
        val x = g.w / 2 + (i - 1.5f) * (w + gap) + gap / 2
        drawLine(Color.White.copy(alpha = 0.22f), Offset(x, y), Offset(x + w, y), g.dp(3f), StrokeCap.Round)
        if (on > 0.01f) {
            drawLine(Cyan.copy(alpha = on * 0.35f), Offset(x, y), Offset(x + w, y), g.dp(9f), StrokeCap.Round, blendMode = BlendMode.Plus)
            drawLine(Color.White.copy(alpha = on), Offset(x, y), Offset(x + w, y), g.dp(3f), StrokeCap.Round)
        }
    }
}

/**
 * Coche en vista 3/4 con presiones. Si hay algo abierto se funde con la imagen de puertas, capó y
 * maletero abiertos (brillo rojo) y se rotula arriba qué está abierto.
 */
internal fun DrawScope.drawCar(
    g: GeoPx, scene: CarScene, rangeKm: Int?, service: ServiceMark?, tm: TextMeasurer, st: Overlay, bounds: Rect,
) {
    run {
        val top = bounds.top
        val ph = bounds.height
        val bottom = bounds.bottom
        // Escena recortada para cubrir el panel, ampliada un poco alrededor del coche.
        val img = scene.home
        val zoom = 1.22f
        val sc = maxOf(bounds.width / img.width, bounds.height / img.height) * zoom
        val sw = bounds.width / sc
        val sh = bounds.height / sc
        val sl = (CAR_CENTER.x - sw / 2).coerceIn(0f, img.width - sw)
        val st0 = (CAR_CENTER.y - sh / 2).coerceIn(0f, img.height - sh)
        drawImage(
            img,
            srcOffset = IntOffset(sl.roundToInt(), st0.roundToInt()), srcSize = IntSize(sw.roundToInt(), sh.roundToInt()),
            dstOffset = IntOffset(bounds.left.roundToInt(), top.roundToInt()), dstSize = IntSize(bounds.width.roundToInt(), ph.roundToInt()),
            filterQuality = FilterQuality.High,
        )
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent), startY = top, endY = top + ph * 0.18f), Offset(0f, top), Size(size.width, ph * 0.18f))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.30f)), startY = bottom - ph * 0.15f, endY = bottom), Offset(0f, bottom - ph * 0.15f), Size(size.width, ph * 0.15f))

        // Punto de la escena (píxeles de home_car_scene) en pantalla.
        fun at(px: Float, py: Float) = Offset(bounds.left + (px - sl) * sc, top + (py - st0) * sc)
        // Sin presiones de rueda: la caja CAN no las manda (se ven en el iDrive original).
        // Autonomía arriba a la derecha, sin línea.
        val range = at(905f, 250f)
        marker(tm, st, "AUTONOMÍA", rangeKm?.toString() ?: "--", " km", null, range, alignRight = false)
        // Y en simetría, a la izquierda del coche, lo más urgente del mantenimiento.
        service?.let { sv ->
            marker(tm, st, sv.caption, sv.value, sv.unit, null, Offset(2 * bounds.center.x - range.x, range.y), alignRight = true, status = sv.color)
        }
    }
}

/** Mantenimiento más urgente, ya en texto, para el marcador del panel. */
internal class ServiceMark(val caption: String, val value: String, val unit: String, val color: Color)

/** Rótulo corto para la ficha (cabe en 150 dp). */
internal fun serviceCaption(item: com.cockpitf30.vehicle.ServiceItem): String = when (item) {
    com.cockpitf30.vehicle.ServiceItem.OIL -> "ACEITE"
    com.cockpitf30.vehicle.ServiceItem.FUEL_FILTER -> "FILTRO"
    com.cockpitf30.vehicle.ServiceItem.TYRES -> "RUEDAS"
    com.cockpitf30.vehicle.ServiceItem.TYRE_REPLACE -> "NEUMÁT."
    com.cockpitf30.vehicle.ServiceItem.ITV -> "ITV"
}

/** Cifra corta del mantenimiento: km o días que quedan (o «ya» si toca). */
internal fun serviceValue(s: com.cockpitf30.vehicle.ServiceStatus): Pair<String, String> = when {
    s.level == com.cockpitf30.vehicle.ServiceLevel.DUE -> "YA" to (if (s.item == com.cockpitf30.vehicle.ServiceItem.ITV) " caducada" else " toca")
    s.kmLeft != null && (s.daysLeft == null || s.kmLeft < s.daysLeft * 40) -> "%,d".format(java.util.Locale("es", "ES"), s.kmLeft).replace(',', '.') to " km"
    s.daysLeft != null -> s.daysLeft.toString() to if (s.daysLeft == 1) " día" else " días"
    else -> "--" to ""
}

/**
 * Marcador de cristal, igual que los de la pantalla Vehículo: panel ahumado con borde biselado del
 * color de estado, punto de estado, rótulo y valor en Saira. Con [wheel], una línea de luz hasta la
 * rueda con un punto brillante encima (solo el aro si la rueda queda oculta).
 */
private fun DrawScope.marker(
    tm: TextMeasurer, st: Overlay, caption: String, value: String, unit: String,
    wheel: Offset?, label: Offset, alignRight: Boolean, hidden: Boolean = false, status: Color = Cockpit.OnDarkAccent,
) {
    val c = tm.measure(caption, st.caption)
    val v = tm.measure(value, st.value)
    val u = tm.measure(unit, st.unit)
    val gap = 8.dp.toPx()
    val padX = 16.dp.toPx()
    val padY = 9.dp.toPx()
    val dot = 12.dp.toPx()
    val width = maxOf(c.size.width + dot + 6.dp.toPx(), (v.size.width + u.size.width).toFloat()) + padX * 2
    val h = c.size.height + v.size.height + padY * 2
    val x = if (alignRight) label.x - gap - width else label.x + gap
    val y = label.y - h / 2f
    if (wheel != null) {
        val edge = Offset(if (alignRight) x + width else x, label.y)
        drawLine(Brush.linearGradient(listOf(status.copy(alpha = 0.85f), status.copy(alpha = 0.2f)), start = wheel, end = edge), wheel, edge, 1.5.dp.toPx())
        drawCircle(status.copy(alpha = if (hidden) 0.12f else 0.25f), 14.dp.toPx(), wheel)
        drawCircle(status.copy(alpha = if (hidden) 0.4f else 0.6f), 8.dp.toPx(), wheel, style = Stroke(1.5.dp.toPx()))
        if (!hidden) drawCircle(Color.White, 3.dp.toPx(), wheel)
    }
    // Panel de cristal.
    val r = CornerRadius(16.dp.toPx())
    val tl = Offset(x, y)
    val sz = Size(width, h)
    drawRoundRect(Color(0xFF050B14).copy(alpha = 0.55f), tl, sz, r)
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.02f), status.copy(alpha = 0.05f)), startY = y, endY = y + h), tl, sz, r)
    val sw = 1.2.dp.toPx()
    drawRoundRect(
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.42f), 0.3f to Color.White.copy(alpha = 0.10f),
            0.75f to Color.White.copy(alpha = 0.04f), 1f to status.copy(alpha = 0.5f),
            start = tl, end = Offset(x + width, y + h),
        ),
        Offset(x + sw / 2, y + sw / 2), Size(width - sw, h - sw), r, style = Stroke(sw),
    )
    drawLine(
        Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent), startX = x, endX = x + width),
        Offset(x + r.x, y + sw * 1.6f), Offset(x + width - r.x, y + sw * 1.6f), 1.dp.toPx(),
    )
    // Contenido: rótulo con punto de estado del lado de la rueda y valor grande.
    val inner = width - padX * 2
    val cy = y + padY
    val dotX: Float
    val capX: Float
    if (alignRight) {
        dotX = x + width - padX - dot / 2
        capX = x + width - padX - dot - 6.dp.toPx() - c.size.width
    } else {
        dotX = x + padX + dot / 2
        capX = x + padX + dot + 6.dp.toPx()
    }
    val dotC = Offset(dotX, cy + c.size.height / 2f)
    drawCircle(status.copy(alpha = 0.3f), dot / 2, dotC)
    drawCircle(status, dot / 4, dotC)
    drawText(c, color = Color.White.copy(alpha = 0.7f), topLeft = Offset(capX, cy))
    val vx = if (alignRight) x + padX + inner - v.size.width - u.size.width else x + padX
    drawText(v, color = Color.White, topLeft = Offset(vx, cy + c.size.height))
    drawText(u, color = Color.White.copy(alpha = 0.7f), topLeft = Offset(vx + v.size.width, cy + c.size.height + v.size.height - u.size.height - 6.dp.toPx()))
}
