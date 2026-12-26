package com.cockpitf30.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cockpitf30.ui.components.FocusTile
import com.cockpitf30.ui.components.PanelTitle
import com.cockpitf30.ui.components.glassPanel
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.numeric

// Piezas comunes de Ajustes: grupos, filas (sí/no, opciones, acción, − +) y el recorrido del modo demo.

/** Bloque de cristal con su rótulo que agrupa opciones relacionadas. */
@Composable
internal fun SettingGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().glassPanel(16.dp).padding(horizontal = 22.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PanelTitle(title, Modifier.padding(bottom = 2.dp))
        content()
    }
}

@Composable
internal fun Labels(title: String, subtitle: String?, enabled: Boolean, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) Cockpit.Text else Cockpit.TextDim)
        subtitle?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Cockpit.TextDim) }
    }
}

@Composable
internal fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Cockpit.TextDim, modifier = Modifier.padding(horizontal = 4.dp))
}

/** Opción de sí/no: toda la fila es el botón y a la derecha lleva un interruptor. */
@Composable
internal fun ToggleRow(title: String, subtitle: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val (demo, demoMod) = demoFlip()
    FocusTile(onClick = { onChange(!checked) }, selected = demo, modifier = demoMod.fillMaxWidth().heightIn(min = 68.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Labels(title, subtitle, enabled, Modifier.weight(1f))
            Spacer(Modifier.width(20.dp))
            Switch(checked != demo, enabled)
        }
    }
}

/** Filas de la sección en el orden en que se pintan, para que el modo demo las recorra. */
internal class DemoRows { var count = 0; fun next() = count++ }
internal val LocalDemoRows = androidx.compose.runtime.compositionLocalOf<DemoRows?> { null }

/**
 * ¿Le toca a esta fila enseñar su cambio en el modo demo? Devuelve también el modificador que la
 * trae a la vista (las secciones largas se desplazan solas) y la resalta.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun demoFlip(): Pair<Boolean, Modifier> {
    val rows = LocalDemoRows.current ?: return false to Modifier
    val index = remember { rows.next() }
    val on = com.cockpitf30.ui.components.DemoTour.settingsFlip == index
    val req = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(on) { if (on) runCatching { req.bringIntoView() } }
    val glow by animateFloatAsState(if (on) 1f else 0f, label = "demoRow")
    return on to Modifier
        .bringIntoViewRequester(req)
        .background(Cockpit.Blue.copy(alpha = 0.16f * glow), androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
}

/** Interruptor dibujado: pista azul y bola a la derecha cuando está encendido. */
@Composable
internal fun Switch(on: Boolean, enabled: Boolean) {
    val t by animateFloatAsState(if (on) 1f else 0f, label = "switch")
    val accent = Cockpit.Blue
    Canvas(Modifier.size(width = 66.dp, height = 36.dp)) {
        val h = size.height
        val dim = if (enabled) 1f else 0.45f
        drawRoundRect(lerp(Cockpit.Track, accent, t).copy(alpha = dim), cornerRadius = CornerRadius(h / 2))
        val r = h / 2 - 4.dp.toPx()
        val cx = h / 2 + (size.width - h) * t
        drawCircle(Color.White.copy(alpha = 0.95f * dim), r, Offset(cx, h / 2))
    }
}

/** Opción con varias posibilidades: texto arriba y botones debajo, el elegido resaltado. */
@Composable
internal fun ChoiceRow(title: String, subtitle: String?, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val (demo, demoMod) = demoFlip()
    // En el modo demo se ve elegida la opción siguiente (no se guarda).
    @Suppress("NAME_SHADOWING")
    val selected = if (demo && options.isNotEmpty()) (selected + 1).mod(options.size) else selected
    Column(demoMod.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Labels(title, subtitle, true, Modifier)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEachIndexed { i, label ->
                FocusTile(onClick = { onSelect(i) }, selected = i == selected) {
                    Text(
                        (if (i == selected) "✓ " else "") + label,
                        Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (i == selected) Cockpit.Text else Cockpit.Text.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
}

/** Opción que hace algo (probar, abrir, borrar): texto a la izquierda y botón a la derecha. */
@Composable
internal fun ActionRow(title: String, subtitle: String?, button: String, onClick: () -> Unit) {
    val (demo, demoMod) = demoFlip()
    Row(demoMod.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Labels(title, subtitle, true, Modifier.weight(1f))
        Spacer(Modifier.width(20.dp))
        FocusTile(onClick = onClick, selected = demo) {
            Text(button, Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Valor con − y +. */
@Composable
internal fun StepperRow(title: String, subtitle: String?, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    val (demo, demoMod) = demoFlip()
    Row(demoMod.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Labels(title, subtitle, true, Modifier.weight(1f))
        Spacer(Modifier.width(20.dp))
        FocusTile(onClick = onMinus, selected = demo) {
            Text("−", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        }
        Text(value, Modifier.width(110.dp), style = numeric(28, FontWeight.Medium), color = Cockpit.Text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        FocusTile(onClick = onPlus) {
            Text("+", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        }
    }
}
