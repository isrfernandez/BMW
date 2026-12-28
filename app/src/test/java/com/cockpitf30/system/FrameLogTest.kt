package com.cockpitf30.system

import com.cockpitf30.system.FrameLog.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameLogTest {
    private fun split(p: Phase, ms: Long) = LongArray(Phase.entries.size).also { it[p.ordinal] = ms }
    private fun FrameLog.run(from: Long, n: Int, every: Long, name: String, p: Phase, ms: Long) = repeat(n) { frame(from + it * every, name, ms, split(p, ms)) }
    private val clock = { ms: Long -> "t$ms" }

    @Test fun saysWhichScreenIsSlowAndWhy() {
        val log = FrameLog()
        log.run(0, 300, 33, "Inicio (Athoox)", Phase.DRAW, 12)
        log.run(20_000, 100, 100, "Inicio (Athoox), hablando", Phase.GPU, 90)
        log.frame(30_000, "Inicio (Athoox), hablando", 240, split(Phase.BUSY, 240))
        log.cpu("Inicio (Athoox), hablando", 5_000, 10_000)
        val l = log.lines(clock)
        assertTrue(l[0], l[0].startsWith("La que más lo nota: Inicio (Athoox), hablando, sobre todo por dibujar en la gráfica"))
        assertTrue(l[2], l[2].startsWith("· Inicio (Athoox), hablando: ") && "10 por segundo" in l[2] && "lentos 100 %" in l[2] && "peor 240 ms (t30000)" in l[2] && "50 % de un núcleo" in l[2])
        assertTrue(l[3], "30 por segundo" in l[3] && "lentos 0 %" in l[3] && "Lo que pesa" !in l[3])
        assertTrue(l[4], "t30000 240 ms en Inicio (Athoox), hablando (la app estaba ocupada con otra cosa)" in l[4])
    }

    @Test fun allGoodIsSaidToo() {
        val log = FrameLog()
        assertEquals(1, log.lines(clock).size)
        log.run(0, 300, 33, "Radio", Phase.DRAW, 12)
        assertTrue(log.lines(clock)[0].startsWith("Ninguna pantalla va lenta"))
    }

    @Test fun oneStallIsOneMoment() {
        val log = FrameLog()
        log.run(0, 40, 33, "Ruta", Phase.DRAW, 10)
        for (i in 0..5) log.frame(5_000L + i * 200, "Ruta", 150L + i * 10, split(Phase.LAYOUT, 150))
        for (i in 1..20) log.frame(10_000L * i, "Ruta", 110L + i, split(Phase.LAYOUT, 110))
        val worst = log.lines(clock).last()
        assertEquals(6, worst.split(" · ").size)
        assertTrue(worst, "t6000 200 ms" in worst && "t5800" !in worst)
    }

    @Test fun namesWhatTheMainThreadWasDoing() {
        fun e(c: String, m: String, l: Int) = StackTraceElement(c, m, "x", l)
        assertEquals("DriveCoach.tick:12 › HashMap.put:3", FrameStats.place(arrayOf(e("java.util.HashMap", "put", 3), e("com.cockpitf30.drive.DriveCoach", "tick", 12), e("android.os.Looper", "loop", 1))))
        assertEquals("esperando a la gráfica", FrameStats.place(arrayOf(e("android.graphics.HardwareRenderer", "nSyncAndDrawFrame", -2))))
        assertEquals("Looper.loop:1", FrameStats.place(arrayOf(e("android.os.Looper", "loop", 1))))
    }
}
