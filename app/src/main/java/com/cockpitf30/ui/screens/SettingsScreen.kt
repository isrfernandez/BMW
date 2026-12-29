package com.cockpitf30.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.assistant.VoiceAssistant
import com.cockpitf30.radio.Radio
import com.cockpitf30.ui.components.FocusTile
import com.cockpitf30.ui.components.InitialFocus
import com.cockpitf30.ui.components.TopBar
import com.cockpitf30.ui.components.TriangleBackground
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.numeric

/** Secciones de Ajustes, en el orden de la columna de la izquierda. */
/** Abrir Ajustes en una sección concreta (p. ej. «Cambiar» del aviso de conductor → Usuarios). Se usa una vez. */
object SettingsNav {
    @Volatile var pending: SettingsSection? = null
    fun take(): SettingsSection? = pending.also { pending = null }
}

enum class SettingsSection(val title: String, val hint: String) {
    DISPLAY("Pantalla e iluminación", "Modo diurno, tamaño de letra, Night y luz ambiente"),
    ASSISTANT("Asistente de voz", "«Hola Athoox», voz y personalidad"),
    USERS("Usuarios", "Conductores, sus preferencias y borrar"),
    DRIVING("Conducción", "Copiloto, briefing, resumen y cambio"),
    ALERTS("Avisos en ruta", "Radares, peligros, descanso, turismo, comer y dormir"),
    RADIO("Radio", "Fuente, volumen y atenuación"),
    MAPS("Junto a Google Maps", "Mini cockpit, voz e indicaciones"),
    SYSTEM("Sistema", "Inicio, botones del iDrive y batería"),
}

/**
 * Ajustes de la app, por secciones: a la izquierda la lista de secciones y a la derecha sus
 * opciones, cada una con su explicación. Lo técnico (fuente de datos, puertos, tramas) está en
 * Diagnóstico.
 */
@Composable
fun SettingsScreen(onOpen: (Screen) -> Unit = {}, initialSection: SettingsSection = SettingsSection.DISPLAY) {
    val context = LocalContext.current
    var section by rememberSaveable { mutableStateOf(com.cockpitf30.ui.components.DemoTour.settingsSection ?: SettingsNav.take() ?: initialSection) }
    // El modo demo pasa por todas las secciones.
    val demoSection = com.cockpitf30.ui.components.DemoTour.settingsSection
    androidx.compose.runtime.LaunchedEffect(demoSection) { demoSection?.let { section = it } }
    val first = remember { FocusRequester() }
    InitialFocus(first)

    TriangleBackground(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Ajustes") {
                Text("v${installedVersion(context)}", style = MaterialTheme.typography.labelLarge, color = Cockpit.TextDim)
            }
            Row(
                Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                Column(Modifier.width(400.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsSection.entries.forEachIndexed { i, s ->
                        SectionTab(
                            s, s == section,
                            Modifier.fillMaxWidth().weight(1f).let { if (i == 0) it.focusRequester(first) else it },
                        ) { section = s }
                    }
                }
                // Cada sección empieza arriba del todo.
                val profileVersion by VoiceAssistant.profileVersion.collectAsStateWithLifecycle()
                key(section, profileVersion) {
                    // Modo demo: las filas se resaltan por turnos enseñando el cambio, sin guardarlo.
                    val demoRows = remember { DemoRows() }
                    LaunchedEffect(demoSection) {
                        if (demoSection == null) return@LaunchedEffect
                        kotlinx.coroutines.delay(450)
                        val n = demoRows.count
                        if (n == 0) return@LaunchedEffect
                        val total = (com.cockpitf30.ui.components.DemoTour.step?.seconds ?: 5) * 1000L - 900L
                        val per = (total / n).coerceIn(220L, 700L)
                        try {
                            for (i in 0 until n) {
                                com.cockpitf30.ui.components.DemoTour.settingsFlip = i
                                kotlinx.coroutines.delay(per)
                            }
                        } finally {
                            com.cockpitf30.ui.components.DemoTour.settingsFlip = -1
                        }
                    }
                    androidx.compose.runtime.CompositionLocalProvider(LocalDemoRows provides demoRows.takeIf { demoSection != null }) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(section.title, style = numeric(30, FontWeight.Medium), color = Cockpit.Text)
                        if (section == SettingsSection.ASSISTANT || section == SettingsSection.DRIVING || section == SettingsSection.ALERTS || section == SettingsSection.MAPS) {
                            val who = remember(profileVersion) { com.cockpitf30.system.Profiles.current(context).name }
                            if (who.isNotBlank()) Text("Ajustes de $who: cada conductor tiene los suyos.", style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim)
                        }
                        when (section) {
                            SettingsSection.DISPLAY -> DisplaySettings()
                            SettingsSection.ASSISTANT -> AssistantSettings()
                            SettingsSection.USERS -> UserSettings()
                            SettingsSection.DRIVING -> DrivingSettings(onOpen)
                            SettingsSection.ALERTS -> AlertSettings()
                            SettingsSection.RADIO -> RadioSettings(onOpen)
                            SettingsSection.MAPS -> MapsSettings()
                            SettingsSection.SYSTEM -> SystemSettings(onOpen)
                        }
                    }
                    }
                }
            }
        }
    }
}

/** Botón de sección de la columna izquierda. */
@Composable
private fun SectionTab(s: SettingsSection, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    FocusTile(onClick = onClick, selected = selected, modifier = modifier) { focused ->
        Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            // Barra de acento a la izquierda de la sección abierta.
            Canvas(Modifier.width(4.dp).fillMaxHeight(0.5f)) {
                if (selected) drawRoundRect(Cockpit.BlueLight, cornerRadius = CornerRadius(2.dp.toPx()))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, style = MaterialTheme.typography.titleMedium, color = if (selected || focused) Cockpit.Text else Cockpit.Text.copy(alpha = 0.85f), maxLines = 1)
                Text(s.hint, style = MaterialTheme.typography.labelMedium, color = Cockpit.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("›", style = MaterialTheme.typography.titleLarge, color = if (selected) Cockpit.BlueLight else Cockpit.TextDim)
        }
    }
}
