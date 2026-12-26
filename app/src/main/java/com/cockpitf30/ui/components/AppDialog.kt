package com.cockpitf30.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cockpitf30.ui.theme.Cockpit

/**
 * 1.0.130: un diálogo es otra ventana y Compose le pone la densidad de la radio (320 dpi), no la del
 * lienzo de 1920x720 de la app: todo salía al doble de tamaño y cortado. Aquí se le devuelve la de la app
 * Plazos y calendario de Mantenimiento no lo usan: están medidos para los 360 dp de la radio.
 */
@Composable
fun ScaledDialog(onDismissRequest: () -> Unit, properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false), content: @Composable () -> Unit) {
    val density = LocalDensity.current
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        CompositionLocalProvider(LocalDensity provides density, LocalContentColor provides Cockpit.Text, content = content)
    }
}

/** Ventana con título, contenido y dos botones, con el panel y los botones de la app. */
@Composable
fun AppDialog(title: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ScaledDialog(onDismiss) {
        // Fondo opaco: el panel de la app es translúcido y aquí debajo hay otra pantalla.
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier.width(820.dp).clip(shape).background(Cockpit.Surface).glassPanel(20.dp).padding(horizontal = 32.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = Cockpit.Text)
            content()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.End)) {
                FocusTile(onClick = onDismiss) { Text("Cancelar", Modifier.padding(horizontal = 28.dp, vertical = 14.dp), style = MaterialTheme.typography.titleMedium) }
                FocusTile(onClick = onConfirm, selected = true) { Text(confirm, Modifier.padding(horizontal = 28.dp, vertical = 14.dp), style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}
