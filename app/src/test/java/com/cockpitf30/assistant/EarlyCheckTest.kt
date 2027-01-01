package com.cockpitf30.assistant

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class EarlyCheckTest {
    /** Escribe el número de cada bloque. Falla si lo usan dos hilos a la vez, que es lo que rompería el de verdad. */
    private class FakeEar(private val ms: Long = 0) : EarlyCheck.Ear {
        private val using = AtomicInteger()
        val heard = mutableListOf<Int>()
        var resets = 0
        var clash = false
        val busy get() = using.get() > 0
        var broken = false
        private fun <T> use(f: () -> T): T {
            if (using.incrementAndGet() > 1) clash = true
            try { if (ms > 0) Thread.sleep(ms); return f() } finally { using.decrementAndGet() }
        }
        override fun reset() = use { heard.clear(); resets++; Unit }
        override fun hear(block: ShortArray): String? = use {
            if (broken) error("roto")
            heard += block[0].toInt()
            // Cada 10 bloques cierra una frase, como hace Vosk en las pausas.
            if (heard.size == 10) heard.joinToString(" ").also { heard.clear() } else null
        }
        override fun finish(): String = use { if (broken) error("roto"); heard.joinToString(" ") }
    }

    private fun block(n: Int) = ShortArray(4) { n.toShort() }
    private val ears = mutableListOf<EarlyCheck>()
    private fun check(e: FakeEar) = EarlyCheck(e).also { ears += it }

    @After fun close() = ears.forEach { it.close {} }

    @Test
    fun `oye lo de antes y lo que sigue, en orden y sin perder nada`() {
        val e = FakeEar(ms = 2)
        val c = check(e)
        c.start((1..12).map(::block))
        (13..17).forEach { c.feed(block(it)) }
        assertEquals((1..17).joinToString(" "), c.finish())
        assertFalse(c.active)
        assertFalse(e.clash)
    }

    @Test
    fun `sin repaso en marcha no hay nada que dar y toca hacerlo a la antigua`() {
        val c = check(FakeEar())
        assertNull(c.finish())
        c.feed(block(1))
        assertNull(c.finish())
    }

    @Test
    fun `al dejarlo no se oye lo que quedaba y el reconocedor queda libre`() {
        val e = FakeEar(ms = 20)
        val c = check(e)
        c.start((1..30).map(::block))
        val t0 = System.nanoTime()
        c.stop()
        // 30 bloques a 20 ms serían 600 ms: solo se espera al que estaba a medias.
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 300)
        assertFalse(c.active)
        // Libre de verdad: usarlo ahora desde este hilo no choca.
        e.reset()
        Thread.sleep(50)
        assertTrue(e.heard.isEmpty())
        assertFalse(e.clash)
    }

    @Test
    fun `el repaso siguiente no arrastra nada del anterior`() {
        val c = check(FakeEar(ms = 1))
        c.start((1..11).map(::block))
        c.start(listOf(block(50)))
        c.feed(block(51))
        assertEquals("50 51", c.finish())
    }

    @Test
    fun `si se alarga demasiado se deja solo`() {
        val c = check(FakeEar())
        c.start(listOf(block(1)))
        repeat(EarlyCheck.MAX_BLOCKS - 1) { c.feed(block(2)) }
        assertTrue(c.active)
        c.feed(block(3))
        assertFalse(c.active)
        assertNull(c.finish())
    }

    @Test
    fun `al cerrar no se espera, y el reconocedor se cierra cuando ya no lo usa nadie`() {
        val e = FakeEar(ms = 30)
        val c = EarlyCheck(e)
        c.start((1..30).map(::block))
        val closed = CountDownLatch(1)
        var inUse = true
        val t0 = System.nanoTime()
        c.close { inUse = e.busy; closed.countDown() }
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 25)
        assertTrue(closed.await(300, TimeUnit.MILLISECONDS))
        assertFalse(inUse)
    }

    @Test
    fun `si el reconocedor falla no se rompe nada`() {
        val e = FakeEar().apply { broken = true }
        val c = check(e)
        c.start(listOf(block(1)))
        assertNull(c.finish())
        assertFalse(c.active)
        e.broken = false
        c.start(listOf(block(7)))
        assertEquals("7", c.finish())
    }
}
