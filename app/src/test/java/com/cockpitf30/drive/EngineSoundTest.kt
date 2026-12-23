package com.cockpitf30.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineSoundTest {
    @Test
    fun paradoAlRalentiNoSuena() {
        assertEquals(0f, EngineSound.gainFor(850f, 0f, moving = false))
    }

    @Test
    fun alPisarSuenaMasQueConstante() {
        val cruise = EngineSound.gainFor(2000f, 0f, moving = true)
        val push = EngineSound.gainFor(2000f, 1f, moving = true)
        assertTrue(cruise > 0f)
        assertTrue(push > cruise * 2)
        assertTrue(EngineSound.gainFor(4000f, 1f, true) <= 1f)
    }

    @Test
    fun cargaPorVueltasOVelocidad() {
        assertEquals(0f, EngineSound.loadFor(-500f, 0f))
        assertEquals(1f, EngineSound.loadFor(3000f, 0f))
        // Al cambiar de marcha caen las vueltas pero la velocidad sigue subiendo: sigue «pisando».
        assertTrue(EngineSound.loadFor(-2000f, 5f) > 0.5f)
    }

    @Test
    fun pruebaSubeYVuelveAlRalenti() {
        val (start, _) = EngineSound.testCurve(0)
        val (top, _) = EngineSound.testCurve(2600)
        val (end, _) = EngineSound.testCurve(7000)
        assertEquals(850f, start)
        assertTrue(top > 4000f)
        assertEquals(850f, end)
    }

    /**
     * Renderiza el acelerón de prueba de cada estilo a build/engine-sound (un WAV por estilo) (para escucharlo en
     * el PC) y comprueba que no satura ni se queda mudo.
     */
    @Test
    fun cadaEstiloSuenaSinSaturar() {
        val sr = 48000
        val block = 256
        val dir = java.io.File("build/engine-sound").apply { mkdirs() }
        for (style in listOf(EngineSound.Style.SPORT4, EngineSound.Style.INLINE6, EngineSound.Style.V8)) {
            for (pops in listOf(false, true)) {
                val voice = EngineSound.Voice(sr, seed = 7)
                val eng = EngineSound.ENGINES.getValue(style)
                val out = ArrayList<Float>()
                val buf = FloatArray(block)
                var t = 0.0
                while (t < 7.0) {
                    val ms = (t * 1000).toLong()
                    val (r, k) = EngineSound.testCurve(ms)
                    val (r2, k2) = EngineSound.testCurve(ms + 50)
                    val slope = (r2 - r) * 20f
                    val load = EngineSound.loadFor(slope, (k2 - k) * 20f)
                    if (voice.rpm < 1f) voice.rpm = r
                    voice.render(buf, block, eng, r, load, 0.8f * EngineSound.gainFor(r, load, true), slope, pops)
                    buf.forEach { out += it }
                    t += block.toDouble() / sr
                }
                assertTrue("$style sin NaN", out.none { it.isNaN() })
                val clipped = out.count { kotlin.math.abs(it) >= 0.999f }
                assertTrue("$style satura en $clipped muestras", clipped < out.size / 1000)
                val rms = kotlin.math.sqrt(out.subList(sr * 2, sr * 3).map { it * it }.average())
                assertTrue("$style suena (rms $rms)", rms > 0.02)
                writeWav(java.io.File(dir, "${style.name.lowercase()}${if (pops) "_petardeo" else ""}.wav"), out, sr)
            }
        }
    }

    private fun writeWav(f: java.io.File, s: List<Float>, sr: Int) {
        val data = java.nio.ByteBuffer.allocate(s.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        s.forEach { data.putShort((it.coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
        val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + s.size * 2).put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(sr).putInt(sr * 2).putShort(2).putShort(16)
        h.put("data".toByteArray()).putInt(s.size * 2)
        f.writeBytes(h.array() + data.array())
    }
}
