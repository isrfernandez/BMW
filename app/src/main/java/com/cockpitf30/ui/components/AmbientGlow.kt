package com.cockpitf30.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.cockpitf30.nav.SpeedCameras
import com.cockpitf30.system.AppSettings
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.vehicle.telemetry.Telemetry
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

/** Estado de la luz ambiente, ya cuantizado para no redibujar diez veces por segundo. */
internal enum class GlowMood { CALM, ACCEL, BRAKE, RADAR, ALARM }

internal fun glowMood(longG: Float, radarAhead: Boolean, alarm: Boolean = false): Pair<GlowMood, Float> = when {
    alarm -> GlowMood.ALARM to 1f
    radarAhead -> GlowMood.RADAR to 1f
    longG <= -0.25f -> GlowMood.BRAKE to ((-longG - 0.25f) / 0.45f).coerceIn(0.3f, 1f)
    longG >= 0.12f -> GlowMood.ACCEL to ((longG - 0.12f) / 0.28f).coerceIn(0.2f, 1f)
    else -> GlowMood.CALM to 0f
}

/**
 * Luz ambiente: un halo fino en los bordes de la pantalla, del color del modo de conducción.
 * Rodea los cuatro bordes. Se aviva al acelerar, se vuelve rojo al frenar fuerte y late en rojo con un radar delante.
 * Va en su propia capa (graphicsLayer) y solo cambia por pasos de 0,05 g.
 */
/** Si la luz ambiente está puesta. Es estado de Compose: el interruptor de Ajustes se aplica al momento. */
object AmbientLight {
    private val holder = androidx.compose.runtime.mutableStateOf<Boolean?>(null)

    fun enabled(ctx: android.content.Context): Boolean = holder.value ?: AppSettings(ctx).ambientLight.also { holder.value = it }

    /** Otro conductor: se vuelve a leer de su perfil. */
    fun reload() { holder.value = null }

    fun set(ctx: android.content.Context, on: Boolean) {
        AppSettings(ctx).ambientLight = on
        holder.value = on
    }

    /** Halo rojo de alarma hasta este instante (p. ej. al intentar borrar al Capi). */
    val alarmUntil = kotlinx.coroutines.flow.MutableStateFlow(0L)

    /** Pone el halo en rojo [ms] milisegundos, aunque la luz ambiente esté apagada. */
    fun alarm(ms: Long = 6_000L) { alarmUntil.value = System.currentTimeMillis() + ms }
}

@Composable
fun AmbientGlow(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val alarmUntil by AmbientLight.alarmUntil.collectAsState()
    var alarm by remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(alarmUntil) {
        val left = alarmUntil - System.currentTimeMillis()
        if (left > 0) { alarm = true; kotlinx.coroutines.delay(left) }
        alarm = false
    }
    if (!AmbientLight.enabled(ctx) && !alarm) return
    val g: State<Float> = remember {
        Telemetry.state.map { (it.longG / 0.05f).roundToInt() * 0.05f }.distinctUntilChanged()
    }.collectAsState(0f)
    val radar by remember { SpeedCameras.state.map { it.ahead != null }.distinctUntilChanged() }.collectAsState(false)
    val (mood, level) = glowMood(g.value, radar, alarm)
    val base = Cockpit.Blue
    val color by animateColorAsState(
        when (mood) { GlowMood.RADAR, GlowMood.BRAKE, GlowMood.ALARM -> Color(0xFFFF2A1A); GlowMood.ACCEL -> Cockpit.BlueLight; GlowMood.CALM -> base },
        tween(500), label = "glowColor",
    )
    val strength by animateFloatAsState(0.22f + 0.6f * level, tween(450, easing = FastOutSlowInEasing), label = "glowStrength")
    val pulse = if (mood == GlowMood.RADAR || mood == GlowMood.ALARM) {
        rememberInfiniteTransition(label = "glowPulse").animateFloat(0.45f, 1f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "p")
    } else remember { mutableFloatStateOf(1f) }

    Canvas(modifier.fillMaxSize().graphicsLayer { alpha = (strength * pulse.value).coerceIn(0f, 1f) }) {
        val edge = (if (Cockpit.Light) 26.dp else 22.dp).toPx()
        val c = color
        // Sumar luz (Plus) sobre blanco no se ve: en diurno se pinta el color tal cual.
        val blendMode = if (Cockpit.Light) BlendMode.SrcOver else BlendMode.Plus
        // Los cuatro bordes: envuelve la pantalla.
        // Arriba, más ancho y con más cuerpo: en la radio la barra de estado del sistema tapa los
        // primeros píxeles y con el ancho de los lados no se veía nada.
        val top = edge * 2.6f
        drawRect(
            Brush.verticalGradient(0f to c, 0.45f to c.copy(alpha = 0.6f), 1f to Color.Transparent, endY = top),
            size = Size(size.width, top), blendMode = blendMode,
        )
        drawRect(Brush.horizontalGradient(listOf(c, Color.Transparent), endX = edge), size = Size(edge, size.height), blendMode = blendMode)
        drawRect(
            Brush.horizontalGradient(listOf(Color.Transparent, c), startX = size.width - edge, endX = size.width),
            topLeft = Offset(size.width - edge, 0f), size = Size(edge, size.height), blendMode = blendMode,
        )
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, c), startY = size.height - edge * 1.4f, endY = size.height),
            topLeft = Offset(0f, size.height - edge * 1.4f), size = Size(size.width, edge * 1.4f), blendMode = blendMode,
        )
    }
}
