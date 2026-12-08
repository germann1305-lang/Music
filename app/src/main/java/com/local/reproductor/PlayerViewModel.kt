package com.local.reproductor

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class PlayerUiState(
    val currentId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artUri: Uri? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
)

class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs = _songs.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded = _loaded.asStateFlow()

    private val _state = MutableStateFlow(PlayerUiState())
    val state = _state.asStateFlow()

    private val store = LibraryStore(app)

    private val _theme = MutableStateFlow(store.theme)
    val theme = _theme.asStateFlow()

    private val _userAlbums = MutableStateFlow(store.albums())
    val userAlbums = _userAlbums.asStateFlow()

    private val _covers = MutableStateFlow(store.covers())
    val covers = _covers.asStateFlow()

    val spectrum = Spectrum.levels
    val waveform = NowState.waveform
    val accent = NowState.accent

    private val _lockScreen = MutableStateFlow(store.lockScreenPlayer)
    val lockScreen = _lockScreen.asStateFlow()

    fun setLockScreen(on: Boolean) {
        store.lockScreenPlayer = on
        _lockScreen.value = on
    }

    private val _grayCovers = MutableStateFlow(store.grayCovers)
    val grayCovers = _grayCovers.asStateFlow()
    fun setGrayCovers(on: Boolean) {
        store.grayCovers = on
        _grayCovers.value = on
    }

    val historyTick = NowState.historyTick
    fun history() = store.history()
    fun playCounts() = store.playCounts()
    fun playLog() = store.playLog()

    /** De dónde viene la cola actual (álbum, artista, carpeta…). */
    private val _source = MutableStateFlow("Tu música")
    val source = _source.asStateFlow()

    private var controller: MediaController? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    private val controllerFuture = MediaController.Builder(
        app, SessionToken(app, ComponentName(app, PlaybackService::class.java))
    ).buildAsync()

    init {
        controllerFuture.addListener({
            controller = controllerFuture.get().also { it.addListener(listener) }
            refresh()
        }, ContextCompat.getMainExecutor(app))

        viewModelScope.launch {
            while (isActive) {
                if (controller?.isPlaying == true) refresh()
                delay(500)
            }
        }
    }

    fun loadSongs() {
        viewModelScope.launch {
            _songs.value = withContext(Dispatchers.IO) { MusicRepository.load(getApplication()) }
            _loaded.value = true
        }
    }

    private fun refresh() {
        val c = controller ?: return
        val md = c.mediaMetadata
        _state.value = PlayerUiState(
            currentId = c.currentMediaItem?.mediaId,
            title = md.title?.toString() ?: "",
            artist = md.artist?.toString() ?: "",
            album = md.albumTitle?.toString() ?: "",
            artUri = md.artworkUri,
            isPlaying = c.isPlaying,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = c.duration.coerceAtLeast(0),
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            speed = c.playbackParameters.speed,
        )
    }

    fun playList(list: List<Song>, index: Int, shuffle: Boolean = false, artOverride: File? = null, source: String? = null) {
        val c = controller ?: return
        if (list.isEmpty()) return
        if (source != null) _source.value = source
        c.shuffleModeEnabled = shuffle
        val override = artOverride?.let { Uri.fromFile(it) }
        c.setMediaItems(list.map { it.toMediaItem(_covers.value, override) }, index.coerceIn(0, list.lastIndex), 0L)
        c.prepare()
        c.play()
    }

    fun shuffleAll(list: List<Song>, artOverride: File? = null, source: String? = null) {
        if (list.isEmpty()) return
        playList(list, list.indices.random(), shuffle = true, artOverride = artOverride, source = source)
    }

    // ---- Tema ----
    fun setTheme(mode: ThemeMode) {
        store.theme = mode
        _theme.value = mode
    }

    // ---- Álbumes propios ----
    private fun saveAlbums(list: List<UserAlbum>) {
        store.saveAlbums(list)
        _userAlbums.value = list
    }

    fun createAlbum(name: String, songIds: List<Long> = emptyList()): String {
        val id = UUID.randomUUID().toString().take(8)
        saveAlbums(_userAlbums.value + UserAlbum(id, name.trim().ifBlank { "Nuevo álbum" }, songIds.distinct()))
        return id
    }

    fun renameAlbum(id: String, name: String) =
        saveAlbums(_userAlbums.value.map { if (it.id == id) it.copy(name = name.trim().ifBlank { it.name }) else it })

    fun deleteAlbum(id: String) {
        saveAlbums(_userAlbums.value.filterNot { it.id == id })
        removeCover(LibraryStore.userKey(id))
    }

    fun addToAlbum(id: String, songIds: List<Long>) =
        saveAlbums(_userAlbums.value.map { if (it.id == id) it.copy(songIds = (it.songIds + songIds).distinct()) else it })

    fun removeFromAlbum(id: String, songId: Long) =
        saveAlbums(_userAlbums.value.map { if (it.id == id) it.copy(songIds = it.songIds - songId) else it })

    // ---- Color predominante (modo Color) ----
    private val _accentColor = MutableStateFlow(store.accentColor)
    val accentColor = _accentColor.asStateFlow()
    fun setAccentColor(color: Int) {
        store.accentColor = color
        _accentColor.value = color
        NowState.setFixedAccent(color)
    }

    // ---- Portadas personalizadas (imagen o GIF) ----
    fun setCover(key: String, source: Uri) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.setCover(key, source) }
            _covers.value = store.covers()
            refreshQueueArt()
        }
    }

    fun removeCover(key: String) {
        store.removeCover(key)
        _covers.value = store.covers()
        refreshQueueArt()
    }

    fun setSongCover(song: Song, source: Uri) = setCover(LibraryStore.songKey(song.id), source)
    fun removeSongCover(song: Song) = removeCover(LibraryStore.songKey(song.id))

    /** Actualiza la portada de las canciones que ya están en la cola, sin cortar la música. */
    private fun refreshQueueArt() {
        val c = controller ?: return
        val byId = _songs.value.associateBy { it.id }
        val covers = _covers.value
        for (i in 0 until c.mediaItemCount) {
            val item = c.getMediaItemAt(i)
            val song = item.mediaId.toLongOrNull()?.let { byId[it] } ?: continue
            val fresh = song.toMediaItem(covers)
            if (fresh.mediaMetadata.artworkUri != item.mediaMetadata.artworkUri) {
                runCatching { c.replaceMediaItem(i, fresh) }
            }
        }
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }
    fun seekTo(ms: Long) { controller?.seekTo(ms); refresh() }
    fun seekToFraction(f: Float) {
        val d = _state.value.durationMs
        if (d > 0) seekTo((d * f.coerceIn(0f, 1f)).toLong())
    }
    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Repetir solo la canción actual (bucle) o quitarlo. */
    fun toggleLoopOne() {
        val c = controller ?: return
        c.repeatMode = if (c.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
    }

    fun cycleSpeed() {
        val c = controller ?: return
        val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
        val i = speeds.indexOfFirst { it >= c.playbackParameters.speed - 0.01f }.coerceAtLeast(0)
        c.playbackParameters = PlaybackParameters(speeds[(i + 1) % speeds.size])
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        MediaController.releaseFuture(controllerFuture)
    }
}
