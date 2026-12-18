package com.cockpitf30.assistant

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import java.time.LocalTime

// Usuarios en el asistente: saludo, perfil cargado, cambiar de conductor y sus preferencias.

/** «Buenos días, Luis. Te reconozco la voz. Ajusto tu perfil: …», con los ajustes ya cargados. */
internal fun VoiceAssistant.welcome(name: String, how: String = ""): String {
    val h = java.time.LocalTime.now().hour
    val hello = when (h) { in 6..12 -> "Buenos días"; in 13..20 -> "Buenas tardes"; else -> "Buenas noches" }
    val st = settings()
    val copilot = if (st.copilotEnabled) "copiloto activado" else "copiloto desactivado"
    return "$hello, $name. ${how.let { if (it.isBlank()) "" else "$it " }}Ajusto tu perfil: humor al ${st.assistantHumor} por ciento y $copilot."
}

/** Lo que se guarda en memoria se vuelve a leer del perfil que acaba de entrar. */
internal fun VoiceAssistant.loadProfileState() {
    Personality.userName = com.cockpitf30.system.Profiles.callName(com.cockpitf30.system.Profiles.current(app))
    _humor.value = settings().assistantHumor
    Personality.recent.load(settings().assistantRecentLines)
    com.cockpitf30.ui.theme.DriveModes.load(app)
    com.cockpitf30.radio.Radio.reloadProfile()
    copilotMemory.said.clear()
    // La voz, la velocidad y el «interrumpir» son de cada conductor: se aplican ya.
    runCatching { applyVoice() }
    com.cockpitf30.system.PanelTuning.loadLook(app)
    com.cockpitf30.ui.components.AmbientLight.reload()
    profileVersion.value++
    if (audioJob?.isActive == true && _state.value.phase != AssistantPhase.ANSWERING) startAudio(quiet = true)
}

/**
 * Ajustes › Usuarios: pasa al perfil [name] (o lo crea si no existe, con «Nuevo conductor»).
 * Ya no se hace por voz: «soy …» creaba usuarios con cualquier palabra mal entendida.
 */
internal fun VoiceAssistant.switchUser(name: String): String {
    com.cockpitf30.system.DriverId.answered = true
    saveRecent()
    val r = com.cockpitf30.system.Profiles.switchTo(app, name)
    val now = com.cockpitf30.system.Profiles.current(app)
    loadProfileState()
    com.cockpitf30.system.DriverId.greeting.value = com.cockpitf30.system.DriverId.Greeting(now.id, now.name, now.capi, com.cockpitf30.system.DriverId.How.SAID)
    val key = if (com.cockpitf30.system.CarKey.has(app, now.id)) "" else " Si quieres que te reconozca al arrancar, asocia tu llave en Ajustes, Usuarios."
    return when (r) {
        com.cockpitf30.system.ProfileSwitch.SAME -> welcome(now.name)
        com.cockpitf30.system.ProfileSwitch.SWITCHED -> welcome(now.name) + key
        com.cockpitf30.system.ProfileSwitch.CREATED -> "Encantado, $name. He creado tu perfil, con los ajustes de fábrica.$key"
        com.cockpitf30.system.ProfileSwitch.NAMED -> if (now.capi) "Encantado, $name. Eres el primero, así que tienes el rol Zeus.$key" else "Encantado, $name.$key"
    }
}

internal fun VoiceAssistant.listUsers(): String {
    val all = com.cockpitf30.system.Profiles.list(app).filter { it.name.isNotBlank() }
    val cur = com.cockpitf30.system.Profiles.current(app)
    if (all.isEmpty()) return "Aún no hay usuarios. Te abro Ajustes, Usuarios: cada conductor va con su llave del coche."
    if (all.size == 1) return "Solo te conozco a ti, ${all[0].name}."
    val names = all.map { it.name }
    val list = names.dropLast(1).joinToString(", ") + " y " + names.last()
    return "Hay ${all.size} usuarios: $list. Ahora conduce ${cur.name.ifBlank { "alguien sin nombre" }}."
}

internal fun VoiceAssistant.whoIsCapi(): String {
    val capi = com.cockpitf30.system.Profiles.capi(app)?.takeIf { it.name.isNotBlank() }
        ?: return "Aún no hay Zeus. El primero que me diga su nombre lo será."
    val cur = com.cockpitf30.system.Profiles.current(app)
    return if (capi.id == cur.id) "El rol Zeus es tuyo, ${capi.name}. Mi creador, nada menos."
    else "El rol Zeus es de ${capi.name}. Es quien me creó, y su cuenta no se toca."
}

/** «¿Qué preferencias tiene Luis?»: lo más importante de su perfil, dicho corto. */
internal fun VoiceAssistant.userPrefs(name: String?): String {
    val cur = com.cockpitf30.system.Profiles.current(app)
    val p = if (name == null) cur else com.cockpitf30.system.Profiles.find(app, name)
        ?: return "No tengo ningún usuario que se llame $name."
    val v = com.cockpitf30.system.Profiles.values(app, p.id)
    val s = com.cockpitf30.system.Profiles.summary(v).toMap()
    val who = if (p.id == cur.id) "Tú tienes" else "${p.name.ifBlank { "Ese perfil" }} tiene"
    val role = if (p.capi) " Y tiene el rol Zeus." else ""
    return "$who el humor al ${s["Humor"]}, voz ${s["Voz"]?.lowercase()}, copiloto ${s["Copiloto"]?.lowercase()}, " +
        "avisos en ruta: ${s["Avisos en ruta"]?.lowercase()}, y pantalla ${s["Pantalla"]?.lowercase()}.$role " +
        "El detalle está en Ajustes, Usuarios."
}

private fun VoiceAssistant.profileBack(name: String): String {
    val st = settings()
    val copilot = if (st.copilotEnabled) "copiloto activado" else "copiloto desactivado"
    return "Hola de nuevo, $name. He cargado tus ajustes: humor al ${st.assistantHumor} por ciento y $copilot."
}
