package com.cockpitf30.ui.screens

import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.system.AppSettings
import com.cockpitf30.ui.theme.DriveMode
import com.cockpitf30.ui.theme.DriveModes
import com.cockpitf30.ui.theme.DayTheme
import com.cockpitf30.ui.theme.TextSize
import com.cockpitf30.ui.theme.UiStyle
import com.cockpitf30.ui.theme.HomeLayout
import com.cockpitf30.ui.theme.NightDetector

// Ajustes › Pantalla e iluminación: modo de color, legibilidad, luz ambiente, brillo y color del panel.

@Composable
internal fun DisplaySettings() {
    val ctx = LocalContext.current
    val settings = remember { AppSettings(ctx) }
    PanelSettings()
    SettingGroup("Modo de color") {
        ChoiceRow(
            "Colores de la pantalla",
            "Normal azul, Sport rojo y Night ámbar. También desde Rendimiento o por voz («modo sport»).",
            DriveMode.entries.map { it.label }, DriveModes.selected.ordinal,
        ) { DriveModes.select(ctx, DriveMode.entries[it]) }
        ChoiceRow(
            "Night automático",
            "Con Normal elegido, pasa a Night cuando oscurece. Ahora: ${NightDetector.reason}",
            listOf("No", "Al anochecer", "Anochecer y faros"),
            when {
                !DriveModes.autoNight -> 0
                DriveModes.nightWithHeadlights -> 2
                else -> 1
            },
        ) {
            DriveModes.setAutoNight(ctx, it > 0)
            if (it > 0) DriveModes.setNightWithHeadlights(ctx, it == 2)
        }
    }
    SettingGroup("Legibilidad") {
        ChoiceRow(
            "Diseño de la pantalla",
            "Pantalla completa: sin la fila de tarjetas de abajo, el cuadro se ve más grande. Las tarjetas se abren con el botón Home; desde cualquier pantalla, Home vuelve al cuadro.",
            HomeLayout.entries.map { it.label }, DriveModes.homeLayout.ordinal,
        ) { DriveModes.setHomeLayout(ctx, HomeLayout.entries[it]) }
        ChoiceRow(
            "Estilo visual",
            "Athoox: tarjetas de metal y cristal. iDrive: obsidiana, cristal y oro, y tarjetas con borde de color. El vídeo se elige debajo.",
            UiStyle.entries.map { it.label }, DriveModes.uiStyle.ordinal,
        ) { DriveModes.setUiStyle(ctx, UiStyle.entries[it]) }
        ChoiceRow(
            "Vídeo",
            "La intro, el fondo de la vista Athoox y el logo del botón Home. Vale cualquiera con los dos estilos. La intro se ve al arrancar o con «Ver la intro».",
            com.cockpitf30.ui.theme.VideoScene.entries.map { it.label }, DriveModes.videoScene.ordinal,
        ) { DriveModes.setVideoScene(ctx, com.cockpitf30.ui.theme.VideoScene.entries[it]) }
        ChoiceRow(
            "Modo diurno",
            "Fondos claros y letra oscura para leer a pleno sol. Automático: de día sí, al oscurecer pasa a Night. También por voz («modo diurno»).",
            DayTheme.entries.map { it.label }, DriveModes.dayTheme.ordinal,
        ) { DriveModes.setDayTheme(ctx, DayTheme.entries[it]) }
        ChoiceRow(
            "Tamaño de letra",
            "Agranda todos los textos de la app para leerlos conduciendo.",
            TextSize.entries.map { it.label }, DriveModes.textSize.ordinal,
        ) { DriveModes.setTextSize(ctx, TextSize.entries[it]) }
    }
    SettingGroup("Iluminación") {
        val glow = com.cockpitf30.ui.components.AmbientLight.enabled(ctx)
        ToggleRow("Luz ambiente", "Halo de color en los bordes de la pantalla, como la luz ambiente del coche.", glow) {
            com.cockpitf30.ui.components.AmbientLight.set(ctx, it)
        }
    }
}

/**
 * Brillo y color: lo que de verdad cambia algo en esta radio (ver [com.cockpitf30.system.PanelTuning]).
 * El brillo es el de Android (con permiso), el «brillo con luces» el de la radio, y el contraste y el
 * color son los de Athoox.
 */
@Composable
private fun PanelSettings() {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val P = com.cockpitf30.system.PanelTuning
    var canWrite by remember { mutableStateOf(P.canWrite(ctx)) }
    var bright by remember { mutableStateOf(P.brightness(ctx)) }
    var night by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val look by P.look.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        night = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { P.nightLevel(ctx) }
        // Al volver de la pantalla del permiso.
        while (true) { kotlinx.coroutines.delay(1500); canWrite = P.canWrite(ctx); bright = P.brightness(ctx) }
    }
    SettingGroup("Brillo y color") {
        if (canWrite) {
            val b = bright ?: 50
            StepperRow("Brillo de la pantalla", "El de la radio. También por voz: «sube el brillo», «brillo al 60».", "$b %",
                onMinus = { P.setBrightness(ctx, b - 10); bright = P.brightness(ctx) },
                onPlus = { P.setBrightness(ctx, b + 10); bright = P.brightness(ctx) })
        } else {
            ActionRow("Brillo de la pantalla", "Para cambiarlo desde aquí y por voz, Android pide permiso: «Modificar ajustes del sistema» para Athoox.", "Permitir") {
                if (!P.askPermission(ctx)) message = "Esta radio no abre esa pantalla. Usa el control de brillo de la radio."
            }
            ActionRow("Control de brillo de la radio", "La barra de brillo del sistema.", "Abrir") {
                if (!P.openSystemDialog(ctx)) message = "Esta radio no deja abrir su control de brillo desde otra app."
            }
        }
        night?.let { n ->
            StepperRow("Brillo con las luces puestas", "El que pone la radio al encender las luces del coche. De fábrica, 30.", "$n",
                onMinus = { scope.launch { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { P.setNightLevel(ctx, n - 5) }; night = P.nightLevel(ctx) } },
                onPlus = { scope.launch { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { P.setNightLevel(ctx, n + 5) }; night = P.nightLevel(ctx) } })
        }
        StepperRow("Contraste de Athoox", "Negros más hondos y letras más marcadas. 100 = sin tocar.", "${look.contrast}",
            onMinus = { P.setLook(ctx, contrast = look.contrast - 5) }, onPlus = { P.setLook(ctx, contrast = look.contrast + 5) })
        StepperRow("Color de Athoox", "Más vivo o más apagado. 100 = sin tocar.", "${look.saturation}",
            onMinus = { P.setLook(ctx, saturation = look.saturation - 10) }, onPlus = { P.setLook(ctx, saturation = look.saturation + 10) })
        if (!look.neutral) ActionRow("Contraste y color", "Vuelve a como se diseñó.", "Restaurar") { P.setLook(ctx, 100, 100) }
        var lightVideo by remember { mutableStateOf(AppSettings(ctx).athooxVideoLight) }
        ToggleRow("Vídeo de Athoox fluido", "Recomendado en la radio: el vídeo va directo a la pantalla, con menos trabajo para la radio. Al hablar solo salen los rayos (sin destello del cristal) y al deslizar de página aparece al pararse. Con el contraste o el color cambiados no se aplica.", lightVideo) {
            lightVideo = it; AppSettings(ctx).athooxVideoLight = it; AppSettings(ctx).video60Bad = false; com.cockpitf30.ui.components.AthooxVideoMode.bad60.value = false; com.cockpitf30.ui.components.AthooxVideoMode.light.value = it
        }
        Hint("La nitidez y el contraste del propio panel los fija la radio al encender (configuración de fábrica) y ninguna app los puede cambiar.")
        message?.let { Hint(it) }
    }
}
