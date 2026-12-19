package com.cockpitf30.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.assistant.Quiz
import com.cockpitf30.assistant.QuizGame
import com.cockpitf30.assistant.VoiceAssistant
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.vehicle.VehicleRepository

private val Good = Color(0xFF3DDC97)
private val Bad = Color(0xFFFF6A55)

/**
 * Tarjeta del juego de preguntas: marcador, pregunta y tres respuestas grandes que el acompañante puede
 * tocar. En marcha y en el turno del conductor no enseña la pregunta: se contesta de viva voz, sin mirar.
 * La ruleta no entra en ella (el foco sigue en la pantalla de debajo).
 */
@Composable
fun QuizCard(modifier: Modifier = Modifier) {
    val game by Quiz.game.collectAsStateWithLifecycle()
    val car by VehicleRepository.state.collectAsStateWithLifecycle()
    // Se recuerda la última para que se vea mientras se desvanece.
    var last by remember { mutableStateOf<QuizGame?>(null) }
    if (game != null) last = game
    LaunchedEffect(game?.over) { if (game?.over == true) { kotlinx.coroutines.delay(15_000); if (Quiz.game.value?.over == true) Quiz.game.value = null } }
    AnimatedVisibility(game != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        val g = last ?: return@AnimatedVisibility
        val eyesOnRoad = g.turn == 0 && (car.speedKmh ?: 0) > 5
        Column(
            // Fondo propio: en iDrive el cristal deja ver lo de detrás y la pregunta no se leía bien.
            Modifier.width(860.dp).background(Cockpit.Surface.copy(alpha = 0.95f), RoundedCornerShape(26.dp)).glassPanel(26.dp, Cockpit.Blue, smoke = 0.97f).padding(horizontal = 26.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) { g.players.forEachIndexed { i, p ->
                    val on = !g.over && i == g.turn
                    Row(
                        Modifier.weight(1f, fill = false).clip(RoundedCornerShape(12.dp)).background(if (on) Cockpit.Blue.copy(alpha = 0.35f) else Cockpit.Ink.copy(alpha = 0.06f)).padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(p, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${g.scores[i]}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                } }
                if (!g.over) Text("${g.asked}/${g.total}", style = MaterialTheme.typography.titleMedium, color = Cockpit.TextDim)
                if (g.paused) Pill("Seguir") { VoiceAssistant.quizResume() }
                Pill(if (g.over) "Cerrar" else "Terminar") { VoiceAssistant.quizEnd() }
            }
            g.lastText?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = if (g.lastOk == true) Good else Bad, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            when {
                g.over -> Text("Fin de la partida. Di «otra partida» para la revancha.", style = MaterialTheme.typography.titleLarge)
                g.paused -> Text("En pausa. Di «seguimos jugando».", style = MaterialTheme.typography.titleLarge)
                eyesOnRoad -> Text("${g.who}, contesta de viva voz.", style = MaterialTheme.typography.titleLarge)
                else -> {
                    Text(g.question, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        g.options.forEachIndexed { i, o ->
                            Box(
                                Modifier.weight(1f).heightIn(min = 84.dp).clip(RoundedCornerShape(16.dp)).background(Cockpit.Ink.copy(alpha = 0.08f))
                                    .border(1.5.dp, Cockpit.Ink.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
                                    .focusProperties { canFocus = false }.clickable { VoiceAssistant.quizTap(g.asked, i) }.padding(horizontal = 12.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text("${i + 1} · $o", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    Text(
        text,
        Modifier.clip(RoundedCornerShape(12.dp)).background(Cockpit.Ink.copy(alpha = 0.10f)).focusProperties { canFocus = false }.clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
        style = MaterialTheme.typography.titleMedium, maxLines = 1,
    )
}
