package com.cockpitf30.ui.components

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.annotation.RawRes
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.RawResourceDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.roundToInt

/**
 * Reproductores de los vídeos en bucle, uno por vídeo (res/raw) y compartido por todas las pantallas
 * que lo usan: la presentación tiene el suyo (athos_intro, 1920×720) y la vista Athoox del cuadro
 * el suyo (athoox_core, solo la franja del cristal y a menor tamaño).
 *
 * Desde 0.9.115 hasta 0.9.122 la vista Athoox reutilizaba el de la presentación: decodificaba el
 * vídeo entero de 1920×720 para enseñar solo un recorte, y en la radio, con el rato, se notaba
 * más lento y con saltos. Ahora su vídeo tiene 3,4 veces menos píxeles por fotograma. El cambio de
 * reproductor ocurre con la pantalla en negro (velo de la presentación), así que no se ve.
 *
 * Cada pantalla que lo usa es un «dueño»: la superficie es la del último que la pide
 * ([LoopVideo] con attached = true) y se reproduce mientras alguno quiera. Sin dueños durante
 * [IDLE_RELEASE_MS] se libera (no queda un decodificador ocupado fuera de donde se ve).
 */
@OptIn(UnstableApi::class)
internal object SharedLoop {
    private class Entry(val player: ExoPlayer) {
        val wants = HashMap<Any, Boolean>()
        val owners = HashSet<Any>()
        /** Parado unos segundos entre vuelta y vuelta (ver [pauseMs] en [LoopVideo]). */
        var holding = false
        var retries = 0
        var badDrops = 0
        val endHold = Runnable { holding = false; update() }
        val releaseIdle = Runnable { if (owners.isEmpty()) release() }
        fun update() { player.playWhenReady = !holding && wants.values.any { it } }
        fun release() { main.removeCallbacks(endHold); player.release(); entries.values.remove(this) }
    }
    private val entries = HashMap<Int, Entry>()
    private val main = Handler(Looper.getMainLooper())

    private fun entry(ctx: Context, @RawRes id: Int, pauseMs: Long, once: Boolean, volume: Float): Entry = entries.getOrPut(id) {
        Entry(
            ExoPlayer.Builder(ctx.applicationContext)
                // Vídeo local de 1–2 MB: basta con poco búfer (menos memoria y arranca antes).
                .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(1_500, 5_000, 250, 250).build())
                .build().apply {
                    repeatMode = if (pauseMs > 0 || once) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
                    // Con sonido (la intro «Avanzado» trae su música): como multimedia y sin pedir el
                    // foco de audio, igual que el sonido del logo; suena encima de la radio sin pararla.
                    if (volume > 0f) setAudioAttributes(
                        androidx.media3.common.AudioAttributes.Builder()
                            .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                            .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                            .build(),
                        false,
                    )
                    this.volume = volume
                    playWhenReady = false
                    setMediaItem(MediaItem.fromUri(RawResourceDataSource.buildRawResourceUri(id)))
                    prepare()
                },
        ).also { e ->
            // 1.0.83: si el decodificador falla (en la radio el vídeo de noche con «Vídeo ligero» no
            // salía), se apunta para Diagnóstico y se vuelve a preparar, hasta 3 veces seguidas.
            e.player.addListener(object : Player.Listener {
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    val name = runCatching { ctx.resources.getResourceEntryName(id) }.getOrDefault(id.toString())
                    note("$name: ${error.errorCodeName} ${error.cause?.message ?: error.message ?: ""}".take(160))
                    if (e.retries >= 3) return
                    e.retries++
                    main.postDelayed({ if (entries[id] === e) { e.player.prepare(); e.update() } }, 600L * e.retries)
                }
                override fun onRenderedFirstFrame() { e.retries = 0 }
            })
            e.player.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
                override fun onDroppedVideoFrames(t: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, dropped: Int, elapsedMs: Long) {
                    val perSecond = dropped * 1000f / elapsedMs.coerceAtLeast(1)
                    val name = runCatching { ctx.resources.getResourceEntryName(id) }.getOrDefault("?")
                    if (perSecond >= 1f) note("$name: $dropped fotogramas perdidos en ${"%.1f".format(elapsedMs / 1000f)} s")
                    // Los primeros segundos (arranque, cambio de vista) no cuentan; dos avisos malos seguidos, sí.
                    if ("core60" !in name) return
                    if (elapsedMs > 1_000 && perSecond >= BAD_DROPS) e.badDrops++ else e.badDrops = 0
                    if (e.badDrops >= 2 && AthooxVideoMode.bad60.value != true) {
                        note("$name: este aparato no llega a 60 fps; el vídeo pasa a 30")
                        com.cockpitf30.system.AppSettings(ctx).video60Bad = true
                        AthooxVideoMode.bad60.value = true
                    }
                }
            })
            // Con pausa: al acabar vuelve al fotograma 0 (enlaza con el último, así que no se nota
            // el salto), se queda quieto [pauseMs] y sigue.
            if (pauseMs > 0) e.player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state != Player.STATE_ENDED) return
                    e.holding = true
                    e.update()
                    e.player.seekTo(0)
                    main.removeCallbacks(e.endHold)
                    main.postDelayed(e.endHold, pauseMs)
                }
            })
        }
    }

    /** Últimos fallos del vídeo (los más recientes primero), para Diagnóstico. */
    val errors = kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList())
    private fun note(msg: String) {
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale("es", "ES")).format(java.util.Date())
        android.util.Log.w("SharedLoop", msg)
        errors.value = (listOf("$time $msg") + errors.value).take(5)
    }

    fun join(ctx: Context, @RawRes id: Int, owner: Any, pauseMs: Long = 0, once: Boolean = false, volume: Float = 0f): ExoPlayer {
        // Los que ya no ve nadie se liberan al pedir otro (p. ej. el vídeo de día al pasar a noche):
        // la radio tiene pocos decodificadores y el nuevo podría quedarse sin ninguno.
        entries.filter { (k, v) -> k != id && v.owners.isEmpty() }.values.toList().forEach { main.removeCallbacks(it.releaseIdle); it.release() }
        // Un vídeo de una sola pasada que aún no se había liberado («Ver la intro» seguido) empieza de cero.
        if (once) entries[id]?.let { it.player.seekTo(0); it.player.volume = volume }
        val e = entry(ctx, id, pauseMs, once, volume)
        e.owners += owner
        main.removeCallbacks(e.releaseIdle)
        return e.player
    }

    private fun of(player: ExoPlayer) = entries.values.firstOrNull { it.player === player }

    fun leave(player: ExoPlayer, owner: Any, view: android.view.View?) {
        val e = of(player) ?: return
        e.owners -= owner; e.wants -= owner
        when (view) {
            is TextureView -> player.clearVideoTextureView(view)
            is android.view.SurfaceView -> player.clearVideoSurfaceView(view)
        }
        e.update()
        if (e.owners.isEmpty()) {
            // Sustituido por otro vídeo que ya se ve (día ⇄ noche, presentación → cuadro): fuera ya.
            if (entries.values.any { it !== e && it.owners.isNotEmpty() }) e.release()
            else main.postDelayed(e.releaseIdle, IDLE_RELEASE_MS)
        }
    }

    fun attach(player: ExoPlayer, view: android.view.View) {
        if (of(player) == null) return
        when (view) {
            is TextureView -> player.setVideoTextureView(view)
            is android.view.SurfaceView -> player.setVideoSurfaceView(view)
        }
    }

    fun play(player: ExoPlayer, owner: Any, want: Boolean) {
        val e = of(player) ?: return
        e.wants[owner] = want
        e.update()
    }

    /** Fotogramas (pintados, perdidos) desde que se preparó ese vídeo; null si no está. */
    fun frames(@RawRes id: Int): Pair<Int, Int>? = entries[id]?.player?.videoDecoderCounters?.let { it.ensureUpdated(); it.renderedOutputBufferCount to it.droppedBufferCount }

    /** Por dónde va ese vídeo, en ms; null si no está. */
    fun position(@RawRes id: Int): Long? = entries[id]?.player?.currentPosition

    /** Volumen de ese vídeo, 0..1 (la intro, al saltarla, se va apagando). */
    fun volume(@RawRes id: Int, v: Float) { entries[id]?.player?.volume = v }

    /** Vuelve al principio sin tocar si corre o no. */
    fun rewind(@RawRes id: Int) { entries[id]?.player?.seekTo(0) }

    private const val IDLE_RELEASE_MS = 20_000L
    /** Fotogramas perdidos por segundo a partir de los cuales 60 fps se ve peor que 30. */
    private const val BAD_DROPS = 8f
}

/**
 * Vídeo en bucle (res/raw), sin sonido, pintado en un TextureView para que se pueda recortar,
 * fundir y deslizar con el resto de Compose (un SurfaceView no se recorta ni se funde). Usa el
 * reproductor compartido [SharedLoop].
 *
 * El bucle no salta: el vídeo se ha preparado para que el último fotograma enlace con el primero
 * (fundido de las últimas 12 imágenes sobre las primeras, sin fotogramas repetidos) y va en H.264
 * Main sin fotogramas B, con una imagen clave cada segundo. ExoPlayer con REPEAT_MODE_ONE ya tiene
 * el principio cargado cuando llega al final, así que vuelve al fotograma 0 sin hueco.
 *
 * [surface] = true: en un SurfaceView (solo pantalla completa, sin recortes ni fundidos sobre él):
 * sus fotogramas van directos a la pantalla y no esperan al hilo principal, así que no dan
 * tirones aunque la app esté cargando detrás (la presentación).
 *
 * [pauseMs] > 0: al acabar cada vuelta se queda quieto ese tiempo antes de seguir.
 *
 * [attached]: esta pantalla quiere la superficie (la última que la pide se la queda).
 * [playing]: quiere que corra. Parado no decodifica nada y conserva el fotograma.
 *
 * Escala como ContentScale.Crop, pero cubriendo el hueco con la parte [region] del vídeo
 * (fracciones; lo de fuera, como el rótulo, puede quedar recortado). [focus] es el punto del
 * vídeo que se coloca en [anchor] (fracciones del hueco), sin salirse de [region].
 */
@Composable
fun LoopVideo(
    @RawRes res: Int,
    aspect: Float,
    playing: Boolean,
    modifier: Modifier = Modifier,
    attached: Boolean = true,
    region: Rect = Rect(0f, 0f, 1f, 1f),
    focus: Offset = Offset(0.5f, 0.5f),
    anchor: Offset = Offset(0.5f, 0.5f),
    onFirstFrame: () -> Unit = {},
    onView: (TextureView) -> Unit = {},
    surface: Boolean = false,
    pauseMs: Long = 0,
    once: Boolean = false,
    volume: Float = 0f,
    /** Con [surface]: por encima de otro vídeo que también vaya directo a la pantalla (la intro sobre el del cuadro). */
    onTop: Boolean = false,
    /** > 0: no cubre el hueco; mide esta parte de su alto y se queda centrado, con los lados al aire. */
    fitHeight: Float = 0f,
    /** Con [fitHeight]: líneas del vídeo. Si sale casi a ese tamaño, se deja justo en él: un píxel por píxel, sin reescalar. */
    nativeHeight: Int = 0,
) {
    val ctx = LocalContext.current
    val owner = remember { Any() }
    val firstFrame = rememberUpdatedState(onFirstFrame)
    val isAttached = rememberUpdatedState(attached)
    val holder = remember { arrayOfNulls<android.view.View>(1) }
    val player = remember(res) { SharedLoop.join(ctx, res, owner, pauseMs, once, volume) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { if (isAttached.value) firstFrame.value() }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); SharedLoop.leave(player, owner, holder[0]) }
    }
    LaunchedEffect(player, attached) { holder[0]?.let { if (attached) SharedLoop.attach(player, it) } }
    LaunchedEffect(player, playing) { SharedLoop.play(player, owner, playing) }

    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.TopStart) {
        val density = LocalDensity.current
        val cw = constraints.maxWidth.toFloat()
        val ch = constraints.maxHeight.toFloat()
        val ra = aspect * region.width / region.height
        val fit = (ch * fitHeight).let { if (nativeHeight > 0 && kotlin.math.abs(it / nativeHeight - 1f) < 0.02f) nativeHeight.toFloat() else it }
        val vw = if (fit > 0f) fit * aspect else if (cw / ch > ra) cw / region.width else ch / region.height * aspect
        val vh = vw / aspect
        // Sin salirse de la franja (el rango puede quedar vacío por redondeo: entonces, su borde).
        fun clamp(v: Float, lo: Float, hi: Float) = if (lo <= hi) v.coerceIn(lo, hi) else hi
        val px = anchor.x * cw - focus.x * vw
        val py = anchor.y * ch - focus.y * vh
        val x = if (fit > 0f) px else clamp(px, cw - region.right * vw, -region.left * vw)
        val y = if (fit > 0f) py else clamp(py, ch - region.bottom * vh, -region.top * vh)
        // Más grande que el hueco: se coloca desde la esquina (unbounded) y el sobrante se recorta.
        AndroidView(
            factory = { c ->
                val v: android.view.View = if (surface) android.view.SurfaceView(c).apply { if (onTop) setZOrderMediaOverlay(true) } else TextureView(c).also(onView)
                v.also { holder[0] = it; if (attached) SharedLoop.attach(player, it) }
            },
            modifier = Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .requiredSize(with(density) { vw.toDp() }, with(density) { vh.toDp() }),
        )
    }
}
