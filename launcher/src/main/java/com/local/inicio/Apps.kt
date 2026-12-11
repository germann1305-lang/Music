package com.local.inicio

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import java.text.Normalizer

/** Una app que se puede abrir desde la lista. */
data class AppEntry(
    val key: String,
    val label: String,
    val originalLabel: String,
    val component: ComponentName,
    val user: UserHandle,
    val isWork: Boolean,
    val installedAt: Long = 0L,
) {
    val search: String = fold(label)
}

/** Quita acentos y mayúsculas para buscar "camara" y encontrar "Cámara". */
fun fold(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

object AppRepository {
    fun load(context: Context, renames: Map<String, String>): List<AppEntry> {
        val la = context.getSystemService(LauncherApps::class.java)
        val um = context.getSystemService(UserManager::class.java)
        val me = Process.myUserHandle()
        val own = context.packageName
        return la.profiles.flatMap { user ->
            val serial = um.getSerialNumberForUser(user)
            runCatching { la.getActivityList(null, user) }.getOrDefault(emptyList()).mapNotNull { info ->
                val cn = info.componentName
                if (cn.packageName == own) return@mapNotNull null
                val key = cn.flattenToString() + "#" + serial
                val original = info.label?.toString()?.trim().orEmpty().ifEmpty { cn.packageName }
                AppEntry(
                    key = key,
                    label = renames[key] ?: original,
                    originalLabel = original,
                    component = cn,
                    user = user,
                    isWork = user != me,
                    installedAt = runCatching { info.firstInstallTime }.getOrDefault(0L),
                )
            }
        }.sortedWith(compareBy({ it.search }, { it.isWork }))
    }
}
