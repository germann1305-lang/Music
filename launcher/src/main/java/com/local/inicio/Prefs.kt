package com.local.inicio

import android.content.Context

/** Ajustes guardados: apps fijadas en inicio, apps ocultas, nombres y tema. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("inicio", Context.MODE_PRIVATE)

    var favorites: List<String>
        get() = sp.getString("favoritas", "")!!.split('\n').filter { it.isNotBlank() }
        set(v) = sp.edit().putString("favoritas", v.joinToString("\n")).apply()

    var hidden: Set<String>
        get() = sp.getStringSet("ocultas", emptySet())!!.toSet()
        set(v) = sp.edit().putStringSet("ocultas", v).apply()

    /** Nombres propios que el usuario le pone a una app. */
    var renames: Map<String, String>
        get() = sp.getString("nombres", "")!!.split('\n').mapNotNull {
            val i = it.indexOf('\t'); if (i <= 0) null else it.substring(0, i) to it.substring(i + 1)
        }.toMap()
        set(v) = sp.edit().putString("nombres", v.entries.joinToString("\n") { "${it.key}\t${it.value}" }).apply()

    var fullBlack: Boolean
        get() = sp.getBoolean("full_black", false)
        set(v) = sp.edit().putBoolean("full_black", v).apply()

    var showMusic: Boolean
        get() = sp.getBoolean("musica", true)
        set(v) = sp.edit().putBoolean("musica", v).apply()

    var autoKeyboard: Boolean
        get() = sp.getBoolean("teclado", true)
        set(v) = sp.edit().putBoolean("teclado", v).apply()

    var showSeconds: Boolean
        get() = sp.getBoolean("segundos", false)
        set(v) = sp.edit().putBoolean("segundos", v).apply()
}
