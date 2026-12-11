package com.local.inicio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Carpeta de apps. Sus apps se guardan por clave (componente + usuario). */
data class Folder(val id: String, val name: String, val keys: List<String>) {
    val key get() = "carpeta:$id"
}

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

    /** Color de acento elegido (0 = el de la portada que suena en el Reproductor). */
    var fixedAccent: Int
        get() = sp.getInt("acento", 0)
        set(v) = sp.edit().putInt("acento", v).apply()

    /** 0 Space Grotesk, 1 Sans, 2 Serif, 3 Monoespaciada. */
    var font: Int
        get() = sp.getInt("fuente", 0)
        set(v) = sp.edit().putInt("fuente", v).apply()

    var textScale: Float
        get() = sp.getFloat("escala", 1f)
        set(v) = sp.edit().putFloat("escala", v).apply()

    var folders: List<Folder>
        get() = runCatching {
            val a = JSONArray(sp.getString("carpetas", "[]"))
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                val k = o.getJSONArray("k")
                Folder(o.getString("id"), o.getString("n"), (0 until k.length()).map { k.getString(it) })
            }
        }.getOrDefault(emptyList())
        set(v) {
            val a = JSONArray()
            v.forEach { f -> a.put(JSONObject().put("id", f.id).put("n", f.name).put("k", JSONArray(f.keys))) }
            sp.edit().putString("carpetas", a.toString()).apply()
        }

    /** Ya vio la bienvenida. */
    var onboarded: Boolean
        get() = sp.getBoolean("bienvenida", false)
        set(v) = sp.edit().putBoolean("bienvenida", v).apply()

    /** Paso del tutorial en la pantalla de inicio (-1 = terminado). */
    var tutorial: Int
        get() = sp.getInt("tutorial", 0)
        set(v) = sp.edit().putInt("tutorial", v).apply()

    /** Pausa de 15 segundos antes de abrir cualquier app. */
    var pauseAll: Boolean
        get() = sp.getBoolean("pausa_todas", false)
        set(v) = sp.edit().putBoolean("pausa_todas", v).apply()
}
