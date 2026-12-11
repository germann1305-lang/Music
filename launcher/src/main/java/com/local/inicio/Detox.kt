package com.local.inicio

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Horario de bloqueo: de [startMin] a [endMin] (minutos del día) en los días de [days] (bit 0 = lunes). */
data class Schedule(val startMin: Int = 22 * 60, val endMin: Int = 7 * 60, val days: Int = 0b1111111) {
    fun hasDay(d: DayOfWeek) = days and (1 shl (d.value - 1)) != 0

    /** Si el horario está activo en [t], devuelve cuándo termina; si no, null. */
    fun activeUntil(t: LocalDateTime): LocalDateTime? {
        val m = t.hour * 60 + t.minute
        val today = t.toLocalDate()
        if (startMin == endMin) return null
        if (startMin < endMin) {
            if (hasDay(t.dayOfWeek) && m in startMin until endMin) return today.atStartOfDay().plusMinutes(endMin.toLong())
        } else {
            // Cruza la medianoche, por ejemplo de 22:00 a 07:00.
            if (hasDay(t.dayOfWeek) && m >= startMin) return today.plusDays(1).atStartOfDay().plusMinutes(endMin.toLong())
            if (hasDay(t.dayOfWeek.minus(1)) && m < endMin) return today.atStartOfDay().plusMinutes(endMin.toLong())
        }
        return null
    }

    fun toJson() = JSONObject().put("s", startMin).put("e", endMin).put("d", days)

    companion object {
        fun fromJson(o: JSONObject) = Schedule(o.optInt("s", 22 * 60), o.optInt("e", 7 * 60), o.optInt("d", 0b1111111))
    }
}

/** Reglas de bienestar de una app. */
data class AppRule(
    val blockedUntil: Long = 0L,
    val dailyLimitMin: Int = 0,
    val schedule: Schedule? = null,
    val mindful: Boolean = false,
    val mono: Boolean = false,
    val filterNotifs: Boolean = false,
    val strict: Boolean = false,
    /** Pausa de 15 segundos antes de abrirla desde Inicio. */
    val pause: Boolean = false,
    /** null = automático (según la categoría de la app). */
    val productive: Boolean? = null,
) {
    val isEmpty get() = this == AppRule()

    fun toJson(): JSONObject = JSONObject()
        .put("bu", blockedUntil).put("lim", dailyLimitMin)
        .put("mind", mindful).put("mono", mono).put("nf", filterNotifs).put("st", strict).put("pa", pause)
        .also { o -> schedule?.let { o.put("sch", it.toJson()) } }
        .also { o -> productive?.let { o.put("prod", it) } }

    companion object {
        fun fromJson(o: JSONObject) = AppRule(
            blockedUntil = o.optLong("bu"),
            dailyLimitMin = o.optInt("lim"),
            schedule = o.optJSONObject("sch")?.let(Schedule::fromJson),
            mindful = o.optBoolean("mind"),
            mono = o.optBoolean("mono"),
            filterNotifs = o.optBoolean("nf"),
            strict = o.optBoolean("st"),
            pause = o.optBoolean("pa"),
            productive = if (o.has("prod")) o.getBoolean("prod") else null,
        )
    }
}

/** Notificación que se ocultó y se guarda para verla después. */
data class FilteredNotif(val pkg: String, val title: String, val text: String, val time: Long)

/**
 * Estado de "bienestar digital" compartido entre la pantalla de inicio, el servicio
 * de bloqueo (accesibilidad) y el filtro de notificaciones. Todo se guarda en el teléfono.
 */
object Detox {
    private lateinit var sp: SharedPreferences
    private lateinit var notifFile: File

    private val _rules = MutableStateFlow<Map<String, AppRule>>(emptyMap())
    val rules: StateFlow<Map<String, AppRule>> = _rules.asStateFlow()

    /** Sesiones con tiempo elegido: paquete -> hora en que se acaba. */
    private val _sessions = MutableStateFlow<Map<String, Long>>(emptyMap())
    val sessions: StateFlow<Map<String, Long>> = _sessions.asStateFlow()

    /** Uso de hoy en milisegundos por paquete. */
    private val _usage = MutableStateFlow<Map<String, Long>>(emptyMap())
    val usage: StateFlow<Map<String, Long>> = _usage.asStateFlow()
    private var usageDay = ""

    private val _filtered = MutableStateFlow<List<FilteredNotif>>(emptyList())
    val filtered: StateFlow<List<FilteredNotif>> = _filtered.asStateFlow()

    private val _blockShorts = MutableStateFlow(false)
    val blockShorts: StateFlow<Boolean> = _blockShorts.asStateFlow()

    private val _grayAll = MutableStateFlow(false)
    val grayAll: StateFlow<Boolean> = _grayAll.asStateFlow()

    private val _sites = MutableStateFlow<List<String>>(emptyList())
    val sites: StateFlow<List<String>> = _sites.asStateFlow()

    @Volatile private var ready = false

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        sp = context.applicationContext.getSharedPreferences("detox", Context.MODE_PRIVATE)
        notifFile = File(context.applicationContext.filesDir, "notificaciones.json")
        _rules.value = runCatching {
            val o = JSONObject(sp.getString("reglas", "{}")!!)
            o.keys().asSequence().associateWith { AppRule.fromJson(o.getJSONObject(it)) }
        }.getOrDefault(emptyMap())
        _sessions.value = runCatching {
            val o = JSONObject(sp.getString("sesiones", "{}")!!)
            o.keys().asSequence().associateWith { o.getLong(it) }
        }.getOrDefault(emptyMap()).filterValues { it > System.currentTimeMillis() }
        usageDay = sp.getString("uso_dia", "")!!
        _usage.value = if (usageDay == today()) runCatching {
            val o = JSONObject(sp.getString("uso", "{}")!!)
            o.keys().asSequence().associateWith { o.getLong(it) }
        }.getOrDefault(emptyMap()) else emptyMap()
        _filtered.value = runCatching {
            val a = JSONArray(notifFile.readText())
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                FilteredNotif(o.getString("p"), o.optString("t"), o.optString("x"), o.getLong("w"))
            }
        }.getOrDefault(emptyList())
        _blockShorts.value = sp.getBoolean("shorts", false)
        _grayAll.value = sp.getBoolean("gris_todo", false)
        _sites.value = sp.getString("sitios", "")!!.split('\n').filter { it.isNotBlank() }
        ready = true
    }

    private fun today() = LocalDate.now().toString()

    // ---------- Reglas ----------

    fun rule(pkg: String): AppRule = _rules.value[pkg] ?: AppRule()

    @Synchronized
    fun setRule(pkg: String, rule: AppRule) {
        val m = _rules.value.toMutableMap()
        if (rule.isEmpty) m.remove(pkg) else m[pkg] = rule
        _rules.value = m
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k, v.toJson()) }
        sp.edit().putString("reglas", o.toString()).apply()
    }

    fun update(pkg: String, f: (AppRule) -> AppRule) = setRule(pkg, f(rule(pkg)))

    /** Motivo por el que la app está bloqueada ahora, o null si se puede usar. */
    fun blockReason(pkg: String, now: Long = System.currentTimeMillis()): String? {
        val r = _rules.value[pkg] ?: return null
        if (r.blockedUntil > now) return "Bloqueada hasta las ${hhmm(r.blockedUntil)}"
        val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())
        r.schedule?.activeUntil(t)?.let { return "Bloqueada por horario hasta las ${it.format(HHMM)}" }
        if (r.dailyLimitMin > 0 && usedToday(pkg) >= r.dailyLimitMin * 60_000L)
            return "Ya usaste tus ${formatMinutes(r.dailyLimitMin)} de hoy"
        return null
    }

    /** En modo estricto no se puede cambiar nada mientras la app esté bloqueada. */
    fun isLocked(pkg: String) = rule(pkg).strict && blockReason(pkg) != null

    // ---------- Sesiones con tiempo ----------

    private val sessionStarts = HashMap<String, Long>()

    @Synchronized
    fun startSession(pkg: String, minutes: Int) {
        val now = System.currentTimeMillis()
        sessionStarts[pkg] = now
        setSessions(_sessions.value + (pkg to now + minutes * 60_000L))
    }

    /** Cuándo empezó la sesión (para la barra de progreso). */
    fun sessionStart(pkg: String): Long =
        sessionStarts[pkg] ?: ((_sessions.value[pkg] ?: System.currentTimeMillis()) - 10 * 60_000L)

    @Synchronized
    fun endSession(pkg: String) = setSessions(_sessions.value - pkg)

    private fun setSessions(m: Map<String, Long>) {
        _sessions.value = m
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k, v) }
        sp.edit().putString("sesiones", o.toString()).apply()
    }

    // ---------- Uso de hoy ----------

    fun usedToday(pkg: String): Long = if (usageDay == today()) _usage.value[pkg] ?: 0L else 0L

    @Synchronized
    fun addUsage(pkg: String, ms: Long) {
        if (ms <= 0 || ms > 6 * 3_600_000L) return
        val d = today()
        val base = if (usageDay == d) _usage.value else emptyMap()
        usageDay = d
        val m = base + (pkg to (base[pkg] ?: 0L) + ms)
        _usage.value = m
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k, v) }
        sp.edit().putString("uso", o.toString()).putString("uso_dia", d).apply()
    }

    // ---------- Notificaciones filtradas ----------

    @Synchronized
    fun addFiltered(n: FilteredNotif) {
        val list = (listOf(n) + _filtered.value).take(200)
        _filtered.value = list
        saveFiltered(list)
    }

    @Synchronized
    fun clearFiltered(pkg: String? = null) {
        val list = if (pkg == null) emptyList() else _filtered.value.filter { it.pkg != pkg }
        _filtered.value = list
        saveFiltered(list)
    }

    private fun saveFiltered(list: List<FilteredNotif>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("p", it.pkg).put("t", it.title).put("x", it.text).put("w", it.time)) }
        runCatching { notifFile.writeText(a.toString()) }
    }

    // ---------- Ajustes generales ----------

    fun setBlockShorts(v: Boolean) { _blockShorts.value = v; sp.edit().putBoolean("shorts", v).apply() }
    fun setGrayAll(v: Boolean) { _grayAll.value = v; sp.edit().putBoolean("gris_todo", v).apply() }

    fun addSite(raw: String) {
        val s = raw.trim().lowercase().removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore('/')
        if (s.isBlank() || s in _sites.value) return
        setSites(_sites.value + s)
    }

    fun removeSite(s: String) = setSites(_sites.value - s)

    private fun setSites(l: List<String>) {
        _sites.value = l
        sp.edit().putString("sitios", l.joinToString("\n")).apply()
    }
}

private val HHMM = DateTimeFormatter.ofPattern("H:mm")

fun hhmm(ms: Long): String = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault()).format(HHMM)

fun formatMinutes(min: Int): String = when {
    min < 60 -> "$min min"
    min % 60 == 0 -> "${min / 60} h"
    else -> "${min / 60} h ${min % 60} min"
}

fun formatDuration(ms: Long): String {
    val min = (ms / 60_000L).toInt()
    return if (min < 1) "menos de 1 min" else formatMinutes(min)
}
