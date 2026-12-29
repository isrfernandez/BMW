package com.cockpitf30.ui.screens

import android.view.KeyEvent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.input.IDriveInput
import com.cockpitf30.input.KnobFunction
import com.cockpitf30.system.AppSettings
import com.cockpitf30.system.BatteryOptimization
import com.cockpitf30.ui.theme.Cockpit

// Ajustes › Sistema: lanzador, botones del iDrive, batería, «Aligerar la radio» y Diagnóstico.

@Composable
internal fun SystemSettings(onOpen: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val settings = remember { AppSettings(ctx) }
    SettingGroup("Pantalla de inicio") {
        val isHome = remember { isDefaultHome(ctx) }
        ActionRow(
            "Lanzador de la radio",
            if (isHome) "Athoox es la pantalla de inicio." else "La pantalla de inicio es otra app.",
            "Elegir",
        ) { chooseHome(ctx) }
        ActionRow("Lanzador de serie (BMW)", "Abre el de fábrica sin cambiar el de inicio.", "Abrir") { openStockLauncher(ctx) }
    }
    SettingGroup("Botones del iDrive") {
        val learning by IDriveInput.learning.collectAsStateWithLifecycle()
        var learned by remember { mutableStateOf(IDriveInput.learned) }
        // Cuando se aprende una tecla, el mapa cambia fuera de Compose: lo releemos.
        LaunchedEffect(learning) { learned = IDriveInput.learned }
        ChoiceRow(
            "Enseñar un botón",
            if (learning != null) "Pulsa ahora en el iDrive el botón para «${learning!!.label}»… (toca otra vez para cancelar)"
            else "Elige una función y pulsa en el iDrive el botón que quieras para ella.",
            KnobFunction.entries.map { it.label }, KnobFunction.entries.indexOf(learning),
        ) {
            val f = KnobFunction.entries[it]
            IDriveInput.startLearning(if (learning == f) null else f)
        }
        val note by IDriveInput.learnNote.collectAsStateWithLifecycle()
        note?.let { Hint(it) }
        if (learned.isEmpty()) Hint("Girar, empujar, OK y Atrás funcionan de serie. Enseña un botón solo si alguno no responde.")
        else {
            learned.forEach { (from, to) -> Hint("${KeyEvent.keyCodeToString(from)} → ${KnobFunction.ofKeyCode(to)?.label ?: KeyEvent.keyCodeToString(to)}") }
            ActionRow("Borrar botones aprendidos", null, "Borrar") {
                IDriveInput.learned = emptyMap()
                settings.knobKeys = emptyMap()
                learned = emptyMap()
            }
        }
    }
    SettingGroup("Batería") {
        var ok by remember { mutableStateOf(BatteryOptimization.isIgnoring(ctx)) }
        // Al volver del diálogo de Android refrescamos el estado.
        LifecycleResumeEffect(Unit) {
            ok = BatteryOptimization.isIgnoring(ctx)
            onPauseOrDispose {}
        }
        ActionRow(
            "Funcionar en segundo plano",
            if (ok) "Android no cierra la app para ahorrar batería ✓" else "Android puede cerrar la app para ahorrar batería.",
            if (ok) "Hecho" else "Permitir",
        ) { BatteryOptimization.request(ctx) }
    }
    if (com.cockpitf30.system.Profiles.current(ctx).capi) RadioSlimSettings()
    SettingGroup("Acerca de") {
        if (com.cockpitf30.system.Profiles.current(ctx).capi) {
            ActionRow("Athoox ${installedVersion(ctx)}", "Información técnica, datos del CAN, informe para depurar y modo demo.", "Diagnóstico ›") {
                onOpen(Screen.DIAGNOSTICS)
            }
        } else Labels("Athoox ${installedVersion(ctx)}", "Diagnóstico y modo demo: solo para Zeus.", true, Modifier.fillMaxWidth())
    }
}

/**
 * «Aligerar la radio» (solo Zeus): apaga apps de fábrica a través del servicio del coche, que es
 * quien tiene permiso para deshabilitarlas. Todo es reversible desde aquí mismo.
 */
@Composable
private fun RadioSlimSettings() {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var states by remember { mutableStateOf<List<com.cockpitf30.system.RadioSlim.State>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    suspend fun reload() {
        states = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.cockpitf30.system.RadioSlim.states(ctx) }
    }
    LaunchedEffect(Unit) { reload() }
    SettingGroup("Aligerar la radio") {
        Hint("Apaga apps de fábrica que Athoox ya sustituye para que la radio vaya más suelta. Lo hace el propio servicio del coche y se puede volver a encender aquí cuando quieras.")
        val list = states
        when {
            list == null -> Hint("Mirando qué apps tiene la radio…")
            list.isEmpty() -> Hint("No se ha encontrado ninguna app de fábrica que se pueda apagar desde aquí.")
            else -> list.forEach { st ->
                val working = busy == st.item.key
                ToggleRow(
                    st.item.label,
                    when {
                        working -> "Aplicando…"
                        st.enabled -> st.item.note
                        else -> "Desactivada. ${st.item.note}"
                    },
                    st.enabled,
                    enabled = busy == null,
                ) { on ->
                    if (busy != null) return@ToggleRow
                    busy = st.item.key
                    scope.launch {
                        message = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.cockpitf30.system.RadioSlim.set(ctx, st.item, on) }
                        // La radio aplica el cambio enseguida, pero no avisa: se vuelve a mirar un par de veces.
                        for (i in 0 until 5) {
                            kotlinx.coroutines.delay(600)
                            reload()
                            if (states?.firstOrNull { it.item.key == st.item.key }?.enabled == on) break
                        }
                        busy = null
                    }
                }
            }
        }
        message?.let { Hint(it) }
        Hint("Los launchers alternativos y las herramientas de MediaTek no los gestiona la radio: esos solo se quitan por ADB desde el PC.")
    }
}

/** ¿Es Cockpit la app de inicio (HOME) por defecto? */
private fun isDefaultHome(context: android.content.Context): Boolean {
    val home = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
    return context.packageManager.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == context.packageName
}

/**
 * Abre el ajuste de Android para elegir la app de inicio. Si la radio no lo tiene, los de apps
 * por defecto, y como último recurso la ficha de Cockpit (allí «Borrar valores predeterminados»).
 */
private fun chooseHome(context: android.content.Context) {
    val tries = listOf(
        android.content.Intent(android.provider.Settings.ACTION_HOME_SETTINGS),
        android.content.Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
        android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + context.packageName)),
    )
    for (i in tries) {
        if (runCatching { context.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
    android.widget.Toast.makeText(context, "La radio no deja abrir el ajuste de pantalla de inicio", android.widget.Toast.LENGTH_LONG).show()
}

/** Abre el lanzador BMW de serie de la radio (o cualquier otro lanzador instalado que no sea Cockpit). */
private fun openStockLauncher(context: android.content.Context) {
    val pm = context.packageManager
    val home = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
    val others = pm.queryIntentActivities(home, 0).map { it.activityInfo }.filter { it.packageName != context.packageName && it.packageName != "com.android.settings" }
    val target = others.firstOrNull { it.packageName == "com.bmw1.launcher2" } ?: others.firstOrNull()
    if (target == null) {
        android.widget.Toast.makeText(context, "No hay otro lanzador instalado", android.widget.Toast.LENGTH_LONG).show()
        return
    }
    runCatching {
        context.startActivity(android.content.Intent(home).setClassName(target.packageName, target.name).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
