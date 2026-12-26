package com.cockpitf30.ui.components

import com.cockpitf30.assistant.Command
import com.cockpitf30.assistant.InfoTopic
import com.cockpitf30.assistant.VoiceCommands
import com.cockpitf30.ui.screens.Screen
import com.cockpitf30.ui.screens.SettingsSection
import com.cockpitf30.vehicle.source.DemoDrive
import com.cockpitf30.vehicle.telemetry.DragResult
import com.cockpitf30.vehicle.telemetry.DragTest
import com.cockpitf30.vehicle.telemetry.DragTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoTourTest {

    @Test
    fun wholeTourFitsInFourMinutes() {
        assertTrue("dura ${DemoTour.totalSeconds} s", DemoTour.totalSeconds <= DemoTour.MAX_SECONDS)
    }

    @Test
    fun everyScreenAndSettingsSectionIsShown() {
        val screens = DemoTour.steps.map { it.screen }.toSet()
        // Vehículo abre el iDrive original: no es una pantalla de la app.
        // CARDS es el Inicio partido del diseño de pantalla completa: la demo ya enseña el Inicio.
        Screen.entries.filter { it != Screen.VEHICLE && it != Screen.CARDS }.forEach { assertTrue("falta $it", it in screens) }
        val sections = DemoTour.steps.mapNotNull { it.section }.toSet()
        assertEquals(SettingsSection.entries.toSet(), sections)
        // Las tres vistas del centro del cuadro.
        assertEquals(setOf(-1, 0, 1), DemoTour.steps.mapNotNull { it.clusterPage }.toSet())
    }

    @Test
    fun elTemaDiurnoSeVeTambienDeNoche() {
        val day = DemoTour.steps.filter { it.daylight == true }
        assertTrue(day.isNotEmpty() && day.all { it.mode == com.cockpitf30.ui.theme.DriveMode.NORMAL })
    }

    @Test
    fun demoQuestionsAreUnderstood() {
        assertEquals(Command.Info(InfoTopic.RANGE), VoiceCommands.parse(DemoTour.ASK_RANGE))
        assertEquals(Command.Info(InfoTopic.FUEL_NEAR), VoiceCommands.parse(DemoTour.ASK_FUEL))
        assertEquals(Command.Chat("fact"), VoiceCommands.parse(DemoTour.ASK_CHAT))
        assertTrue(VoiceCommands.parse(DemoTour.ASK_EAT) is Command.Stays)
        assertEquals(Command.Info(InfoTopic.WEATHER), VoiceCommands.parse(DemoTour.ASK_WEATHER))
        assertEquals(Command.QuizStart, VoiceCommands.parse(DemoTour.ASK_QUIZ))
        assertTrue(VoiceCommands.parse(DemoTour.ASK_SLEEP).let { it is Command.Stays && com.cockpitf30.nav.StayKind.SLEEP in it.kinds })
        assertEquals(Command.Nearby, VoiceCommands.parse(DemoTour.ASK_NEARBY))
        assertEquals(Command.Passenger(listOf(DemoTour.PASSENGER)), VoiceCommands.parse(DemoTour.ASK_PASSENGER))
        assertEquals(Command.PassengerLeft(listOf(DemoTour.PASSENGER)), VoiceCommands.parse(DemoTour.ASK_PASSENGER_BYE))
        assertEquals(2, com.cockpitf30.assistant.Quiz.match(listOf("Madrid", "Lisboa", "Roma"), "tres"))
        assertEquals(Command.Info(InfoTopic.WIND), VoiceCommands.parse("¿de dónde sopla el viento?"))
        assertEquals(Command.Info(InfoTopic.WIND), VoiceCommands.parse("¿tenemos viento en contra?"))
    }

    @Test
    fun launchSetsAllThreeMarks() {
        // Como en la demo: parado 1,5 s y la salida a fondo, con el límite de aceleración de DemoSource.
        val marks = ArrayList<DragResult>()
        val timer = DragTimer { marks += it }
        var v = 0f
        var t = 0f
        while (t < 1.5f) { timer.feed(t, 0f); t += 0.05f }
        var s = 0f
        while (s <= DemoTour.LAUNCH_SECONDS + 1f) {
            v = DemoDrive.approach(v, DemoTour.launchKmh(s))
            timer.feed(t, v)
            t += 0.05f; s += 0.05f
        }
        val byTest = marks.associateBy { it.test }
        assertEquals(DragTest.entries.toSet(), byTest.keys)
        assertEquals(7.2f, byTest.getValue(DragTest.ZERO_100).seconds, 0.3f)
        assertTrue(byTest.getValue(DragTest.QUARTER_400).seconds in 14f..17.5f)
    }
}
