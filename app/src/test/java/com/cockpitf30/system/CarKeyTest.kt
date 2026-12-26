package com.cockpitf30.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarKeyTest {
    private fun fp(k46: String, belt: String = "01") = CarKey.parse(mapOf(0x12 to "12 01 00 $belt 01 00 31 40 23 01", 0x46 to "46 01 $k46 00"))

    @Test
    fun twoKeysByTheByteThatDiffers() {
        val keys = listOf("isra" to listOf(fp("64")), "luis" to listOf(fp("65")))
        assertEquals("isra", CarKey.identify(keys, fp("64"))?.first)
        assertEquals("luis", CarKey.identify(keys, fp("65"))?.first)
    }

    @Test
    fun unstableByteIsIgnoredAfterLearning() {
        // La llave de Isra se guardó con el cinturón puesto y sin poner: ese byte no cuenta.
        val keys = listOf("isra" to listOf(fp("64", "01"), fp("64", "00")), "luis" to listOf(fp("65", "01")))
        assertEquals("isra", CarKey.identify(keys, fp("64", "01"))?.first)
        assertEquals("luis", CarKey.identify(keys, fp("65", "00"))?.first)
    }

    @Test
    fun unknownKeyIsNobody() {
        val keys = listOf("isra" to listOf(fp("64")))
        assertNull(CarKey.identify(keys, fp("70")))
        // Con una sola llave guardada, coincidir no demuestra nada.
        assertNull(CarKey.identify(keys, fp("64")))
    }

    /** En el coche hay ~40 bytes: otra llave que solo cambia en uno NO es la del Capi (fallo de la 1.0.60). */
    private fun big(keyByte: String) = CarKey.parse(mapOf(
        0x12 to "12 01 00 01 01 00 31 40 23 01", 0x43 to "43 10 20 30 40 50 60 70", 0x44 to "44 11 21 31 41 51 61 71",
        0x45 to "45 12 22 32 42 52 62 72", 0x46 to "46 01 $keyByte 00 13 23 33", 0x47 to "47 14 24 34 44 54 64 74"))

    @Test
    fun oneByteOfFortyIsAnotherKey() {
        val keys = listOf("capi" to listOf(big("64")), "lourdes" to listOf(big("66")))
        assertNull(CarKey.identify(keys, big("65")))
        assertEquals("capi", CarKey.identify(keys, big("64"))?.first)
    }

    @Test
    fun identicalKeysAreNobody() {
        val keys = listOf("capi" to listOf(big("64")), "lourdes" to listOf(big("64")))
        assertNull(CarKey.identify(keys, big("64")))
    }

    /**
     * Prueba en coche de la 1.0.81: con dos llaves guardadas (una muestra cada una), en otro
     * arranque cambian bytes que no son de la llave y la del Capi pasaba por Invitado.
     */
    private fun car(keyByte: String, a: String = "20", b: String = "61") = CarKey.parse(mapOf(
        0x12 to "12 01 00 01 01 00 31 40 23 01", 0x43 to "43 10 $a 30 40 50 60 70", 0x44 to "44 11 21 31 41 51 $b 71",
        0x46 to "46 01 $keyByte 00 13 23 33"))

    @Test
    fun knownKeyWithDriftInOtherBytesIsStillRecognised() {
        val keys = listOf("capi" to listOf(car("64")), "lourdes" to listOf(car("65")))
        assertEquals("capi", CarKey.identify(keys, car("64", a = "21", b = "62"))?.first)
        assertEquals("lourdes", CarKey.identify(keys, car("65", a = "22"))?.first)
        // Una tercera llave (otro valor en el byte de la llave) no es de nadie.
        assertNull(CarKey.identify(keys, car("66")))
    }

    /**
     * Prueba en coche de la 1.0.94: una muestra por conductor tomada en arranques distintos, así que
     * entre Capi y Lourdes difieren el byte de la llave y varios contadores. Al volver a subir con la
     * llave del Capi los contadores ya son otros: antes, «llave desconocida».
     */
    @Test
    fun sameKeyNextStartWithCountersChangedIsRecognised() {
        fun start(key: String, c1: String, c2: String, c3: String) = CarKey.parse(mapOf(
            0x12 to "12 01 00 01 01 00 31 40 23 01", 0x43 to "43 10 $c1 30 40 50 60 70", 0x44 to "44 11 21 $c2 41 51 61 71",
            0x45 to "45 12 22 32 42 52 62 72", 0x46 to "46 01 $key 00 13 23 33", 0x47 to "47 14 24 34 $c3 54 64 74"))
        val keys = listOf("capi" to listOf(start("64", "20", "31", "44")), "lourdes" to listOf(start("65", "27", "38", "4A")))
        assertEquals("capi", CarKey.identify(keys, start("64", "22", "33", "46"))?.first)
        assertEquals("lourdes", CarKey.identify(keys, start("65", "28", "39", "4B"))?.first)
    }

    /** Tramas reales del coche (24/12): sin la 0x12, y si solo coincide lo que no distingue, nadie. */
    @Test
    fun carStateIsNotTheKey() {
        assertEquals(listOf(0x43, 0x44, 0x45, 0x46, 0x47), CarKey.TYPES)
        val s43 = CarKey.parse(mapOf(0x43 to "43 00 28 00 00 00 00 00 07 07 07 28 00 00 00 01 01 01", 0x47 to "47 0A"))
        val s46 = CarKey.parse(mapOf(0x46 to "46 01 64 00"))
        // Cada llave guardada con tramas distintas: no hay ningún byte común que comparar.
        assertNull(CarKey.identify(listOf("capi" to listOf(s43), "lourdes" to listOf(s46)), s43))
        assertNull(CarKey.identify(listOf("capi" to listOf(s46), "lourdes" to listOf(s46)), s46))
    }
}
