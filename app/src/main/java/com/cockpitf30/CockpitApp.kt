package com.cockpitf30

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager

class CockpitApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.cockpitf30.system.CrashLog.install(this)
        // IMPORTANCE_MIN oculta el icono de la barra de estado en la mayoría de ROMs.
        val channel = NotificationChannel(CHANNEL_VEHICLE, getString(R.string.channel_name), NotificationManager.IMPORTANCE_MIN)
            .apply { setShowBadge(false) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        com.cockpitf30.nav.MapTiles.init(this)
        com.cockpitf30.radio.Radio.init(this)
        com.cockpitf30.system.PhoneLink.start(this)
        com.cockpitf30.radio.AssistantDuck.start(this)
        com.cockpitf30.radio.NavDuck.start(this)
        com.cockpitf30.drive.EngineSound.start(this)
        com.cockpitf30.assistant.VoiceButton.register(this)
        com.cockpitf30.system.Profiles.dropGuest(this)
        // Radares: aviso hablado al acercarse a uno que queda delante. Va aquí (y no en la pantalla)
        // para que avise también con Maps delante o con la actividad recreada.
        com.cockpitf30.assistant.VoiceAssistant.attach(this)
        com.cockpitf30.nav.AlertLog.load(this)
        com.cockpitf30.nav.SpeedCameras.onAlert = { v, rough ->
            val what = if (v.camera.kind == "Tramo") "Tramo de radar" else "Radar"
            val on = com.cockpitf30.system.AppSettings(this).alertOn(com.cockpitf30.nav.AlertCategory.RADAR)
            com.cockpitf30.nav.AlertLog.add("${what.lowercase()} a ${v.meters.toInt()} m${if (rough) " (sin GPS)" else ""}: ${if (on) "dicho" else "no dicho, desactivado en Ajustes"}")
            if (on) {
                val limit = v.camera.maxspeed?.let { ", límite $it" } ?: ""
                val dist = com.cockpitf30.ui.components.radarDistance(v.meters).replace(" m", " metros").replace(" km", " kilómetros")
                com.cockpitf30.assistant.VoiceAssistant.announce(urgent = true, text = com.cockpitf30.assistant.Personality.addressed(if (rough) "$what cerca$limit" else "$what a $dist$limit"))
            } else com.cockpitf30.assistant.VoiceAssistant.note("radar sin aviso: desactivado en Ajustes")
        }
        // 1.0.137: igual con los demás avisos en ruta. Antes los conectaba la pantalla y, sin ella, se daban por dichos.
        com.cockpitf30.nav.RouteAlerts.deliver = com.cockpitf30.assistant.VoiceAssistant::deliverAlert
    }

    companion object {
        const val CHANNEL_VEHICLE = "vehicle"
    }
}
