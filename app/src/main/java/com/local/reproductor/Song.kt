package com.local.reproductor

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.io.File

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val track: Int,
    val uri: Uri,
    val folderPath: String,
    val dateAdded: Long = 0,
) {
    val artUri: Uri
        get() = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)

    val folderName: String
        get() = folderPath.substringAfterLast('/').ifBlank { folderPath }

    /** Portada a mostrar: la personalizada del álbum (imagen o GIF) o la del archivo. */
    fun artModel(covers: Map<String, File>): Any =
        covers[LibraryStore.songKey(id)] ?: covers[LibraryStore.albumKey(albumId)] ?: artUri

    /** true si esta canción tiene su propia portada (imagen o GIF). */
    fun hasOwnCover(covers: Map<String, File>) = covers.containsKey(LibraryStore.songKey(id))

    fun toMediaItem(covers: Map<String, File> = emptyMap(), artOverride: Uri? = null): MediaItem = MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(artOverride ?: (covers[LibraryStore.songKey(id)] ?: covers[LibraryStore.albumKey(albumId)])?.let { Uri.fromFile(it) } ?: artUri)
                .build()
        )
        .build()
}

object MusicRepository {
    private const val UNKNOWN = "<unknown>"

    @Suppress("DEPRECATION")
    fun load(context: Context): List<Song> {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DATE_ADDED,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val songs = mutableListOf<Song>()
        context.contentResolver.query(
            collection, projection, selection, null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val trackCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val dataCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val path = c.getString(dataCol) ?: ""
                val artist = c.getString(artistCol)?.takeUnless { it == UNKNOWN } ?: "Artista desconocido"
                songs += Song(
                    id = id,
                    title = c.getString(titleCol) ?: File(path).nameWithoutExtension,
                    artist = artist,
                    album = c.getString(albumCol)?.takeUnless { it == UNKNOWN } ?: "Álbum desconocido",
                    albumId = c.getLong(albumIdCol),
                    durationMs = c.getLong(durCol),
                    track = c.getInt(trackCol) % 1000,
                    uri = ContentUris.withAppendedId(collection, id),
                    folderPath = File(path).parent ?: "",
                    dateAdded = c.getLong(addedCol),
                )
            }
        }
        return songs
    }
}
