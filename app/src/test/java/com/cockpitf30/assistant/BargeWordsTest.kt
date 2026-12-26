package com.cockpitf30.assistant

import com.cockpitf30.ui.screens.Screen
import com.cockpitf30.ui.theme.DriveModes
import com.cockpitf30.ui.theme.UiStyle
import com.cockpitf30.ui.theme.VideoScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BargeWordsTest {
    @Test fun palabrasQueLaCortan() {
        for (w in listOf("vale, vale", "déjalo", "ya está bien", "para", "cancela")) assertEquals(w, VoiceCommands.Barge.STOP, VoiceCommands.bargeAction(w))
        for (w in listOf("espera", "espérate", "un momento")) assertEquals(w, VoiceCommands.Barge.HOLD, VoiceCommands.bargeAction(w))
        // Todo lo que se reconoce en medio de su eco tiene que hacer algo.
        for (t in listOf("la torre espera del siglo", "un momento", "dejalo", "vale vale", "ya esta bien"))
            assertTrue(t, VoiceCommands.stopKinds(t).any { VoiceCommands.bargeAction(it) != null })
    }

    @Test fun distingueTuVozDeSuEco() {
        val own = "El monte Athos es una montaña del norte de Grecia, hogar de veinte monasterios ortodoxos."
        assertTrue(VoiceCommands.foreignSpeech("cuánto falta para llegar", own))
        assertFalse(VoiceCommands.foreignSpeech("montaña del norte de grecia", own))
        assertFalse(VoiceCommands.foreignSpeech("veinte monasterio ortodoxo", own))
        assertFalse(VoiceCommands.foreignSpeech("[unk] hum", own))
        assertFalse(VoiceCommands.foreignSpeech("", own))
    }

    @Test fun pantallaPrincipalEsElInicio() {
        for (t in listOf("pantalla principal", "ve a la pantalla principal", "inicio")) assertEquals(t, Command.Open(Screen.HOME), VoiceCommands.parse(t))
    }

    @Test fun alActualizarSeConservaElVideoQueSeVeia() {
        assertEquals(VideoScene.IDRIVE, DriveModes.savedScene(null, "ADVANCED", UiStyle.IDRIVE))
        assertEquals(VideoScene.ADVANCED, DriveModes.savedScene(null, "ADVANCED", UiStyle.ATHOOX))
        assertEquals(VideoScene.ORIGINAL, DriveModes.savedScene(null, null, UiStyle.ATHOOX))
        assertEquals(VideoScene.ADVANCED, DriveModes.savedScene("ADVANCED", null, UiStyle.IDRIVE))
    }
}
