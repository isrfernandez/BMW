package com.cockpitf30.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max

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
        for (style in listOf(EngineSound.Style.SPORT4, EngineSound.Style.INLINE6, EngineSound.Style.V8, EngineSound.Style.ELECTRIC, EngineSound.Style.LEGEND)) {
            for (pops in listOf(false, true)) {
                if (pops && (style == EngineSound.Style.ELECTRIC || style == EngineSound.Style.LEGEND)) continue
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
                    voice.render(buf, block, eng, r, k, load, 0.8f * EngineSound.styleGain(eng, r, load, true), slope, pops)
                    buf.forEach { out += it }
                    t += block.toDouble() / sr
                }
                assertTrue("$style sin NaN", out.none { it.isNaN() })
                val clipped = out.count { kotlin.math.abs(it) >= 0.999f }
                assertTrue("$style satura en $clipped muestras", clipped < out.size / 1000)
                // En pleno acelerón (de 1,2 a 2,2 s) suena; y en los motores, con cuerpo: casi toda la energía
                // entre 80 y 600 Hz (el gruñido), poca por encima de 1 kHz (el «mosquito» de la 1.0.122).
                val seg = out.subList(sr * 12 / 10, sr * 22 / 10)
                val rms = kotlin.math.sqrt(seg.map { it * it }.average())
                assertTrue("$style suena (rms $rms)", rms > 0.02)
                if (style != EngineSound.Style.ELECTRIC && style != EngineSound.Style.LEGEND) {
                    val (body, high) = bands(seg, sr)
                    assertTrue("$style con cuerpo (${(body * 100).toInt()} % entre 80 y 600 Hz)", body > 0.6)
                    assertTrue("$style sin mosquito (${(high * 100).toInt()} % sobre 1 kHz)", high < 0.08)
                }
                writeWav(java.io.File(dir, "${style.name.lowercase()}${if (pops) "_petardeo" else ""}.wav"), out, sr)
            }
        }
    }

    /** Parte de la energía entre 80 y 600 Hz y por encima de 1 kHz (DFT directa en bandas de 10 Hz). */
    private fun bands(x: List<Float>, sr: Int): Pair<Double, Double> {
        val n = 4800
        val s = x.subList(0, n)
        var body = 0.0; var high = 0.0; var total = 0.0
        var f = 20.0
        while (f < 4000.0) {
            var re = 0.0; var im = 0.0
            for (i in 0 until n) { val a = 2 * Math.PI * f * i / sr; re += s[i] * Math.cos(a); im += s[i] * Math.sin(a) }
            val e = re * re + im * im
            total += e
            if (f in 80.0..600.0) body += e
            if (f > 1000.0) high += e
            f += 10.0
        }
        return body / total to high / total
    }

    @Test
    fun electricoCalladoAVelocidadConstanteYArriba() {
        assertEquals(0f, EngineSound.electricGain(2000f, 0f, true))
        assertEquals(0f, EngineSound.electricGain(4000f, 1f, true))
        assertTrue(EngineSound.electricGain(2000f, 0.8f, true) > 0.5f)
    }

    @Test
    fun leyendaSoloAlAcelerar() {
        assertEquals(0f, EngineSound.musicGain(2500f, 0f, true))
        assertEquals(0f, EngineSound.musicGain(850f, 1f, true))
        assertTrue(EngineSound.musicGain(2500f, 0.8f, true) > 0.8f)
    }

    /** Un arranque de 0 a 90 km/h con cambios de marcha, 4 s a 90 y soltar: 20 s por estilo, para oírlo «de verdad». */
    @Test
    fun viajeDeVeinteSegundos() {
        val sr = 48000
        val block = 256
        val ratios = floatArrayOf(10.8f, 19.7f, 31.6f, 44.4f, 53.4f)
        fun at(t: Float): Pair<Float, Float> {
            val kmh = when { t < 1f -> 0f; t < 13f -> 90f * ((t - 1f) / 12f).let { it * (2 - it) }; else -> 90f - (t - 17f).coerceAtLeast(0f) * 4f }
            val gear = ratios.indexOfFirst { kmh * 1000f / it < 3200f }.let { if (it < 0) 4 else it }
            val rpm = if (kmh < 1f) 850f else max(1100f, kmh * 1000f / ratios[gear])
            return rpm to kmh
        }
        for (style in listOf(EngineSound.Style.LEGEND, EngineSound.Style.SPORT4, EngineSound.Style.ELECTRIC)) {
            val voice = EngineSound.Voice(sr, seed = 3)
            val eng = EngineSound.ENGINES.getValue(style)
            val out = ArrayList<Float>()
            val buf = FloatArray(block)
            var t = 0f
            while (t < 20f) {
                val (r, k) = at(t)
                val (r2, k2) = at(t + 0.05f)
                val slope = (r2 - r) * 20f
                val load = EngineSound.loadFor(slope, (k2 - k) * 20f)
                if (voice.rpm < 1f) voice.rpm = r
                voice.render(buf, block, eng, r, k, load, 0.8f * EngineSound.styleGain(eng, r, load, k > 2f || r > 1300f), slope, false)
                buf.forEach { out += it }
                t += block.toFloat() / sr
            }
            assertTrue("$style sin NaN", out.none { it.isNaN() })
            assertTrue("$style no satura", out.count { kotlin.math.abs(it) >= 0.999f } < out.size / 1000)
            writeWav(java.io.File("build/engine-sound", "viaje_${style.name.lowercase()}.wav").apply { parentFile?.mkdirs() }, out, sr)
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
