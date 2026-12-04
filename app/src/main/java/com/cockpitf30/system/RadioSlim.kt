package com.cockpitf30.system

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.cockpitf30.vehicle.source.VendorCar

/**
 * «Aligerar la radio»: apagar apps de fábrica que Athoox ya sustituye, sin root y reversible.
 *
 * Una app normal no puede deshabilitar paquetes, pero el servicio del coche (android.car.server,
 * con permisos de sistema) sí: su AppCheckHelper lee los interruptores de fábrica
 * `data.factory.app.enable_*` (0 = quitar, 1 = poner, 2 = no tocar) y llama a
 * PackageManager.setApplicationEnabledSetting. Lo hace al arrancar y cada vez que cambia la clave,
 * así que basta con escribirla en el almacén del fabricante, igual que Athoox ya escribe
 * data.set.gps_app. Por la misma razón, si se quitan por ADB, la radio las vuelve a poner al
 * arrancar mientras su interruptor de fábrica siga a 1.
 *
 * Lo que el servicio no gestiona (launchers alternativos, herramientas de MediaTek…) solo se puede
 * quitar por ADB.
 */
object RadioSlim {
    private const val TAG = "RadioSlim"

    /** [def] es el valor que asume la radio si la clave no existe (sacado de AppCheckHelper). */
    data class Item(val key: String, val label: String, val note: String, val def: Int, val packages: List<String>)

    data class State(val item: Item, val installed: List<String>, val enabled: Boolean, val factory: Int?)

    val items = listOf(
        Item("data.factory.app.enable_txz_voice", "Voz TXZ", "Asistente de voz chino de fábrica; Athoox tiene el suyo.", 0,
            listOf("android.car.app.txzen", "android.car.app.voice_txz", "com.txznet.txz", "com.txznet.smartadapter", "com.txznet.aipal")),
        Item("data.factory.app.enable_float_ball", "Float Ball", "La bola flotante; un servicio que siempre está encima.", 1, listOf("android.car.app.floatball")),
        Item("data.factory.app.enable_music", "Música de fábrica", "Reproductor USB/local.", 0, listOf("android.car.app.media")),
        Item("data.factory.app.enable_mp4", "Vídeo de fábrica", "Reproductor de vídeo.", 1, listOf("android.car.app.mp4")),
        Item("data.factory.app.enable_file_manager", "Gestión Documental", "Explorador de archivos.", 1, listOf("android.car.app.carfilemanager")),
        Item("data.factory.app.enable_gallery", "Galería", "Visor de fotos.", 1, listOf("com.android.gallery3d")),
        Item("data.factory.app.enable_clock", "Reloj", "Alarmas y reloj de Android.", 1, listOf("com.android.deskclock")),
        Item("data.factory.app.enable_chrome", "Chrome", "Navegador web.", 1, listOf("com.android.chrome")),
        Item("data.factory.app.enable_mtk_mms", "Mensajes", "SMS de la SIM.", 0, listOf("com.android.mms")),
        Item("data.factory.app.enable_assistant", "Car Assistant", "Ayudante de fábrica.", 1, listOf("android.car.app.apk")),
    )

    /** Estado de cada app que está instalada en esta radio (las que no lo están no se muestran). */
    fun states(context: Context): List<State> {
        val car = VendorCar.connect(context).getOrNull()
        return items.mapNotNull { item ->
            val installed = item.packages.filter { installed(context, it) }
            if (installed.isEmpty()) null
            else State(item, installed, installed.any { isEnabled(context, it) }, car?.getInt(item.key, -1)?.takeIf { it >= 0 })
        }
    }

    /**
     * Pide al servicio del coche que ponga o quite la app. Devuelve un texto para mostrar.
     * El cambio de paquete lo hace la radio en un instante; quien llame debe volver a leer [states].
     */
    fun set(context: Context, item: Item, on: Boolean): String = runCatching {
        val car = VendorCar.connect(context).getOrThrow()
        val ok = car.setInt(item.key, if (on) 1 else 0)
        val note = "${item.label}: ${if (on) "activar" else "desactivar"} (${item.key} = ${if (on) 1 else 0}, ${if (ok) "aceptado" else "rechazado"})"
        Log.i(TAG, note)
        if (ok) note else "La radio no ha aceptado el cambio de ${item.label}."
    }.getOrElse { "No se puede hablar con el servicio del coche: ${it.message ?: it.javaClass.simpleName}" }

    private fun installed(context: Context, pkg: String): Boolean = runCatching {
        context.packageManager.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS); true
    }.getOrDefault(false)

    private fun isEnabled(context: Context, pkg: String): Boolean = runCatching {
        val pm = context.packageManager
        when (pm.getApplicationEnabledSetting(pkg)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS).enabled
            else -> false
        }
    }.getOrDefault(false)
}
