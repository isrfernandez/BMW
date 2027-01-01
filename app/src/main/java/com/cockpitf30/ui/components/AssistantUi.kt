package com.cockpitf30.ui.components

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.assistant.AssistantPhase
import com.cockpitf30.assistant.AssistantState
import com.cockpitf30.assistant.VoiceAssistant
import com.cockpitf30.assistant.VoiceModel
import com.cockpitf30.ui.theme.Cockpit
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/** Cuánto se queda a la vista la última respuesta. */
private const val REPLY_VISIBLE_MS = 7_000L

private val AssistantState.active get() = phase == AssistantPhase.LISTENING || phase == AssistantPhase.ANSWERING || pondering

/** Pensando la respuesta, sin estar hablando ni escuchando. */
val AssistantState.pondering get() = thinking && (phase == AssistantPhase.WAITING || phase == AssistantPhase.NO_MODEL)

/** El micrófono aún se está abriendo: todavía no se puede hablar. */
val AssistantState.micOpening get() = opening && phase == AssistantPhase.LISTENING && engine == "Google" && heard.isNullOrBlank()

/** La respuesta recién dicha, mientras aún toca dejarla a la vista para leerla (o null). */
fun AssistantState.lingeringReply(now: Long): String? =
    reply?.takeIf { it.isNotBlank() && phase != AssistantPhase.ANSWERING && now < replyUntil }

/** true mientras [AssistantState.replyUntil] no ha pasado; se apaga solo al llegar la hora. */
@Composable
fun rememberLingering(s: AssistantState): Boolean {
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(s.replyUntil) {
        val left = s.replyUntil - System.currentTimeMillis()
        on = left > 0
        if (left > 0) { delay(left); on = false }
    }
    return on
}

/** Hora actual que se refresca cada segundo, para ocultar respuestas viejas. */
@Composable
private fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); now = System.currentTimeMillis() } }
    return now
}

/** Texto de estado de la tarjeta del Inicio. */
fun assistantStatus(s: AssistantState, now: Long): String = if (com.cockpitf30.assistant.Silence.total.value && s.phase != AssistantPhase.OFF) "Di «despierta, Athoox»" else if (s.pondering) "Pensando…" else when (s.phase) {
    AssistantPhase.OFF -> "Desactivado · toca para activarlo"
    AssistantPhase.NO_PERMISSION -> "Toca para permitir el micrófono"
    AssistantPhase.DOWNLOADING -> "Descargando la voz (${VoiceModel.SIZE_MB} MB)… ${((s.progress ?: 0f) * 100).toInt()} %"
    AssistantPhase.NO_MODEL -> "Sin voz sin conexión" + (s.error?.let { " ($it)" } ?: "") + " · toca para hablar"
    AssistantPhase.LOADING -> "Preparando el reconocimiento…"
    AssistantPhase.LISTENING -> s.heard?.let { "«$it»" } ?: s.lingeringReply(now) ?: if (s.paused) "En pausa · di «sigue»" else if (s.micOpening) "Un momento…" else if (s.followUp) "Sigo escuchando…" else "Te escucho…"
    AssistantPhase.ANSWERING -> if (s.aboutToSpeak) "Un momento…" else s.reply ?: ""
    AssistantPhase.WAITING, AssistantPhase.PAUSED ->
        s.reply?.takeIf { now - s.replyAt < REPLY_VISIBLE_MS || now < s.replyUntil } ?: "Di «Hola Athoox» o toca aquí"
}

/** Ilustración de la tarjeta: onda de voz que se mueve con el micrófono y un orbe de cristal. */
@Composable
fun BoxScope.AssistantArt(theme: CardTheme) {
    val s by VoiceAssistant.state.collectAsStateWithLifecycle()
    Box(Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 18.dp).size(width = 240.dp, height = 150.dp)) {
        VoiceWave(theme, s, Modifier.fillMaxSize())
        GlassBadge(theme, Modifier.align(Alignment.Center).size(104.dp)) {
            Canvas(Modifier.size(50.dp)) { microphone(theme, s.phase == AssistantPhase.LISTENING) }
        }
    }
}

/** Ondas senoidales; más altas cuanto más fuerte llega la voz, quietas sin micrófono. */
@Composable
fun VoiceWave(theme: CardTheme, s: AssistantState, modifier: Modifier = Modifier) {
    val listening = s.phase == AssistantPhase.WAITING || s.active
    val amp by animateFloatAsState(
        when {
            s.phase == AssistantPhase.LISTENING -> 0.25f + 0.75f * s.level
            s.phase == AssistantPhase.ANSWERING -> 0.55f
            listening -> 0.08f + 0.5f * s.level
            else -> 0.04f
        },
        tween(120), label = "amp",
    )
    // Con el micro sin usar, la onda es casi una raya: quieta, para que el Inicio en reposo no obligue a redibujar nada.
    val clock = rememberTick30(listening)
    val lap = if (s.active) 1_400L else 3_200L
    // Capa propia: la onda se repinta sin arrastrar a la pantalla que tiene debajo.
    Canvas(modifier.graphicsLayer()) {
        val t = (clock.longValue % lap) * (2 * PI).toFloat() / lap
        val colors = listOf(theme.to, theme.from, Color.White)
        waveMesh.clear()
        for (k in 0 until 3) {
            val mid = size.height / 2
            val steps = 60
            for (i in 0..steps) {
                val x = size.width * i / steps
                val u = i.toFloat() / steps
                // Envolvente: más alta en el centro, nula en los extremos.
                val env = sin(PI * u).toFloat()
                val y = mid + env * amp * size.height * 0.42f * sin(u * 9f + t * (1f + k * 0.35f) + k * 1.7f)
                wavePts[2 * i] = x; wavePts[2 * i + 1] = y
            }
            val half = (2.6f - k * 0.6f).dp.toPx() / 2
            val color = colors[k]
            waveMesh.line(wavePts, steps + 1, floatArrayOf(half + 0.6f, (half - 0.6f).coerceAtLeast(0.1f)), intArrayOf(color.copy(alpha = 0f).toArgb(), color.copy(alpha = 0.55f - k * 0.12f).toArgb()))
        }
        if (GlowMesh.ok) waveMesh.draw(this)
    }
}

/** Las tres ondas de una vez ([GlowMesh]); se dibuja siempre en el mismo hilo, así que sirve para todas. */
private val waveMesh = GlowMesh()
private val wavePts = FloatArray(2 * 61)

private fun DrawScope.microphone(theme: CardTheme, hot: Boolean) {
    val w = size.width
    val h = size.height
    val brush = Brush.linearGradient(listOf(Color.White, if (hot) Color.White else theme.to))
    // Cápsula
    drawRoundRect(brush, Offset(w * 0.34f, h * 0.04f), androidx.compose.ui.geometry.Size(w * 0.32f, h * 0.56f), androidx.compose.ui.geometry.CornerRadius(w * 0.16f))
    // Horquilla
    val arc = Stroke(w * 0.07f, cap = StrokeCap.Round)
    drawArc(brush, 0f, 180f, false, Offset(w * 0.20f, h * 0.18f), androidx.compose.ui.geometry.Size(w * 0.60f, h * 0.56f), style = arc)
    drawLine(brush, Offset(w * 0.5f, h * 0.74f), Offset(w * 0.5f, h * 0.92f), w * 0.07f, StrokeCap.Round)
    drawLine(brush, Offset(w * 0.32f, h * 0.94f), Offset(w * 0.68f, h * 0.94f), w * 0.07f, StrokeCap.Round)
}

/** Contenido de la tarjeta del Inicio. */
@Composable
fun AssistantCardBody() {
    val s by VoiceAssistant.state.collectAsStateWithLifecycle()
    val now = rememberNow()
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
        val total by com.cockpitf30.assistant.Silence.total.collectAsStateWithLifecycle()
        Text(if (total) "EN SILENCIO" else "ASISTENTE DE VOZ", style = MaterialTheme.typography.labelMedium, color = if (total) Cockpit.Copper else Cockpit.TextDim)
        Box(Modifier.weight(1f))
        Text("Athoox", style = MaterialTheme.typography.headlineSmall)
        // En silencio («desconecta»): se ve hasta cuándo, salvo mientras escucha o habla.
        val silentUntil by com.cockpitf30.assistant.Silence.until.collectAsStateWithLifecycle()
        val silent = !total && !s.active && silentUntil > now
        Text(
            if (silent) "En silencio hasta las " + java.time.Instant.ofEpochMilli(silentUntil).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                .let { "%d:%02d".format(it.hour, it.minute) } + " · solo avisos" else assistantStatus(s, now),
            style = MaterialTheme.typography.bodyMedium,
            color = if (s.active) Cockpit.Text else Cockpit.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Burbuja que aparece abajo, en cualquier pantalla, mientras el asistente escucha o responde:
 * así se ve qué ha entendido aunque no se esté en el Inicio.
 */
@Composable
fun BoxScope.AssistantOverlay() {
    val s by VoiceAssistant.state.collectAsStateWithLifecycle()
    // Al terminar de hablar no se quita de golpe: se deja unos segundos para acabar de leerla.
    val lingering = rememberLingering(s) && !s.reply.isNullOrBlank()
    AnimatedVisibility(
        !s.aboutToSpeak && (s.active || s.speaking || (lingering && s.phase != AssistantPhase.PAUSED)),
        Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        Row(
            Modifier.width(1000.dp).glassPanel(28.dp, CardTheme.ASSIST.to, smoke = 0.94f).padding(horizontal = 22.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Box(Modifier.size(width = 150.dp, height = 64.dp)) { VoiceWave(CardTheme.ASSIST, s, Modifier.fillMaxSize()) }
            // El mismo texto mientras habla y al ponerse a escuchar: con uno en cada sitio, al callar volvía a empezar desde arriba.
            val subtitle = remember { movableContentOf<AssistantState> { SubtitleText(it, Modifier.fillMaxWidth(), MaterialTheme.typography.headlineSmall) } }
            Column(Modifier.weight(1f)) {
                val heard = s.heard
                val showReply = (lingering || s.speaking) && heard.isNullOrBlank()
                if (s.phase == AssistantPhase.LISTENING && showReply) {
                    subtitle(s)
                    Text(if (s.paused) "En pausa · di «sigue» para continuar" else if (s.micOpening) "Un momento…" else "Te escucho, habla ahora", style = MaterialTheme.typography.bodyMedium, color = if (s.paused || s.micOpening) Cockpit.TextDim else Cockpit.BlueLight)
                } else if (s.phase == AssistantPhase.LISTENING) {
                    // 1.0.120: mientras piensa también escucha (por si añades algo): se ve «Pensando…».
                    val pensando = s.thinking && heard.isNullOrBlank()
                    Text(if (pensando) "Pensando…" else if (heard.isNullOrBlank()) (if (s.paused) "En pausa · di «sigue» para continuar" else if (s.micOpening) "Un momento…" else if (s.followUp) "Sigo escuchando, habla ahora" else "Te escucho, habla ahora") else "«$heard»", style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (pensando) "Si quieres añadir algo, sigue hablando" else if (s.engine == "Google") "Con el reconocedor de Google" else if (s.followUp) "Puedes seguir sin decir «Hola Athoox»" else "Di qué quieres: gasolineras, vehículo, tiempo…", style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim)
                } else {
                    if (!heard.isNullOrBlank()) Text("«$heard»", style = MaterialTheme.typography.bodyMedium, color = Cockpit.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (s.pondering) Text("Pensando…", style = MaterialTheme.typography.headlineSmall) else subtitle(s)
                }
            }
            if (!VoiceAssistant.demoHold) HushButton()
        }
    }
}

/**
 * Botón del pánico: «Silencio» lo calla del todo, igual que decir «¡silencio, Athoox!»; ya callado, «Despertar». Solo con el
 * dedo: si cogiera el foco del iDrive, se metería en medio cada vez que habla.
 */
@Composable
private fun HushButton() {
    val ctx = LocalContext.current
    val total by com.cockpitf30.assistant.Silence.total.collectAsStateWithLifecycle()
    val tint = if (total) Cockpit.BlueLight else Cockpit.Copper
    Box(
        Modifier.height(56.dp).glassPanel(28.dp, tint, smoke = 0.5f)
            .pointerInput(Unit) {
                detectTapGestures {
                    if (com.cockpitf30.assistant.Silence.total.value) VoiceAssistant.awaken(ctx, "botón") else VoiceAssistant.panic(ctx, "botón")
                }
            }.padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) { Text(if (total) "Despertar" else "Silencio", style = MaterialTheme.typography.titleMedium, color = tint) }
}
