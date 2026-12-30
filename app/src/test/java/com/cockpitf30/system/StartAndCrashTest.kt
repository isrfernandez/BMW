package com.cockpitf30.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartAndCrashTest {
    private fun covering(vararg p: Pair<String, String>) = BootScreen.covering { k -> p.toMap()[k] ?: "" }

    @Test
    fun `el logotipo de la radio tapa la app hasta que acaba`() {
        assertTrue(covering("init.svc.bootanim" to "running", "sys.boot_completed" to "1"))
        assertFalse(covering("init.svc.bootanim" to "stopped"))
        assertFalse(covering("service.bootanim.exit" to "1"))
    }

    @Test
    fun `sin permiso para ver el logotipo vale la marca de arranque completo`() {
        assertTrue(covering())
        assertTrue(covering("service.bootanim.exit" to "0"))
        assertFalse(covering("car.boot_completed" to "1"))
        assertFalse(covering("sys.boot_completed" to "1"))
    }

    @Test
    fun `encendida hace poco`() {
        assertTrue(BootScreen.recent(40_000))
        assertFalse(BootScreen.recent(600_000))
    }

    @Test
    fun `cerrada sola solo si se reabre enseguida en el mismo encendido`() {
        val at = 1_000_000L
        assertEquals(30L, CrashLog.suddenEnd(at, 500_000, at + 30_000, 530_000, installedAt = 0))
        assertNull("al día siguiente", CrashLog.suddenEnd(at, 500_000, at + 9_000_000, 9_500_000, installedAt = 0))
        assertNull("la radio se ha apagado de verdad", CrashLog.suddenEnd(at, 500_000, at + 60_000, 20_000, installedAt = 0))
        assertNull("versión recién instalada", CrashLog.suddenEnd(at, 500_000, at + 30_000, 530_000, installedAt = at + 10_000))
    }

    @Test
    fun `fallo nativo del registro de Android`() {
        val log = """
            12-29 11:02:03.100 F/DEBUG   ( 4321): *** *** *** *** *** *** *** *** *** *** *** *** *** *** *** ***
            12-29 11:02:03.101 F/DEBUG   ( 4321): Build fingerprint: 'x'
            12-29 11:02:03.102 F/DEBUG   ( 4321): pid: 3000, tid: 3050, name: MediaCodec_loop  >>> com.cockpitf30 <<<
            12-29 11:02:03.103 F/DEBUG   ( 4321): signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x0
            12-29 11:02:03.104 F/DEBUG   ( 4321):     r0  00000000  r1  00000000
            12-29 11:02:03.105 F/DEBUG   ( 4321):       #00 pc 0001a2b4  /system/lib/libstagefright.so (abc+12)
        """.trimIndent().lines()
        val out = CrashLog.pickNative(log)!!
        assertTrue(out.lines().first().startsWith("12-29 11:02:03.102 pid: 3000"))
        assertTrue("SIGSEGV" in out && "libstagefright" in out && "r0" !in out)
        assertNull(CrashLog.pickNative(listOf("12-29 11:02:03.100 E/AndroidRuntime( 1): FATAL EXCEPTION: main")))
    }
}
