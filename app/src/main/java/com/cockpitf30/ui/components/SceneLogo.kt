package com.cockpitf30.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import com.cockpitf30.R
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.DriveModes
import com.cockpitf30.ui.theme.VideoScene
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 1.0.109: logo del botón Home, el del vídeo elegido: los cristales (Athoox Original), el emblema de
 * metal, sin órbitas (Athoox Avanzado) o el poliedro (iDrive). Los dibujos son recortes de los propios vídeos.
 * Se anima solo con [animate] (Home activo) y la app delante, como ya hacía el de iDrive.
 */
@Composable
fun SceneLogo(modifier: Modifier = Modifier, animate: Boolean = true) {
    when (DriveModes.videoScene) {
        VideoScene.IDRIVE -> LuxAthooxLogo(modifier, animate)
        VideoScene.ORIGINAL -> OrbitLogo(R.drawable.logo_scene_original, Color(0xFF7CC4FF), Color(0xFFFFB070), -8f, modifier, animate)
        VideoScene.ADVANCED -> OrbitLogo(R.drawable.logo_scene_advanced, Color(0xFF3FA9FF), Color(0xFFE08A4E), 0f, modifier, animate, orbiting = false)
    }
}

/** Dibujo [res] con un halo que respira, dos órbitas de luz (por detrás y por delante) y un destello que lo cruza. */
@Composable
private fun OrbitLogo(res: Int, first: Color, second: Color, tiltDeg: Float, modifier: Modifier, animate: Boolean, orbiting: Boolean = true) {
    val clock = remember { mutableFloatStateOf(0.9f) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val life by lifecycle.currentStateFlow.collectAsState()
    val resumed = life.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    if (animate && resumed) LaunchedEffect(Unit) {
        val t0 = android.os.SystemClock.uptimeMillis() - (clock.floatValue * 1000f).toLong()
        while (true) {
            // Con el reloj común: a su aire (cada 40 ms) caía entre los fotogramas de los demás y obligaba a dibujar los dos.
            Tick30.next { clock.floatValue = ((android.os.SystemClock.uptimeMillis() - t0) % 600_000L) / 1000f }
        }
    }
    val light = Cockpit.Light
    val mode = if (light) BlendMode.SrcOver else BlendMode.Plus
    val tau = 2f * PI.toFloat()

    /** Media órbita: la de detrás ([front] = false) o la de delante, con una estela que se apaga tras la chispa. */
    fun DrawScope.orbit(color: Color, phase: Float, period: Float, rx: Float, ry: Float, tilt: Float, front: Boolean) {
        val c = Offset(size.width / 2f, size.height * 0.52f)
        val ct = cos(tilt); val st = sin(tilt)
        fun at(a: Float): Offset {
            val x = rx * cos(a); val y = ry * sin(a)
            return Offset(c.x + x * ct - y * st, c.y + x * st + y * ct)
        }
        val head = clock.floatValue * tau / period + phase
        val w = size.minDimension
        val n = 48
        for (i in 0 until n) {
            val a = head - tau * i / n
            if ((sin(a) > 0f) != front) continue
            val k = 1f - i / n.toFloat()
            val alpha = 0.14f + 0.8f * k * k
            val p = at(a); val q = at(a - tau / n)
            // Extremos rectos: con redondos la luz se sumaba en cada unión y salían puntitos.
            drawLine(color.copy(alpha = 0.22f * alpha), p, q, w * 0.065f, StrokeCap.Butt, blendMode = mode)
            drawLine(color.copy(alpha = alpha), p, q, w * (0.012f + 0.016f * k), StrokeCap.Butt, blendMode = mode)
        }
        if ((sin(head) > 0f) == front) {
            val p = at(head); val r = w * 0.12f
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.9f), Color.Transparent), p, r), r, p, blendMode = mode)
            drawCircle(Color.White, w * 0.02f, p)
        }
    }
    fun DrawScope.orbits(front: Boolean) {
        if (!orbiting) return
        val tilt = Math.toRadians(tiltDeg.toDouble()).toFloat()
        val rx = size.width * 0.46f
        orbit(first, 0f, 3.4f, rx, size.height * 0.17f, tilt, front)
        orbit(second, PI.toFloat(), 4.6f, rx * 0.97f, size.height * 0.24f, tilt * 1.35f, front)
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val breathe = 0.5f + 0.5f * sin(clock.floatValue * (tau / 3.6f))
            val c = Offset(size.width / 2f, size.height * 0.52f)
            val r = size.minDimension * (0.56f + 0.06f * breathe)
            drawCircle(Brush.radialGradient(listOf(first.copy(alpha = 0.20f + 0.18f * breathe), second.copy(alpha = 0.06f), Color.Transparent), c, r), r, c)
            orbits(front = false)
        }
        // Destello recortado a la silueta del dibujo (capa propia, pequeña).
        Box(Modifier.fillMaxWidth(0.82f).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            Image(cachedPainter(res), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
            Canvas(Modifier.matchParentSize()) {
                val k = (clock.floatValue % 4.2f) / 1.3f
                if (k < 1f) {
                    val w = size.width
                    val x = -w * 0.4f + k * w * 1.8f
                    drawRect(
                        Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.7f), Color.Transparent), Offset(x - w * 0.18f, 0f), Offset(x + w * 0.18f, size.height * 0.35f)),
                        blendMode = BlendMode.SrcAtop,
                    )
                }
            }
        }
        Canvas(Modifier.matchParentSize()) { orbits(front = true) }
    }
}
