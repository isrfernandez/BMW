package com.cockpitf30.input

import android.view.KeyEvent
import com.cockpitf30.input.NavAction.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KnobArrowsTest {
    /** Lo que sale de una serie de (pulsada, repetición). */
    private fun KnobArrows.send(a: NavAction, vararg keys: Pair<Boolean, Int>, taught: Boolean = false) = keys.mapNotNull { (down, rep) -> resolve(a, down, rep, taught) }

    @Test
    fun `girar llega como izquierda o derecha y pasa al siguiente o al anterior`() {
        val k = KnobArrows()
        assertEquals(listOf(NEXT), k.send(RIGHT, true to 0, false to 0))
        assertEquals(listOf(PREVIOUS), k.send(LEFT, true to 0, false to 0))
    }

    @Test
    fun `empujar llega con una repeticion y cuenta una sola vez`() {
        val k = KnobArrows()
        assertEquals(listOf(DOWN), k.send(DOWN, true to 0, true to 1, false to 0))
        assertEquals(listOf(UP), k.send(UP, true to 0, true to 1, false to 0))
        assertEquals(listOf(LEFT), k.send(LEFT, true to 0, true to 1, false to 0))
        assertEquals(listOf(RIGHT), k.send(RIGHT, true to 0, true to 1, false to 0))
    }

    @Test
    fun `una tecla enseñada como izquierda es izquierda`() {
        assertEquals(listOf(LEFT), KnobArrows().send(LEFT, true to 0, false to 0, taught = true))
    }

    @Test
    fun `soltar sin haber pulsado no hace nada`() = assertNull(KnobArrows().resolve(LEFT, false, 0))

    @Test
    fun `las flechas no se cambian por otra cosa al enseñar botones`() {
        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
        IDriveInput.learned = mapOf(300 to KeyEvent.KEYCODE_BACK)
        IDriveInput.startLearning(KnobFunction.UP)
        assertEquals(mapOf(300 to KeyEvent.KEYCODE_BACK), IDriveInput.learn(down))
        assertEquals("Ese gesto es «girar a la izquierda» y ya funciona de serie, así que no lo cambio.", IDriveInput.learnNote.value)
        IDriveInput.startLearning(KnobFunction.UP)
        IDriveInput.learn(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP))
        assertEquals("«Arriba» ya funciona de serie en tu mando: no hace falta enseñarlo.", IDriveInput.learnNote.value)
        assertEquals(mapOf(300 to 4), IDriveInput.clean(mapOf(300 to 4, KeyEvent.KEYCODE_DPAD_LEFT to KeyEvent.KEYCODE_DPAD_UP)))
        IDriveInput.learned = emptyMap()
    }

    @Test
    fun `Atras y OK tampoco se cambian por otra cosa`() {
        IDriveInput.learned = emptyMap()
        IDriveInput.startLearning(KnobFunction.UP)
        assertEquals(emptyMap<Int, Int>(), IDriveInput.learn(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertEquals("Ese gesto es «Atrás» y ya funciona de serie, así que no lo cambio.", IDriveInput.learnNote.value)
        IDriveInput.startLearning(KnobFunction.DOWN)
        assertEquals(emptyMap<Int, Int>(), IDriveInput.learn(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)))
        assertEquals("Ese gesto es «OK» y ya funciona de serie, así que no lo cambio.", IDriveInput.learnNote.value)
        // Lo que quedó guardado en la radio el 29-dic: Atrás hacía de Arriba.
        assertEquals(emptyMap<Int, Int>(), IDriveInput.clean(mapOf(KeyEvent.KEYCODE_BACK to KeyEvent.KEYCODE_DPAD_UP)))
    }
}
