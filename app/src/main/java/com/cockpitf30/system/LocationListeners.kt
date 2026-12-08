package com.cockpitf30.system

import android.location.Location
import android.location.LocationListener
import android.os.Bundle

/**
 * LocationListener que funciona en la radio (Android 10, API 29). Antes de la API 30,
 * onProviderEnabled/onProviderDisabled/onStatusChanged no tienen implementación por defecto: con
 * una lambda (`LocationListener { … }`) la app se cerraba con AbstractMethodError al apagarse o
 * encenderse el GPS. Aquí van las cuatro.
 */
fun locationListener(onLocation: (Location) -> Unit): LocationListener = object : LocationListener {
    override fun onLocationChanged(location: Location) = onLocation(location)
    @Deprecated("Solo Android < 10, pero la radio la llama")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit
}
