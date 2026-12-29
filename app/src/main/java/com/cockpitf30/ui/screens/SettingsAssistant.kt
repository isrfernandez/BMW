package com.cockpitf30.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cockpitf30.assistant.RobotVoice
import com.cockpitf30.assistant.VoiceAssistant
import com.cockpitf30.radio.Radio
import com.cockpitf30.system.AppSettings
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.numeric

// Ajustes › Asistente de voz: activación, voz (local o Google Cloud), personalidad y claves.

@Composable
internal fun AssistantSettings() {
    val ctx = LocalContext.current
    val settings = remember { AppSettings(ctx) }
    val assistant = VoiceAssistant
    val voice by assistant.state.collectAsStateWithLifecycle()

    SettingGroup("«Hola Athoox»") {
        var on by remember { mutableStateOf(settings.assistantEnabled) }
        ToggleRow("Asistente de voz", "Escucha «Hola Athoox» para pedir el tiempo, navegar, llamar, poner la radio…", on) {
            on = it; assistant.setEnabled(ctx, it)
        }
        var talks by remember { mutableStateOf(settings.assistantSpeaks) }
        ToggleRow("Responde en voz alta", "Si lo quitas, las respuestas solo salen en pantalla.", talks, enabled = on) {
            talks = it; settings.assistantSpeaks = it
        }
        if (talks) {
            var vol by remember { mutableStateOf(settings.assistantVolume) }
            StepperRow(
                "Volumen del asistente",
                "Su voz respecto al volumen general, para equilibrarla con Maps y la radio. Más de 100 % solo con la voz TARS.",
                "$vol %",
                onMinus = { vol = (vol - 10).coerceAtLeast(10); settings.assistantVolume = vol; assistant.testVolume(ctx) },
                onPlus = { vol = (vol + 10).coerceAtMost(150); settings.assistantVolume = vol; assistant.testVolume(ctx) },
            )
        }
        var over by remember { mutableStateOf(settings.assistantVoiceOver) }
        ToggleRow("Escucharte si le hablas encima (experimental)", "Siempre se corta con «Hola Athoox», «para», «cancela», «espera», «vale, vale» o «déjalo», tocando la tarjeta o con el botón de voz del volante. Activado, si oye algo encima baja la voz un momento: si entiende palabras tuyas se calla y te escucha; si era su eco o la radio, sigue. Con la voz TARS o la de la nube.", over, enabled = on) {
            over = it; settings.assistantVoiceOver = it; VoiceAssistant.restartListening(ctx)
        }
        var follow by remember { mutableStateOf(settings.assistantFollowUp) }
        ToggleRow("Sigue escuchando tras responder", "Puedes decir «otra», «¿y mañana?» o «repite» sin volver a decir «Hola Athoox».", follow, enabled = on) {
            follow = it; settings.assistantFollowUp = it
        }
        if (follow) {
            var secs by remember { mutableStateOf(settings.assistantFollowSeconds) }
            val opts = listOf(3, 5, 8, 12)
            ChoiceRow("Tiempo de escucha tras responder", "Lo que espera tu respuesta antes de volver a «Hola Athoox». Si empiezas a hablar, espera a que acabes.", opts.map { "$it s" }, opts.indexOf(secs).let { if (it < 0) 1 else it }) {
                secs = opts[it]; settings.assistantFollowSeconds = secs
            }
        }
        var withGoogle by remember { mutableStateOf(settings.commandsWithGoogle) }
        val hasGoogle = remember { assistant.googleAvailable() }
        ChoiceRow(
            "Entender las órdenes con",
            if (hasGoogle) "Google entiende el habla normal mucho mejor (necesita conexión o el idioma descargado). «Hola Athoox» lo sigue oyendo el reconocedor sin conexión."
            else "Esta radio no tiene el reconocedor de Google: se usa el de sin conexión.",
            listOf("Google", "Sin conexión"), if (withGoogle && hasGoogle) 0 else 1,
        ) {
            withGoogle = it == 0; settings.commandsWithGoogle = withGoogle
        }
        var sens by remember { mutableStateOf(settings.wakeSensitivity) }
        ChoiceRow("Sensibilidad al oír «Hola Athoox»", "Alta lo oye mejor con ruido, pero salta más veces sin querer.", listOf("Baja", "Normal", "Alta"), 2 - sens) {
            sens = 2 - it; settings.wakeSensitivity = sens
        }
    }

    SettingGroup("Voz") {
        var robot by remember { mutableStateOf(settings.assistantRobotVoice) }
        ChoiceRow("Tipo de voz", "TARS: grave y pausada, con efecto robot. Radio: la voz normal del sistema.", listOf("Estilo TARS", "Voz de la radio"), if (robot) 0 else 1) {
            robot = it == 0
            settings.assistantRobotVoice = robot
            assistant.applyVoice()
        }
        if (robot) {
            val strengths = RobotVoice.Strength.entries
            var strength by remember { mutableStateOf(settings.assistantRobotStrength) }
            ChoiceRow("Efecto robot", null, strengths.map { it.label }, strengths.indexOf(strength)) {
                strength = strengths[it]
                settings.assistantRobotStrength = strength
                assistant.applyVoice()
                assistant.testVoice(ctx)
            }
        }
        var rate by remember { mutableStateOf(settings.assistantSpeechRate) }
        StepperRow("Velocidad", "Sobre la del tipo de voz. 100 % = normal.", "$rate %",
            onMinus = { rate = (rate - 5).coerceAtLeast(50); settings.assistantSpeechRate = rate; assistant.applyVoice(); assistant.testVoice(ctx) },
            onPlus = { rate = (rate + 5).coerceAtMost(200); settings.assistantSpeechRate = rate; assistant.applyVoice(); assistant.testVoice(ctx) })
        var pitch by remember { mutableStateOf(settings.assistantPitch) }
        StepperRow("Tono", "Menos = más grave. 100 % = el del tipo de voz.", "$pitch %",
            onMinus = { pitch = (pitch - 5).coerceAtLeast(50); settings.assistantPitch = pitch; assistant.applyVoice(); assistant.testVoice(ctx) },
            onPlus = { pitch = (pitch + 5).coerceAtMost(150); settings.assistantPitch = pitch; assistant.applyVoice(); assistant.testVoice(ctx) })
        var cloud by remember { mutableStateOf(settings.assistantCloudVoice) }
        var cloudKey by remember { mutableStateOf(settings.assistantCloudKey) }
        var editKey by remember { mutableStateOf(false) }
        ChoiceRow("Voz en la nube (Google)", "Más natural y entona las preguntas. Usa datos y tu clave de Google Cloud; sin cobertura, la voz de la radio.", listOf("Sí", "No"), if (cloud) 0 else 1) {
            cloud = it == 0
            settings.assistantCloudVoice = cloud
            if (cloud && cloudKey == null) editKey = true else if (cloud) assistant.testCloudVoice(ctx)
        }
        if (cloud) {
            ActionRow("Clave de Google Cloud",
                (if (cloudKey == null) "Sin clave. En console.cloud.google.com: activa «Cloud Text-to-Speech API» y crea una clave de API."
                else "Guardada (…${cloudKey!!.takeLast(4)}).") + (com.cockpitf30.assistant.CloudTts.lastError?.let { " Último error: $it" } ?: ""),
                if (cloudKey == null) "Añadir" else "Cambiar") { editKey = true }
            var cap by remember { mutableStateOf(settings.cloudMonthlyCap) }
            // Uso del mes, al día mientras la pantalla está abierta (cada frase lo sube).
            var used by remember { mutableStateOf(settings.cloudCharsThisMonth) }
            LaunchedEffect(Unit) { while (true) { used = settings.cloudCharsThisMonth; kotlinx.coroutines.delay(3_000) } }
            CloudUsageBar(used, cap)
            StepperRow("Tope al mes",
                "Al llegar, voz de la radio hasta el mes siguiente.",
                "${cap / 1000} mil",
                onMinus = { cap = (cap - 100_000).coerceAtLeast(100_000); settings.cloudMonthlyCap = cap },
                onPlus = { cap = (cap + 100_000).coerceAtMost(2_000_000); settings.cloudMonthlyCap = cap })
            var cloudVoice by remember { mutableStateOf(settings.assistantCloudVoiceName) }
            ChoiceRow("Voz de la nube",
                "$cloudVoice (${if (cloudVoice in com.cockpitf30.assistant.CloudTts.MALE) "hombre" else "mujer"}). «Cambiar» las va probando.",
                listOf("Probar", "Cambiar ›"), 0) {
                if (it == 0) assistant.testCloudVoice(ctx) else cloudVoice = assistant.nextCloudVoice(ctx)
            }
        }
        if (editKey) TextDialog("Clave de API de Google Cloud", cloudKey.orEmpty(), onDismiss = { editKey = false }, keyboard = androidx.compose.ui.text.input.KeyboardType.Text) { v ->
            val k = v.trim()
            when {
                k.isEmpty() -> { settings.assistantCloudKey = null; cloudKey = null; editKey = false; null }
                k.length < 30 || k.contains(' ') -> "No parece una clave de API (suelen empezar por AIza…)."
                else -> { settings.assistantCloudKey = k; cloudKey = k; editKey = false; assistant.testCloudVoice(ctx); null }
            }
        }
        var netVoice by remember { mutableStateOf(settings.assistantNetVoice) }
        ChoiceRow("Voz con Internet", "Con datos, la misma voz en su versión de red de Google (si la tiene). Sin cobertura vuelve sola a la del coche.", listOf("Sí", "No"), if (netVoice) 0 else 1) {
            netVoice = it == 0
            settings.assistantNetVoice = netVoice
            assistant.applyVoice()
            assistant.testNetVoice(ctx)
        }
        var voiceName by remember { mutableStateOf(settings.assistantVoiceName) }
        val voices = remember(voice.phase, voiceName) { assistant.spanishVoices() }
        if (voices.isNotEmpty()) {
            // El motor no siempre dice qué voz es de hombre: «Cambiar voz» las va probando.
            ChoiceRow(
                "Voz",
                "En uso: ${assistant.currentVoice() ?: "—"} (${voices.size} voces en español)",
                listOf("Automática", "Cambiar voz ›"), if (voiceName == null) 0 else 1,
            ) {
                if (it == 0) {
                    voiceName = null
                    settings.assistantVoiceName = null
                    assistant.applyVoice(null)
                    assistant.testVoice(ctx)
                } else {
                    voiceName = assistant.nextVoice(ctx)
                }
            }
        }
        ActionRow("Probar la voz", "Dice una frase con la voz elegida.", "Probar") { assistant.testVoice(ctx) }
        val tts by assistant.ttsStatus.collectAsStateWithLifecycle()
        when (tts) {
            VoiceAssistant.TtsStatus.NO_ENGINE -> ActionRow("Falta el motor de voz", "La radio no tiene motor de voz: instala «Servicios de voz de Google».", "Instalar") {
                assistant.installVoiceEngine(ctx)
            }
            VoiceAssistant.TtsStatus.NO_SPANISH -> ActionRow("Falta la voz en español", "El motor de voz no tiene español descargado.", "Descargar") {
                assistant.installSpanishVoice(ctx)
            }
            else -> Unit
        }
    }

    SettingGroup("Preguntas a Google") {
        // «Pregunta a Google…» lee la respuesta en dos o tres frases, sin abrir nada en pantalla.
        var answerKey by remember { mutableStateOf(settings.assistantAnswerKey) }
        var editAnswerKey by remember { mutableStateOf(false) }
        val cloudFallback = settings.assistantCloudKey != null
        ActionRow("Clave de Gemini",
            (if (answerKey == null) {
                "Gratis en aistudio.google.com › Get API key." + (if (cloudFallback) " Mientras, se prueba la clave de la voz en la nube." else " Sin clave contesta con Wikipedia.")
            } else "Guardada (…${answerKey!!.takeLast(4)}). Va primero: busca en Google y resume en una sola consulta.") +
                (com.cockpitf30.assistant.WebAnswer.lastModel?.let { " Modelo: $it." } ?: "") +
                (com.cockpitf30.assistant.WebAnswer.lastError?.let { " Último error: $it" } ?: ""),
            if (answerKey == null) "Añadir" else "Cambiar") { editAnswerKey = true }
        var serpKey by remember { mutableStateOf(settings.assistantSerpKey) }
        var editSerpKey by remember { mutableStateOf(false) }
        ActionRow("Clave de SerpApi",
            (if (serpKey == null) "Resultados reales de Google (plan gratuito en serpapi.com, unas 100 búsquedas al mes)."
            else "Guardada (…${serpKey!!.takeLast(4)}). De reserva si Gemini falla (sin clave de Gemini, va primero).") +
                (com.cockpitf30.assistant.WebAnswer.serpError?.let { " Último error: $it" } ?: ""),
            if (serpKey == null) "Añadir" else "Cambiar") { editSerpKey = true }
        if (serpKey != null) {
            var serpCap by remember { mutableStateOf(settings.serpMonthlyCap) }
            var serpUsed by remember { mutableStateOf(settings.serpSearchesThisMonth) }
            LaunchedEffect(Unit) { while (true) { serpUsed = settings.serpSearchesThisMonth; kotlinx.coroutines.delay(3_000) } }
            StepperRow("Búsquedas al mes", "Usadas $serpUsed este mes. Al llegar al tope, Gemini o Wikipedia hasta el mes siguiente.", "$serpCap",
                onMinus = { serpCap = (serpCap - 20).coerceAtLeast(20); settings.serpMonthlyCap = serpCap },
                onPlus = { serpCap = (serpCap + 20).coerceAtMost(5000); settings.serpMonthlyCap = serpCap })
        }
        if (editSerpKey) TextDialog("Clave de SerpApi", serpKey.orEmpty(), onDismiss = { editSerpKey = false }, keyboard = androidx.compose.ui.text.input.KeyboardType.Text) { v ->
            val k = v.trim()
            when {
                k.isEmpty() -> { settings.assistantSerpKey = null; serpKey = null; editSerpKey = false; null }
                !Regex("^[0-9a-fA-F]{40,80}$").matches(k) -> "No parece una clave de SerpApi (64 letras y números, en serpapi.com › API Key)."
                else -> { settings.assistantSerpKey = k; serpKey = k; editSerpKey = false; assistant.testWebAnswer(ctx); null }
            }
        }
        ActionRow("Tráfico", "«¿Hay atasco en la A-4?» lo contesta la DGT (gratis, sin clave; no cubre Cataluña ni el País Vasco).", "Probar") { assistant.testTraffic(ctx) }
        ActionRow("Probar", "Pregunta qué tiempo hará mañana en Chipiona y lee la respuesta.", "Probar") { assistant.testWebAnswer(ctx) }
        if (editAnswerKey) TextDialog("Clave de API de Gemini", answerKey.orEmpty(), onDismiss = { editAnswerKey = false }, keyboard = androidx.compose.ui.text.input.KeyboardType.Text) { v ->
            val k = v.trim()
            when {
                k.isEmpty() -> { settings.assistantAnswerKey = null; answerKey = null; editAnswerKey = false; null }
                k.length < 30 || k.contains(' ') -> "No parece una clave de API (suelen empezar por AIza…)."
                else -> { settings.assistantAnswerKey = k; answerKey = k; editAnswerKey = false; assistant.testWebAnswer(ctx); null }
            }
        }
    }

    SettingGroup("Personalidad") {
        LaunchedEffect(Unit) { assistant.loadHumor(ctx) }
        val humor by assistant.humor.collectAsStateWithLifecycle()
        StepperRow("Humor", "0 % responde seco; 100 % siempre con una broma. Por voz: «humor al 60 por ciento».", "$humor %",
            onMinus = { assistant.setHumor(ctx, humor - 5) }, onPlus = { assistant.setHumor(ctx, humor + 5) })
        val levels = listOf(0, 25, 50, 75, 100)
        ChoiceRow("Niveles rápidos", null, levels.map { "$it %" }, levels.indexOf(humor)) { assistant.setHumor(ctx, levels[it]) }
        // Los conductores están en Ajustes › Usuarios.
        var name by remember { mutableStateOf(settings.assistantUserName) }
        ActionRow(
            "Memoria",
            (name?.let { "Sabe que te llamas $it." } ?: "Aún no sabe tu nombre: ponlo en Usuarios.") + " Olvidar borra también lo aprendido y las frases recientes.",
            "Olvidar",
        ) {
            assistant.forgetMemory(ctx)
            name = null
        }
        var learn by remember { mutableStateOf(settings.assistantLearn) }
        ToggleRow("Aprender de lo que le cuentas", "Al charlar recuerda tus gustos y costumbres, no los de tus acompañantes. Lo aprendido se manda a Gemini con cada charla. También: «recuerda que…» y «¿qué sabes de mí?».", learn) {
            learn = it; settings.assistantLearn = it
        }
        val known by assistant.memory.collectAsStateWithLifecycle()
        val taught by assistant.shortcuts.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) { assistant.loadMemory(ctx) }
        known.reversed().forEach { n -> ActionRow("«${n.text}»", null, "Olvidar") { assistant.forgetNote(ctx, n) } }
        taught.forEach { s -> ActionRow("Cuando dices «${s.phrase}»", s.order, "Olvidar") { assistant.forgetShortcut(ctx, s) } }
    }
}

/**
 * Consumo de la voz de Google este mes: barra sobre el millón gratuito, verde → ámbar → roja, con una
 * marca en el tope de la app (a partir de ahí, voz de la radio).
 */
@Composable
internal fun CloudUsageBar(used: Int, cap: Int) {
    val free = 1_000_000
    val scale = maxOf(free, cap).toFloat()
    val frac = (used / scale).coerceIn(0f, 1f)
    val ofCap = used.toFloat() / cap
    val color = when {
        ofCap >= 1f -> Color(0xFFE5484D)
        ofCap >= 0.75f -> Color(0xFFF5A524)
        else -> Color(0xFF3DD68C)
    }
    fun n(v: Int) = "%,d".format(java.util.Locale("es", "ES"), v).replace(',', '.')
    Column(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text("Voz de Google este mes", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Cockpit.Text)
            Text("${(ofCap * 100).toInt().coerceAtMost(999)} % del tope", style = numeric(22, FontWeight.Medium), color = color)
        }
        Spacer(Modifier.height(8.dp))
        val ink = Cockpit.Text
        Canvas(Modifier.fillMaxWidth().height(18.dp)) {
            val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2, size.height / 2)
            drawRoundRect(ink.copy(alpha = 0.14f), cornerRadius = r)
            if (frac > 0f) drawRoundRect(color, size = size.copy(width = maxOf(size.height, size.width * frac)), cornerRadius = r)
            // Marcas: tope de la app (fuerte) y millón gratuito (gris), si caben dentro.
            val xCap = size.width * (cap / scale)
            drawLine(ink, androidx.compose.ui.geometry.Offset(xCap, -4f), androidx.compose.ui.geometry.Offset(xCap, size.height + 4f), strokeWidth = 4f)
            if (cap != free) {
                val xFree = (size.width * (free / scale)).coerceAtMost(size.width - 2f)
                drawLine(ink.copy(alpha = 0.45f), androidx.compose.ui.geometry.Offset(xFree, 0f), androidx.compose.ui.geometry.Offset(xFree, size.height), strokeWidth = 2f)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "${n(used)} caracteres · tope ${n(cap)} · gratis hasta ${n(free)}" +
                if (used >= cap) ". Tope alcanzado: voz de la radio hasta el día 1." else "",
            style = MaterialTheme.typography.bodyMedium, color = Cockpit.Text.copy(alpha = 0.7f),
        )
    }
}
