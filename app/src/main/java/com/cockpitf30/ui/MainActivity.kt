package com.cockpitf30.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import android.content.pm.PackageManager
import androidx.compose.runtime.DisposableEffect
import androidx.core.content.ContextCompat
import com.cockpitf30.ui.components.TripSummaryOverlay
import com.cockpitf30.ui.components.ParkingOverlay
import com.cockpitf30.assistant.VoiceAssistant
import com.cockpitf30.ui.components.AssistantOverlay
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.cockpitf30.input.IDriveInput
import com.cockpitf30.input.NavAction
import com.cockpitf30.service.VehicleService
import com.cockpitf30.system.AppSettings
import com.cockpitf30.system.BatteryOptimization
import com.cockpitf30.ui.components.DefaultFocus
import com.cockpitf30.ui.components.SideArt
import com.cockpitf30.ui.components.SideItem
import com.cockpitf30.ui.components.Sidebar
import com.cockpitf30.ui.screens.AppsScreen
import com.cockpitf30.ui.screens.DiagnosticsScreen
import com.cockpitf30.ui.screens.HomeScreen
import com.cockpitf30.ui.screens.Screen
import com.cockpitf30.ui.screens.TripScreen
import com.cockpitf30.ui.screens.Reorder
import com.cockpitf30.ui.screens.WeatherScreen
import com.cockpitf30.ui.screens.PhoneScreen
import com.cockpitf30.ui.screens.FuelScreen
import com.cockpitf30.fuel.FuelRepository
import com.cockpitf30.weather.WeatherRepository
import com.cockpitf30.nav.RouteTracker
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.cockpitf30.ui.screens.openMaps
import com.cockpitf30.ui.screens.openOriginalBmw
import com.cockpitf30.ui.screens.openMusic
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.CockpitTheme
import com.cockpitf30.vehicle.VehicleRepository
import com.cockpitf30.ui.components.ClusterIntro
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

class MainActivity : ComponentActivity() {
    private val navActions = MutableSharedFlow<NavAction>(extraBufferCapacity = 64)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideSystemBars()
        // Fluidez: en depuración se mide desde el arranque; en la versión de uso, solo si se pide en Diagnóstico.
        com.cockpitf30.system.FrameStats.install(this)
        AppSettings(this).let { s ->
            IDriveInput.learned = IDriveInput.clean(s.knobKeys)
            if (IDriveInput.learned != s.knobKeys) s.knobKeys = IDriveInput.learned
        }
        com.cockpitf30.ui.theme.DriveModes.load(this)
        com.cockpitf30.ui.components.DemoTour.recover(this)
        VehicleService.start(this)
        askBatteryExemptionOnce()
        // Lo pesado, en segundo plano y antes de que haga falta: imágenes grandes y lista de apps.
        com.cockpitf30.system.AppCatalog.load(this)
        Thread({
            com.cockpitf30.ui.components.Images.preload(this)
            com.cockpitf30.ui.components.Images.get(this, com.cockpitf30.R.drawable.spinner_sheet)
            // La pantalla de inicio espera también a la lista de apps (como mucho 5 s).
            val until = System.currentTimeMillis() + 5000
            while (com.cockpitf30.system.AppCatalog.apps.value == null && System.currentTimeMillis() < until) Thread.sleep(50)
            com.cockpitf30.ui.components.Startup.ready.value = true
        }, "precarga").apply { priority = Thread.MIN_PRIORITY + 2 }.start()

        // Contraste y color de la app (Ajustes › Pantalla): matriz de color sobre toda la ventana, solo si no es neutra.
        com.cockpitf30.system.PanelTuning.loadLook(this)
        // 1.0.95: la matriz va en una capa de toda la ventana, y un SurfaceView (presentación, vídeo
        // ligero) no puede abrir su hueco a través de una capa: el vídeo no se veía (en el coche, de
        // noche, que es cuando había ajuste de color). Durante la presentación no se aplica.
        lifecycleScope.launch {
            kotlinx.coroutines.flow.combine(
                com.cockpitf30.system.PanelTuning.look,
                com.cockpitf30.ui.components.Startup.splashDone,
                com.cockpitf30.ui.components.Startup.replaying,
            ) { l, done, replaying -> if (!done || replaying) com.cockpitf30.system.PanelTuning.Look(100, 100) else l }.collect { l ->
                val v = window.decorView
                if (l.neutral) v.setLayerType(android.view.View.LAYER_TYPE_NONE, null)
                else v.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, android.graphics.Paint().apply {
                    colorFilter = android.graphics.ColorMatrixColorFilter(com.cockpitf30.system.PanelTuning.matrix(l))
                })
            }
        }
        Thread({ runCatching { com.cockpitf30.system.PanelTuning.undoOldFactoryTuning(applicationContext) } }, "panel").start()

        // El motor de voz arranca ya, mientras se ve la imagen: el briefing sonará sin esperar.
        VoiceAssistant.warmUp(this)
        openRequested(intent)
        setContent {
            CockpitTheme {
                Box(Modifier.fillMaxSize()) {
                    CockpitRoot(navActions)
                    com.cockpitf30.ui.components.StartupSplash()
                    // «Ver la intro» (Ajustes): la presentación otra vez, con su sonido.
                    val replay by com.cockpitf30.ui.components.Startup.replay.collectAsState()
                    if (replay > 0) androidx.compose.runtime.key(replay) { com.cockpitf30.ui.components.StartupSplash(replay = true) }
                    // Negro de la demo (antes de la intro y al final de la grabación), encima de todo.
                    com.cockpitf30.ui.components.DemoBlackout()
                }
            }
        }
    }

    // Tras tocar la pantalla el foco deja de verse; el próximo giro de la ruleta lo volverá a colocar.
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) DefaultFocus.needsPlacement = true
        return super.dispatchTouchEvent(ev)
    }

    // Interceptamos aquí, antes que las vistas, para que la ruleta siempre mueva el foco.
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (com.cockpitf30.system.DiagnosticsGate.active) VehicleRepository.logInput(IDriveInput.describe(event))
        val action = IDriveInput.fromMotion(event) ?: return super.dispatchGenericMotionEvent(event)
        navActions.tryEmit(action)
        return true
    }

    // Falso positivo de lint: sobrescribir dispatchKeyEvent es API pública de Activity.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(raw: KeyEvent): Boolean {
        if (com.cockpitf30.system.DiagnosticsGate.active) VehicleRepository.logInput(IDriveInput.describe(raw))
        // Modo aprender (Ajustes › Sistema): la tecla se asigna a la función elegida y no hace nada más.
        IDriveInput.learn(raw)?.let { map ->
            AppSettings(this).knobKeys = map
            swallowKey = raw.keyCode
            return true
        }
        // Botón de voz del volante (si llega como tecla): como decir «Hola Athos».
        if (com.cockpitf30.assistant.VoiceButton.onKey(this, raw)) return true
        if (swallowKey == raw.keyCode) {
            if (raw.action == KeyEvent.ACTION_UP) swallowKey = null
            return true
        }
        // Teclas propias de la radio que se han enseñado: pasan a ser la tecla estándar.
        val event = IDriveInput.translate(raw)
        // Con la intro en pantalla, OK o Atrás la saltan (y no hacen nada más: ni al repetirse ni al soltar).
        if (event.action == KeyEvent.ACTION_DOWN && (IDriveInput.isCenter(event.keyCode) || event.keyCode == KeyEvent.KEYCODE_BACK) &&
            com.cockpitf30.ui.components.Startup.skip()) {
            swallowKey = raw.keyCode
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK && raw.keyCode != KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) onBackPressedDispatcher.onBackPressed()
            return true
        }
        // Tras una pulsación larga de OK, nos comemos sus repeticiones y el soltar para que no haga clic.
        if (swallowCenter && IDriveInput.isCenter(event.keyCode)) {
            if (event.action == KeyEvent.ACTION_UP) swallowCenter = false
            return true
        }
        // Flechas, TAB, etc.: movemos el foco nosotros (con plan B si no hay nada en esa dirección).
        IDriveInput.navActionFor(event.keyCode, event.isShiftPressed)?.let { action ->
            IDriveInput.arrows.resolve(action, event.action == KeyEvent.ACTION_DOWN, event.repeatCount, taught = raw.keyCode != event.keyCode)
                ?.let(navActions::tryEmit)
            return true
        }
        val action = IDriveInput.fromKey(event) ?: return super.dispatchKeyEvent(event)
        if (action == NavAction.LONG_PRESS) swallowCenter = true
        navActions.tryEmit(action)
        return true
    }

    // Con la app en pantalla el asistente escucha siempre. Al abrir Maps u otra app, si así se ha
    // elegido en Ajustes, sigue escuchando y aparece el mini cockpit encima; si no, suelta el micrófono.
    override fun onStart() {
        super.onStart()
        // Se vuelve a arrancar el servicio desde primer plano para que pueda usar el micrófono fuera de la app.
        VehicleService.start(this)
        VoiceAssistant.resume(this)
        com.cockpitf30.overlay.MiniCockpit.hide()
    }

    override fun onStop() {
        val settings = AppSettings(this)
        if (settings.listenOutsideApp && !isChangingConfigurations) VoiceAssistant.background(this) else VoiceAssistant.pause()
        if (settings.miniCockpit && !isChangingConfigurations) com.cockpitf30.overlay.MiniCockpit.show(this)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequested(intent)
    }

    private fun openRequested(intent: Intent?) {
        val name = intent?.getStringExtra(EXTRA_SCREEN) ?: return
        runCatching { Screen.valueOf(name) }.getOrNull()?.let { requestedScreen.value = it }
    }

    companion object {
        private const val EXTRA_SCREEN = "screen"
        /** Pantalla pedida desde fuera (asistente encima de Maps, mini cockpit). */
        val requestedScreen = kotlinx.coroutines.flow.MutableStateFlow<Screen?>(null)

        /** Vuelve a poner la app delante, en [screen] si se indica. */
        fun show(context: android.content.Context, screen: Screen? = null) {
            val i = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            screen?.let { i.putExtra(EXTRA_SCREEN, it.name) }
            runCatching { context.startActivity(i) }
        }
    }

    private var swallowKey: Int? = null
    private var swallowCenter = false

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun askBatteryExemptionOnce() {
        val settings = AppSettings(this)
        if (!settings.askedBatteryExemption && !BatteryOptimization.isIgnoring(this)) {
            settings.askedBatteryExemption = true
            BatteryOptimization.request(this)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class) // requestInputMode
@Composable
private fun CockpitRoot(navActions: SharedFlow<NavAction>) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    androidx.compose.runtime.SideEffect { com.cockpitf30.system.FrameStats.screen = screen.label }
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    val inputMode = LocalInputModeManager.current
    LaunchedEffect(navActions) {
        navActions.collect {
            if (it == NavAction.LONG_PRESS) {
                // Con el foco en la barra lateral se mueve su botón; si no, la tarjeta o app enfocada.
                if (!com.cockpitf30.ui.components.SidebarMove.longPress()) Reorder.longPress.tryEmit(Unit)
                return@collect
            }
            // Tras tocar la pantalla Android entra en modo táctil y nada es enfocable:
            // al girar la ruleta volvemos a modo teclado para que el foco se mueva y se vea.
            if (inputMode.inputMode != InputMode.Keyboard) inputMode.requestInputMode(InputMode.Keyboard)
            if (DefaultFocus.needsPlacement) {
                DefaultFocus.needsPlacement = false
                // Nada tenía el foco: el primer giro solo lo coloca en el elemento por defecto de la pantalla.
                if (Reorder.moving.value == null && DefaultFocus.request()) return@collect
            }
            val (dir, direction) = when (it) {
                NavAction.DOWN -> 1 to FocusDirection.Down
                NavAction.UP -> -1 to FocusDirection.Up
                NavAction.RIGHT -> 1 to FocusDirection.Right
                NavAction.LEFT -> -1 to FocusDirection.Left
                NavAction.NEXT -> 1 to null
                else -> -1 to null
            }
            // En modo mover, la ruleta desplaza el botón de la barra lateral o la tarjeta en vez del foco.
            val sideStep = com.cockpitf30.ui.components.SidebarMove.step
            if (com.cockpitf30.ui.components.SidebarMove.moving.value != null && sideStep != null) {
                sideStep(dir)
                return@collect
            }
            val step = Reorder.step
            if (Reorder.moving.value != null && step != null) {
                step(dir)
                return@collect
            }
            val order = com.cockpitf30.ui.components.FocusOrder
            when (order.move(it, android.os.SystemClock.uptimeMillis())) {
                com.cockpitf30.ui.components.FocusOrder.Result.MOVED, com.cockpitf30.ui.components.FocusOrder.Result.STOP -> Unit
                // El último que se ve de la pantalla: si es una lista con más, Compose pinta el siguiente y va a él. Si lo que
                // hace es saltar al menú o volver a empezar, se deja donde estaba.
                com.cockpitf30.ui.components.FocusOrder.Result.EDGE -> {
                    val from = order.current ?: return@collect
                    val other = order.fallback
                    focusManager.moveFocus(direction ?: if (dir > 0) FocusDirection.Next else FocusDirection.Previous)
                    // Un fotograma para que la fila recién pintada tenga ya su sitio.
                    androidx.compose.runtime.withFrameNanos { }
                    val to = order.current
                    val wrapped = to != null && direction == null && to.rect.height > 0f && com.cockpitf30.ui.components.FocusOrder.wraps(from.rect, to.rect, dir)
                    if (to == null || order.inSidebar(to) != order.inSidebar(from) || wrapped || !order.kept(to)) order.go(other ?: from)
                }
                // El foco se perdió (al cambiar de pantalla, o está en un campo de texto).
                com.cockpitf30.ui.components.FocusOrder.Result.LOST -> {
                    val moved = focusManager.moveFocus(direction ?: if (dir > 0) FocusDirection.Next else FocusDirection.Previous)
                    if (!moved) DefaultFocus.request()
                }
            }
        }
    }

    // Tiempo: refresco cada 30 min y, la primera vez, pedir permiso de ubicación.
    val ctx = LocalContext.current
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        RouteTracker.start(ctx)
        com.cockpitf30.vehicle.telemetry.Telemetry.startGps(ctx)
        scope.launch { WeatherRepository.refresh(ctx) }
        VoiceAssistant.resume(ctx)
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        VoiceAssistant.resume(ctx)
    }
    DisposableEffect(Unit) {
        VoiceAssistant.permissionRequester = { micPermission.launch(Manifest.permission.RECORD_AUDIO) }
        onDispose { VoiceAssistant.permissionRequester = null }
    }
    LaunchedEffect(Unit) {
        val settings = AppSettings(ctx)
        WeatherRepository.loadCache(ctx)
        RouteTracker.start(ctx)
        // Ubicación (tiempo, gasolineras) y micrófono (asistente) se piden una vez, en el mismo diálogo.
        val ask = buildList {
            if (!settings.askedLocation && settings.weatherPlace == null && !WeatherRepository.hasLocationPermission(ctx)) {
                settings.askedLocation = true
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            // Agenda y llamadas: para «Hola Athos, llama a …».
            if (!settings.askedContacts) {
                settings.askedContacts = true
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) add(Manifest.permission.READ_CONTACTS)
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) add(Manifest.permission.CALL_PHONE)
            }
            if (!settings.askedMicrophone && settings.assistantEnabled &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
            ) {
                settings.askedMicrophone = true
                add(Manifest.permission.RECORD_AUDIO)
            }
        }
        if (ask.isNotEmpty()) locationPermission.launch(ask.toTypedArray())
        while (true) {
            WeatherRepository.refresh(ctx)
            delay(30 * 60 * 1000L)
        }
    }
    // Gasolineras: el listado del Ministerio se descarga como mucho cada 12 h; si falla (p. ej. sin
    // conexión al arrancar), se reintenta pronto (30 s, 1 min, 2 min… hasta 10 min).
    LaunchedEffect(Unit) {
        var retry = 30_000L
        while (true) {
            FuelRepository.refresh(ctx)
            if (FuelRepository.state.value.error != null) {
                delay(retry)
                retry = (retry * 2).coerceAtMost(10 * 60 * 1000L)
            } else {
                retry = 30_000L
                delay(60 * 60 * 1000L)
            }
        }
    }
    BackHandler(enabled = screen != Screen.HOME) { screen = Screen.HOME }

    // Modo Night automático: cada 5 s se mira si está oscuro (faros, sensor de luz o el sol).
    LaunchedEffect(Unit) {
        while (true) {
            val lights = com.cockpitf30.vehicle.source.RadioCarData.values.value["state.main.headlight_state"]?.toIntOrNull()?.let { it != 0 }
            val pos = RouteTracker.state.value.position?.takeIf { RouteTracker.state.value.live }
            val here = pos ?: WeatherRepository.lastKnownLocation(ctx)?.let { com.cockpitf30.nav.GeoPoint(it.latitude, it.longitude) }
            com.cockpitf30.ui.theme.NightDetector.update(
                lights, com.cockpitf30.vehicle.telemetry.Telemetry.state.value.lux, here?.lat, here?.lon,
                useHeadlights = com.cockpitf30.ui.theme.DriveModes.nightWithHeadlights,
            )
            delay(5000)
        }
    }
    // Radares: el aviso hablado lo pone CockpitApp (sigue aunque la pantalla de la app no esté).
    // Los avisos en ruta también se dicen desde CockpitApp.
    LaunchedEffect(Unit) {
        com.cockpitf30.weather.RouteWeather.load(ctx)
        while (true) {
            com.cockpitf30.weather.RouteWeather.refresh(ctx)
            delay(2 * 60 * 1000L)
        }
    }
    // Briefing al arrancar: saludo con tiempo, autonomía, radares y mantenimiento.
    LaunchedEffect(Unit) {
        // Los avisos en ruta esperan al briefing (antes salía antes la información turística).
        if (com.cockpitf30.assistant.StartupBriefing.due(ctx)) com.cockpitf30.nav.RouteAlerts.holdUntil = System.currentTimeMillis() + 75_000
        com.cockpitf30.ui.components.Startup.splashDone.first { it }
        // Resumen del viaje que terminó con la radio apagada (si lo hay).
        launch { repeat(3) { delay(3_000); com.cockpitf30.vehicle.trip.TripComputer.showPendingSummary() } }
        com.cockpitf30.assistant.StartupBriefing.maybeRun(ctx)
    }
    // 1.0.97: «Ver la intro» repite el arranque entero: tras el vídeo, el barrido (en el cuadro) y
    // el briefing, aunque ya se haya dicho hace poco.
    LaunchedEffect(Unit) {
        var handled = com.cockpitf30.ui.components.ClusterIntro.replay.value
        com.cockpitf30.ui.components.ClusterIntro.replay.collect { n ->
            if (n <= handled) return@collect
            handled = n
            if (com.cockpitf30.ui.components.DemoTour.running) return@collect // la demo lleva su guion
            delay(1_000)
            com.cockpitf30.assistant.StartupBriefing.speak(ctx)
        }
    }
    // Al elegir Sport se abre Rendimiento (relojes de potencia y G-meter).
    val selectedMode = com.cockpitf30.ui.theme.DriveModes.selected
    var lastMode by remember { mutableStateOf(selectedMode) }
    LaunchedEffect(selectedMode) {
        if (selectedMode == com.cockpitf30.ui.theme.DriveMode.SPORT && lastMode != selectedMode) screen = Screen.PERFORMANCE
        lastMode = selectedMode
    }

    // Las órdenes de voz abren pantallas como los botones.
    // Vehículo abre el iDrive original del coche (la caja CAN no da puertas ni presiones):
    // allí está «Estado del vehículo» con las ruedas y su presión.
    val go: (Screen) -> Unit = { if (it == Screen.VEHICLE) openOriginalBmw(ctx) else screen = it }
    // Modo demo: recorre las pantallas solo; atrás lo detiene.
    DisposableEffect(Unit) {
        val nav: (Screen) -> Unit = { screen = it }
        com.cockpitf30.ui.components.DemoTour.navigator = nav
        onDispose { if (com.cockpitf30.ui.components.DemoTour.navigator === nav) com.cockpitf30.ui.components.DemoTour.navigator = null }
    }
    BackHandler(enabled = com.cockpitf30.ui.components.DemoTour.running) { com.cockpitf30.ui.components.DemoTour.stop() }
    LaunchedEffect(Unit) { MainActivity.requestedScreen.collect { s -> if (s != null) { MainActivity.requestedScreen.value = null; go(s) } } }
    DisposableEffect(Unit) {
        // «Pantalla principal», «inicio»: a la vista Athoox, como el botón Home.
        val nav: (Screen) -> Unit = { if (it == Screen.HOME) ClusterIntro.showAthos(); go(it) }
        VoiceAssistant.navigator = nav
        onDispose { if (VoiceAssistant.navigator === nav) VoiceAssistant.navigator = null }
    }

    val context = LocalContext.current
    val sideItems = listOf(
        // Pulsación larga en Home: atajo a Diagnóstico.
        // Home lleva al cuadro en la vista Athoox. En pantalla completa, Home con el cuadro delante abre las tarjetas.
        SideItem("Home", SideArt.HOME, screen == Screen.HOME || screen == Screen.CARDS, onLongClick = { screen = Screen.DIAGNOSTICS }) {
            screen = if (com.cockpitf30.ui.theme.DriveModes.fullScreen && screen == Screen.HOME) Screen.CARDS else {
                // Home siempre lleva a la vista Athoox del cuadro.
                com.cockpitf30.ui.components.ClusterIntro.showAthos()
                Screen.HOME
            }
        },
        SideItem("Navegación", SideArt.NAV, false) { openMaps(context) },
        SideItem("Rendimiento", SideArt.PERF, screen == Screen.PERFORMANCE) { screen = Screen.PERFORMANCE },
        SideItem("Música", SideArt.MUSIC, false) { openMusic(context) },
        SideItem("Apps", SideArt.APPS, screen == Screen.APPS) { screen = Screen.APPS },
        // Ajustes de la app por secciones (lo técnico está en Diagnóstico, en la tarjeta del Inicio).
        SideItem("Ajustes", SideArt.SETTINGS, screen == Screen.SETTINGS) { screen = Screen.SETTINGS },
    )

    // Al cambiar de modo se rehace la interfaz entera con la paleta nueva.
    androidx.compose.runtime.key(com.cockpitf30.ui.theme.DriveModes.palette, com.cockpitf30.ui.theme.DriveModes.textSize) {
    Box(Modifier.fillMaxSize()) {
    if (com.cockpitf30.ui.theme.DriveModes.idriveStyle) com.cockpitf30.ui.components.LuxBackdropLayer(Modifier.matchParentSize())
    Row(
        Modifier
            .fillMaxSize()
            // El degradado ya termina en el color de fondo opaco: no hace falta pintar el fondo dos veces.
            .then(
                if (com.cockpitf30.ui.theme.DriveModes.idriveStyle) Modifier
                else Modifier.background(
                    if (Cockpit.Light) com.cockpitf30.ui.components.dayBackdrop()
                    else Brush.radialGradient(listOf(Cockpit.Blue.copy(alpha = 0.10f), Cockpit.Background), radius = 1600f),
                ),
            ),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(com.cockpitf30.ui.components.LocalKnobMenu provides true) { Sidebar(sideItems) }
        Box(Modifier.weight(1f).fillMaxHeight()) {
        AnimatedContent(
            screen,
            modifier = Modifier.fillMaxSize(),
            // Deslizamiento con profundidad: la pantalla nueva entra desde un lado y se acerca;
            // la anterior se aleja y se apaga. Al volver a Home, al revés.
            transitionSpec = {
                // iDrive Lux: las pantallas son transparentes (el fondo va detrás de todo), así que la
                // anterior se iría viendo a través de la nueva: sale rápido y la nueva entra después.
                if (com.cockpitf30.ui.theme.DriveModes.idriveStyle) return@AnimatedContent (
                    fadeIn(androidx.compose.animation.core.tween(240, delayMillis = 90)) +
                        androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(330, delayMillis = 60), initialScale = 0.97f)
                    ) togetherWith fadeOut(androidx.compose.animation.core.tween(90))
                val back = targetState == Screen.HOME
                val dir = if (back) -1 else 1
                val spec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(380, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                val fspec = androidx.compose.animation.core.tween<Float>(380, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                (androidx.compose.animation.slideInHorizontally(spec) { w -> dir * w / 8 } +
                    androidx.compose.animation.scaleIn(fspec, initialScale = if (back) 1.05f else 0.92f) + fadeIn(fspec)) togetherWith
                    (androidx.compose.animation.slideOutHorizontally(spec) { w -> -dir * w / 12 } +
                        androidx.compose.animation.scaleOut(fspec, targetScale = if (back) 0.92f else 1.04f) + fadeOut(androidx.compose.animation.core.tween(260)))
            },
            label = "screen",
        ) { current ->
            when (current) {
                Screen.HOME, Screen.VEHICLE -> HomeScreen(
                    onOpen = go,
                    part = if (com.cockpitf30.ui.theme.DriveModes.fullScreen) com.cockpitf30.ui.screens.HomePart.CLUSTER else com.cockpitf30.ui.screens.HomePart.CLASSIC,
                )
                Screen.CARDS -> if (com.cockpitf30.ui.theme.DriveModes.fullScreen) HomeScreen(onOpen = go, part = com.cockpitf30.ui.screens.HomePart.CARDS)
                    else HomeScreen(onOpen = go)
                Screen.TRIP -> TripScreen()
                Screen.APPS -> AppsScreen()
                // Diagnóstico (y el modo demo, que se arranca desde ahí) solo para el Capi.
                Screen.DIAGNOSTICS -> if (com.cockpitf30.system.Profiles.current(androidx.compose.ui.platform.LocalContext.current).capi) DiagnosticsScreen()
                    else com.cockpitf30.ui.screens.CapiOnlyScreen()
                Screen.SETTINGS -> com.cockpitf30.ui.screens.SettingsScreen(onOpen = go)
                Screen.WEATHER -> WeatherScreen()
                Screen.PHONE -> PhoneScreen()
                Screen.FUEL -> FuelScreen()
                Screen.PERFORMANCE -> com.cockpitf30.ui.screens.PerformanceScreen()
                Screen.ROUTE -> com.cockpitf30.ui.screens.RouteScreen()
                Screen.MAINTENANCE -> com.cockpitf30.ui.screens.MaintenanceScreen()
                Screen.RADIO -> com.cockpitf30.ui.screens.RadioScreen()
                Screen.TOURISM -> com.cockpitf30.ui.screens.TourismScreen()
                Screen.CONNECTIONS -> com.cockpitf30.ui.screens.ConnectionsScreen()
                Screen.QUIZ -> com.cockpitf30.ui.screens.QuizScreen()
            }
        }
            com.cockpitf30.ui.components.MapsGuidanceBanner(Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = 14.dp))
            com.cockpitf30.ui.components.DriverBanner(Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = 14.dp))
            // Arriba, a la altura de la línea superior del cuadro (1.0.123: a 8 dp quedaba demasiado alta); en la demo el
            // rótulo se estrecha mientras se ve (antes la ventanita bajaba y pisaba los botones).
            com.cockpitf30.ui.components.RouteAlertPopup(Modifier.align(androidx.compose.ui.Alignment.TopEnd)
                .padding(top = com.cockpitf30.ui.components.POPUP_TOP_DP.dp, end = 24.dp))
            com.cockpitf30.ui.components.AmbientGlow()
            TripSummaryOverlay()
            ParkingOverlay()
            com.cockpitf30.ui.components.ZeusPinDialog()
            // En la pantalla del juego lo que dice y oye va en ella, en grande: la burbuja taparía las respuestas.
            val quizHere by com.cockpitf30.assistant.Quiz.onScreen.collectAsState()
            val quiz by com.cockpitf30.assistant.Quiz.game.collectAsState()
            if (!(quizHere && quiz != null)) AssistantOverlay()
            // Arriba a la izquierda: abajo van los subtítulos del asistente y arriba a la derecha los avisos en ruta.
            com.cockpitf30.ui.components.DemoTourBanner(Modifier.align(androidx.compose.ui.Alignment.TopStart).padding(start = 150.dp, top = 10.dp))
        }
    }
    }
    }
}
