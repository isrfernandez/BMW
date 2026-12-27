package com.cockpitf30.assistant

import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.cockpitf30.system.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.After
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

    private val scope = CoroutineScope(Job())
    private var music
        get() = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        set(v) = am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)

    @Before fun clean() {
        GoogleBeep.restore(c); volume = 5; music = 9
        c.getSharedPreferences("google_beep", Context.MODE_PRIVATE).edit().clear().commit()
        AppSettings(c).hushGoogleBeep = true
    }

    @After fun end() = scope.cancel()

    @Test fun elMultimediaVuelveAntesDeHablar() {
        assertEquals(GoogleBeep.CUE_AFTER_MS, GoogleBeep.hush(c, scope))
        assertEquals(0, music)
        GoogleBeep.voiceBack(c); assertEquals(9, music); assertEquals(1, volume)
        GoogleBeep.closing(c, scope); assertEquals(0, music)
        GoogleBeep.restore(c); assertEquals(9, music); assertEquals(5, volume)
    }

    @Test fun siElPitidoVaPorNotificacionesLaMusicaNoSeToca() {
        c.getSharedPreferences("google_beep", Context.MODE_PRIVATE).edit().putStringSet("vistos", setOf("10")).commit()
        assertEquals(0L, GoogleBeep.hush(c, scope)); assertEquals(9, music); assertEquals(1, volume)
        GoogleBeep.closing(c, scope); assertEquals(9, music)
        GoogleBeep.restore(c)
    }

    @Test fun apagadoNoTocaNada() {
        AppSettings(c).hushGoogleBeep = false
        GoogleBeep.hush(c, scope); assertEquals(5, volume); assertEquals(9, music)
    }

    @Test fun bajaYDevuelve() {
        GoogleBeep.hush(c, scope); assertEquals(1, volume)
        GoogleBeep.hush(c, scope) // otra escucha seguida: no se olvida del volumen bueno
        GoogleBeep.restore(c); assertEquals(5, volume)
        volume = 3; GoogleBeep.restore(c); assertEquals(3, volume)
    }

    @Test fun mandaElConductorSiLoCambia() {
        GoogleBeep.hush(c, scope); volume = 4
        GoogleBeep.restore(c); assertEquals(4, volume)
    }

    @Test fun silenciadoSeQuedaSilenciado() {
        volume = 0
        GoogleBeep.hush(c, scope); GoogleBeep.restore(c); assertEquals(0, volume)
    }
}
