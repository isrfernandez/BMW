package com.cockpitf30.system

import android.content.Context
import com.cockpitf30.vehicle.source.CanBoxData
import org.json.JSONArray
import org.json.JSONObject

/**
 * Quién conduce según la llave con la que se ha arrancado (una llave = un conductor).
 *
 * La caja CAN no da el número de llave como tal, pero al encender manda unas tramas (0x12 y las
 * de ajustes 0x43–0x47) en las que cambia algún byte según la llave. No sabemos de antemano cuál:
 * se aprende. Cada conductor guarda la «huella» de su llave al pulsar «Asociar la llave de este
 * arranque» en Ajustes › Usuarios (y se refuerza en cada arranque reconocido). Al arrancar se
 * comparan solo los bytes que distinguen unas llaves de otras y que no cambian entre arranques
 * de la misma llave.
 */
object CarKey {
    /** Tramas que se miran (0x30 es la versión de la caja y 0x16/0x50 cambian sin parar). */
    val TYPES = listOf(0x12, 0x43, 0x44, 0x45, 0x46, 0x47)
    private const val KEY = "carkey_"
    private const val MAX_SAMPLES = 6

    /** Huella: posición («46:2») → valor del byte. */
    fun parse(frames: Map<Int, String>): Map<String, Int> {
        val out = HashMap<String, Int>()
        for ((t, hex) in frames) {
            hex.trim().split(' ').filter { it.isNotBlank() }.forEachIndexed { i, b ->
                if (i > 0) b.toIntOrNull(16)?.let { out["%02X:%d".format(t, i)] = it }
            }
        }
        return out
    }

    /** La huella de este arranque (vacía si aún no han llegado las tramas). */
    fun current(): Map<String, Int> = parse(TYPES.mapNotNull { t -> CanBoxData.last(t)?.let { t to it } }.toMap())

    /** Hay tramas para mirar la llave. */
    fun available(): Boolean = TYPES.any { CanBoxData.last(it) != null }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("cockpit", Context.MODE_PRIVATE)

    fun samples(ctx: Context, profileId: String): List<Map<String, Int>> = runCatching {
        val a = JSONArray(prefs(ctx).getString(KEY + profileId, "[]"))
        (0 until a.length()).map { i -> a.getJSONObject(i).let { o -> o.keys().asSequence().associateWith { o.getInt(it) } } }
    }.getOrDefault(emptyList())

    fun has(ctx: Context, profileId: String) = samples(ctx, profileId).isNotEmpty()

    /**
     * «Asociar la llave de este arranque». Si el conductor ya tenía huellas de esta misma llave, se
     * añade a ellas (así se aprende qué bytes cambian de un arranque a otro); si no, empieza de cero.
     * Solo se quita la llave a otro conductor si la huella es exactamente la suya.
     */
    fun associate(ctx: Context, profileId: String): Boolean {
        val fp = current()
        if (fp.isEmpty()) return false
        val others = Profiles.list(ctx).filter { it.id != profileId }
        val all = Profiles.list(ctx).map { it.id to samples(ctx, it.id) }
        others.forEach { p -> if (exact(stable(samples(ctx, p.id)), fp, noise(all))) forget(ctx, p.id) }
        val mine = samples(ctx, profileId)
        // Parecida (pocos bytes distintos): la misma llave en otro arranque, se suma para aprender.
        val sm = stable(mine)
        val same = mine.isNotEmpty() && mismatches(sm, fp, noise(all)) <= maxOf(MAX_DRIFT, sm.keys.count { it in fp } / 4)
        save(ctx, profileId, if (same) (mine + listOf(fp)).takeLast(MAX_SAMPLES) else listOf(fp))
        return true
    }

    /** Un arranque reconocido sin dudas: se añade para aprender qué bytes son estables. */
    fun reinforce(ctx: Context, profileId: String, fp: Map<String, Int>) {
        if (fp.isEmpty()) return
        save(ctx, profileId, (samples(ctx, profileId) + listOf(fp)).takeLast(MAX_SAMPLES))
    }

    fun forget(ctx: Context, profileId: String) { prefs(ctx).edit().remove(KEY + profileId).apply() }

    private fun save(ctx: Context, profileId: String, list: List<Map<String, Int>>) {
        val a = JSONArray()
        list.forEach { m -> a.put(JSONObject().apply { m.forEach { (k, v) -> put(k, v) } }) }
        prefs(ctx).edit().putString(KEY + profileId, a.toString()).apply()
    }

    /** Hay al menos un conductor con llave asociada (si no, una llave desconocida no dice nada). */
    fun anyAssociated(ctx: Context): Boolean = Profiles.list(ctx).any { has(ctx, it.id) }

    /** El conductor de esta llave y con qué seguridad (1 = todos los bytes que distinguen coinciden). */
    fun identify(ctx: Context): Pair<Profile, Double>? {
        val fp = current()
        if (fp.isEmpty()) return null
        val all = Profiles.list(ctx)
        val hit = identify(all.map { it.id to samples(ctx, it.id) }.filter { it.second.isNotEmpty() }, fp) ?: return null
        return all.firstOrNull { it.id == hit.first }?.let { it to hit.second }
    }

    /**
     * Otro conductor cuya llave da la misma huella que la de [profileId]: la caja no las distingue.
     * null si son distintas (o si falta alguna).
     */
    fun indistinguishableFrom(ctx: Context, profileId: String): Profile? {
        val all = Profiles.list(ctx).map { it to samples(ctx, it.id) }.filter { it.second.isNotEmpty() }
        val mine = all.firstOrNull { it.first.id == profileId }?.second ?: return null
        val n = noise(all.map { it.first.id to it.second })
        val m = stable(mine)
        return all.firstOrNull { (p, s) -> p.id != profileId && differing(m, stable(s), n).isEmpty() }?.first
    }

    /** Para Diagnóstico: qué bytes distinguen las llaves guardadas («46:2 64≠65»). */
    fun distinguishing(ctx: Context): String {
        val all = Profiles.list(ctx).map { it to samples(ctx, it.id) }.filter { it.second.isNotEmpty() }
        if (all.size < 2) return if (all.isEmpty()) "ninguna llave asociada" else "solo hay una llave asociada"
        val n = noise(all.map { it.first.id to it.second })
        val st = all.map { it.first.name.ifBlank { "?" } to stable(it.second) }
        val keys = st.map { it.second.keys }.reduce { a, b -> a intersect b }.filter { it !in n }
        val diff = keys.filter { k -> st.map { it.second[k] }.toSet().size > 1 }
        return if (diff.isEmpty()) "las llaves dan la misma huella: la caja no las distingue"
        else diff.take(6).joinToString("  ") { k -> "$k " + st.joinToString("/") { "%02X".format(it.second[k]) } }
    }

    /** Bytes que no cambian entre los arranques guardados de una llave. */
    internal fun stable(samples: List<Map<String, Int>>): Map<String, Int> {
        if (samples.isEmpty()) return emptyMap()
        return samples.first().filter { (k, v) -> samples.all { it[k] == v } }
    }

    /** Bytes que han cambiado entre arranques de la MISMA llave (de cualquier conductor): ruido. */
    internal fun noise(keys: List<Pair<String, List<Map<String, Int>>>>): Set<String> =
        keys.flatMap { (_, s) -> s.firstOrNull()?.keys?.filter { k -> s.any { it[k] != s.first()[k] } } ?: emptyList() }.toSet()

    private fun differing(a: Map<String, Int>, b: Map<String, Int>, noise: Set<String>) =
        a.keys.filter { it in b && it !in noise && a[it] != b[it] }

    private fun mismatches(m: Map<String, Int>, fp: Map<String, Int>, noise: Set<String>) = differing(m, fp, noise).size

    private fun exact(m: Map<String, Int>, fp: Map<String, Int>, noise: Set<String>) =
        m.keys.count { it in fp && it !in noise } >= 3 && mismatches(m, fp, noise) == 0

    /**
     * Lógica pura (tests): [keys] = (perfil, huellas guardadas). Una llave solo es de alguien si
     * TODOS sus bytes estables coinciden (menos los que se sabe que cambian entre arranques): la
     * diferencia entre dos llaves puede ser un único byte entre cuarenta, así que «casi igual» es
     * otra llave. Si dos conductores encajan igual, la caja no distingue sus llaves: nadie.
     */
    internal fun identify(keys: List<Pair<String, List<Map<String, Int>>>>, fp: Map<String, Int>): Pair<String, Double>? {
        val st = keys.map { (id, s) -> id to stable(s) }.filter { it.second.isNotEmpty() }
        if (st.isEmpty()) return null
        val n = noise(keys)
        if (st.size == 1) {
            // Una sola llave guardada: tiene que coincidir entera (otra llave puede diferir en un byte).
            val (id, m) = st[0]
            return if (exact(m, fp, n)) id to 1.0 else null
        }
        // 1.0.95: con dos o más llaves, la más parecida. Con una muestra por conductor, los bytes que
        // «distinguen» las llaves incluyen también los que cambian de un arranque a otro (contadores,
        // ajustes), así que exigirlos todos dejaba la llave de siempre como desconocida (prueba en el
        // coche: asociada como Capi y al volver a subir, «llave desconocida»). Ahora gana la que
        // menos difiere, con ventaja clara sobre la siguiente y coincidiendo en alguno de esos bytes. Los que faltan en este arranque (trama aún sin llegar) no cuentan.
        val dist = distinguishingKeys(st, n).filter { it in fp }
        val scored = st.map { (id, m) -> Triple(id, mismatches(m, fp, n), m.keys.count { it in fp && it !in n }) }
            .filter { it.third >= 3 }.sortedBy { it.second }
        val best = scored.firstOrNull() ?: return null
        val second = scored.getOrNull(1)
        if (second != null && second.second <= best.second) return null // empate: la caja no las distingue
        val m = st.first { it.first == best.first }.second
        // Al menos un byte que distingue las llaves tiene que ser el suyo (el de la propia llave).
        if (dist.isNotEmpty() && dist.none { fp[it] == m[it] }) return null
        if (best.second > maxOf(MAX_DRIFT, best.third / 4)) return null
        return best.first to (1.0 - best.second.toDouble() / best.third)
    }

    /** Cambios tolerados fuera de los bytes de la llave (además de los que ya se saben ruido). */
    private const val MAX_DRIFT = 3

    /** Bytes (no ruido, presentes en todas) en los que difieren las huellas estables guardadas. */
    private fun distinguishingKeys(st: List<Pair<String, Map<String, Int>>>, n: Set<String>): List<String> {
        if (st.size < 2) return emptyList()
        val common = st.map { it.second.keys }.reduce { a, b -> a intersect b }.filter { it !in n }
        return common.filter { k -> st.map { it.second[k] }.toSet().size > 1 }
    }

    /** Para Diagnóstico: las tramas de la llave de este arranque. */
    fun describe(): String = TYPES.mapNotNull { t -> CanBoxData.last(t) }.joinToString("  ").ifBlank { "sin tramas de la caja todavía" }
}
