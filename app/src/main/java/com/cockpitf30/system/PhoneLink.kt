package com.cockpitf30.system

import android.content.Context
import android.net.Uri
import android.os.Bundle
import com.cockpitf30.vehicle.source.RadioCarData
import com.cockpitf30.vehicle.source.VendorCar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** El móvil conectado por Bluetooth a la radio. [address]: 12 cifras sin separadores, como la escribe la radio. */
data class LinkedPhone(val name: String?, val address: String?) {
    val label: String get() = name ?: "tu móvil"
}

/** En qué está la llamada del móvil. */
enum class CallStage { NONE, DIALING, RINGING, TALKING }

/** Lo que cuenta el Bluetooth de la radio sobre el teléfono. */
data class PhoneBt(
    val phone: LinkedPhone? = null,
    val call: CallStage = CallStage.NONE,
    /** Con quién se habla: el nombre o, si no, el número. */
    val with: String? = null,
    /** Descarga de la agenda (0 parada, 1–3 en marcha, 4 el móvil no la da, 5 parada a mano). */
    val book: Int = 0,
    val bookCount: Int = 0,
)

enum class BookStatus { LOADING, READY, EMPTY }

/** La agenda que toca ahora: la del móvil conectado ([phone]) o, sin móvil, la de la propia radio. */
data class Agenda(val phone: LinkedPhone? = null, val contacts: List<Contact> = emptyList(), val status: BookStatus = BookStatus.LOADING)

/**
 * El teléfono del coche (1.0.139). Con un móvil conectado por Bluetooth valen sus contactos y se llama con él; sin móvil, los
 * de la radio y su SIM. Con móvil no se cae nunca en la SIM de la radio sin decirlo.
 *
 * Los nombres salen del programa de la propia radio: estados «state.bt.*», órdenes «request.bt.*» y la agenda, que guarda
 * aparte para cada móvil en content://carbt/phonebook/<dirección>.
 */
object PhoneLink {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CrashLog.guard("teléfono"))
    private val _agenda = MutableStateFlow(Agenda())
    val agenda: StateFlow<Agenda> = _agenda.asStateFlow()
    private val refresh = MutableStateFlow(0)
    private var started = false

    /** Solo para capturas de pantalla en tests. */
    internal fun preview(a: Agenda) { _agenda.value = a }

    fun parse(v: Map<String, Any?>): PhoneBt {
        fun text(k: String) = v["state.bt.$k"]?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
        fun num(k: String) = text(k)?.toIntOrNull() ?: 0
        val hfp = num("hfp_state")
        return PhoneBt(
            phone = if (hfp < CONNECTED) null else LinkedPhone(text("remote_name"), text("remote_addr")?.let(::plainAddress)),
            call = when (hfp) { 4 -> CallStage.DIALING; 5 -> CallStage.RINGING; 6 -> CallStage.TALKING; else -> CallStage.NONE },
            with = if (hfp > CONNECTED) text("call_name") ?: text("call_number") else null,
            book = num("phonebook_state"), bookCount = num("phonebook_curr_count"),
        )
    }

    /** «d8:93:d4:0d:60:de» o «D893D40D60DE» → «D893D40D60DE»; null si no es una dirección. */
    fun plainAddress(s: String): String? = s.filter { it.isLetterOrDigit() }.uppercase().takeIf { it.length == 12 && it.all { c -> c in "0123456789ABCDEF" } }

    private fun car(ctx: Context) = VendorCar.connect(ctx).getOrNull()

    /** Recién preguntado a la radio (no en el hilo principal). */
    fun now(ctx: Context): PhoneBt =
        parse(car(ctx)?.let { c -> runCatching { c.read(listOf("state.bt.")) }.getOrNull() } ?: RadioCarData.values.value)

    /** Lo último que se sabe, sin preguntar: ¿hay una llamada del móvil en marcha? */
    val inCall: Boolean get() = (RadioCarData.values.value["state.bt.hfp_state"]?.toIntOrNull() ?: 0) > CONNECTED

    private fun ask(ctx: Context, key: String, args: Bundle? = null): Boolean =
        car(ctx)?.let { c -> runCatching { c.requestOneway("request.bt.$key", args); true }.getOrDefault(false) } ?: false

    fun answer(ctx: Context) = inBackground { ask(ctx, "answer") }
    fun hangUp(ctx: Context) = inBackground { ask(ctx, "reject_or_hangup") }
    private fun inBackground(what: () -> Unit) { scope.launch { what() } }

    /** Marca [number] en el móvil conectado. */
    fun dial(ctx: Context, number: String, name: String?): Boolean =
        ask(ctx, "call", Bundle().apply { putString("number", dialable(number)); putString("name", name) })

    /** Solo lo que se puede marcar: cifras, +, * y #. */
    fun dialable(number: String) = number.filterIndexed { i, c -> c.isDigit() || c == '*' || c == '#' || c == '+' && i == 0 }

    /** La agenda que la radio tiene guardada de ese móvil (vacía si aún no la ha descargado). */
    fun book(ctx: Context, phone: LinkedPhone): List<Contact> {
        val addr = phone.address ?: return emptyList()
        return runCatching { Contacts.fromBook(ctx, Uri.parse("$BOOK/$addr")) }.getOrDefault(emptyList())
    }

    /** Vigila qué móvil hay conectado y tiene lista la agenda que toca. */
    fun start(context: Context) {
        if (started) return
        started = true
        val ctx = context.applicationContext
        scope.launch {
            // Al encender hay cosas más urgentes que la agenda.
            withTimeoutOrNull(40_000) { com.cockpitf30.ui.components.Startup.splashDone.first { it } }
            val phone = MutableStateFlow(parse(RadioCarData.values.value).phone)
            launch { RadioCarData.values.collect { phone.value = parse(it).phone } }
            combine(phone, refresh) { p, r -> p to r }.distinctUntilChanged().collectLatest { (p, r) ->
                // Una desconexión de un momento no cambia de agenda.
                if (_agenda.value.phone != p) delay(1_200)
                if (p == null) own(ctx) else fromPhone(ctx, p, force = r != lastRefresh)
                lastRefresh = r
            }
        }
    }
    private var lastRefresh = 0

    /** Volver a leerla (botón «Actualizar», permiso de contactos recién dado). */
    fun reload() { refresh.value++ }

    private fun own(ctx: Context) {
        val list = Contacts.own(ctx)
        _agenda.value = Agenda(null, list, if (list.isEmpty()) BookStatus.EMPTY else BookStatus.READY)
    }

    /** La del móvil: la que ya tenga la radio y, si no hay (o se pide [force]), se descarga; el móvil pide permiso la primera vez. */
    private suspend fun fromPhone(ctx: Context, p: LinkedPhone, force: Boolean) {
        var list = book(ctx, p)
        if (list.isNotEmpty() && !force) { _agenda.value = Agenda(p, list, BookStatus.READY); return }
        _agenda.value = Agenda(p, list, BookStatus.LOADING)
        RadioCarData.note("Agenda de ${p.label}: " + if (ask(ctx, "phonebook_start")) "pedida al móvil" else "la radio no acepta la petición")
        var calm = 0
        var waited = 0L
        while (waited < BOOK_WAIT_MS) {
            delay(BOOK_LOOK_MS); waited += BOOK_LOOK_MS
            val state = now(ctx)
            val more = book(ctx, p)
            calm = if (more.size == list.size) calm + 1 else 0
            if (more.size != list.size) { list = more; _agenda.value = Agenda(p, list, BookStatus.LOADING) }
            if (state.book == NOT_SUPPORTED) break
            // Ha acabado: la radio ya no descarga y la lista lleva un rato igual.
            if (state.book !in 1..3 && calm >= if (list.isEmpty()) 8 else 3) break
        }
        RadioCarData.note("Agenda de ${p.label}: ${list.size} contactos")
        _agenda.value = Agenda(p, list, if (list.isEmpty()) BookStatus.EMPTY else BookStatus.READY)
    }

    /** Para el informe de Diagnóstico: sin nombres ni números. */
    fun describe(ctx: Context): String {
        val s = runCatching { now(ctx) }.getOrDefault(PhoneBt()); val a = _agenda.value
        return "móvil ${if (s.phone == null) "no conectado" else "conectado"} · dirección ${if (s.phone?.address != null) "sí" else "no"} · llamada ${s.call} · " +
            "descarga de agenda ${s.book} (${s.bookCount}) · agenda en uso: ${if (a.phone != null) "la del móvil" else "la de la radio"}, ${a.contacts.size} contactos, ${a.status}"
    }

    private const val BOOK = "content://carbt/phonebook"
    private const val CONNECTED = 3
    private const val NOT_SUPPORTED = 4
    private const val BOOK_LOOK_MS = 1_500L
    private const val BOOK_WAIT_MS = 150_000L
}
