package com.cockpitf30.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.nav.AlertCategory
import com.cockpitf30.nav.RouteAlert
import com.cockpitf30.nav.RouteAlerts
import com.cockpitf30.ui.theme.Cockpit
import kotlinx.coroutines.delay

/** Color de cada tipo de aviso. */
fun alertColor(c: AlertCategory): Color = when (c) {
    AlertCategory.RADAR, AlertCategory.SAFETY -> Color(0xFFFFB020)
    AlertCategory.FUEL -> Color(0xFFFF7A45)
    AlertCategory.REST -> Color(0xFF3DDC97)
    AlertCategory.TOURISM -> Color(0xFF7FD3FF)
    AlertCategory.FOOD -> Color(0xFFFFC46B)
    AlertCategory.WIND -> Color(0xFFB7E4F0)
    AlertCategory.ROAD -> Color(0xFFD9A36B)
}

/**
 * Ventanita del último aviso en ruta (arriba a la derecha, sobre cualquier pantalla): foto y
 * resumen de Wikipedia en los sitios turísticos, o el peligro / la gasolinera. Se oculta sola a
 * los 20 s o al tocarla.
 */
/** Separación con el borde de arriba y hueco que deja abajo para los botones de las pantallas. */
const val POPUP_TOP_DP = 20
const val POPUP_BOTTOM_DP = 96
/** Ancho útil de la ventanita (440 dp menos los 14 dp de margen a cada lado). */
private const val INNER_W = 412f

@Composable
fun RouteAlertPopup(modifier: Modifier = Modifier) {
    val alert by RouteAlerts.current.collectAsStateWithLifecycle()
    LaunchedEffect(alert) {
        val a = alert ?: return@LaunchedEffect
        delay((a.at + 20_000L - System.currentTimeMillis()).coerceAtLeast(0))
        if (RouteAlerts.current.value === a) RouteAlerts.hide()
    }
    AnimatedVisibility(
        visible = alert != null,
        modifier = modifier,
        enter = fadeIn() + slideInHorizontally { it / 3 },
        exit = fadeOut() + slideOutHorizontally { it / 3 },
    ) {
        // Se queda con el último aviso mientras se va ocultando.
        val last = remember { arrayOfNulls<RouteAlert>(1) }
        alert?.let { last[0] = it }
        // 1.0.121: entera dentro de la pantalla, sin bajar hasta los botones de abajo (en la radio son 480 dp de alto).
        val maxH = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp - POPUP_TOP_DP - POPUP_BOTTOM_DP).coerceAtLeast(240)
        last[0]?.let { RouteAlertCard(it, Modifier.focusProperties { canFocus = false }.clickable { RouteAlerts.hide() }, maxH) }
    }
}

@Composable
fun RouteAlertCard(a: RouteAlert, modifier: Modifier = Modifier, maxHeightDp: Int = 600) {
    val accent = alertColor(a.category)
    val image: ImageBitmap? = remember(a.id, a.image) {
        a.image?.let { b -> runCatching { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull() }
    }
    Column(
        modifier.width(440.dp).heightIn(max = maxHeightDp.dp).glassPanel(16.dp, tint = accent, smoke = 0.96f).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (image != null) {
            // 1.0.123: siempre a todo el ancho (en la 1.0.121, ajustada entera, las verticales quedaban
            // minúsculas). Alta según su proporción entre 150 y 220 dp; si hay que recortar una vertical,
            // se queda con la parte de arriba, que es donde suelen estar las caras (en la 1.0.120 salían cortadas).
            val ratio = (image.width.toFloat() / image.height.coerceAtLeast(1)).coerceIn(0.3f, 4f)
            val maxH = (maxHeightDp - 240).coerceIn(150, 220).toFloat()
            val h = (INNER_W / ratio).coerceIn(150f, maxH)
            Image(
                image, a.title, contentScale = ContentScale.Crop,
                alignment = if (ratio < 1.2f) androidx.compose.ui.BiasAlignment(0f, -0.6f) else Alignment.Center,
                modifier = Modifier.fillMaxWidth().height(h.dp).clip(RoundedCornerShape(10.dp)),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(accent))
            Text((a.label ?: a.category.label).uppercase(), style = MaterialTheme.typography.labelMedium, color = accent)
        }
        FitText(a.title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
        Text(a.subtitle, style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        a.text?.let {
            // 1.0.119: frases enteras que quepan (antes el resumen de Wikipedia se cortaba a media frase con «…»).
            val fits = remember(it, image != null) { com.cockpitf30.nav.Wiki.firstSentences(it, if (image != null) 170 else 260) }
            Text(fits, style = MaterialTheme.typography.bodyMedium, color = Cockpit.Text, maxLines = if (image != null) (if (maxHeightDp < 460) 3 else 5) else 7, overflow = TextOverflow.Ellipsis)
        }
    }
}
