package com.cockpitf30.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.assistant.AssistantPhase
import com.cockpitf30.assistant.Quiz
import com.cockpitf30.assistant.QuizGame
import com.cockpitf30.assistant.VoiceAssistant
import com.cockpitf30.ui.components.micOpening
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.vehicle.VehicleRepository
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Good = Color(0xFF3DDC97)
private val Bad = Color(0xFFFF6A55)
private val Gold = Color(0xFFFFC94D)

/** Un color por jugador (el mismo en el marcador y en el gráfico final). */
private val PLAYERS = listOf(Color(0xFF3FA9FF), Color(0xFFFFA25E), Color(0xFF3DDC97), Color(0xFFB58CFF), Color(0xFFFF7A90))
private fun playerColor(i: Int) = PLAYERS[i % PLAYERS.size]

/**
 * 1.0.112: el juego de preguntas a pantalla completa (antes, una tarjeta flotante que desde atrás no se
 * leía). Letras muy grandes; el acompañante puede tocar la respuesta. En marcha y en el turno del conductor
 * no enseña la pregunta. Al acabar, gráfico de puntos y el logro de quien gana. El juego sigue de viva voz
 * aunque se cambie de pantalla.
 */
@Composable
fun QuizScreen() {
    val game by Quiz.game.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        Quiz.onScreen.value = true
        onDispose {
            Quiz.onScreen.value = false
            // Una partida acabada no se queda esperando al volver.
            if (Quiz.game.value?.over == true) Quiz.game.value = null
        }
    }
    // Al contestar se ve un momento cuál era la buena, antes de pasar a la siguiente o al final.
    var seen by remember { mutableStateOf(game) }
    val now = game; val before = seen
    val answered = now != null && before != null && now.log.size == before.log.size + 1 && now.players == before.players
    LaunchedEffect(game) { if (answered) delay(REVEAL_MS); seen = game }
    // Se decide al componer (no en el efecto): así la siguiente no asoma ni un fotograma.
    val g = if (answered) before!!.copy(lastOk = now!!.lastOk, scores = now.scores) else now
    // En la demo, el rótulo va arriba: el marcador, por debajo.
    val top = if (com.cockpitf30.ui.components.DemoTour.running) 108.dp else 20.dp
    Column(Modifier.fillMaxSize().padding(start = 34.dp, end = 34.dp, top = top, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (g == null) { Waiting(); return@Column }
        Header(g)
        when {
            g.over -> Results(g, Modifier.weight(1f))
            g.paused -> Message("En pausa", "Di «seguimos jugando»", Modifier.weight(1f))
            else -> androidx.compose.runtime.key(g.asked) { Question(g, answered, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Waiting() {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Big("Preguntas y respuestas", 52.sp)
        Text("Di «vamos a jugar». Si viene alguien, preséntalo antes: «mi acompañante es…»", style = MaterialTheme.typography.titleLarge, color = Cockpit.TextDim, textAlign = TextAlign.Center)
        Spacer(Modifier.height(26.dp))
        Action("Jugar", 34.sp) { VoiceAssistant.quizStart(ctx) }
    }
}

@Composable
private fun Header(g: QuizGame) {
    val car by VehicleRepository.state.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth().height(74.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            g.players.forEachIndexed { i, p ->
                val on = !g.over && i == g.turn
                val c = playerColor(i)
                Row(
                    Modifier.weight(1f, fill = false).clip(RoundedCornerShape(18.dp)).background(if (on) c.copy(alpha = 0.30f) else Cockpit.Ink.copy(alpha = 0.06f))
                        .border(2.dp, if (on) c else Color.Transparent, RoundedCornerShape(18.dp)).padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(14.dp).background(c, CircleShape))
                    Text(p, Modifier.weight(1f, fill = false), fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Cockpit.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${g.scores[i]}", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Cockpit.Text)
                }
            }
        }
        // El cuadro no está a la vista: la velocidad, aquí.
        car.speedKmh?.let { Text("$it km/h", fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = Cockpit.Text, maxLines = 1) }
        if (!g.over) Text("${g.asked} de ${g.total}", fontSize = 26.sp, color = Cockpit.TextDim, maxLines = 1)
        if (g.paused) Action("Seguir", 26.sp) { VoiceAssistant.quizResume() }
        Action(if (g.over) "Cerrar" else "Terminar", 26.sp) { VoiceAssistant.quizEnd() }
    }
}

@Composable
private fun Question(g: QuizGame, answered: Boolean, modifier: Modifier) {
    val car by VehicleRepository.state.collectAsStateWithLifecycle()
    val eyesOnRoad = g.turn == 0 && (car.speedKmh ?: 0) > 5
    // Las respuestas entran una detrás de otra.
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (eyesOnRoad && answered) Message(if (g.lastOk == true) "¡Correcto!" else "Esta vez no", g.who, Modifier.weight(1f), if (g.lastOk == true) Good else Bad)
        else if (eyesOnRoad) Message("${g.who}, contesta de viva voz", "La pregunta no se enseña en tu turno con el coche en marcha", Modifier.weight(1f))
        else {
            Box(Modifier.fillMaxWidth().weight(0.8f), contentAlignment = Alignment.Center) {
                // Encoge si es larga, pero nunca por debajo de lo que se lee desde atrás.
                Big(g.question, when { g.question.length > 70 -> 50.sp; g.question.length > 48 -> 58.sp; else -> 66.sp }, lines = 3)
            }
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                g.options.forEachIndexed { i, o ->
                    val hit = answered && i == g.right
                    val pop by animateFloatAsState(if (hit) 1.04f else 1f, spring(dampingRatio = 0.45f, stiffness = 500f), label = "hit")
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .graphicsLayer {
                                val k = (enter.value * 1.6f - i * 0.3f).coerceIn(0f, 1f)
                                alpha = k * (if (answered && !hit) 0.35f else 1f); translationY = (1f - k) * 60f
                                scaleX = pop; scaleY = pop
                            }
                            .clip(RoundedCornerShape(26.dp)).background(if (hit) Good.copy(alpha = 0.38f) else Cockpit.Surface.copy(alpha = 0.85f))
                            .border(if (hit) 5.dp else 3.dp, if (hit) Good else playerColor(g.turn).copy(alpha = 0.75f), RoundedCornerShape(26.dp))
                            .focusProperties { canFocus = false }.clickable { VoiceAssistant.quizTap(g.asked, i) }.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text("${i + 1}", fontSize = 46.sp, fontWeight = FontWeight.Bold, color = playerColor(g.turn))
                        Big(o, when { o.length > 22 -> 42.sp; o.length > 13 -> 50.sp; else -> 60.sp }, lines = 3)
                    }
                }
            }
        }
        if (answered) Text(
            if (g.lastOk == true) "¡Correcto, ${g.who}!" else "Era ${g.options[g.right]}", Modifier.fillMaxWidth().height(46.dp),
            fontSize = 34.sp, fontWeight = FontWeight.Bold, color = if (g.lastOk == true) Good else Bad, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
        ) else Status(g)
    }
}

/** Línea de abajo: lo que oye, o cómo fue la anterior. Sustituye a la burbuja del asistente en esta pantalla. */
@Composable
private fun Status(g: QuizGame) {
    val s by VoiceAssistant.state.collectAsStateWithLifecycle()
    val other = s.phase == AssistantPhase.ANSWERING && s.reply?.contains(g.question) == false
    val (text, color) = when {
        s.phase == AssistantPhase.LISTENING -> (s.heard?.takeIf { it.isNotBlank() }?.let { "«$it»" } ?: if (s.micOpening) "Un momento…" else "Te escucho…") to Cockpit.BlueLight
        other -> s.reply.orEmpty() to Cockpit.Text
        g.lastText != null -> g.lastText to (if (g.lastOk == true) Good else Bad)
        else -> "Di uno, dos o tres, o la respuesta" to Cockpit.TextDim
    }
    Text(text, Modifier.fillMaxWidth().height(46.dp), fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = color, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Message(title: String, sub: String, modifier: Modifier, color: Color = Cockpit.Text) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Big(title, 60.sp, color = color)
        Text(sub, fontSize = 28.sp, color = Cockpit.TextDim, textAlign = TextAlign.Center)
    }
}

// ---------------------------------------------------------------- final

@Composable
private fun Results(g: QuizGame, modifier: Modifier) {
    val award = remember(g) { Quiz.award(g) }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(1_400, easing = FastOutSlowInEasing)) }
    Box(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(30.dp)) {
            // Puntos de cada jugador: una barra y, debajo, cada respuesta en orden (verde, acierto).
            Row(Modifier.weight(1.15f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally)) {
                val per = g.total / g.players.size
                g.players.forEachIndexed { i, p ->
                    Column(Modifier.weight(1f, fill = false).width(210.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.weight(1f).fillMaxWidth(0.72f), contentAlignment = Alignment.BottomCenter) {
                            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${g.scores[i]}", fontSize = 54.sp, fontWeight = FontWeight.Bold, color = Cockpit.Text)
                                val c = playerColor(i)
                                // Fracción de lo que queda bajo la cifra: todas las barras comparten escala.
                                Box(
                                    Modifier.fillMaxWidth().fillMaxHeight((g.scores[i] / per.toFloat() * grow.value).coerceIn(0.02f, 1f))
                                        .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).background(Brush.verticalGradient(listOf(c, c.copy(alpha = 0.45f)))),
                                )
                            }
                        }
                        Text(p, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = Cockpit.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            g.answersOf(i).forEach { ok -> Box(Modifier.size(16.dp).background(if (ok) Good else Bad.copy(alpha = 0.55f), CircleShape)) }
                        }
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Medal(Modifier.size(170.dp), award.gold, grow.value)
                Spacer(Modifier.height(12.dp))
                Text("LOGRO", fontSize = 22.sp, letterSpacing = 5.sp, fontWeight = FontWeight.SemiBold, color = Cockpit.TextDim)
                Big(award.title, 50.sp, color = if (!award.gold) Cockpit.Text else if (Cockpit.Light) Color(0xFFA86F0A) else Gold)
                Text(award.headline, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, color = Cockpit.Text, textAlign = TextAlign.Center)
                Text(award.why, fontSize = 26.sp, color = Cockpit.TextDim, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                val ctx = LocalContext.current
                Action("Otra partida", 30.sp) { VoiceAssistant.quizStart(ctx) }
            }
        }
        if (award.gold) Confetti(Modifier.fillMaxSize())
    }
}

/** Medalla con cinta y estrella; aparece girando un poco con [k] (0..1). */
@Composable
private fun Medal(modifier: Modifier, gold: Boolean, k: Float) {
    val metal = if (gold) listOf(Color(0xFFFFF0B8), Gold, Color(0xFFB87A12)) else listOf(Color(0xFFF4F8FC), Color(0xFFB9C6D6), Color(0xFF6D7C8E))
    Canvas(modifier) {
        val w = size.width; val h = size.height
        fun ribbon(x0: Float, x1: Float, c: Color) = drawPath(
            Path().apply { moveTo(w * x0, 0f); lineTo(w * (x0 + 0.2f), 0f); lineTo(w * (x1 + 0.1f), h * 0.46f); lineTo(w * (x1 - 0.1f), h * 0.46f); close() }, c,
        )
        ribbon(0.18f, 0.46f, Color(0xFF2F7FD0)); ribbon(0.62f, 0.54f, Color(0xFFD23A4B))
        val c = Offset(w / 2f, h * 0.64f); val r = w * 0.34f * (0.6f + 0.4f * k)
        drawCircle(Brush.linearGradient(metal, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r)), r, c)
        drawCircle(Color.White.copy(alpha = 0.55f), r * 0.82f, c, style = Stroke(w * 0.012f))
        rotate(-25f * (1f - k), c) { star(c, r * 0.6f, metal[2]) }
    }
}

private fun DrawScope.star(c: Offset, r: Float, color: Color) {
    val p = Path()
    for (i in 0 until 10) {
        val a = -PI / 2 + i * PI / 5
        val rr = if (i % 2 == 0) r else r * 0.42f
        val x = c.x + rr * cos(a).toFloat(); val y = c.y + rr * sin(a).toFloat()
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    drawPath(p, color)
}

/** Confeti unos segundos y fuera (no se queda animando: la GPU de la radio es modesta). */
@Composable
private fun Confetti(modifier: Modifier) {
    var t by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val t0 = withFrameMillis { it }
        while (t < CONFETTI_MS) withFrameMillis { t = it - t0 }
    }
    if (t >= CONFETTI_MS) return
    val bits = remember { val r = java.util.Random(7); List(70) { FloatArray(6) { r.nextFloat() } } }
    Canvas(modifier) {
        val s = t / 1000f
        val fade = ((CONFETTI_MS - t) / 900f).coerceIn(0f, 1f)
        bits.forEachIndexed { i, b ->
            val y = -0.15f - b[1] * 0.6f + s * (0.22f + 0.16f * b[2])
            if (y !in -0.05f..1.05f) return@forEachIndexed
            val x = b[0] + 0.03f * sin(s * 3f + b[3] * 6f)
            val p = Offset(x * size.width, y * size.height)
            rotate(s * 220f * (b[4] - 0.5f) + b[5] * 360f, p) {
                drawRect(playerColor(i).copy(alpha = 0.9f * fade), Offset(p.x - 7f, p.y - 4f), Size(14f, 8f))
            }
        }
    }
}

private const val CONFETTI_MS = 6_000L
/** Lo que se ve la respuesta buena antes de seguir. */
private const val REVEAL_MS = 1_900L

// ---------------------------------------------------------------- piezas

@Composable
private fun Big(text: String, size: TextUnit, lines: Int = 2, color: Color = Cockpit.Text) {
    Text(text, fontSize = size, lineHeight = size * 1.12f, fontWeight = FontWeight.Bold, color = color, textAlign = TextAlign.Center, maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Action(text: String, size: TextUnit, onClick: () -> Unit) {
    Text(
        text,
        Modifier.clip(RoundedCornerShape(16.dp)).background(Cockpit.Blue.copy(alpha = 0.30f)).border(1.5.dp, Cockpit.BlueLight.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp),
        fontSize = size, fontWeight = FontWeight.SemiBold, color = Cockpit.Text, maxLines = 1,
    )
}
