package com.local.reproductor

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class ThemeMode(val label: String, val desc: String) {
    COVER("Color de portada", "Oscuro; los colores cambian con cada álbum"),
    BLACK("Full Black", "Solo negro, blanco y grises"),
    LIGHT("Claro", "Fondo claro con acentos de la portada"),
}

/** Álbum creado por el usuario. */
data class UserAlbum(val id: String, val name: String, val songIds: List<Long>)

data class SavedQueue(val ids: List<Long>, val index: Int, val positionMs: Long)

/** Guarda preferencias, álbumes propios, portadas personalizadas y la última cola. */
class LibraryStore(context: Context) {
    private val ctx = context.applicationContext
    private val prefs = ctx.getSharedPreferences("biblioteca", Context.MODE_PRIVATE)
    private val coversDir = File(ctx.filesDir, "portadas").apply { mkdirs() }

    var theme: ThemeMode
        get() = runCatching { ThemeMode.valueOf(prefs.getString("tema", null)!!) }.getOrDefault(ThemeMode.COVER)
        set(value) = prefs.edit().putString("tema", value.name).apply()

    /** En Full Black, mostrar también las portadas en grises. */
    var grayCovers: Boolean
        get() = prefs.getBoolean("portadas_grises", false)
        set(value) = prefs.edit().putBoolean("portadas_grises", value).apply()

    /** Color predominante elegido para el modo Color (0 = automático, sale de la portada). */
    var accentColor: Int
        get() = prefs.getInt("color_acento", 0)
        set(value) = prefs.edit().putInt("color_acento", value).apply()

    /** Historial (más reciente primero) y conteo de reproducciones. */
    fun history(): List<Long> =
        prefs.getString("historial", "")!!.split(",").mapNotNull { it.toLongOrNull() }

    fun playCounts(): Map<Long, Int> = runCatching {
        val o = JSONObject(prefs.getString("conteo", "{}")!!)
        o.keys().asSequence().associate { it.toLong() to o.getInt(it) }
    }.getOrDefault(emptyMap())

    fun recordPlay(songId: Long) {
        val h = (listOf(songId) + history().filter { it != songId }).take(60)
        val counts = playCounts().toMutableMap()
        counts[songId] = (counts[songId] ?: 0) + 1
        val o = JSONObject()
        counts.forEach { (k, v) -> o.put(k.toString(), v) }
        prefs.edit().putString("historial", h.joinToString(",")).putString("conteo", o.toString()).apply()
        runCatching { File(ctx.filesDir, "reproducciones.csv").appendText("${System.currentTimeMillis()},$songId\n") }
    }

    /** Registro de cada reproducción: (momento en ms, id de la canción). */
    fun playLog(): List<Pair<Long, Long>> = runCatching {
        File(ctx.filesDir, "reproducciones.csv").readLines().mapNotNull { line ->
            val p = line.split(',')
            val t = p.getOrNull(0)?.toLongOrNull()
            val id = p.getOrNull(1)?.toLongOrNull()
            if (t != null && id != null) t to id else null
        }
    }.getOrDefault(emptyList())

    /** Mostrar el reproductor a pantalla completa sobre la pantalla de bloqueo. */
    var lockScreenPlayer: Boolean
        get() = prefs.getBoolean("bloqueo", true)
        set(value) = prefs.edit().putBoolean("bloqueo", value).apply()

    fun albums(): List<UserAlbum> = runCatching {
        val arr = JSONArray(prefs.getString("albumes", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val ids = o.getJSONArray("canciones")
            UserAlbum(o.getString("id"), o.getString("nombre"), (0 until ids.length()).map { ids.getLong(it) })
        }
    }.getOrDefault(emptyList())

    fun saveAlbums(list: List<UserAlbum>) {
        val arr = JSONArray()
        list.forEach { a ->
            val ids = JSONArray()
            a.songIds.forEach { ids.put(it) }
            arr.put(JSONObject().put("id", a.id).put("nombre", a.name).put("canciones", ids))
        }
        prefs.edit().putString("albumes", arr.toString()).apply()
    }

    /** Portadas personalizadas: clave -> archivo (imagen o GIF). */
    fun covers(): Map<String, File> =
        coversDir.listFiles().orEmpty()
            .filter { it.name.contains("__") }
            .associateBy { it.name.substringBefore("__") }

    fun setCover(key: String, source: Uri) {
        val target = File(coversDir, "${key}__${System.currentTimeMillis()}")
        val ok = ctx.contentResolver.openInputStream(source)?.use { input ->
            target.outputStream().use { input.copyTo(it) }
            true
        } ?: false
        if (ok) {
            coversDir.listFiles().orEmpty()
                .filter { it.name.startsWith("${key}__") && it != target }
                .forEach { it.delete() }
        }
    }

    fun removeCover(key: String) {
        coversDir.listFiles().orEmpty().filter { it.name.startsWith("${key}__") }.forEach { it.delete() }
    }

    fun saveQueue(ids: List<Long>, index: Int, positionMs: Long) {
        prefs.edit()
            .putString("cola", ids.joinToString(","))
            .putInt("cola_indice", index)
            .putLong("cola_posicion", positionMs)
            .apply()
    }

    fun loadQueue(): SavedQueue? {
        val ids = prefs.getString("cola", null)?.split(",")?.mapNotNull { it.toLongOrNull() }.orEmpty()
        if (ids.isEmpty()) return null
        return SavedQueue(ids, prefs.getInt("cola_indice", 0), prefs.getLong("cola_posicion", 0))
    }

    /** Reconstruye la última cola con las canciones que sigan en el teléfono. */
    fun restoreQueueItems(): Triple<List<androidx.media3.common.MediaItem>, Int, Long>? {
        val q = loadQueue() ?: return null
        val songs = runCatching { MusicRepository.load(ctx) }.getOrDefault(emptyList()).associateBy { it.id }
        val covers = covers()
        val items = q.ids.mapNotNull { songs[it]?.toMediaItem(covers) }
        if (items.isEmpty()) return null
        return Triple(items, q.index.coerceIn(0, items.lastIndex), q.positionMs)
    }

    companion object {
        fun albumKey(albumId: Long) = "a$albumId"
        fun userKey(id: String) = "u$id"
        fun songKey(songId: Long) = "s$songId"
    }
}
