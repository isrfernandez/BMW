package com.cockpitf30.assistant

import android.util.Log
import com.cockpitf30.nav.RouteTracker
import com.cockpitf30.ui.screens.km
import com.cockpitf30.ui.screens.launch
import com.cockpitf30.ui.screens.place
import com.cockpitf30.vehicle.VehicleRepository
import com.cockpitf30.vehicle.trip.TripComputer
import com.cockpitf30.weather.WeatherRepository
import com.cockpitf30.weather.wmoCondition
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalTime

// Copiloto: comentarios espontáneos del asistente según lo que pasa en el viaje.

internal fun VoiceAssistant.startCopilot() {
    if (copilotJob?.isActive == true || !resumed) return
    copilotJob = scope.launch {
        while (isActive) {
            delay(15_000)
            runCatching { copilotTick(force = false) }.onFailure { Log.w(TAG, "Copiloto", it) }
        }
    }
}

private fun VoiceAssistant.isDemo() = VehicleRepository.status.value.sourceName == "Demo"

internal fun VoiceAssistant.copilotTick(force: Boolean) {
    val st = settings()
    val phase = _state.value.phase
    val now = System.currentTimeMillis()
    // El silencio se ha acabado solo: lo dice una vez, sin esperar al turno del copiloto.
    val su = Silence.until.value
    if (su != 0L && now >= su && su != silenceEndSeen) {
        silenceEndSeen = su
        Silence.stop()
        if (announceIfFree(Silence.endedLine())) lastCopilotAt = now
        return
    }
    if (!force) {
        if (!resumed || !st.copilotEnabled || !st.assistantEnabled) return
        if (phase != AssistantPhase.WAITING && phase != AssistantPhase.NO_MODEL) return
        // Con Google Maps hablando, el copiloto espera su turno.
        if (mapsTalking(5_000L)) return
        if (now < copilotSnoozeUntil) return
        val demo = isDemo()
        // Solo con el coche en marcha (en demo, siempre).
        if (!demo && TripComputer.state.value.current == null) return
        val factor = com.cockpitf30.drive.DriveCoach.state.value.rhythm?.intervalFactor ?: 1f
        if (now - maxOf(lastActivityAt, lastCopilotAt) < (Copilot.intervalMs(st.copilotMinutes, demo) * factor).toLong()) return
    } else if (phase == AssistantPhase.LISTENING || phase == AssistantPhase.ANSWERING) return
    val line = Copilot.next(copilotSnapshot(now), copilotMemory, knowsName = !Personality.userName.isNullOrBlank()) ?: return
    lastCopilotAt = now
    val question = line.text.contains('?')
    // Descanso y madrugada: a veces con la Primera Ley (no permitir, por inacción, que te pase nada).
    val law = if (line.id == "rest" || line.id == "late") Asimov.inaction()?.let { "$it " } else null
    val text = (law ?: "") + if (question) line.text else Personality.spice(line.text, humor(), "copilot")
    // Una pregunta sin propuesta («¿qué tal vas?»): lo que contestes se comenta en vez de no entenderse.
    conversation.ask(line.yes?.let { Pending.Confirm(it) } ?: Pending.Reply.takeIf { line.text.trimEnd().endsWith("?") }, now)
    conversation.record(null, null, text, now)
    saveRecent()
    say(text, listenAfter = if (question && st.assistantFollowUp) followMs() + COPILOT_EXTRA_MS else 0L)
}

private fun VoiceAssistant.copilotSnapshot(now: Long): CopilotSnapshot {
    val car = VehicleRepository.state.value
    val trips = TripComputer.state.value
    val trip = trips.current
    val route = RouteTracker.state.value
    val rw = com.cockpitf30.weather.RouteWeather.state.value
    // Solo se cuenta como itinerario si se ha pedido ir a ese sitio en esta sesión; el destino que
    // quedó guardado de un viaje anterior no se anuncia hasta que se vuelva a pedir una ruta.
    val dest = rw.destination?.takeIf { rw.requested }
    val pos = route.position
    // Lo que falta por carretera (dato real de Google Maps si está navegando), no la línea recta
    // desde una posición que puede ser vieja. Maps manda: su kilometraje es exacto, así que se usa
    // siempre que exista; solo si no hay navegación en vivo se estima con la línea recta al destino.
    val progress = com.cockpitf30.nav.DestinationProgress.state.value
    val destKm = progress.remainingKm
        ?: if (dest != null && pos != null && route.fix?.let { android.os.SystemClock.elapsedRealtime() - it.elapsedMs < 30_000 } == true)
            RouteTracker.distance(pos, com.cockpitf30.nav.GeoPoint(dest.lat, dest.lon)) * 1.25 / 1000.0 else null
    val f = WeatherRepository.state.value.forecast
    val cond = f?.code?.let(::wmoCondition)
    val rainAhead = rw.points.firstOrNull { (it.precipProb ?: 0) >= 50 || (it.precipMm ?: 0f) >= 0.5f }?.km
    val t = LocalTime.now()
    return CopilotSnapshot(
        now = now, hour = t.hour, minute = t.minute, demo = isDemo(),
        speedKmh = car.speedKmh,
        rhythm = com.cockpitf30.drive.DriveCoach.state.value.rhythm,
        movingMs = trip?.movingMillis,
        tripKm = trip?.distanceKm,
        tripAvgKmh = trip?.avgSpeedKmh,
        rangeKm = car.rangeKm,
        avgConsumption = car.avgConsumption ?: trip?.avgConsumption(trips.tankLiters),
        destName = progress.name ?: dest?.name,
        destKm = destKm,
        destArrival = progress.arrival.takeIf { destKm != null && progress.remainingKm != null },
        weatherKind = cond?.kind,
        weatherText = cond?.text,
        tempC = f?.tempC ?: car.outsideTempC?.let { kotlin.math.round(it).toInt() },
        rainAheadKm = rainAhead,
        camerasNear = com.cockpitf30.nav.SpeedCameras.state.value.near.size,
        sightsNear = if (settings().alertOn(com.cockpitf30.nav.AlertCategory.TOURISM)) com.cockpitf30.nav.RoutePois.state.value.near
            .filter { it.poi.category == com.cockpitf30.nav.AlertCategory.TOURISM && it.poi.kind != "place" }.mapNotNull { it.poi.name }.take(2) else emptyList(),
    )
}
