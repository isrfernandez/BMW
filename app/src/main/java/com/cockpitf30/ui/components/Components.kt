package com.cockpitf30.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.numeric
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay



/** Filo de luz de Athos como acento de cabeceras. */
@Composable
fun AthosStripe(modifier: Modifier = Modifier, segment: Dp = 28.dp) {
    // El filo de luz de Athos (como la línea bajo «Athos UI»): azul en los extremos y cobre en el centro.
    Box(
        modifier.width(segment * 3).height(3.dp).background(
            androidx.compose.ui.graphics.Brush.horizontalGradient(
                0f to Cockpit.BlueLight.copy(alpha = 0.25f), 0.3f to Cockpit.BlueLight,
                0.5f to Cockpit.CopperLight, 0.7f to Cockpit.BlueLight, 1f to Cockpit.BlueLight.copy(alpha = 0.25f),
            ),
            androidx.compose.foundation.shape.RoundedCornerShape(1.5.dp),
        ),
    )
}

/** Un sitio donde se para el mando (ver [FocusOrder]), dado de alta mientras está en pantalla. */
@Composable
internal fun rememberKnobStop(): FocusOrder.Entry {
    val e = remember { FocusOrder.Entry() }
    e.owner = androidx.compose.ui.platform.LocalView.current as? androidx.compose.ui.node.RootForTest
    e.menu = LocalKnobMenu.current
    DisposableEffect(e) { FocusOrder.add(e); onDispose { FocusOrder.remove(e) } }
    return e
}

/**
 * Elemento enfocable con el resaltado azul del iDrive. Es la base de toda la navegación
 * con ruleta: cada cosa que se pueda pulsar debe ir dentro de uno.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FocusTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    /** Sin fondo ni borde propios (solo el anillo de foco): el contenido pinta su placa (barra lateral Lux). */
    bare: Boolean = false,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // Orden de la ruleta (ver FocusOrder).
    val order = rememberKnobStop()
    // Con el foco del mando se pide sitio también para lo de alrededor: así el siguiente de una lista ya está pintado.
    val around = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    LaunchedEffect(focused) {
        if (focused && size.height > 0) runCatching {
            val w = size.width.toFloat(); val h = size.height.toFloat()
            around.bringIntoView(androidx.compose.ui.geometry.Rect(-w * 0.4f, -h * 0.8f, w * 1.4f, h * 1.8f))
        }
    }
    val scale by animateFloatAsState(if (focused) 1.03f else 1f, label = "scale")
    val border by animateColorAsState(
        when {
            focused -> FocusEdge
            selected -> Cockpit.BlueLight
            else -> Color.Transparent
        },
        label = "border",
    )
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .scale(scale)
            // Brillo azul alrededor del elemento enfocado.
            .shadow(if (focused) 28.dp else 0.dp, shape, ambientColor = Cockpit.BlueLight, spotColor = FocusEdge)
            .clip(shape)
            // Base opaca al enfocar para que el brillo no se transparente dentro de la tarjeta.
            .background(
                when {
                    focused -> Cockpit.Background
                    bare -> Color.Transparent
                    // iDrive Lux: cristal azul noche translúcido (blanco lechoso de día).
                    com.cockpitf30.ui.theme.DriveModes.idriveStyle -> Lux.Fill
                    else -> Cockpit.Background.copy(alpha = 0.55f)
                },
            )
            .background(
                if (focused) Brush.verticalGradient(listOf(Cockpit.Blue.copy(alpha = 0.38f), Cockpit.Blue.copy(alpha = 0.12f)))
                else if (bare) Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.03f))),
            )
            // Mismo bisel de metal en todos los botones (cobre arriba a la izquierda, acero abajo) y,
            // encima, un filo luminoso y ancho para el enfocado o el seleccionado: se ve con sol.
            .drawWithContent {
                drawContent()
                if (bare) Unit
                else if (com.cockpitf30.ui.theme.DriveModes.idriveStyle) {
                    // iDrive Lux: borde metálico en degradado (claro arriba a la izquierda) y brillo diagonal.
                    luxOverlay(Cockpit.BlueLight, 12.dp.toPx(), 0f)
                } else tileBevel(lit = focused || selected)
                if (border.alpha > 0f) {
                    val w = (if (focused) 3.5.dp else 2.5.dp).toPx()
                    drawRoundRect(border, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(12.dp.toPx() - w / 2), style = Stroke(w))
                }
            }
            .onSizeChanged { size = it }
            .bringIntoViewRequester(around)
            .knobStop(order)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        content(focused)
    }
}

/**
 * Da el foco inicial a [requester]. Dentro de AnimatedContent o de listas perezosas el nodo
 * puede no existir aún en el primer frame, así que reintentamos un momento.
 */
@Composable
fun InitialFocus(requester: FocusRequester) {
    DisposableEffect(requester) {
        DefaultFocus.target = requester
        onDispose { if (DefaultFocus.target === requester) DefaultFocus.target = null }
    }
    LaunchedEffect(requester) {
        repeat(10) {
            if (runCatching { requester.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(50)
        }
    }
}

/**
 * Elemento por defecto de la pantalla visible. Tras tocar la pantalla (o al arrancar en modo
 * táctil) nada tiene el foco; el primer giro de la ruleta lo lleva aquí en vez de a la barra lateral.
 */
object DefaultFocus {
    var target: FocusRequester? = null

    /** true al arrancar y tras cada toque: el siguiente giro de la ruleta coloca el foco. */
    @Volatile var needsPlacement = true

    fun request(): Boolean = target?.let { runCatching { it.requestFocus() }.isSuccess } == true
}

@Composable
fun ClockText(modifier: Modifier = Modifier, style: TextStyle = numeric(26, FontWeight.Medium)) {
    // La hora ya formateada: el texto solo se recompone al cambiar de minuto (antes, cada segundo).
    // Se despierta justo al cambio de minuto y, como mucho, cada 10 s por si la radio ajusta su reloj.
    val now by produceState(LocalTime.now().format(ClockFormat)) {
        while (true) {
            val t = LocalTime.now()
            value = t.format(ClockFormat)
            delay((60_000L - (t.second * 1000L + t.nano / 1_000_000L) + 20L).coerceAtMost(10_000L))
        }
    }
    Text(
        now,
        modifier = modifier,
        style = style,
        color = Cockpit.Text,
    )
}

private val ClockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** Barra superior común: título, filo de luz de Athos y reloj. */
@Composable
fun TopBar(title: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column {
            Text(title.uppercase(), style = MaterialTheme.typography.labelLarge, color = Cockpit.TextDim)
            Spacer(Modifier.height(6.dp))
            AthosStripe()
        }
        Spacer(Modifier.weight(1f))
        trailing()
        ClockText()
    }
}

/**
 * Texto que se encoge para caber entero (nombres largos de gasolinera, radar, sitios…) en vez de
 * cortarse con puntos suspensivos y que «no se vea». Prueba tamaños cada vez menores hasta [minSp]
 * (nunca por debajo, que es la talla mínima legible conduciendo de DESIGN.md); si ni así cabe,
 * termina con puntos suspensivos (nunca se queda oculto). Para una o dos líneas. Barato: solo mide
 * (no hay efectos de GPU). Mientras busca el tamaño no dibuja, así que al aparecer ya está a su talla
 * final (un breve retardo, no un salto de tamaño a la vista).
 */
@Composable
fun FitText(
    text: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
    minSp: androidx.compose.ui.unit.TextUnit = 15.sp,
) {
    val base = style.fontSize
    // Escala mínima: la que deja la letra justo en [minSp]. Si el estilo no fija tamaño, un 62 %.
    val minScale = if (base.isSp && base.value > 0f) (minSp.value / base.value).coerceIn(0.3f, 1f) else 0.62f
    var scale by remember(text, maxLines) { mutableStateOf(1f) }
    var ready by remember(text, maxLines) { mutableStateOf(false) }
    Text(
        text,
        modifier.drawWithContent { if (ready) drawContent() },
        color = color,
        style = style.copy(fontSize = base * scale),
        maxLines = maxLines,
        softWrap = maxLines > 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        onTextLayout = { r ->
            if (r.hasVisualOverflow && scale > minScale) scale = (scale - 0.06f).coerceAtLeast(minScale)
            else ready = true
        },
    )
}

/** Filo del elemento enfocado: azul hielo muy claro, que se distingue incluso a pleno sol. */
private val FocusEdge = Color(0xFFA8DCFF)

/** Bisel de metal común a todos los botones: cobre arriba a la izquierda, azul acero abajo a la derecha. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.tileBevel(lit: Boolean) {
    val stroke = 1.8.dp.toPx()
    val a = if (lit) 1f else 0.8f
    drawRoundRect(
        Brush.linearGradient(
            0f to Cockpit.CopperLight.copy(alpha = 0.95f * a), 0.3f to Cockpit.Copper.copy(alpha = 0.6f * a),
            0.55f to Color.White.copy(alpha = 0.18f * a), 0.8f to Cockpit.SteelBlue.copy(alpha = 0.65f * a),
            1f to Cockpit.SteelBlueLight.copy(alpha = 0.95f * a),
            start = Offset(0f, 0f), end = Offset(size.width, size.height),
        ),
        Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke), CornerRadius(12.dp.toPx()), style = Stroke(stroke),
    )
}
