package com.cockpitf30.assistant

import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GoogleBeepTest {
    private val c: Context = ApplicationProvider.getApplicationContext()
    private val am = c.getSystemService(AudioManager::class.java)
    private var volume
        get() = am.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
        set(v) = am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, v, 0)

    @Before fun clean() { GoogleBeep.restore(c); volume = 5 }

    @Test fun bajaYDevuelve() {
        GoogleBeep.hush(c); assertEquals(1, volume)
        GoogleBeep.hush(c) // otra escucha seguida: no se olvida del volumen bueno
        GoogleBeep.restore(c); assertEquals(5, volume)
        volume = 3; GoogleBeep.restore(c); assertEquals(3, volume)
    }

    @Test fun mandaElConductorSiLoCambia() {
        GoogleBeep.hush(c); volume = 4
        GoogleBeep.restore(c); assertEquals(4, volume)
    }

    @Test fun silenciadoSeQuedaSilenciado() {
        volume = 0
        GoogleBeep.hush(c); GoogleBeep.restore(c); assertEquals(0, volume)
    }
}
