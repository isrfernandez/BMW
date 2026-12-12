package com.cockpitf30.assistant

import com.cockpitf30.ui.screens.SettingsSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.0.61: lo de la prueba en el coche de la 1.0.60. */
class PolishTest {
    private fun p(s: String) = VoiceCommands.parse(s)

    @Test
    fun generalQuestionsOfferGoogleInsteadOfChatOrScreens() {
        listOf(
            "¿Cuál es el equipo de fútbol con más ligas?",
            "¿Quién inventó la bombilla?",
            "¿A qué hora cierra el museo del Prado?",
            "¿Cuál es la montaña con más altitud de España?",
            "oye, ¿cuántos habitantes tiene Cádiz?",
            "¿me puedes decir cuál es la capital de Australia?",
            "en qué año se fundó el Real Madrid",
        ).forEach { q -> assertTrue("$q -> ${p(q)}", p(q) is Command.Unknown) }
        // Las nuestras siguen siendo nuestras.
        assertEquals(Command.Info(InfoTopic.TIME), p("¿qué hora es?"))
        assertTrue(p("¿cuánta autonomía me queda?") is Command.Info)
        assertTrue(p("¿qué tal estás hoy?") is Command.Chat)
    }

    @Test
    fun settingsByVoice() {
        assertEquals(Command.Setting(VoiceSetting.BRIGHTNESS, SettingOp.UP), p("sube el brillo"))
        assertEquals(Command.Setting(VoiceSetting.BRIGHTNESS, SettingOp.SET, 60), p("pon el brillo al 60"))
        assertEquals(Command.Setting(VoiceSetting.BRIGHTNESS, SettingOp.DOWN), p("baja el brillo de la pantalla"))
        assertEquals(Command.Setting(VoiceSetting.NIGHT_BRIGHTNESS, SettingOp.DOWN), p("baja el brillo con las luces"))
        assertEquals(Command.Setting(VoiceSetting.VOICE_RATE, SettingOp.DOWN), p("habla más despacio"))
        assertEquals(Command.Setting(VoiceSetting.VOICE_RATE, SettingOp.UP), p("habla más rápido"))
        assertEquals(Command.Setting(VoiceSetting.VOICE_PITCH, SettingOp.DOWN), p("pon la voz más grave"))
        assertEquals(Command.Setting(VoiceSetting.VOICE_VOLUME, SettingOp.UP), p("habla más alto"))
        assertEquals(Command.Setting(VoiceSetting.BARGE_IN, SettingOp.ON), p("activa interrumpir"))
        assertEquals(Command.Setting(VoiceSetting.BARGE_IN, SettingOp.OFF), p("desactiva lo de interrumpirte"))
        assertEquals(Command.Setting(VoiceSetting.AMBIENT, SettingOp.OFF), p("apaga la luz ambiente"))
        assertEquals(Command.Setting(VoiceSetting.MINI_COCKPIT, SettingOp.ON), p("activa el mini cockpit"))
        assertEquals(Command.Setting(VoiceSetting.CONTRAST, SettingOp.UP), p("sube el contraste"))
        assertEquals(Command.Setting(VoiceSetting.ROBOT_VOICE, SettingOp.OFF), p("quita la voz de robot"))
        assertEquals(Command.OpenSettings(SettingsSection.ASSISTANT), p("abre los ajustes de voz"))
        assertEquals(Command.OpenSettings(SettingsSection.DISPLAY), p("abre los ajustes de pantalla"))
        // Lo de siempre no cambia.
        assertTrue(p("sube el volumen") !is Command.Setting)
        assertTrue(p("humor al 50 por ciento") is Command.Humor)
    }

    @Test
    fun mapsGuidanceIsRecognised() {
        listOf(
            "En 300 metros, gire a la derecha", "toma la segunda salida en la rotonda", "continúe recto por la A-4",
            "mantente a la izquierda", "has llegado a tu destino", "en dos kilómetros incorpórate a la autovía",
        ).forEach { assertTrue(it, VoiceCommands.looksLikeGuidance(it)) }
        listOf("pon la radio", "llévame a casa", "qué tiempo hace en Sevilla", "cuánto falta").forEach { assertFalse(it, VoiceCommands.looksLikeGuidance(it)) }
    }
}
