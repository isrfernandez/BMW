package com.cockpitf30.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeafGuardTest {
    @Test fun trasDosVecesMudoEscuchaVoskYLuegoPruebaGoogle() {
        val g = DeafGuard()
        assertFalse(g.useBackup())
        g.silent(); assertFalse(g.useBackup())
        g.silent(); assertTrue(g.useBackup())
        assertFalse(g.useBackup())
        g.silent(); assertTrue(g.useBackup())
    }

    @Test fun siGoogleOyeSeOlvida() {
        val g = DeafGuard()
        g.silent(); g.heard(); g.silent()
        assertFalse(g.useBackup())
    }
}
