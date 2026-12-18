package com.cockpitf30.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import com.cockpitf30.vehicle.source.VendorCar
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Pantalla: lo que de verdad se puede cambiar desde una app en la ZQ9109.
 *
 * Lo que había en la 1.0.59/1.0.60 (claves `data.factory.tft_*`) no hacía nada: analizando el
 * lanzador de fábrica, esas claves solo están declaradas en la librería del coche y nadie las usa en
 * caliente; el brillo/contraste/saturación del panel van en la configuración de arranque de la radio
 * («lcd_bri», «lcd_con», «lcd_sat» de BootConfig), que lee el sistema al encender. Desde una app no se
 * tocan. Lo que sí funciona:
 *  - Brillo de la pantalla: el de Android (Settings.System.SCREEN_BRIGHTNESS), con el permiso
 *    «Modificar ajustes del sistema»; sin él, se abre el control de brillo de la radio.
 *  - Brillo con luces: `data.set.night_brightness_level` (0–100, de fábrica 30), el que pone la radio
 *    al encender las luces del coche.
 *  - Contraste y color de Athoox: una matriz de color sobre toda la app (solo si no es neutra).
 */
object PanelTuning {
    private const val TAG = "PanelTuning"
    const val NIGHT_KEY = "data.set.night_brightness_level"
    private val OLD_FACTORY = listOf("data.factory.tft_brightness", "data.factory.tft_contrast", "data.factory.tft_saturation", "data.factory.wy.back_light_brightness")

    /** Contraste y saturación de la app (100 = sin tocar). Lo lee MainActivity. */
    val look = MutableStateFlow(Look(100, 100))
    data class Look(val contrast: Int, val saturation: Int) { val neutral get() = contrast == 100 && saturation == 100 }

    const val CONTRAST_MIN = 80
    const val CONTRAST_MAX = 130
    const val SAT_MIN = 60
    const val SAT_MAX = 150

    private fun prefs(context: Context) = context.getSharedPreferences("cockpit", Context.MODE_PRIVATE)

    fun loadLook(context: Context) {
        val p = prefs(context)
        look.value = Look(p.getInt("ui_contrast", 100).coerceIn(CONTRAST_MIN, CONTRAST_MAX), p.getInt("ui_saturation", 100).coerceIn(SAT_MIN, SAT_MAX))
    }

    fun setLook(context: Context, contrast: Int = look.value.contrast, saturation: Int = look.value.saturation) {
        val l = Look(contrast.coerceIn(CONTRAST_MIN, CONTRAST_MAX), saturation.coerceIn(SAT_MIN, SAT_MAX))
        prefs(context).edit().putInt("ui_contrast", l.contrast).putInt("ui_saturation", l.saturation).apply()
        look.value = l
    }

    /** Matriz de color 4×5 (Android ColorMatrix) para contraste y saturación. */
    fun matrix(l: Look): FloatArray {
        val s = l.saturation / 100f
        val c = l.contrast / 100f
        val lr = 0.2126f; val lg = 0.7152f; val lb = 0.0722f
        val sr = (1 - s) * lr; val sg = (1 - s) * lg; val sb = (1 - s) * lb
        val t = 128f * (1 - c)
        return floatArrayOf(
            c * (sr + s), c * sg, c * sb, 0f, t,
            c * sr, c * (sg + s), c * sb, 0f, t,
            c * sr, c * sg, c * (sb + s), 0f, t,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    // ── Brillo de Android ────────────────────────────────────────────────

    fun canWrite(context: Context): Boolean = runCatching { Settings.System.canWrite(context) }.getOrDefault(false)

    /** Brillo de 0 a 100 (null si no se puede leer). */
    fun brightness(context: Context): Int? = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) * 100 / 255
    }.getOrNull()

    /** Pone el brillo (10–100 %). false si falta el permiso. */
    fun setBrightness(context: Context, percent: Int): Boolean {
        if (!canWrite(context)) return false
        return runCatching {
            val cr = context.contentResolver
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (percent.coerceIn(10, 100) * 255 / 100))
            true
        }.getOrDefault(false)
    }

    /** Pantalla de Android para dar el permiso «Modificar ajustes del sistema». */
    fun askPermission(context: Context): Boolean = runCatching {
        context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    /** El control de brillo de la propia radio (la barra del sistema). */
    fun openSystemDialog(context: Context): Boolean = listOf("com.android.intent.action.SHOW_BRIGHTNESS_DIALOG", "android.intent.action.SHOW_BRIGHTNESS_DIALOG").any { a ->
        runCatching { context.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
    }

    // ── Brillo con luces (servicio del coche) ────────────────────────────

    fun nightLevel(context: Context): Int? = runCatching {
        VendorCar.connect(context).getOrNull()?.getInt(NIGHT_KEY, -1)?.takeIf { it in 0..100 }
    }.getOrNull()

    fun setNightLevel(context: Context, v: Int): Boolean = runCatching {
        val ok = VendorCar.connect(context).getOrThrow().setInt(NIGHT_KEY, v.coerceIn(5, 100))
        Log.i(TAG, "$NIGHT_KEY = $v (${if (ok) "aceptado" else "rechazado"})")
        ok
    }.getOrDefault(false)

    /**
     * Una vez: si la 1.0.59/1.0.60 llegó a cambiar las claves de fábrica, se dejan como estaban (por
     * si la radio las aplica al reiniciar).
     */
    fun undoOldFactoryTuning(context: Context) {
        val old = context.getSharedPreferences("panel_tuning", Context.MODE_PRIVATE)
        if (old.all.isEmpty() || old.getBoolean("undone", false)) return
        val car = VendorCar.connect(context).getOrNull() ?: return
        OLD_FACTORY.forEach { k ->
            val orig = old.getInt(k, -1)
            if (orig >= 0) runCatching { if (car.getInt(k, -1) != orig) car.setInt(k, orig) }
        }
        old.edit().putBoolean("undone", true).apply()
    }
}
