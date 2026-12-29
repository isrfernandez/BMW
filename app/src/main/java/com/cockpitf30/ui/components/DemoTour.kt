package com.cockpitf30.ui.components

import android.content.Context
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import com.cockpitf30.service.DemoRecordService
import com.cockpitf30.system.ScreenRecorder
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cockpitf30.assistant.VoiceAssistant
import com.cockpitf30.nav.RouteAlerts
import com.cockpitf30.nav.RouteTracker
import com.cockpitf30.service.VehicleService
import com.cockpitf30.system.AppSettings
import com.cockpitf30.system.SourceMode
import com.cockpitf30.ui.screens.Screen
import com.cockpitf30.ui.screens.SettingsSection
import com.cockpitf30.ui.theme.DriveMode
import com.cockpitf30.ui.theme.DriveModes
import com.cockpitf30.ui.theme.HomeLayout
import com.cockpitf30.ui.theme.numeric
import com.cockpitf30.vehicle.VehicleRepository
import com.cockpitf30.vehicle.source.DemoDrive
import com.cockpitf30.vehicle.telemetry.DragTimes
import com.cockpitf30.vehicle.trip.TripComputer
import com.cockpitf30.weather.Place
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Modo demo (botón en Diagnóstico): recorre solo, en unos 3 minutos y medio, todo lo que hace la app
 * y lo pone a prueba, sobre una ruta de ejemplo por Madrid (Atocha–Castellana–Plaza de Castilla, ver
 * DemoRoute) con datos de ejemplo que van en la app (ver DemoData: nada depende de Internet ni del GPS): las tres vistas del cuadro, el asistente contestando por voz
 * (sin micrófono) y charlando, la barra lateral reordenándose (sin guardar), las gasolineras y dónde
 * comer por voz, el resumen del viaje, el tiempo con el viento, el viento en ruta en términos
 * náuticos, un aviso turístico en ruta, Turismo con sus
 * pestañas, una salida desde parado cronometrada en Rendimiento, los modos de color y un repaso
 * rápido de cada sección de Ajustes (las filas enseñan el cambio sin guardarlo). El rótulo va
 * arriba (abajo salen los subtítulos del asistente) y dice qué se ve y cuánto falta.
 * Mientras dura, los datos del coche son los de la demo y las marcas del cronómetro no se guardan;
 * al acabar, o al pulsar «Detener» o atrás, todo vuelve a como estaba.
 */
object DemoTour {
    /** Lo que puede hacer un paso mientras se ve: cambiar el rótulo y esperar. */
    class Cue(val app: Context, val scope: CoroutineScope) {
        fun caption(text: String) { DemoTour.caption = text }
        /** Espera a que Athoox empiece a hablar (como mucho [maxMs]). */
        suspend fun speaks(maxMs: Long = 8_000L) { var w = 0L; while (!assistantTalking() && w < maxMs) { delay(100); w += 100 } }
        /** Espera a que Athoox acabe de hablar (como mucho [maxMs]). */
        suspend fun quiet(maxMs: Long = 25_000L) { delay(300); var w = 0L; while (assistantTalking() && w < maxMs) { delay(100); w += 100 } }
    }

    /** Un paso del recorrido: qué pantalla, con qué modo, cuánto tiempo y qué hace mientras. */
    class Step(
        val screen: Screen,
        val title: String,
        val text: String,
        val seconds: Int = 6,
        val section: SettingsSection? = null,
        /** Modo de color que se enseña (null = el del conductor, con su estilo y su vídeo). */
        val mode: DriveMode? = null,
        /** Tema diurno impuesto (null = el del conductor). Va con [mode] NORMAL: de noche manda Night y salía oscuro. */
        val daylight: Boolean? = null,
        /** Vista del centro del cuadro del Inicio: −1 Athos, 0 coche, 1 mapa. */
        val clusterPage: Int? = null,
        /** Diseño del Inicio que se enseña (cuadro y tarjetas, o pantalla completa). */
        val layout: HomeLayout = HomeLayout.CLASSIC,
        /** No se cambia de escena hasta que el guion acabe (false: el guion dura lo que la escena). */
        val hold: Boolean = true,
        val run: (suspend Cue.() -> Unit)? = null,
    )

    /** Lo que se le «dice» al asistente en la demo (probado en VoiceCommandsTest). */
    const val ASK_RANGE = "¿cuánta autonomía me queda?"
    const val ASK_FUEL = "busca la gasolinera más cercana"
    const val ASK_CHAT = "cuéntame una curiosidad"
    const val ASK_EAT = "¿dónde puedo comer por aquí?"
    const val ASK_WEATHER = "¿qué tiempo hace?"
    const val ASK_QUIZ = "vamos a jugar"
    const val ASK_SLEEP = "¿dónde puedo dormir esta noche?"
    const val ASK_NEARBY = "¿qué hay por aquí?"
    /** La acompañante de la demo. */
    const val PASSENGER = "Lourdes"
    const val PASSENGER_WELCOME = "¡Bienvenida a bordo, $PASSENGER! Soy Athoox, el copiloto de serie. Cinturón, buena música y conversación: del resto me ocupo yo."
    const val ASK_PASSENGER = "me acompaña $PASSENGER"
    const val ASK_PASSENGER_BYE = "$PASSENGER se baja aquí"

    /** Destino de la demo: el final del recorrido, para enseñar la ruta con destino. */
    val PLAZA_CASTILLA = Place("Plaza de Castilla", "Madrid", "España", 40.4669, -3.6889)

    /** La charla de la demo: la pregunta del copiloto, lo que «contestas», su réplica y la foto. */
    const val CHAT_QUESTION = "Por cierto, ¿cuál fue tu primer coche? Los primeros nunca se olvidan."
    const val CHAT_ANSWER = "Un SEAT 600 blanco, el de mi padre."
    const val CHAT_REPLY = "¡Un Seiscientos! El coche que motorizó España. Con sus seiscientos centímetros cúbicos subía los puertos con paciencia y toda la familia dentro. Seguro que aún te acuerdas del olor a verano."
    const val CHAT_TOPIC = "SEAT 600"

    /** Duración máxima de toda la demo (1.0.118: 6 minutos, para que se vea todo lo que hace). */
    const val MAX_SECONDS = 360

    val steps: List<Step> = listOf(
        Step(Screen.HOME, "Inicio · vista Athoox", "Demo por Madrid: de Atocha por el Prado y la Castellana hasta Plaza de Castilla. Con tu estilo y tu vídeo; el cuadro tiene tres vistas: Athoox, coche y mapa.", 6, clusterPage = -1),
        Step(Screen.HOME, "Asistente Athoox", "«Athoox, ¿cuánta autonomía me queda?»: contesta por voz y el triángulo late con su voz.", 11, clusterPage = -1) {
            delay(400)
            VoiceAssistant.demoAsk(ASK_RANGE)
        },
        Step(Screen.HOME, "Charla con Athoox", "«Cuéntame una curiosidad»: también cuenta chistes, adivinanzas y refranes, y no repite hasta agotarlos.", 10, clusterPage = -1) {
            delay(400)
            VoiceAssistant.demoAsk(ASK_CHAT)
        },
        Step(Screen.HOME, "Copiloto · charla con foto", "El copiloto saca conversación: «¿Cuál fue tu primer coche?». Contestas tras el aviso y te sigue el hilo.", 20, clusterPage = -1) {
            delay(400)
            VoiceAssistant.demoChatQuestion(CHAT_QUESTION)
            speaks(); quiet()
            caption("Tú: «$CHAT_ANSWER» Athoox reacciona a lo que dices y saca la foto de lo que habláis.")
            delay(900)
            VoiceAssistant.demoChatAnswer(CHAT_ANSWER, CHAT_REPLY, CHAT_TOPIC)
            speaks(); delay(4500)
            caption("Mientras piensa sale «Pensando…»; si se queda sin la voz de Google, lo dice con humor y vuelve a avisar cuando la recupera.")
        },
        Step(Screen.HOME, "Acompañantes · se sube", "«Me acompaña $PASSENGER»: le saluda por su nombre y desde entonces reparte la conversación entre los dos.", 18, clusterPage = -1) {
            delay(400)
            VoiceAssistant.demoPassenger(PASSENGER, ASK_PASSENGER, PASSENGER_WELCOME)
            speaks(); quiet()
            caption("Su turno: curiosidades, adivinanzas o un recado para $PASSENGER. Al conductor se le sigue hablando igual.")
            delay(500)
            VoiceAssistant.demoPassengerTalk()
        },
        Step(Screen.HOME, "Inicio · coche", "Barras metálicas de velocidad y vueltas: cobre, cobre rosado y rojo según subes. Marcha, consejo de cambio y la ficha de mantenimiento o ITV.", 7, clusterPage = 0),
        Step(Screen.HOME, "Inicio · mapa", "Mapa propio con la ruta por la Castellana, girando con la marcha; se aleja solo al ir más rápido.", 6, clusterPage = 1),
        Step(Screen.HOME, "Inicio · tarjetas", "Tiempo, radio, viaje, gasolineras, rendimiento, turismo, juego… Cada tarjeta abre su pantalla.", 5, clusterPage = 1),
        Step(Screen.HOME, "Pantalla completa", "Otro diseño (Ajustes › Diseño de la pantalla): sin la fila de tarjetas, el cuadro ocupa toda la altura y se ve más grande.", 5,
            clusterPage = -1, layout = HomeLayout.FULL),
        Step(Screen.CARDS, "Pantalla completa · tarjetas", "Con Home (o diciendo «menú») se abren las tarjetas en grande; Home vuelve al cuadro.", 6, layout = HomeLayout.FULL),
        Step(Screen.HOME, "Barra lateral", "Mantén pulsado un botón y arrástralo (o OK mantenido y ruleta) para cambiar el orden. La demo no lo guarda.", 7, clusterPage = 1) {
            delay(800)
            val id = SidebarMove.order?.invoke()?.lastOrNull() ?: return@Step
            SidebarMove.start?.invoke(id)
            try {
                repeat(2) { delay(900); SidebarMove.step?.invoke(-1) }
                delay(1500)
                repeat(2) { delay(600); SidebarMove.step?.invoke(1) }
                delay(800)
            } finally {
                SidebarMove.cancel?.invoke()
            }
        },
        Step(Screen.HOME, "Gasolineras por voz", "«Athoox, busca la gasolinera más cercana»: abre los precios del Ministerio (aquí, de ejemplo) y te dice la mejor.", 10) {
            delay(300)
            VoiceAssistant.demoAsk(ASK_FUEL)
            // Si el asistente no abre la pantalla (p. ej. sin voz instalada), se abre igual.
            delay(2500)
            navigator?.invoke(Screen.FUEL)
        },
        Step(Screen.HOME, "Dónde comer", "«¿Dónde puedo comer por aquí?»: busca restaurantes cerca, te dice el mejor con su foto y pregunta «¿te llevo?».", 11, clusterPage = 1) {
            delay(400)
            VoiceAssistant.demoAsk(ASK_EAT)
            delay(5000)
            caption("En ruta avisa solo: restaurantes a la hora de comer o cenar, y hoteles o campings de noche.")
        },
        Step(Screen.HOME, "Dónde dormir", "«¿Dónde puedo dormir esta noche?»: hoteles, hostales y campings cerca de la ruta, el mejor con «¿te llevo?».", 11, clusterPage = 1) {
            delay(400)
            VoiceAssistant.demoAsk(ASK_SLEEP)
        },
        Step(Screen.TRIP, "Viaje", "Ordenador de a bordo: viaje actual y anteriores, consumo, distancia y tiempo.", 8, hold = false) {
            delay(3000)
            caption("Al parar el motor sale el resumen del trayecto con la nota de eficiencia y la semana.")
            TripComputer.showSummary()
            try { awaitCancellation() } finally { TripComputer.dismissSummary() }
        },
        Step(Screen.WEATHER, "Tiempo y viento", "«¿Qué tiempo hace?»: Madrid ahora, por horas y 7 días, con el viento: de dónde sopla, su fuerza y si va rolando.", 12) {
            delay(400)
            VoiceAssistant.demoAsk(ASK_WEATHER)
            delay(6000)
            caption("El parte al arrancar también dice el viento: «viento de levante, flojo, rolando a poniente por la tarde».")
        },
        Step(Screen.HOME, "Viento en ruta", "Con el rumbo del coche dice cómo entra el viento, como en un barco: de proa, por la amura, de través, por la aleta o de popa.", 10, clusterPage = 1) {
            delay(800)
            RouteAlerts.windTest()
            delay(4500)
            caption("Barlovento es el lado por donde entra el viento; sotavento, el contrario. De través fuerte, avisa de las rachas.")
        },
        Step(Screen.ROUTE, "Ruta a Plaza de Castilla", "Con destino: la llegada, el tiempo que te espera por el camino y los radares de la ruta.", 10) {
            delay(5000)
            caption("Sin destino mira 10, 25 y 50 km por delante: radares, peligros, áreas de descanso y turismo.")
        },
        Step(Screen.ROUTE, "Ruta · la seguridad manda", "Lo que hay por delante: radares, peligros, áreas de descanso y turismo a 10, 25 y 50 km.", 16) {
            delay(1500)
            caption("Al pasar cerca de algo que merece la pena (el Prado, Cibeles…), aviso con foto y explicación por voz.")
            RouteAlerts.test(this@DemoTour.scope, demo = true)
            speaks(10_000L)
            delay(4_000)
            caption("Un peligro no espera: corta lo turístico («Un segundo…»), avisa y luego dice «Retomo la información turística».")
            RouteAlerts.safetyTest()
        },
        Step(Screen.HOME, "¿Qué hay por aquí?", "«¿Qué hay por aquí?»: los sitios de interés cercanos, y en la ventanita el más próximo con su foto.", 12, clusterPage = 1) {
            delay(400)
            VoiceAssistant.demoAsk(ASK_NEARBY)
        },
        Step(Screen.TOURISM, "Turismo", "Qué ver en Madrid, ordenado por recomendados, cercanía o popularidad, con foto, horario y web.", 21) {
            val texts = listOf(
                "Para ver: museos, monumentos y parques cerca de la ruta, con su foto y su resumen de Wikipedia.",
                "Comer: restaurantes, bares y cafeterías con horario, teléfono y tipo de cocina.",
                "Dormir: hoteles, hostales y campings; con «¿te llevo?» abre la ruta en Google Maps.",
            )
            try {
                for (tab in 0..2) {
                    tourTab = tab
                    caption(texts[tab])
                    for (pick in 0..2) { delay(300); tourPick = pick; delay(1_950) }
                }
            } finally { tourPick = null }
        },
        Step(Screen.RADIO, "Radio", "Radio por Internet con favoritas. Al arrancar vuelve sola la última emisora; baja cuando hablan Maps o Athoox.", 5),
        Step(Screen.PHONE, "Teléfono", "Agenda y llamadas; también por voz: «Athoox, llama a…».", 4),
        Step(Screen.QUIZ, "Juego de preguntas", "Más de 600 preguntas por turnos entre quienes vais en el coche, con marcador y logro final. «¡Vamos a jugar!»", 40) {
            // En un semáforo: con el coche parado la pregunta del conductor también se enseña (en marcha, solo de viva voz).
            DemoDrive.target = 0f
            var w = 0L
            while ((VehicleRepository.state.value.speedKmh ?: 0) > 3 && w < 6_000) { delay(100); w += 100 }
            VoiceAssistant.demoQuiz(PASSENGER, ASK_QUIZ)
            caption("Última ronda. Parado en el semáforo, tu pregunta sale en pantalla; en marcha solo se oye: ojos en la carretera.")
            speaks(); quiet(20_000L)
            val g = com.cockpitf30.assistant.Quiz.game.value ?: return@Step
            val said = "la ${listOf("uno", "dos", "tres")[g.right.coerceIn(0, 2)]}"
            caption("Tú: «${said.replaceFirstChar { it.uppercase() }}». Se contesta de viva voz, con el número o con la respuesta.")
            delay(500)
            VoiceAssistant.demoQuizRight(said)
            speaks()
            delay(2_500)
            caption("La pregunta decisiva es para $PASSENGER: puede decirla o tocarla en la pantalla.")
            quiet(20_000L)
            delay(900)
            val g2 = com.cockpitf30.assistant.Quiz.game.value?.takeIf { !it.over } ?: return@Step
            VoiceAssistant.quizTap(g2.asked, g2.right)
            caption("¡Gana $PASSENGER! Gráfico de aciertos, racha y logro de la partida.")
            speaks(); quiet(20_000L)
            delay(1_500)
        },
        Step(Screen.HOME, "Acompañantes · se baja", "«$PASSENGER se baja aquí»: se despide; si no lo dices, al acabar el viaje se olvida solo.", 8, clusterPage = -1) {
            delay(400)
            VoiceAssistant.demoAsk(ASK_PASSENGER_BYE)
        },
        Step(Screen.CONNECTIONS, "Conexiones", "Wi-Fi, Bluetooth, cobertura de la SIM 4G y GPS sin salir de Athoox: conectar, emparejar y ver la señal.", 4),
        Step(Screen.MAINTENANCE, "Mantenimiento", "Aceite, frenos, ITV y demás avisos con los kilómetros que faltan.", 4),
        Step(Screen.APPS, "Apps", "Todas las apps de la radio, en grupos y en el orden que quieras.", 3),
        Step(Screen.PERFORMANCE, "Rendimiento · modo Sport", "Paleta roja, potencia y par estimados, G-meter, altitud y cronómetro automático.", 27, mode = DriveMode.SPORT) {
            caption("Primero, parado: con 1 s quieto el cronómetro queda armado.")
            DemoDrive.target = 0f
            var waited = 0L
            while ((VehicleRepository.state.value.speedKmh ?: 0) > 0 && waited < 8000) { delay(100); waited += 100 }
            delay(1300)
            caption("Salida a fondo: 0–100 km/h, 60–120 km/h y 0–400 m se cronometran solos.")
            var t = 0f
            while (t <= LAUNCH_SECONDS) {
                DemoDrive.target = launchKmh(t)
                delay(50)
                t += 0.05f
            }
            caption("Frenada fuerte: el G-meter marca la deceleración. Abajo, las marcas recién hechas.")
            DemoDrive.target = 40f
        },
        Step(Screen.HOME, "Modo Sport · Inicio", "El Inicio con la paleta Sport; se elige en Rendimiento o por voz («modo sport»).", 5, mode = DriveMode.SPORT, clusterPage = 0),
        Step(Screen.HOME, "Modo Night", "Ámbar y más apagado: se pone solo al anochecer, en túneles o con los faros.", 5, mode = DriveMode.NIGHT, clusterPage = -1),
        Step(Screen.HOME, "Modo diurno", "Fondos claros y letra oscura para leer a pleno sol.", 5, mode = DriveMode.NORMAL, daylight = true, clusterPage = 1),
        Step(Screen.FUEL, "Modo diurno · Gasolineras", "Todas las pantallas tienen el tema diurno.", 4, mode = DriveMode.NORMAL, daylight = true),
        // Ajustes: un repaso rápido de cada sección.
        *SettingsSection.entries.map { s ->
            Step(Screen.SETTINGS, "Ajustes · ${s.title}", s.hint, 2, section = s)
        }.toTypedArray(),
        Step(Screen.DIAGNOSTICS, "Diagnóstico", "Lo técnico: fuente de datos, GPS, voz, avisos y este modo demo.", 3),
        // Final: de vuelta a la vista Athoox y fundido a negro.
        Step(Screen.HOME, "Athoox", "Fin de la demo. Gracias por mirar.", 4, clusterPage = -1),
    )

    /** Duración total en segundos. */
    val totalSeconds: Int get() = steps.sumOf { it.seconds }

    /** Paso actual, o null si no hay demo en marcha. */
    var current by mutableStateOf<Int?>(null)
        private set

    /** Lo que lleva el paso actual (0…1), para la barra del rótulo. */
    var progress by mutableFloatStateOf(0f)
        private set

    /** Segundos que quedan de demo, para el rótulo. */
    var remaining by mutableIntStateOf(0)
        private set

    /** Texto del rótulo cuando el paso lo cambia a medias (null = el del paso). */
    var caption by mutableStateOf<String?>(null)
        private set

    /** Vista del centro del cuadro que pide la demo (null = la que haya). */
    var clusterPage by mutableStateOf<Int?>(null)
        private set

    /** Pestaña de Turismo que pide la demo (0 ver, 1 comer, 2 dormir). */
    var tourTab by mutableStateOf<Int?>(null)
        private set

    /** Sitio de la lista de Turismo que abre la demo (0, 1, 2…; null = el primero). */
    var tourPick by mutableStateOf<Int?>(null)
        private set

    /** Fila de Ajustes que está enseñando su cambio (−1 ninguna); la mueve la pantalla de Ajustes. */
    var settingsFlip by mutableIntStateOf(-1)

    /** Antes del primer paso: negro y la intro (para poder grabar la demo desde el principio). */
    var preparing by mutableStateOf(false)
        private set

    /** Velo negro encima de todo (0 = nada, 1 = negro): al empezar y al acabar la demo. */
    var blackout by mutableFloatStateOf(0f)
        private set

    /** Duración del fundido a negro: 0 al empezar (negro de golpe), lento al acabar. */
    var blackoutFadeMs = 0
        private set

    /** La demo se está grabando en vídeo. */
    var recording by mutableStateOf(false)
        private set

    val running: Boolean get() = current != null || preparing
    val step: Step? get() = current?.let { steps.getOrNull(it) }

    /** Sección de Ajustes que debe enseñarse ahora (null fuera de la demo). */
    val settingsSection: SettingsSection? get() = step?.section

    /** Quién cambia de pantalla (la raíz de la app). */
    var navigator: ((Screen) -> Unit)? = null

    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + com.cockpitf30.system.CrashLog.guard("demo")) }
    private var job: Job? = null
    private var saved: Saved? = null
    /** La partida del juego que hubiera a medias: la demo juega la suya y luego la devuelve. */
    private var savedQuiz: com.cockpitf30.assistant.QuizGame? = null

    private data class Saved(val source: SourceMode)

    /**
     * Empieza la demo. Primero [BLACK_MS] en negro y la intro con su sonido, como al arrancar la
     * radio, para que se pueda grabar desde el principio. Con [record] (el usuario ya concedió
     * grabar la pantalla y el servicio está arrancando), al acabar se funde a negro, se para la
     * grabación y el vídeo se guarda en Películas/Athoox.
     */
    fun start(context: Context, record: Boolean = false) {
        if (running) return
        val app = context.applicationContext
        val settings = AppSettings(app)
        // Al acabar se vuelve a la fuente de antes; si ya estaba en Demo (una demo que quedó a
        // medias), se vuelve a Auto: la demo nunca deja la app en modo demo.
        val before = settings.sourceMode.takeIf { it != SourceMode.DEMO } ?: SourceMode.AUTO
        saved = Saved(before)
        // Si la app se cierra a medias, al volver a abrirla se recupera la fuente de datos.
        settings.demoRestoreSource = before.name
        // Durante la demo el asistente no escucha: solo se para al final o con «Detener».
        VoiceAssistant.setDemoHold(true)
        savedQuiz = com.cockpitf30.assistant.Quiz.game.value?.copy(paused = true)
        VoiceAssistant.demoPassengersStart()
        com.cockpitf30.assistant.Quiz.game.value = null
        if (settings.sourceMode != SourceMode.DEMO) {
            settings.sourceMode = SourceMode.DEMO
            VehicleService.restart(app)
        }
        DragTimes.demo = true
        // Los avisos en ruta los pone el guion; solo los de seguridad van por libre (y cortan, luego retoman).
        RouteAlerts.demoScripted = true
        RouteTracker.setDemoOverride(true)
        // 1.0.125: sitios, restaurantes, hoteles, radares, tiempo y ruta, de ejemplo: antes se pedían a
        // Internet y, si tardaban, salían los de donde estuviera el coche o se quedaba en «Buscando…».
        com.cockpitf30.nav.DemoData.prepare(app, scope)
        com.cockpitf30.nav.DemoData.install(true)
        preparing = true
        recording = record
        blackoutFadeMs = 0
        blackout = 1f
        navigator?.invoke(Screen.HOME)
        clusterPage = -1
        job = scope.launch {
            var ended = false
            try {
                // La grabación tarda un momento en arrancar (servicio y codificador): se espera en negro.
                if (record) withTimeoutOrNull(4_000) { while (!ScreenRecorder.recording) delay(50) }
                delay(BLACK_MS)
                // La intro empieza en negro (su propio velo) y termina fundiéndose al Inicio.
                Startup.replay.value++
                withTimeoutOrNull(3_000) { Startup.replaying.first { it } }
                blackout = 0f
                withTimeoutOrNull(25_000) { Startup.replaying.first { !it } }
                delay(INTRO_REVEAL_MS)
                preparing = false
                var left = totalSeconds * 1000L
                for ((i, s) in steps.withIndex()) {
                    current = i
                    caption = null
                    // La ventanita de la escena anterior tapaba la ficha de Turismo y el resumen del viaje.
                    RouteAlerts.hide()
                    DemoDrive.target = null
                    DriveModes.demoMode = s.mode
                    DriveModes.demoDaylight = s.daylight
                    DriveModes.demoLayout = s.layout
                    s.clusterPage?.let { clusterPage = it }
                    navigator?.invoke(s.screen)
                    val cue = s.run?.let { r -> launch { Cue(app, this).r() } }
                    val total = s.seconds * 1000L
                    var t = 0L
                    while (t < total) {
                        progress = t / total.toFloat()
                        remaining = ((left - t + 999) / 1000).toInt()
                        delay(TICK_MS)
                        t += TICK_MS
                    }
                    // No se pasa de escena con Athoox hablando: se espera a que acabe la frase (con
                    // un tope), y un respiro corto antes de cambiar.
                    progress = 1f
                    var extra = 0L
                    // Tras un aviso que ha cortado algo, retoma al momento («Retomo la información turística»):
                    // se vuelve a mirar después del respiro para no cambiar de escena a mitad.
                    // Y con el guion a medias tampoco: el juego se cortaba esperando la última respuesta.
                    fun busy() = assistantTalking() || (s.hold && cue?.isActive == true)
                    while (busy() && extra < MAX_WAIT_SPEECH_MS) {
                        while (busy() && extra < MAX_WAIT_SPEECH_MS) { delay(TICK_MS); extra += TICK_MS }
                        delay(AFTER_SPEECH_MS)
                        extra += AFTER_SPEECH_MS
                    }
                    cue?.cancel()
                    left -= total
                }
                // Final: fundido a negro sobre la vista Athoox (también sin grabar).
                current = null
                preparing = true
                blackoutFadeMs = END_FADE_MS
                blackout = 1f
                delay(END_BLACK_MS)
                ended = true
            } finally {
                withContext(NonCancellable) {
                    if (record) {
                        // Final de la grabación: se quita el rótulo, se funde a negro y se para.
                        if (!ended) {
                            current = null
                            preparing = true
                            blackoutFadeMs = END_FADE_MS
                            blackout = 1f
                            delay(END_BLACK_MS)
                        }
                        val result = withContext(Dispatchers.IO) { ScreenRecorder.stop(app) }
                        DemoRecordService.stop(app)
                        result?.let { android.widget.Toast.makeText(app, it, android.widget.Toast.LENGTH_LONG).show() }
                    }
                    finish(app)
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    private fun finish(app: Context) {
        val s = saved
        saved = null
        job = null
        current = null
        preparing = false
        recording = false
        blackout = 0f
        VoiceAssistant.setDemoHold(false)
        progress = 0f
        caption = null
        clusterPage = null
        tourTab = null
        settingsFlip = -1
        DemoDrive.target = null
        DriveModes.demoMode = null
        DriveModes.demoDaylight = null
        DriveModes.demoLayout = null
        RouteAlerts.demoScripted = false
        com.cockpitf30.assistant.Quiz.game.value = savedQuiz
        savedQuiz = null
        VoiceAssistant.demoPassengersEnd()
        tourPick = null
        TripComputer.dismissSummary()
        RouteAlerts.hide()
        DragTimes.demo = false
        DragTimes.reload()
        RouteTracker.setDemoOverride(false)
        com.cockpitf30.nav.DemoData.install(false)
        if (s != null) restoreSource(app, s.source)
        navigator?.invoke(Screen.HOME)
    }

    private fun restoreSource(app: Context, source: SourceMode) {
        val settings = AppSettings(app)
        settings.demoRestoreSource = null
        if (settings.sourceMode != source) {
            settings.sourceMode = source
            VehicleService.restart(app)
        }
    }

    /** Al abrir la app: si una demo quedó a medias (app cerrada), vuelve la fuente de datos de antes. */
    fun recover(context: Context) {
        val settings = AppSettings(context)
        val name = settings.demoRestoreSource ?: return
        settings.demoRestoreSource = null
        val source = runCatching { SourceMode.valueOf(name) }.getOrNull()?.takeIf { it != SourceMode.DEMO } ?: SourceMode.AUTO
        if (settings.sourceMode != source) settings.sourceMode = source
    }

    /** Lo que dura la salida a fondo de Rendimiento. */
    const val LAUNCH_SECONDS = 16.6f

    /**
     * Salida a fondo de la demo, como la de un 320d: 0–100 en ~7,2 s y luego más despacio hasta
     * unos 150; así salen las tres marcas (0–100 ~7,2 s, 60–120 ~6,5 s, 0–400 m ~16 s).
     */
    fun launchKmh(t: Float): Float = when {
        t <= 0f -> 0f
        t < 7.2f -> t / 7.2f * 100f
        else -> 100f + (t - 7.2f).coerceAtMost(9.4f) / 9.4f * 50f
    }

    private const val TICK_MS = 100L
    /** Lo más que espera una escena a que Athoox termine de hablar. */
    private const val MAX_WAIT_SPEECH_MS = 40_000L
    /** Respiro tras la frase antes de cambiar de escena. */
    private const val AFTER_SPEECH_MS = 700L
    /** Fundido a negro del final. */
    private const val END_FADE_MS = 1_200

    private fun assistantTalking(): Boolean {
        val st = VoiceAssistant.state.value
        return st.speaking || st.phase == com.cockpitf30.assistant.AssistantPhase.ANSWERING
    }
    /** Negro antes de la intro (el usuario pidió al menos un segundo para empezar a grabar). */
    private const val BLACK_MS = 1_500L
    /** Lo que tarda el fundido de la intro al Inicio. */
    private const val INTRO_REVEAL_MS = 1_300L
    /** Fundido a negro y negro al final de la grabación. */
    private const val END_BLACK_MS = 2_000L
}

/** Velo negro de la demo (al empezar y al acabar), encima de todo, incluida la barra lateral. */
@Composable
fun DemoBlackout() {
    val target = DemoTour.blackout
    val a by androidx.compose.animation.core.animateFloatAsState(
        target, if (target > 0.5f) androidx.compose.animation.core.tween(DemoTour.blackoutFadeMs) else androidx.compose.animation.core.snap(),
        label = "demoBlack",
    )
    if (a <= 0.001f) return
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = a }.background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { } },
    )
}

/** Rótulo de la demo, arriba (abajo van los subtítulos del asistente): qué es, para qué sirve y cuánto queda. */
@Composable
fun DemoTourBanner(modifier: Modifier = Modifier) {
    val index = DemoTour.current
    val step = DemoTour.step
    AnimatedVisibility(
        visible = step != null,
        modifier = modifier,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
    ) {
        // Siempre oscuro, también con el tema diurno: así se lee igual encima de cualquier pantalla.
        val accent = Color(0xFF4FA3FF)
        val left = DemoTour.remaining
        // Con la ventanita de turismo/charla arriba a la derecha, el rótulo se estrecha para no taparla.
        val popupOn = RouteAlerts.current.collectAsState().value != null
        val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
        val width by androidx.compose.animation.core.animateDpAsState(
            if (popupOn) (screenW - 150 - 440 - 24 - 20).coerceIn(420, 1080).dp else 1080.dp, label = "demoBannerW",
        )
        Column(
            Modifier
                .width(width)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xEB101318))
                .padding(start = 24.dp, end = 12.dp, top = 10.dp, bottom = 9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("DEMO ${(index ?: 0) + 1}/${DemoTour.steps.size}", style = numeric(19, FontWeight.SemiBold), color = accent)
                    Text("%d:%02d".format(left / 60, left % 60), style = numeric(17), color = Color(0xFF8A94A3))
                }
                Column(Modifier.weight(1f)) {
                    Text(step?.title.orEmpty(), color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(DemoTour.caption ?: step?.text.orEmpty(), color = Color(0xFFC3CAD4), fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Box(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.14f))
                        .focusProperties { canFocus = false }.clickable { DemoTour.stop() }.padding(horizontal = 20.dp, vertical = 10.dp),
                ) { Text("Detener", color = Color.White, fontSize = 18.sp) }
            }
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxWidth(DemoTour.progress.coerceIn(0f, 1f)).height(3.dp).background(accent))
            }
        }
    }
}
