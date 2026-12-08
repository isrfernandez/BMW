package com.cockpitf30.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjectionManager
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.cockpitf30.R
import com.cockpitf30.system.ScreenRecorder

/**
 * Servicio en primer plano que exige Android para grabar la pantalla (MediaProjection). Solo vive
 * mientras se graba la demo: [start] con el permiso que concedió el usuario, [stop] al acabar.
 */
class DemoRecordService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Grabación de la demo", NotificationManager.IMPORTANCE_LOW))
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Athoox está grabando la demo")
            .setOngoing(true)
            .build()
        val type = if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
        val ok = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, n, type) }.isSuccess
        val code = intent?.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>(EXTRA_DATA)
        val mp = if (ok && data != null) runCatching {
            getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, data)
        }.getOrNull() else null
        if (mp == null || !ScreenRecorder.start(this, mp)) {
            com.cockpitf30.assistant.VoiceAssistant.note("grabación: el servicio no pudo empezar")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    companion object {
        private const val CHANNEL = "demo_record"
        private const val NOTIFICATION_ID = 4301
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"
        private const val ACTION_STOP = "stop"

        fun start(context: Context, resultCode: Int, data: Intent) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, DemoRecordService::class.java).putExtra(EXTRA_CODE, resultCode).putExtra(EXTRA_DATA, data),
            )
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, DemoRecordService::class.java).setAction(ACTION_STOP)) }
        }
    }
}
