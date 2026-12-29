package com.cockpitf30.system

import android.annotation.SuppressLint
import android.os.SystemClock

/**
 * ¿Sigue la radio con su propia pantalla de encendido delante? En frío arranca Athoox mientras el logotipo de la radio aún se
 * ve: la app cree que está en pantalla (tiene el foco) y la intro sonaba sin verse. La radio lo cuenta en sus propiedades.
 */
object BootScreen {
    /** La radio se acaba de encender (y no solo la app). */
    fun recent(uptimeMs: Long = SystemClock.elapsedRealtime()) = uptimeMs < RECENT_MS

    fun covering(): Boolean = recent() && covering(::prop)

    /** Lógica pura (tests). */
    internal fun covering(prop: (String) -> String): Boolean {
        val anim = prop("init.svc.bootanim")
        val exit = prop("service.bootanim.exit")
        return when {
            anim == "running" -> true
            anim.isNotEmpty() -> false
            exit == "1" -> false
            // Sin permiso para verlas: la marca de «arranque completo», la de la radio o la de Android.
            else -> prop("car.boot_completed") != "1" && prop("sys.boot_completed") != "1"
        }
    }

    fun describe() = "encendida hace ${SystemClock.elapsedRealtime() / 1000} s · logotipo «${prop("init.svc.bootanim")}/${prop("service.bootanim.exit")}» · " +
        "arranque completo «${prop("sys.boot_completed")}/${prop("car.boot_completed")}»"

    @SuppressLint("PrivateApi")
    private fun prop(name: String): String = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, name) as String
    }.getOrDefault("")

    private const val RECENT_MS = 150_000L
}
