package com.cockpitf30.ui.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class GlowMeshTest {
    private val half = floatArrayOf(6f, 2f, 0.5f)
    private val argb = intArrayOf(0, 0x4059B8FF, 0x60BFE6FF)

    @Test
    fun `cada punto lleva sus dos lados y cada tramo sus triangulos`() {
        val m = GlowMesh()
        m.line(floatArrayOf(0f, 0f, 10f, 0f, 20f, 5f), 3, half, argb)
        assertEquals(3 * 6, m.vertices)
        assertEquals(2 * 5 * 6, m.indices)
        // Cerrada (la carcasa): un tramo más, sin puntos nuevos.
        m.line(floatArrayOf(0f, 0f, 10f, 0f, 5f, 8f), 3, half, argb, closed = true)
        assertEquals(2 * 3 * 6, m.vertices)
        assertEquals(2 * 5 * 6 + 3 * 5 * 6, m.indices)
        m.clear()
        assertEquals(0, m.vertices + m.indices)
    }

    @Test
    fun `aguanta puntos repetidos, muchos rayos y lineas de un solo punto`() {
        val m = GlowMesh()
        m.line(floatArrayOf(1f, 1f), 1, half, argb)
        assertEquals(0, m.vertices)
        repeat(400) { m.line(floatArrayOf(3f, 3f, 3f, 3f, 9f, 3f), 3, half, argb, end = 0.3f) }
        assertEquals(400 * 18, m.vertices)
    }

    @Test
    fun `dos luces sumadas dan su opacidad sumada`() {
        assertEquals(0, GlowMesh.sum(Color.White, 0f, Color.White, 0f))
        assertEquals(0x80, GlowMesh.sum(Color.White, 0.25f, Color.White, 0.25f) ushr 24)
        assertEquals(0xFF, GlowMesh.sum(Color.White, 0.9f, Color.White, 0.9f) ushr 24)
    }
}
