package com.cockpitf30.assistant

import android.content.Context
import com.cockpitf30.system.AppSettings
import com.cockpitf30.system.PanelTuning
import com.cockpitf30.ui.screens.SettingsSection

/** Un ajuste que se puede cambiar por voz. */
enum class VoiceSetting(val label: String) {
    BRIGHTNESS("el brillo"), NIGHT_BRIGHTNESS("el brillo con luces"), CONTRAST("el contraste"), COLOR("el color"),
    VOICE_RATE("la velocidad de mi voz"), VOICE_PITCH("el tono de mi voz"), VOICE_VOLUME("el volumen de mi voz"),
    BARGE_IN("que me interrumpas hablando"), FOLLOW_UP("la conversación seguida"), SPEAKS("las respuestas en voz alta"),
    ROBOT_VOICE("la voz de robot"), BRIEFING("el resumen al arrancar"), TRIP_SUMMARY("el resumen al terminar el viaje"),
    AMBIENT("la luz ambiente"), MINI_COCKPIT("el mini cockpit"), START_SOUND("el sonido de arranque"),
    SHIFT("el indicador de cambio de marcha"), LISTEN_OUTSIDE("escucharte con Maps delante"), DUCK_RADIO("bajar la radio cuando hablo"),
}

enum class SettingOp { ON, OFF, UP, DOWN, SET, QUERY }

/**
 * Ajustes por voz: «sube el brillo», «brillo al 60», «habla más despacio», «voz más grave»,
 * «activa interrumpir», «desactiva la luz ambiente», «abre los ajustes de voz»…
 * El análisis es puro (tests) y [apply] lo aplica y devuelve lo que se dice.
 */
object VoiceSettings {
    private val ON_WORDS = arrayOf("activa", "activar", "enciende", "encender", "pon ", "ponme", "quiero", "deja que", "dejame", "permite", "que pueda", "vuelve a", "habilita")
    private val OFF_WORDS = arrayOf("desactiva", "desactivar", "apaga", "apagar", "quita", "quitar", "no quiero", "sin ", "que no", "no me", "deshabilita", "deja de", "para de", "fuera")
    private val UP_WORDS = arrayOf("sube", "subir", "subelo", "mas ", "aumenta", "aumentar", "incrementa", "pon mas", "un poco mas")
    private val DOWN_WORDS = arrayOf("baja", "bajar", "bajalo", "menos", "reduce", "reducir", "disminuye", "quita un poco")

    /** null si la frase no es un ajuste. [t] ya normalizado (sin tildes, minúsculas). */
    fun parse(t: String, has: (Array<out String>) -> Boolean, number: (String) -> Int?): Command? {
        fun h(vararg k: String) = has(k)
        fun toggle(key: VoiceSetting): Command.Setting = when {
            h(*OFF_WORDS) -> Command.Setting(key, SettingOp.OFF)
            h(*ON_WORDS) -> Command.Setting(key, SettingOp.ON)
            else -> Command.Setting(key, SettingOp.QUERY)
        }
        fun level(key: VoiceSetting, after: String): Command.Setting {
            val n = number(t.substringAfter(after))
            return when {
                h("maximo", "al tope", "a tope", "del todo") && !h("minimo") -> Command.Setting(key, SettingOp.SET, 100)
                h("minimo") -> Command.Setting(key, SettingOp.SET, 0)
                n != null -> Command.Setting(key, SettingOp.SET, n)
                h(*DOWN_WORDS) -> Command.Setting(key, SettingOp.DOWN)
                h(*UP_WORDS) -> Command.Setting(key, SettingOp.UP)
                else -> Command.Setting(key, SettingOp.QUERY)
            }
        }

        // «Abre los ajustes de voz», «ajustes de pantalla», «configuración de usuarios».
        if (h("ajustes", "ajuste", "configuracion", "opciones")) {
            val section = when {
                h("voz", "asistente", "athoox", "hola") -> SettingsSection.ASSISTANT
                h("pantalla", "brillo", "iluminacion", "color", "contraste") -> SettingsSection.DISPLAY
                h("conduccion", "copiloto", "briefing") -> SettingsSection.DRIVING
                h("avisos", "alertas", "radares") -> SettingsSection.ALERTS
                h("radio", "emisora", "musica") -> SettingsSection.RADIO
                h("maps", "mapa", "navegacion", "mini cockpit") -> SettingsSection.MAPS
                h("sistema", "botones", "bateria") -> SettingsSection.SYSTEM
                else -> null
            }
            if (section != null && !h("preferencias de", "tiene ")) return Command.OpenSettings(section)
        }

        // Brillo (el de la radio) y brillo con luces.
        if (h("brillo")) {
            return if (h("con luces", "con las luces", "de noche", "nocturno", "por la noche")) level(VoiceSetting.NIGHT_BRIGHTNESS, "brillo")
            else level(VoiceSetting.BRIGHTNESS, "brillo")
        }
        if (h("pantalla") && h("mas clara", "mas oscura", "mas luminosa", "mas brillante")) {
            return Command.Setting(VoiceSetting.BRIGHTNESS, if (h("mas oscura")) SettingOp.DOWN else SettingOp.UP)
        }
        if (h("contraste")) return level(VoiceSetting.CONTRAST, "contraste")
        if (h("saturacion") || (h("colores", "color de la pantalla", "color de athoox") && h("vivo", "vivos", "apagado", "apagados", "sube", "baja", "mas", "menos"))) {
            return if (h("apagado", "apagados")) Command.Setting(VoiceSetting.COLOR, SettingOp.DOWN)
            else if (h("vivo", "vivos")) Command.Setting(VoiceSetting.COLOR, SettingOp.UP)
            else level(VoiceSetting.COLOR, if (h("saturacion")) "saturacion" else "color")
        }

        // La voz: velocidad, tono y volumen.
        if (h("habla mas rapido", "habla mas deprisa", "hablas muy despacio", "hablas muy lento", "habla mas ligero")) return Command.Setting(VoiceSetting.VOICE_RATE, SettingOp.UP)
        if (h("habla mas despacio", "habla mas lento", "hablas muy rapido", "hablas muy deprisa", "habla mas pausado")) return Command.Setting(VoiceSetting.VOICE_RATE, SettingOp.DOWN)
        if (h("velocidad de la voz", "velocidad de tu voz", "velocidad de voz", "velocidad al hablar")) return level(VoiceSetting.VOICE_RATE, "voz")
        if (h("voz mas grave", "voz mas profunda", "habla mas grave")) return Command.Setting(VoiceSetting.VOICE_PITCH, SettingOp.DOWN)
        if (h("voz mas aguda", "habla mas agudo")) return Command.Setting(VoiceSetting.VOICE_PITCH, SettingOp.UP)
        if (h("tono de la voz", "tono de tu voz", "tono de voz")) return level(VoiceSetting.VOICE_PITCH, "voz")
        if (h("habla mas alto", "habla mas fuerte", "no te oigo bien", "te oigo muy bajo", "sube tu voz", "sube tu volumen")) return Command.Setting(VoiceSetting.VOICE_VOLUME, SettingOp.UP)
        if (h("habla mas bajo", "habla mas bajito", "hablas muy alto", "baja tu voz", "baja tu volumen", "no grites")) return Command.Setting(VoiceSetting.VOICE_VOLUME, SettingOp.DOWN)
        if (h("volumen de la voz", "volumen de tu voz", "volumen del asistente", "volumen de athoox")) return level(VoiceSetting.VOICE_VOLUME, "volumen")

        // Interruptores.
        if (h("interrumpir", "interrumpirte", "interrumpas", "interrupcion", "interrupciones", "cortarte hablando", "cortarte cuando hablas")) {
            // «No me dejes interrumpirte» / «que no te pueda interrumpir» = apagar; «déjame interrumpirte» = encender.
            return toggle(VoiceSetting.BARGE_IN)
        }
        if (h("conversacion seguida", "seguir escuchando", "sigue escuchando despues", "escucha despues de contestar")) return toggle(VoiceSetting.FOLLOW_UP)
        if (h("en voz alta") && h("respuesta", "respuestas", "responde", "contesta", "contestes", "respondas")) return toggle(VoiceSetting.SPEAKS)
        if (h("solo en pantalla") && h("responde", "contesta", "respuestas")) return Command.Setting(VoiceSetting.SPEAKS, SettingOp.OFF)
        if (h("voz de robot", "voz robotica", "voz tars", "voz de tars", "voz de maquina")) return toggle(VoiceSetting.ROBOT_VOICE)
        if (h("briefing", "resumen al arrancar", "resumen de inicio", "resumen al empezar")) { if (h(*ON_WORDS, *OFF_WORDS)) return toggle(VoiceSetting.BRIEFING) }
        if (h("resumen del viaje", "resumen de viaje", "resumen al llegar", "resumen al terminar", "resumen de conduccion")) { if (h(*ON_WORDS, *OFF_WORDS)) return toggle(VoiceSetting.TRIP_SUMMARY) }
        if (h("luz ambiente", "luz ambiental", "luces ambiente", "luz de ambiente")) return toggle(VoiceSetting.AMBIENT)
        if (h("mini cockpit", "minicockpit", "mini cokpit", "cockpit flotante", "barra flotante")) return toggle(VoiceSetting.MINI_COCKPIT)
        if (h("sonido de arranque", "sonido de inicio", "sonido al arrancar", "musica de inicio")) return toggle(VoiceSetting.START_SOUND)
        if (h("indicador de cambio", "aviso de cambio de marcha", "aviso de cambio", "indicador de marcha")) return toggle(VoiceSetting.SHIFT)
        if (h("escuchame con maps", "escuchar con maps", "escucha con maps", "escuchar fuera de la app", "escucha fuera de la app", "escucharme fuera")) return toggle(VoiceSetting.LISTEN_OUTSIDE)
        if (h("baja la radio cuando hables", "bajar la radio cuando hablas", "bajes la radio cuando hables", "atenuar la radio", "atenua la radio")) return toggle(VoiceSetting.DUCK_RADIO)
        return null
    }

    private fun onOff(v: Boolean) = if (v) "activado" else "desactivado"

    /** Aplica el ajuste y devuelve la frase. [openBrightness] abre el control de brillo de la radio. */
    fun apply(ctx: Context, c: Command.Setting, onVoiceChanged: () -> Unit, onListenChanged: () -> Unit): String {
        val st = AppSettings(ctx)
        fun step(cur: Int, delta: Int, min: Int, max: Int, set: Int? = null): Int = when (c.op) {
            SettingOp.UP -> cur + delta
            SettingOp.DOWN -> cur - delta
            SettingOp.SET -> set ?: cur
            else -> cur
        }.coerceIn(min, max)
        fun flag(cur: Boolean, write: (Boolean) -> Unit, label: String = c.key.label): String {
            if (c.op == SettingOp.QUERY) return "Ahora mismo tengo ${label} ${onOff(cur)}."
            val on = c.op != SettingOp.OFF
            if (on == cur) return "Ya lo tenía ${onOff(cur)}."
            write(on)
            return "Hecho: ${label} ${onOff(on)}."
        }
        return when (c.key) {
            VoiceSetting.BRIGHTNESS -> {
                val cur = PanelTuning.brightness(ctx)
                if (c.op == SettingOp.QUERY) return cur?.let { "El brillo está al $it por ciento." } ?: "No puedo leer el brillo de la radio."
                if (!PanelTuning.canWrite(ctx)) {
                    PanelTuning.openSystemDialog(ctx)
                    return "Para cambiar el brillo por voz necesito el permiso de Android «Modificar ajustes del sistema»: lo das en Ajustes, Pantalla. De momento te abro el control de brillo."
                }
                val v = step(cur ?: 50, 15, 10, 100, c.value?.coerceIn(10, 100))
                if (PanelTuning.setBrightness(ctx, v)) "Brillo al $v por ciento." else "La radio no me deja cambiar el brillo."
            }
            VoiceSetting.NIGHT_BRIGHTNESS -> {
                val cur = PanelTuning.nightLevel(ctx) ?: return "Esta radio no me deja tocar el brillo con luces."
                if (c.op == SettingOp.QUERY) return "Con las luces puestas, el brillo está a $cur."
                val v = step(cur, 10, 5, 100, c.value)
                if (PanelTuning.setNightLevel(ctx, v)) "Brillo con luces a $v." else "La radio no ha aceptado el cambio."
            }
            VoiceSetting.CONTRAST -> {
                val cur = PanelTuning.look.value.contrast
                if (c.op == SettingOp.QUERY) return "El contraste está a $cur. Cien es como se diseñó."
                val v = step(cur, 10, PanelTuning.CONTRAST_MIN, PanelTuning.CONTRAST_MAX, c.value?.let { if (it == 0) PanelTuning.CONTRAST_MIN else it })
                PanelTuning.setLook(ctx, contrast = v); "Contraste a $v."
            }
            VoiceSetting.COLOR -> {
                val cur = PanelTuning.look.value.saturation
                if (c.op == SettingOp.QUERY) return "El color está a $cur. Cien es como se diseñó."
                val v = step(cur, 15, PanelTuning.SAT_MIN, PanelTuning.SAT_MAX, c.value?.let { if (it == 0) PanelTuning.SAT_MIN else it })
                PanelTuning.setLook(ctx, saturation = v); "Color a $v."
            }
            VoiceSetting.VOICE_RATE -> {
                val cur = st.assistantSpeechRate
                if (c.op == SettingOp.QUERY) return "Hablo al $cur por ciento de velocidad."
                val v = step(cur, 10, 50, 200, c.value?.coerceAtLeast(50))
                st.assistantSpeechRate = v; onVoiceChanged()
                if (v > cur) "Vale, hablo un poco más rápido." else if (v < cur) "Vale, más despacio." else "Ya estoy en el límite."
            }
            VoiceSetting.VOICE_PITCH -> {
                val cur = st.assistantPitch
                if (c.op == SettingOp.QUERY) return "Mi tono está al $cur por ciento."
                val v = step(cur, 8, 50, 150, c.value?.coerceAtLeast(50))
                st.assistantPitch = v; onVoiceChanged()
                if (v < cur) "Así, más grave." else if (v > cur) "Así, más agudo." else "Ya estoy en el límite."
            }
            VoiceSetting.VOICE_VOLUME -> {
                val cur = st.assistantVolume
                if (c.op == SettingOp.QUERY) return "Mi volumen está al $cur por ciento."
                val v = step(cur, 15, 10, 150, c.value?.coerceAtLeast(10))
                st.assistantVolume = v
                if (v > cur) "¿Mejor así?" else if (v < cur) "Vale, más bajito." else "Ya estoy en el límite."
            }
            VoiceSetting.BARGE_IN -> flag(st.assistantVoiceOver, { st.assistantVoiceOver = it; onListenChanged() }, "lo de interrumpirme hablando")
            VoiceSetting.FOLLOW_UP -> flag(st.assistantFollowUp, { st.assistantFollowUp = it })
            VoiceSetting.SPEAKS -> flag(st.assistantSpeaks, { st.assistantSpeaks = it })
            VoiceSetting.ROBOT_VOICE -> flag(st.assistantRobotVoice, { st.assistantRobotVoice = it; onVoiceChanged() })
            VoiceSetting.BRIEFING -> flag(st.briefing, { st.briefing = it })
            VoiceSetting.TRIP_SUMMARY -> flag(st.tripSummary, { st.tripSummary = it })
            VoiceSetting.AMBIENT -> flag(com.cockpitf30.ui.components.AmbientLight.enabled(ctx), { com.cockpitf30.ui.components.AmbientLight.set(ctx, it) })
            VoiceSetting.MINI_COCKPIT -> flag(st.miniCockpit, {
                st.miniCockpit = it
                if (it && !com.cockpitf30.overlay.MiniCockpit.canShow(ctx)) com.cockpitf30.overlay.MiniCockpit.requestPermission(ctx)
            })
            VoiceSetting.START_SOUND -> flag(st.startSound, { st.startSound = it })
            VoiceSetting.SHIFT -> flag(st.shiftIndicator, { st.shiftIndicator = it })
            VoiceSetting.LISTEN_OUTSIDE -> flag(st.listenOutsideApp, { st.listenOutsideApp = it; com.cockpitf30.service.VehicleService.start(ctx) })
            VoiceSetting.DUCK_RADIO -> flag(st.radioDuckAssistant, { st.radioDuckAssistant = it })
        }
    }
}
