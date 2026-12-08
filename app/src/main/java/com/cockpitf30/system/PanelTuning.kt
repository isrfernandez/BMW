package com.cockpitf30.system

import android.content.Context
import android.util.Log
import com.cockpitf30.vehicle.source.VendorCar

/**
 * Ajuste del panel de la radio (lo del menú oculto de fábrica: brillo, contraste y saturación del
 * TFT) a través del servicio del coche, con las claves `data.factory.tft_*` que usa el lanzador de
 * fábrica. El rango real no lo publica la radio: se guarda el valor de fábrica la primera vez y solo
 * se deja mover alrededor de él, para que nunca se pueda dejar la pantalla ilegible. «Restaurar»
 * vuelve a los valores de fábrica.
 */
object PanelTuning {
    private const val TAG = "PanelTuning"

    data class Item(val key: String, val label: String, val note: String)
    data class State(val item: Item, val value: Int, val original: Int, val min: Int, val max: Int, val step: Int)

    val items = listOf(
        Item("data.factory.tft_brightness", "Brillo del panel", "Más alto se lee mejor al sol; de noche, Night ya baja los colores."),
        Item("data.factory.tft_contrast", "Contraste", "Más contraste: negros más hondos y letras más marcadas."),
        Item("data.factory.tft_saturation", "Color (saturación)", "Más vivo o más apagado. Los IPS baratos agradecen un punto más."),
        Item("data.factory.wy.back_light_brightness", "Retroiluminación", "La luz de fondo del panel."),
    )

    /** Los ajustes que esta radio deja leer (si el servicio no responde, lista vacía). */
    fun states(context: Context): List<State> {
        val car = VendorCar.connect(context).getOrNull() ?: return emptyList()
        val prefs = prefs(context)
        return items.mapNotNull { item ->
            val v = runCatching { car.getInt(item.key, -1) }.getOrDefault(-1).takeIf { it >= 0 } ?: return@mapNotNull null
            val orig = prefs.getInt(item.key, -1).takeIf { it >= 0 } ?: v.also { prefs.edit().putInt(item.key, it).apply() }
            val limit = maxOf(10, orig / 2)
            State(item, v, orig, maxOf(0, orig - limit), orig + limit, maxOf(1, orig / 20))
        }
    }

    /** Pone [value] (ya acotado). Devuelve si la radio lo ha aceptado. */
    fun set(context: Context, st: State, value: Int): Boolean = runCatching {
        val v = value.coerceIn(st.min, st.max)
        val ok = VendorCar.connect(context).getOrThrow().setInt(st.item.key, v)
        Log.i(TAG, "${st.item.key} = $v (${if (ok) "aceptado" else "rechazado"})")
        ok
    }.getOrDefault(false)

    /** Todo a como venía de fábrica. */
    fun restore(context: Context): Int {
        val list = states(context)
        return list.count { set(context, it, it.original) }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("panel_tuning", Context.MODE_PRIVATE)
}
