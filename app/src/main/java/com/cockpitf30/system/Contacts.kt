package com.cockpitf30.system

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/** Un contacto con su número. */
data class Contact(val name: String, val number: String)

/**
 * Contactos y llamadas. La agenda de la propia radio son los contactos de Android (los de su SIM); la del móvil conectado
 * la lleva [PhoneLink], que es quien decide cuál toca.
 */
object Contacts {
    fun canRead(context: Context) = granted(context, Manifest.permission.READ_CONTACTS)
    fun canCall(context: Context) = granted(context, Manifest.permission.CALL_PHONE)

    /** Los de la propia radio (hilo de fondo: puede tardar con muchos contactos). */
    fun own(context: Context): List<Contact> =
        if (canRead(context)) runCatching { androidContacts(context) }.getOrDefault(emptyList()) else emptyList()

    /**
     * Llama con el móvil conectado por Bluetooth; sin móvil, con la SIM de la radio (o abre el marcador si falta el permiso).
     * Si hay móvil y la radio no acepta la orden, se dice: nunca se llama con la otra SIM sin avisar.
     */
    fun call(context: Context, number: String, name: String? = null) {
        if (number.isBlank()) return
        val ctx = context.applicationContext
        Thread({
            val phone = PhoneLink.now(ctx).phone
            when {
                phone == null -> {
                    val uri = Uri.parse("tel:" + Uri.encode(number))
                    val action = if (canCall(ctx)) Intent.ACTION_CALL else Intent.ACTION_DIAL
                    runCatching { ctx.startActivity(Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                !PhoneLink.dial(ctx, number, name) -> android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(ctx, "La radio no ha podido llamar con ${phone.label}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }, "llamar").start()
    }

    private fun androidContacts(context: Context): List<Contact> =
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC",
        )?.use { c ->
            buildList { while (c.moveToNext()) add(Contact(c.getString(0) ?: "", c.getString(1) ?: "")) }
                .distinctBy { it.name + it.number.filter(Char::isDigit) }
        } ?: emptyList()

    /** Agenda descargada de un móvil; las columnas de la radio son _name y _phone. */
    internal fun fromBook(context: Context, uri: Uri): List<Contact> =
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val cols = c.columnNames.map { it.lowercase() }
            val nameCol = cols.indexOfFirst { "name" in it }.takeIf { it >= 0 } ?: return@use emptyList()
            val numCol = cols.indexOfFirst { "num" in it || "phone" in it || "tel" in it }.takeIf { it >= 0 } ?: return@use emptyList()
            buildList {
                while (c.moveToNext()) {
                    val n = runCatching { c.getString(nameCol) }.getOrNull().orEmpty()
                    val p = runCatching { c.getString(numCol) }.getOrNull().orEmpty()
                    if (n.isNotBlank() && p.isNotBlank()) add(Contact(n, p))
                }
            }.distinctBy { it.name + it.number.filter(Char::isDigit) }
        } ?: emptyList()

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
