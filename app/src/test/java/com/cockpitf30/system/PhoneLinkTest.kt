package com.cockpitf30.system

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PhoneLinkTest {
    /** Los estados tal como salían en la foto de Conexiones del 29/12. */
    private val radio = mapOf<String, Any?>(
        "state.bt.hfp_state" to 3, "state.bt.remote_name" to "Xiaomi 15T Pro", "state.bt.remote_addr" to "D893D40D60DE", "state.bt.phonebook_state" to 0,
    )

    @Test
    fun `el movil conectado sale de los estados de la radio`() {
        val s = PhoneLink.parse(radio)
        assertEquals(LinkedPhone("Xiaomi 15T Pro", "D893D40D60DE"), s.phone)
        assertEquals(CallStage.NONE, s.call)
    }

    @Test
    fun `sin conectar no hay movil aunque quede el nombre del ultimo`() {
        for (state in 0..2) assertNull(PhoneLink.parse(radio + ("state.bt.hfp_state" to state)).phone)
        assertNull(PhoneLink.parse(emptyMap()).phone)
    }

    @Test
    fun `llamada en marcha con nombre o numero`() {
        val s = PhoneLink.parse(radio + mapOf("state.bt.hfp_state" to "6", "state.bt.call_name" to "", "state.bt.call_number" to "600111222"))
        assertEquals(CallStage.TALKING, s.call)
        assertEquals("600111222", s.with)
        assertEquals("Lourdes", PhoneLink.parse(radio + mapOf("state.bt.hfp_state" to 5, "state.bt.call_name" to "Lourdes")).with)
    }

    @Test
    fun `direccion y numero limpios`() {
        assertEquals("D893D40D60DE", PhoneLink.plainAddress("d8:93:d4:0d:60:de"))
        assertNull(PhoneLink.plainAddress("stop"))
        assertEquals("+34600111222", PhoneLink.dialable("+34 600-11 12.22"))
        assertEquals("*100#", PhoneLink.dialable("*100#"))
    }

    @Test
    fun `la agenda se pide con la direccion del movil y sin repetidos`() {
        Robolectric.setupContentProvider(FakeCarBt::class.java, "carbt")
        val list = PhoneLink.book(RuntimeEnvironment.getApplication(), LinkedPhone("Xiaomi 15T Pro", "D893D40D60DE"))
        assertEquals(listOf("Ana" to "600 111 222", "Luis" to "+34600333444"), list.map { it.name to it.number })
        assertTrue(PhoneLink.book(RuntimeEnvironment.getApplication(), LinkedPhone("Otro", "A44BD5B3736D")).isEmpty())
        assertTrue(PhoneLink.book(RuntimeEnvironment.getApplication(), LinkedPhone("Sin dirección", null)).isEmpty())
    }

    /** Como el de la radio: con la dirección, su tabla; de un móvil sin agenda, un error; sin dirección, nada. */
    class FakeCarBt : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? {
            val seg = uri.pathSegments
            if (seg.size < 2) return null
            if (seg[1] != "D893D40D60DE") throw android.database.sqlite.SQLiteException("no such table: ${seg[1]}")
            return MatrixCursor(arrayOf("_id", "_name", "_phone", "_sort_key", "_type", "_begin", "_during")).apply {
                addRow(arrayOf(1, "Ana", "600 111 222", "ANA", 0, 0, 0))
                addRow(arrayOf(2, "Ana", "600111222", "ANA", 0, 0, 0))
                addRow(arrayOf(3, "Luis", "+34600333444", "LUIS", 0, 0, 0))
                addRow(arrayOf(4, "", "123", "", 0, 0, 0))
            }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, v: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    }
}
