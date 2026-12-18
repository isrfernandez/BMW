package com.cockpitf30.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.cockpitf30.assistant.VoiceAssistant
import com.cockpitf30.ui.theme.Cockpit

// Ajustes › Usuarios: conductores, su llave, el PIN de Zeus y los diálogos de texto y PIN.

/**
 * Usuarios: cada conductor con sus preferencias guardadas y su llave; se puede crear, pasar a otro o borrarlo (el
 * borrado pide confirmar con un segundo toque). Al arrancar, la llave elige el conductor. Por voz solo
 * «¿qué usuarios hay?».
 */
@Composable
internal fun UserSettings() {
    val ctx = LocalContext.current
    val profiles = remember { com.cockpitf30.system.Profiles.list(ctx) }
    val current = remember { com.cockpitf30.system.Profiles.current(ctx) }
    SettingGroup("Conductores") {
        Labels(
            "Cada conductor tiene sus propios ajustes y Athoox recuerda quién condujo el último.",
            "Al arrancar te reconoce por la llave del coche: asocia la tuya aquí abajo, en «Tu llave». Los conductores se crean y se cambian aquí (ya no por voz). Al perfil de Zeus se entra con su llave o con su PIN.",
            true, Modifier.fillMaxWidth(),
        )
        var adding by remember { mutableStateOf(false) }
        ActionRow("Nuevo conductor", "Crea un perfil con los ajustes de fábrica y pasa a él. Luego asocia su llave.", "Crear") { adding = true }
        if (adding) TextDialog("Nombre del nuevo conductor", "", onDismiss = { adding = false }, keyboard = androidx.compose.ui.text.input.KeyboardType.Text) { v ->
            val n = v.trim().split(Regex("\\s+")).joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            when {
                n.length < 2 -> "Escribe un nombre."
                com.cockpitf30.system.Profiles.find(ctx, n) != null -> "Ya hay un conductor con ese nombre."
                else -> { adding = false; VoiceAssistant.selectUser(ctx, n, trusted = true); null }
            }
        }
    }
    // Cambiar el nombre del perfil actual (si el reconocedor entendió mal, o el de Zeus quiere otro).
    SettingGroup("Tu nombre") {
        var name by remember { mutableStateOf(current.name) }
        var editing by remember { mutableStateOf(false) }
        ActionRow(name.ifBlank { "Sin nombre" }, "Es como te llama Athoox y el nombre de tu perfil." + if (current.capi) " Tienes el rol Zeus." else "", "Cambiar") { editing = true }
        if (editing) TextDialog("Tu nombre", name, onDismiss = { editing = false }, keyboard = androidx.compose.ui.text.input.KeyboardType.Text) { v ->
            val n = v.trim().split(Regex("\\s+")).joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            when {
                n.length < 2 -> "Escribe un nombre."
                !com.cockpitf30.system.Profiles.rename(ctx, n) -> "Ya hay otro conductor con ese nombre."
                else -> { name = n; editing = false; VoiceAssistant.renamed(ctx); null }
            }
        }
    }
    if (current.name.isNotBlank()) KeyOf(ctx, current)
    var pinFor by remember { mutableStateOf<com.cockpitf30.system.Profile?>(null) }
    pinFor?.let { target ->
        PinDialog("PIN de Zeus para usar su perfil", listOf("PIN"), onDismiss = { pinFor = null }) { v ->
            when (com.cockpitf30.system.Profiles.checkPin(ctx, v[0])) {
                null -> { pinFor = null; VoiceAssistant.selectUser(ctx, target.name, trusted = true); null }
                com.cockpitf30.system.CapiDelete.LOCKED -> { com.cockpitf30.ui.components.AmbientLight.alarm(); "Demasiados intentos. Bloqueado." }
                else -> { com.cockpitf30.ui.components.AmbientLight.alarm(2_500); "PIN incorrecto." }
            }
        }
    }
    (listOf(current) + profiles.filter { it.id != current.id }).forEach { p ->
        val isCurrent = p.id == current.id
        val title = p.name.ifBlank { "Sin nombre" } + (if (p.capi) " · Zeus" else "") + if (isCurrent) " · conduce ahora" else ""
        SettingGroup(title) {
            val prefs = remember(p.id) { com.cockpitf30.system.Profiles.summary(com.cockpitf30.system.Profiles.values(ctx, p.id)) }
            prefs.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(k, style = MaterialTheme.typography.bodyLarge, color = Cockpit.TextDim, modifier = Modifier.width(300.dp))
                    Text(v, style = MaterialTheme.typography.bodyLarge, color = Cockpit.Text)
                }
            }
            if (p.capi && isCurrent) {
                CapiControls(ctx)
            } else if (p.capi) {
                val pin = com.cockpitf30.system.Profiles.hasPin(ctx)
                if (p.name.isNotBlank()) ActionRow("Usar este perfil", if (pin) "Pide el PIN de Zeus." else "Carga sus ajustes.", "Usar") {
                    if (pin) pinFor = p else VoiceAssistant.selectUser(ctx, p.name)
                }
                ActionRow("Borrar usuario", "Cuenta protegida: solo Zeus puede borrarla, con su PIN.", "Borrar") {
                    VoiceAssistant.refuseCapiDelete(ctx)
                }
            } else if (!isCurrent) {
                if (p.name.isNotBlank()) ActionRow("Usar este perfil", "Carga sus ajustes.", "Usar") {
                    VoiceAssistant.selectUser(ctx, p.name)
                }
                var confirm by remember(p.id) { mutableStateOf(false) }
                ActionRow(
                    "Borrar usuario",
                    if (confirm) "Se borrarán sus ajustes. Pulsa otra vez para confirmar." else "Borra el perfil y todos sus ajustes. Los viajes y el mantenimiento del coche no se tocan.",
                    if (confirm) "Confirmar" else "Borrar",
                ) { if (confirm) VoiceAssistant.deleteUserFromSettings(ctx, p.id) else confirm = true }
            } else if (profiles.size > 1) {
                Labels("Para borrar este perfil, cambia antes a otro conductor.", null, false, Modifier.fillMaxWidth())
            }
        }
    }
}

/** La llave del coche del conductor actual: con ella le reconoce al arrancar. */
@Composable
private fun KeyOf(ctx: android.content.Context, me: com.cockpitf30.system.Profile) {
    var has by remember(me.id) { mutableStateOf(com.cockpitf30.system.CarKey.has(ctx, me.id)) }
    var note by remember { mutableStateOf<String?>(null) }
    SettingGroup("Tu llave, ${com.cockpitf30.system.Profiles.callName(me)}") {
        ActionRow(
            "Llave del coche",
            note ?: if (has) "Asociada. Al arrancar con ella, Athoox pasa a tu perfil. Si cambias de llave, arranca con la nueva y pulsa Cambiar."
            else "Sin asociar. Arranca el coche con tu llave y pulsa Asociar: desde entonces, al arrancar con ella, Athoox sabrá que eres tú.",
            if (has) "Cambiar" else "Asociar",
        ) {
            if (com.cockpitf30.system.CarKey.associate(ctx, me.id)) {
                has = true
                val twin = com.cockpitf30.system.CarKey.indistinguishableFrom(ctx, me.id)
                note = if (twin != null) "Ojo: esta llave da la misma huella que la de ${twin.name}. La caja del coche no las distingue, así que al arrancar con cualquiera de las dos Athoox preguntará de quién es."
                else "Asociada a la llave de este arranque. Si la pulsas en otros arranques con la misma llave, Athoox aprende mejor qué datos la identifican."
            }
            else note = "Aún no llegan los datos de la caja del coche. Espera unos segundos con el contacto puesto y vuelve a pulsar."
        }
        if (has) com.cockpitf30.system.CarKey.indistinguishableFrom(ctx, me.id)?.let { twin ->
            Labels("La huella de tu llave es igual que la de ${twin.name}: la caja no distingue las dos llaves.", null, false, Modifier.fillMaxWidth())
        }
        if (has) ActionRow("Quitar la llave", null, "Quitar") { com.cockpitf30.system.CarKey.forget(ctx, me.id); has = false; note = null }
    }
}

/** El Capi conduciendo: su PIN y el borrado de su propia cuenta. */
@Composable
private fun CapiControls(ctx: android.content.Context) {
    var dialog by remember { mutableStateOf<String?>(null) }
    val hasPin = remember(dialog) { com.cockpitf30.system.Profiles.hasPin(ctx) }
    val scope = rememberCoroutineScope()
    var keyLabel by remember { mutableStateOf(com.cockpitf30.system.PhoneKey.registered(ctx)) }
    var keyNote by remember { mutableStateOf<String?>(null) }
    // Segundo factor: el móvil del Capi conectado por Bluetooth.
    ActionRow(
        "Móvil llave",
        keyNote ?: (keyLabel?.let { "$it. Para borrar tu cuenta tiene que estar conectado, además del PIN." }
            ?: "Ninguno. Conecta tu móvil por Bluetooth y pulsa Registrar: será la llave para borrar tu cuenta."),
        if (keyLabel == null) "Registrar" else "Cambiar",
    ) {
        scope.launch {
            val phones = com.cockpitf30.system.PhoneKey.connected(ctx)
            val first = phones.firstOrNull()
            keyNote = if (first != null && com.cockpitf30.system.PhoneKey.register(ctx, first)) {
                keyLabel = first.label; null
            } else "No veo ningún móvil conectado. Si el teléfono está conectado y aun así no sale, esta radio no deja verlo: entonces vale solo el PIN."
        }
    }
    ActionRow(
        "PIN de Zeus",
        if (hasPin) "Protege tu cuenta: hace falta para borrarla. Se teclea aquí, nunca en voz alta." else "Aún no tienes PIN. Sin él nadie puede borrar tu cuenta, ni siquiera tú.",
        if (hasPin) "Cambiar" else "Crear",
    ) { dialog = "pin" }
    ActionRow("Borrar mi cuenta", "Pide tu PIN y tu móvil llave conectado. El rol Zeus pasa al conductor más antiguo, o al primero que se presente si no queda nadie.", "Borrar") {
        if (!hasPin) { dialog = "pin"; return@ActionRow }
        scope.launch {
            if (com.cockpitf30.system.PhoneKey.present(ctx)) { keyNote = null; dialog = "delete" }
            else {
                com.cockpitf30.ui.components.AmbientLight.alarm(3_000)
                keyNote = "Para borrar tu cuenta conecta antes tu móvil llave ($keyLabel) por Bluetooth."
            }
        }
    }
    when (dialog) {
        "pin" -> PinDialog(
            title = if (hasPin) "Cambiar el PIN" else "Crear el PIN de Zeus",
            fields = if (hasPin) listOf("PIN actual", "PIN nuevo (4 a 8 cifras)", "Repite el PIN nuevo") else listOf("PIN (4 a 8 cifras)", "Repite el PIN"),
            onDismiss = { dialog = null },
        ) { v ->
            val (old, new, again) = if (hasPin) Triple(v[0], v[1], v[2]) else Triple(null, v[0], v[1])
            when {
                !com.cockpitf30.system.Profiles.validPin(new) -> "El PIN tiene que tener de 4 a 8 cifras."
                new != again -> "Los dos PIN no coinciden."
                hasPin && com.cockpitf30.system.Profiles.lockLeftMs(ctx) > 0 -> "Demasiados intentos. Espera unos minutos."
                !com.cockpitf30.system.Profiles.setPin(ctx, new, old) -> "El PIN actual no es correcto."
                else -> {
                    dialog = null
                    // Si aún no hay llave, el móvil conectado ahora se queda como llave.
                    if (keyLabel == null) scope.launch {
                        com.cockpitf30.system.PhoneKey.connected(ctx).firstOrNull()?.let { if (com.cockpitf30.system.PhoneKey.register(ctx, it)) keyLabel = it.label }
                    }
                    null
                }
            }
        }
        "delete" -> PinDialog(
            title = "Borrar la cuenta de Zeus",
            fields = listOf("Tu PIN"),
            onDismiss = { dialog = null },
        ) { v ->
            when (com.cockpitf30.system.Profiles.deleteCapi(ctx, v[0])) {
                com.cockpitf30.system.CapiDelete.OK -> { dialog = null; VoiceAssistant.capiDeleted(ctx); null }
                com.cockpitf30.system.CapiDelete.LOCKED -> {
                    com.cockpitf30.ui.components.AmbientLight.alarm()
                    "Demasiados intentos. Bloqueado ${(com.cockpitf30.system.Profiles.lockLeftMs(ctx) / 60_000 + 1)} min."
                }
                com.cockpitf30.system.CapiDelete.WRONG_PIN -> { com.cockpitf30.ui.components.AmbientLight.alarm(2_500); "PIN incorrecto." }
                com.cockpitf30.system.CapiDelete.NO_PIN -> "Crea antes tu PIN."
                com.cockpitf30.system.CapiDelete.NOT_CAPI -> "Solo Zeus puede hacer esto."
            }
        }
    }
}

/** Diálogo con una casilla de texto. [onConfirm] devuelve el error o null si vale. */
@Composable
internal fun TextDialog(
    title: String, initial: String, onDismiss: () -> Unit,
    keyboard: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Email,
    onConfirm: (String) -> String?,
) {
    var value by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = value, onValueChange = { value = it.take(80) }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboard),
                )
                error?.let { Text(it, color = Cockpit.Alert, style = MaterialTheme.typography.labelLarge) }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { error = onConfirm(value) }) { Text("Guardar") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Diálogo con [fields] casillas de PIN (cifras ocultas). [onConfirm] devuelve el error o null si vale. */
@Composable
internal fun PinDialog(title: String, fields: List<String>, onDismiss: () -> Unit, onConfirm: (List<String>) -> String?) {
    val values = remember { mutableStateListOf(*Array(fields.size) { "" }) }
    var error by remember { mutableStateOf<String?>(null) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                fields.forEachIndexed { i, label ->
                    androidx.compose.material3.OutlinedTextField(
                        value = values[i],
                        onValueChange = { v -> values[i] = v.filter { it.isDigit() }.take(8) },
                        label = { Text(label) },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                    )
                }
                error?.let { Text(it, color = Cockpit.Alert, style = MaterialTheme.typography.labelLarge) }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { error = onConfirm(values.toList()) }) { Text("Aceptar") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
