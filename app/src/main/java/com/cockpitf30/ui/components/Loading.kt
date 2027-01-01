package com.cockpitf30.ui.components

import androidx.compose.animation.AnimatedVisibility
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.withStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.cockpitf30.R
import com.cockpitf30.ui.theme.Cockpit
import kotlinx.coroutines.delay

private const val FRAMES = 60
private const val COLS = 10
private const val CELL = 256
private const val FRAME_MS = 30L

/** El triángulo de cobre y luz azul del usuario (60 fotogramas de su GIF, fondo quitado). */
@Composable
fun CockpitSpinner(modifier: Modifier = Modifier.size(240.dp)) {
    val sheet = cachedBitmap(R.drawable.spinner_sheet)
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { now -> frame = (((now - start) / 1_000_000 / FRAME_MS) % FRAMES).toInt() }
    }
    Canvas(modifier) {
        val f = frame
        drawImage(
            sheet,
            srcOffset = IntOffset((f % COLS) * CELL, (f / COLS) * CELL),
            srcSize = IntSize(CELL, CELL),
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        )
    }
}

/**
 * Pantalla velada con el spinner mientras [visible]. Solo aparece si la carga dura más de
 * [graceMs] para que las cargas rápidas no parpadeen. Se come los toques mientras se ve.
 */
@Composable
fun LoadingOverlay(visible: Boolean, text: String? = null, graceMs: Long = 150) {
    var show by remember { mutableIntStateOf(0) }
    LaunchedEffect(visible) {
        if (visible) { delay(graceMs); show = 1 } else show = 0
    }
    AnimatedVisibility(show == 1, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pointerInput(Unit) { detectTapGestures { } },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CockpitSpinner()
                if (text != null) Text(text, style = MaterialTheme.typography.bodyLarge, color = Cockpit.TextDim)
            }
        }
    }
}

/** true cuando las imágenes grandes ya están decodificadas (lo pone la precarga de MainActivity). */
object Startup {
    val ready = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** La pantalla de arranque ya se ha ido (empieza la bienvenida del cuadro y el saludo). */
    val splashDone = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** El vídeo ya se está pintando en el panel del cuadro (para retirar el negro de la presentación). */
    val clusterVideo = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** «Ver la intro» (Ajustes): cada vez que sube se vuelve a poner la presentación. */
    val replay = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Se está viendo otra vez la presentación: el cuadro le cede el vídeo. */
    val replaying = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Hay una presentación en pantalla que se puede saltar (con la imagen ya corriendo, no en el negro de antes ni en el de después). */
    val skippable = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Saltar la presentación (tocar la pantalla, OK o Atrás del iDrive). false si no hay ninguna que saltar. */
    fun skip(): Boolean = skippable.compareAndSet(true, false)
}

/**
 * Pantalla de arranque: el vídeo de Athoox en bucle (cristal vivo, órbitas y rótulo).
 *
 * El vídeo va en un SurfaceView: sus fotogramas llegan a la pantalla sin pasar por el hilo
 * principal, que en el arranque está muy ocupado (precarga de imágenes, Inicio, servicios); con un
 * TextureView daba tirones. Los fundidos son un velo negro encima ([veil]).
 *
 * Orden: el reproductor se prepara en negro; con el primer fotograma (o como mucho
 * [FIRST_FRAME_MAX_MS]) arranca, suena el logo y el velo se retira. Se queda [HOLD_MS], espera a la
 * precarga (como mucho [maxMs]) dando vueltas al bucle, el velo vuelve a negro y se avisa con
 * [Startup.splashDone]: el mismo reproductor pasa al panel del cuadro (vista Athoox) y, cuando ya
 * ha pintado allí ([Startup.clusterVideo], como mucho [HANDOVER_MAX_MS]), el negro se funde
 * despacio ([REVEAL_MS]) dejando ver el Inicio.
 */
@Composable
fun StartupSplash(maxMs: Long = 9_000, replay: Boolean = false) {
    // Si la actividad se recrea, el arranque ya pasó: no se repite (salvo «Ver la intro»).
    if (!replay && remember { Startup.splashDone.value }) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val veil = remember { androidx.compose.animation.core.Animatable(1f) }
    var gone by remember { mutableIntStateOf(0) } // 1 = terminado
    var handedOver by remember { androidx.compose.runtime.mutableStateOf(false) }
    var playing by remember { androidx.compose.runtime.mutableStateOf(false) }
    val firstFrame = remember { kotlinx.coroutines.CompletableDeferred<Unit>() }
    val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
    // 1.0.84: en el estilo iDrive Lux la presentación es el vídeo del rótulo ATHOOX de Israel.
    val lux = remember { com.cockpitf30.ui.theme.DriveModes.videoScene == com.cockpitf30.ui.theme.VideoScene.IDRIVE }
    // 1.0.101: estilo Athoox con vídeos «Avanzado»: la intro (16,6 s) trae su propia música,
    // así que no suena el logo; se ve entera una sola vez y la app carga detrás mientras tanto.
    val advanced = remember { com.cockpitf30.ui.theme.DriveModes.videoScene == com.cockpitf30.ui.theme.VideoScene.ADVANCED }
    val enabled = remember { com.cockpitf30.system.AppSettings(ctx).startSound }
    LaunchedEffect(Unit) {
        val started = System.currentTimeMillis()
        if (replay) { Startup.replaying.value = true; Startup.clusterVideo.value = false }
        // La intro larga da tiempo de sobra: el modelo de voz se carga ya, detrás, y el asistente
        // escucha nada más acabar (antes esperaba al final de la presentación para no dar tirones).
        val cold = !replay && com.cockpitf30.system.BootScreen.recent()
        if (advanced && !replay && !cold) com.cockpitf30.assistant.VoiceAssistant.preloadModel(delayMs = ADV_PRELOAD_DELAY_MS)
        // El sonido se prepara fuera del hilo principal mientras el vídeo prepara su primer fotograma.
        val sound = if (!enabled || advanced) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { logoPlayer(ctx) }.onFailure { com.cockpitf30.assistant.VoiceAssistant.note("sonido de inicio: no se pudo preparar (${it.javaClass.simpleName}: ${it.message})") }.getOrNull()
        }
        sound?.setOnErrorListener { _, what, extra -> com.cockpitf30.assistant.VoiceAssistant.note("sonido de inicio: error $what/$extra"); true }
        // Recién encendida la radio va muy cargada y el primer fotograma tarda bastante más: sin esperarlo, la música
        // echaba a andar y el vídeo iba perdiendo todas las imágenes por detrás.
        kotlinx.coroutines.withTimeoutOrNull(if (cold) FIRST_FRAME_COLD_MS else FIRST_FRAME_MAX_MS) { firstFrame.await() }
        // Con la espera de la pantalla por delante, el modelo de voz se carga ya: no hay nada que pueda dar tirones.
        if (advanced && cold) com.cockpitf30.assistant.VoiceAssistant.preloadModel(delayMs = if (com.cockpitf30.system.BootScreen.covering()) 0 else ADV_PRELOAD_DELAY_MS)
        // Al encender, la radio a veces tarda en enseñar la app (su propia pantalla de arranque va
        // encima): el sonido sonaba sin imagen. Ahora sonido y vídeo esperan a que la ventana de la
        // app esté de verdad delante (con el foco) y la pantalla encendida; como mucho [SCREEN_WAIT_MAX_MS].
        // 1.0.139: el logotipo de encendido de la radio tapa la app aunque esta ya tenga el foco: se espera también a que
        // se vaya (ver [BootScreen]).
        val waitFrom = System.currentTimeMillis()
        val waitMax = if (cold) SCREEN_WAIT_COLD_MS else SCREEN_WAIT_MAX_MS
        val shown = kotlinx.coroutines.withTimeoutOrNull(waitMax) {
            androidx.compose.runtime.snapshotFlow { windowInfo.isWindowFocused }.first { it }
            while (!displayOn(ctx)) delay(100)
            if (com.cockpitf30.system.BootScreen.covering()) {
                while (com.cockpitf30.system.BootScreen.covering()) delay(100)
                delay(BOOT_LOGO_FADE_MS)
            }
            true
        } != null
        val waited = System.currentTimeMillis() - waitFrom
        if (waited > 150 || !shown) com.cockpitf30.assistant.VoiceAssistant.note(
            if (shown) "inicio: la radio enseñó la app tras $waited ms" else "inicio: la radio no enseñó la app en ${waitMax / 1000} s (sigo)",
        )
        if (cold) com.cockpitf30.assistant.VoiceAssistant.note("inicio en frío: radio ${com.cockpitf30.system.BootScreen.describe()}")
        runCatching { sound?.start() }.onFailure { com.cockpitf30.assistant.VoiceAssistant.note("sonido de inicio: no arranca (${it.message})") }
        com.cockpitf30.assistant.VoiceAssistant.note(
            if (!enabled) "sonido de inicio: desactivado en Ajustes"
            else if (advanced) "sonido de inicio: el de la intro Avanzado (volumen multimedia ${mediaVolume(ctx)})"
            else if (sound?.isPlaying == true) "sonido de inicio: sonando (volumen multimedia ${mediaVolume(ctx)})" else "sonido de inicio: no suena",
        )
        // Arranca el vídeo y se retira el velo a la vez que el sonido (su subida acompaña el fundido).
        playing = true
        withFrameNanos { }
        val from = System.currentTimeMillis()
        var late = 0L
        Startup.skippable.value = true
        val show = launch {
            veil.animateTo(0f, androidx.compose.animation.core.tween(FADE_IN_MS, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
            var rolled = 0L // lo que lleva de intro desde el fundido
            if (advanced && cold) {
                // ¿Corre la imagen, o solo la música? Si no ha salido casi ningún fotograma, vuelve a empezar (una vez).
                delay(PICTURE_CHECK_MS)
                val seen = SharedLoop.frames(com.cockpitf30.R.raw.athoox_intro_adv)
                if (seen != null && seen.first < PICTURE_MIN_FRAMES) {
                    com.cockpitf30.assistant.VoiceAssistant.note("intro: la imagen no corría (${seen.first} fotogramas, ${seen.second} perdidos): empieza otra vez")
                    veil.snapTo(1f)
                    playing = false
                    SharedLoop.rewind(com.cockpitf30.R.raw.athoox_intro_adv)
                    delay(PICTURE_REST_MS)
                    playing = true
                    veil.animateTo(0f, androidx.compose.animation.core.tween(FADE_IN_MS, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
                } else rolled = PICTURE_CHECK_MS
            }
            // iDrive Lux: el vídeo con el rótulo dura lo que el sonido del logo (5,65 s, se apaga hacia
            // 5,5 s): el negro final llega con el último eco.
            delay(when { advanced -> ADV_HOLD_MS - rolled; lux -> LUX_HOLD_MS; else -> HOLD_MS })
            // Lo que manda es el vídeo, no el reloj: si va retrasado, se le deja terminar (1.0.141).
            late = if (advanced) IntroEnd.await(ADV_INTRO_MS - LUX_FADE_OUT_MS, { SharedLoop.position(com.cockpitf30.R.raw.athoox_intro_adv) }) { delay(it) } else 0L
        }
        // 1.0.142: se puede saltar. Quien la salta apaga [Startup.skippable] antes de tiempo.
        val watch = launch { Startup.skippable.first { !it }; show.cancel() }
        show.join()
        watch.cancel()
        val skipped = !Startup.skip()
        if (skipped) {
            com.cockpitf30.assistant.VoiceAssistant.note("intro: saltada a los ${"%.1f".format((System.currentTimeMillis() - from) / 1000f)} s")
            // La música se va con la imagen, sin cortarse de golpe.
            val dark = veil.value
            veil.animateTo(1f, androidx.compose.animation.core.tween(SKIP_FADE_MS, easing = androidx.compose.animation.core.LinearEasing)) {
                val left = if (dark >= 1f) 0f else ((1f - value) / (1f - dark)).coerceIn(0f, 1f)
                if (advanced) SharedLoop.volume(com.cockpitf30.R.raw.athoox_intro_adv, if (enabled) left else 0f)
                runCatching { sound?.setVolume(left, left) }
            }
            runCatching { sound?.pause() }
        }
        // Si la app aún no ha terminado de cargar, el vídeo sigue en bucle (como mucho hasta maxMs).
        while (!Startup.ready.value && System.currentTimeMillis() - started < maxMs) delay(50)
        if (advanced && !replay && !skipped) SharedLoop.frames(com.cockpitf30.R.raw.athoox_intro_adv)?.let { (shownFrames, lost) ->
            com.cockpitf30.assistant.VoiceAssistant.note("intro: $shownFrames fotogramas a la vista, $lost perdidos" + if (late >= 200) "; el vídeo iba $late ms tarde" else "")
        }
        veil.animateTo(1f, androidx.compose.animation.core.tween(if (lux || advanced) LUX_FADE_OUT_MS else FADE_OUT_MS, easing = androidx.compose.animation.core.LinearEasing))
        // En negro: el vídeo pasa al cuadro y, cuando ya se ve allí, el negro se funde al Inicio.
        handedOver = true
        if (replay) {
            // «Ver la intro»: vuelve al Inicio con la vista Athoox, como al arrancar.
            DemoTour.navigator?.invoke(com.cockpitf30.ui.screens.Screen.HOME)
            ClusterIntro.replay.value++
            Startup.replaying.value = false
        } else Startup.splashDone.value = true
        kotlinx.coroutines.withTimeoutOrNull(HANDOVER_MAX_MS) { Startup.clusterVideo.first { v -> v } }
        veil.animateTo(0f, androidx.compose.animation.core.tween(REVEAL_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        gone = 1
        delay(4_000)
        runCatching { sound?.release() }
    }
    if (gone == 1) return
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { Startup.skippable.value = false } }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onPress = { Startup.skip() }) }) {
        if (!handedOver) {
            LoopVideo(
                when { lux -> com.cockpitf30.R.raw.athoox_intro_lux; advanced -> com.cockpitf30.R.raw.athoox_intro_adv; else -> com.cockpitf30.R.raw.athos_intro },
                aspect = 1920f / 720f, playing = playing, surface = true,
                // 1.0.115: el vídeo del cuadro, ya preparado detrás, se colaba por encima de la intro.
                onTop = true,
                once = advanced, volume = if (advanced && enabled) 1f else 0f,
                modifier = Modifier.fillMaxSize(),
                onFirstFrame = { firstFrame.complete(Unit) },
            )
            // Sin foco en ninguna parte (recién encendida la radio o tras tocar la pantalla), Android se queda la primera
            // pulsación del mando solo para colocarlo, y el OK no saltaba la intro: esta vista invisible lo tiene mientras tanto.
            androidx.compose.ui.viewinterop.AndroidView(
                { c -> android.view.View(c).apply { isFocusable = true; isFocusableInTouchMode = true; post { if (isInTouchMode) requestFocus() } } },
                Modifier.size(1.dp),
            )
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = veil.value }.background(Color.Black))
    }
}

/** ¿Está encendida la pantalla principal? */
private fun displayOn(ctx: android.content.Context): Boolean = runCatching {
    val dm = ctx.getSystemService(android.hardware.display.DisplayManager::class.java)
    dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.state != android.view.Display.STATE_OFF
}.getOrDefault(true)

private fun mediaVolume(ctx: android.content.Context): String = runCatching {
    val am = ctx.getSystemService(android.media.AudioManager::class.java)
    "${am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)}/${am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)}"
}.getOrDefault("?")

/** Sonido del logo como multimedia sin pedir el foco de audio: suena encima de la radio sin pararla. */
internal fun logoPlayer(ctx: android.content.Context): android.media.MediaPlayer {
    val afd = ctx.resources.openRawResourceFd(R.raw.logo_sound)
    return android.media.MediaPlayer().apply {
        setAudioAttributes(
            android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
        afd.close()
        prepare()
    }
}

// res/raw/athos_intro.mp4: la segunda versión del vídeo del usuario (1920×720 a 60 fps), pasada a 30 fps (el
// decodificador de la radio no llega a 60 a esta resolución), 4,6 s en bucle sin
// salto (H.264 Main sin fotogramas B, sin audio, 1,7 MB). res/raw/logo_sound.ogg: el
// «cinematic boom» del usuario recortado a 5,65 s; la subida acompaña al fundido de entrada y el
// golpe (~2,8 s) cae con la imagen ya entera; la app entra mientras se apaga.
private const val FADE_IN_MS = 900
private const val HOLD_MS = 3_500L
private const val FADE_OUT_MS = 500
private const val LUX_HOLD_MS = 4_100L
private const val LUX_FADE_OUT_MS = 600
// res/raw/athoox_intro_adv.mp4 (1.0.132): la luz descubre el emblema en 3D (azul cepillado, cobre), el núcleo
// despierta, una onda deforma el espacio sobre un grave que crece y la energía recorre la A y se va por el horizonte. Se genera con tools/intro (make.py y sound.py). 1920×720 a
// 30 fps (H.264 Main sin B, una imagen clave por segundo) con su música en AAC; 16,6 s (12,6 hasta
// la 1.0.140, 18 en la 1.0.141), la música se aleja y se apaga con la imagen. Fundido de entrada + espera + fundido de salida = lo que dura.
private const val ADV_INTRO_MS = 16_600L
/** Al saltarla, lo que tardan en irse la imagen y la música. */
private const val SKIP_FADE_MS = 350
private const val ADV_HOLD_MS = ADV_INTRO_MS - FADE_IN_MS - LUX_FADE_OUT_MS
/** Cuándo empieza a cargarse el modelo de voz durante la intro Avanzado (ya arrancada y fluida). */
private const val ADV_PRELOAD_DELAY_MS = 2_500L
private const val FIRST_FRAME_MAX_MS = 2_000L
private const val SCREEN_WAIT_MAX_MS = 8_000L
/** Recién encendida la radio: lo que se espera al primer fotograma y a que se vaya su logotipo. */
private const val FIRST_FRAME_COLD_MS = 10_000L
private const val SCREEN_WAIT_COLD_MS = 25_000L
/** El logotipo de la radio se funde un momento después de avisar de que acaba. */
private const val BOOT_LOGO_FADE_MS = 700L
/** Cuándo se mira si la imagen de la intro corre, y cuántos fotogramas tendría que llevar como poco (van 30 por segundo). */
private const val PICTURE_CHECK_MS = 700L
private const val PICTURE_MIN_FRAMES = 10
private const val PICTURE_REST_MS = 1_500L
private const val HANDOVER_MAX_MS = 800L
private const val REVEAL_MS = 1_100

/**
 * «COCKPIT F30»: COCKPIT fino y muy espaciado en plata, F30 en cobre pulido, con un filo de luz
 * azul debajo que se apaga hacia los lados, como el triángulo del spinner.
 */
@Composable
fun BrandTitle() {
    // Arranque sobre negro: colores de la paleta oscura también con el modo diurno.
    val pal = com.cockpitf30.ui.theme.DriveModes.darkPalette
    val silver = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFF4F8FC), pal.steelLight, Color(0xFF8FA6BF)))
    val copper = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(pal.copperLight, pal.copper, Color(0xFF8A4A28)))
    val glow = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(pal.blueLight.copy(alpha = 0.55f), androidx.compose.ui.geometry.Offset.Zero, 18f))
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                withStyle(androidx.compose.ui.text.SpanStyle(brush = silver, fontFamily = com.cockpitf30.ui.theme.Inter, fontWeight = androidx.compose.ui.text.font.FontWeight.Light, letterSpacing = 14.sp)) { append("COCKPIT") }
                append("  ")
                withStyle(androidx.compose.ui.text.SpanStyle(brush = copper, fontFamily = com.cockpitf30.ui.theme.Saira, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, letterSpacing = 4.sp)) { append("F30") }
            },
            fontSize = 44.sp,
            style = glow,
        )
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier.size(width = 420.dp, height = 2.dp).background(
                androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, pal.blueLight.copy(alpha = 0.9f), pal.copperLight.copy(alpha = 0.8f), Color.Transparent)),
            ),
        )
    }
}
