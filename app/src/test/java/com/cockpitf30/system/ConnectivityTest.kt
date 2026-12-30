package com.cockpitf30.system

import android.os.Bundle
import com.cockpitf30.assistant.Command
import com.cockpitf30.assistant.VoiceCommands
import com.cockpitf30.ui.screens.Screen
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ConnectivityTest {
    @Test
    fun `rayas de Wi-Fi por dBm`() {
        assertEquals(4, Connectivity.level(-50))
        assertEquals(3, Connectivity.level(-60))
        assertEquals(2, Connectivity.level(-75))
        assertEquals(1, Connectivity.level(-85))
        assertEquals(0, Connectivity.level(-95))
    }

    @Test
    fun `lista del Bluetooth de la radio en JSON`() {
        val l = Connectivity.devices("""[{"name":"iPhone de Israel","addr":"AA:BB:CC:DD:EE:01"},{"device_name":"Pixel","mac":"aa:bb:cc:dd:ee:02"}]""")
        assertEquals(listOf("iPhone de Israel", "Pixel"), l.map { it.name })
        assertEquals("AA:BB:CC:DD:EE:01", l[0].addr)
    }

    @Test
    fun `lista del Bluetooth de la radio en texto`() {
        val l = Connectivity.devices("iPhone,AA:BB:CC:DD:EE:01;Galaxy S23,11-22-33-44-55-66")
        assertEquals(listOf("iPhone", "Galaxy S23"), l.map { it.name })
        assertEquals("11:22:33:44:55:66", l[1].addr)
    }

    @Test
    fun `lista del Bluetooth de la radio en Bundle con arrays`() {
        val b = Bundle().apply {
            putStringArray("addr", arrayOf("AA:BB:CC:DD:EE:01", "AA:BB:CC:DD:EE:02"))
            putStringArray("name", arrayOf("iPhone", ""))
        }
        val l = Connectivity.devices(b)
        assertEquals(2, l.size)
        assertEquals("iPhone", l[0].name)
        assertEquals("AA:BB:CC:DD:EE:02", l[1].name)
    }

    @Test
    fun `lista de emparejados tal como la da la radio del coche`() {
        val l = Connectivity.devices(arrayOf("2|9812E0E7E3A6|Xiaomi 15T Pro", "4|001DA505080A|OBDII", "1|D893D40D60DE|Xiaomi 15T Pro", "3|A44BD5B3736D|Redmi Note 8 Pro"))
        assertEquals(listOf("Xiaomi 15T Pro", "OBDII", "Xiaomi 15T Pro", "Redmi Note 8 Pro"), l.map { it.name })
        assertEquals("D893D40D60DE", l[2].addr)
    }

    @Test
    fun `aparato encontrado al buscar y marca de parada`() {
        assertEquals(listOf(BtDev("Pixel", "A44BD5B3736D")), Connectivity.devices(arrayOf("A44BD5B3736D", "Pixel")))
        assertEquals(0, Connectivity.devices(arrayOf("stop", "stop")).size)
    }

    @Test
    fun `vacio o nulo no da aparatos`() {
        assertEquals(0, Connectivity.devices(null).size)
        assertEquals(0, Connectivity.devices("").size)
    }

    @Test
    fun `ordenes de voz abren Conexiones sin quitarle el GPS al mapa`() {
        assertEquals(Command.Open(Screen.CONNECTIONS), VoiceCommands.parse("abre el wifi"))
        assertEquals(Command.Open(Screen.CONNECTIONS), VoiceCommands.parse("bluetooth"))
        assertEquals(Command.Open(Screen.CONNECTIONS), VoiceCommands.parse("qué cobertura tengo"))
        assertEquals(Command.Open(Screen.CONNECTIONS), VoiceCommands.parse("conexiones"))
        assertEquals(Command.Maps, VoiceCommands.parse("abre el gps"))
    }
}
