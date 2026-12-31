package com.cockpitf30.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import com.cockpitf30.assistant.AssistantState
import kotlin.math.abs
import kotlin.math.exp

/** Líneas que se ven a la vez. */
private const val LINES = 3
/** Lo que tarda en alcanzar a la voz: absorbe los saltos de una frase a otra. */
private const val SMOOTH_S = 0.45f

/** Por qué letra va la voz en [now]: avanza por igual dentro del trozo que está sonando. */
internal fun spokenChar(s: AssistantState, now: Long): Float {
    if (s.readTo <= s.readFrom || s.readMs <= 0) return s.readFrom.toFloat()
    val f = ((now - s.readAt).toFloat() / s.readMs).coerceIn(0f, 1f)
    return s.readFrom + (s.readTo - s.readFrom) * f
}

/** Cuántas líneas hay que subir el texto para que la que se oye ([line], con decimales) quede en medio. */
internal fun subtitleScroll(line: Float, lines: Int, visible: Int = LINES): Float =
    (line - (visible - 1) / 2f).coerceIn(0f, (lines - visible).coerceAtLeast(0).toFloat())

/**
 * La respuesta de Athoox. Si no cabe en tres líneas sube despacio, sin parar, al ritmo de su voz (1.0.136; antes
 * saltaba de golpe de una frase a la siguiente). Al acabar se queda en el final, que es donde está la pregunta.
 * El texto se compone una sola vez: solo se mueve su capa.
 */
@Composable
fun SubtitleText(s: AssistantState, modifier: Modifier = Modifier, style: TextStyle, color: Color = Color.Unspecified) {
    val text = s.reply.orEmpty()
    key(text) {
        var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
        var y by remember { mutableFloatStateOf(0f) }
        var placed by remember { mutableStateOf(false) }
        val state by rememberUpdatedState(s)
        val lh = if (style.lineHeight.isSp) style.lineHeight else style.fontSize * 1.3f
        val maxH = with(LocalDensity.current) { (lh * LINES).toDp() }
        val l = layout
        val more = l != null && l.lineCount > LINES
        LaunchedEffect(l, more, s.speaking, s.readFrom) {
            if (l == null || !more) return@LaunchedEffect
            var last = 0L
            while (true) {
                var target = 0f
                Tick30.next { t ->
                    val pos = spokenChar(state, System.currentTimeMillis()).coerceIn(0f, text.length.toFloat())
                    val line = l.getLineForOffset(pos.toInt())
                    val a = l.getLineStart(line)
                    val frac = ((pos - a) / (l.getLineEnd(line) - a).coerceAtLeast(1)).coerceIn(0f, 1f)
                    target = subtitleScroll(line + frac - 0.5f, l.lineCount) * (l.size.height.toFloat() / l.lineCount)
                    val dt = if (last == 0L) 0f else ((t - last) / 1e3f).coerceAtMost(0.1f)
                    last = t
                    // Vuelve a la vista cuando ya ha callado: directo a su sitio, sin recorrerlo otra vez.
                    if (!placed && !state.speaking) y = target
                    placed = true
                    y += (target - y) * (1f - exp(-dt / SMOOTH_S))
                }
                // Ha callado y ya está en su sitio: ni un fotograma de más.
                if (!state.speaking && abs(target - y) < 0.5f) break
            }
        }
        Box(
            modifier.heightIn(max = maxH).clipToBounds().then(
                if (!more) Modifier else Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                    drawContent()
                    // Los bordes se desvanecen donde el texto sigue.
                    val line = size.height / LINES
                    val end = (l!!.size.height - size.height).coerceAtLeast(1f)
                    val top = (y / line).coerceIn(0f, 1f)
                    val bottom = ((end - y) / line).coerceIn(0f, 1f)
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 1f - top), 0.1f to Color.Black, 0.9f to Color.Black, 1f to Color.Black.copy(alpha = 1f - bottom),
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
            ),
        ) {
            Text(
                text, Modifier.wrapContentHeight(Alignment.Top, unbounded = true).graphicsLayer { translationY = -y },
                style = style, color = color, onTextLayout = { layout = it },
            )
        }
    }
}
