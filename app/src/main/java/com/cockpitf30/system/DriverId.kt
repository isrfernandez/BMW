package com.cockpitf30.system

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Quién conduce, al arrancar: la última persona que condujo, con un aviso en pantalla y un botón por cada
 * otra. Se cambia a mano (ahí, en Ajustes › Usuarios o diciendo «soy Luis»).
 *
 * 1.0.136: fuera el reconocimiento por la llave. Comprobado en el coche con las dos: la caja CAN manda las
 * mismas tramas con una que con otra.
 */
object DriverId {
    enum class How(val text: String) { SAID("Sus ajustes, cargados"), LAST("Última persona al volante") }
    data class Greeting(val profileId: String, val name: String, val capi: Boolean, val how: How, val at: Long = System.currentTimeMillis())

    /** Aviso en pantalla de quién conduce (unos segundos tras arrancar o al reconocerlo). */
    val greeting = MutableStateFlow<Greeting?>(null)

    /** Ya se ha mirado la voz en este viaje: los pasajeros no cambian de conductor. */
    @Volatile var voiceChecked = false

    /** Pedir en pantalla el PIN de Zeus para entrar en su perfil (nombre del perfil). */
    val askPin = MutableStateFlow<String?>(null)

    private const val KEY_WIFI = "driver_wifi_"
    private var started = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("cockpit", Context.MODE_PRIVATE)

    // ── Red Wi-Fi del móvil ─────────────────────────────────────────────

    fun wifi(ctx: Context, profileId: String): String? = prefs(ctx).getString(KEY_WIFI + profileId, null)
    fun setWifi(ctx: Context, profileId: String, ssid: String?) {
        prefs(ctx).edit().apply { if (ssid.isNullOrBlank()) remove(KEY_WIFI + profileId) else putString(KEY_WIFI + profileId, ssid) }.apply()
    }

    fun clean(ssid: String?): String? = ssid?.trim()?.removeSurrounding("\"")?.takeIf { it.isNotBlank() && it != "<unknown ssid>" && it != "0x" }

    /** La red a la que está conectada la radio ahora. */
    @SuppressLint("MissingPermission")
    fun connectedSsid(ctx: Context): String? = runCatching {
        @Suppress("DEPRECATION")
        clean((ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo?.ssid)
    }.getOrNull()

    /** Redes a la vista (la conectada primero). Con la ubicación encendida, como el GPS. */
    @SuppressLint("MissingPermission")
    fun visibleSsids(ctx: Context, scan: Boolean = false): List<String> {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return emptyList()
        @Suppress("DEPRECATION")
        if (scan) runCatching { wm.startScan() }
        val seen = runCatching { wm.scanResults.mapNotNull { clean(it.SSID) } }.getOrDefault(emptyList())
        return (listOfNotNull(connectedSsid(ctx)) + seen).distinct()
    }

    /** El perfil cuya red está a la vista. */
    fun byWifi(ctx: Context, visible: List<String>): Profile? {
        val set = visible.toSet()
        return Profiles.list(ctx).firstOrNull { p -> wifi(ctx, p.id)?.let { it in set } == true }
    }

    // ── Al arrancar ─────────────────────────────────────────────────────

    /** Una vez por arranque de la app: dice quién conduce (la última persona), por si hay que cambiar. */
    fun onStart(context: Context, scope: CoroutineScope) {
        if (started) return
        started = true
        val ctx = context.applicationContext
        scope.launch {
            forgetKeys(ctx)
            delay(3_000)
            Profiles.current(ctx).takeIf { it.name.isNotBlank() }?.let { greeting.value = Greeting(it.id, it.name, it.capi, How.LAST) }
        }
    }

    /** Lo que se guardaba para reconocer las llaves (hasta la 1.0.135) ya no sirve. */
    fun forgetKeys(ctx: Context) {
        val old = prefs(ctx).all.keys.filter { it.startsWith("carkey_") || it == "start_frames" }
        if (old.isNotEmpty()) prefs(ctx).edit().apply { old.forEach { remove(it) } }.apply()
    }
}
