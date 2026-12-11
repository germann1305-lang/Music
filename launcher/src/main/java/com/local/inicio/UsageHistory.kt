package com.local.inicio

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Historial de uso por día, leído del registro de Android (permiso "Acceso al uso").
 * days[0] es hoy, days[1] ayer, etc. Cada día: paquete -> milisegundos.
 */
class UsageData(val days: List<Map<String, Long>>, val fromSystem: Boolean) {
    fun range(n: Int): Map<String, Long> {
        val out = HashMap<String, Long>()
        days.take(n).forEach { d -> d.forEach { (k, v) -> out[k] = (out[k] ?: 0L) + v } }
        return out
    }
}

object UsageHistory {
    fun hasAccess(ctx: Context): Boolean = runCatching {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** Paquetes que no cuentan: Inicio, otras pantallas de inicio y la interfaz del sistema. */
    private fun excluded(ctx: Context): Set<String> {
        val homes = runCatching {
            ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                .map { it.activityInfo.packageName }
        }.getOrDefault(emptyList())
        return homes.toSet() + ctx.packageName + "com.android.systemui" + "android"
    }

    fun load(ctx: Context, nDays: Int = 30): UsageData {
        val skip = excluded(ctx)
        if (!hasAccess(ctx)) {
            return UsageData(listOf(Detox.usage.value.filterKeys { it !in skip }), fromSystem = false)
        }
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val first = today.minusDays((nDays - 1).toLong())
        val startMs = first.atStartOfDay(zone).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        val days = List(nDays) { HashMap<String, Long>() }

        fun add(pkg: String, from: Long, to: Long) {
            if (pkg in skip || to <= from) return
            var a = maxOf(from, startMs)
            while (a < to) {
                val date = java.time.Instant.ofEpochMilli(a).atZone(zone).toLocalDate()
                val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val b = minOf(to, dayEnd)
                val idx = ChronoUnit.DAYS.between(date, today).toInt()
                if (idx in 0 until nDays) days[idx][pkg] = (days[idx][pkg] ?: 0L) + (b - a)
                a = b
            }
        }

        val usm = ctx.getSystemService(UsageStatsManager::class.java)
        val events = runCatching { usm.queryEvents(startMs - 3_600_000L, now) }.getOrNull()
            ?: return UsageData(listOf(emptyMap()), fromSystem = true)
        val e = UsageEvents.Event()
        var cur: String? = null
        var since = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val t = e.timeStamp
            when (e.eventType) {
                1 /* ACTIVITY_RESUMED */ -> {
                    if (e.packageName != cur) {
                        cur?.let { add(it, since, t) }
                        cur = e.packageName; since = t
                    }
                }
                2 /* ACTIVITY_PAUSED */ -> if (e.packageName == cur) {
                    add(e.packageName, since, t); cur = null
                }
                16 /* SCREEN_NON_INTERACTIVE */, 26 /* DEVICE_SHUTDOWN */ -> {
                    cur?.let { add(it, since, t) }; cur = null
                }
            }
        }
        cur?.let { add(it, since, now) }
        return UsageData(days, fromSystem = true)
    }

    /** Si la app cuenta como productiva (lo que elijas tú manda; si no, su categoría). */
    fun isProductive(ctx: Context, pkg: String): Boolean {
        Detox.rule(pkg).productive?.let { return it }
        return runCatching {
            val info = ctx.packageManager.getApplicationInfo(pkg, 0)
            Build.VERSION.SDK_INT >= 26 && info.category == ApplicationInfo.CATEGORY_PRODUCTIVITY
        }.getOrDefault(false)
    }
}
