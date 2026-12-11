package com.local.inicio

import android.content.ComponentName
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lo que muestra la tarjeta de música en la pantalla de inicio. */
data class NowPlaying(
    val hasQueue: Boolean,
    val title: String,
    val artist: String,
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val art: ImageBitmap?,
    val bars: FloatArray?,
)

/**
 * Conexión con el Reproductor (com.local.reproductor) mediante su MediaSession.
 * Solo está conectada mientras Inicio está en pantalla.
 */
class MusicLink(context: Context) {
    companion object {
        const val PLAYER_PKG = "com.local.reproductor"
        private val ESTADO = SessionCommand("com.local.reproductor.ESTADO", Bundle.EMPTY)
        private const val CAMBIO = "com.local.reproductor.CAMBIO"
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val _state = MutableStateFlow<NowPlaying?>(null)
    val state: StateFlow<NowPlaying?> = _state.asStateFlow()

    private val _accent = MutableStateFlow(Accent.Default)
    val accent: StateFlow<Accent> = _accent.asStateFlow()

    private var art: ImageBitmap? = null
    private var bars: FloatArray? = null

    val installed: Boolean
        get() = runCatching { app.packageManager.getPackageInfo(PLAYER_PKG, 0) }.isSuccess

    private val ticker = object : Runnable {
        override fun run() {
            publish()
            if (controller?.isPlaying == true) main.postDelayed(this, 500)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_MEDIA_METADATA_CHANGED)) fetchExtras()
            publish()
            main.removeCallbacks(ticker)
            if (player.isPlaying) main.post(ticker)
        }
    }

    private val controllerListener = object : MediaController.Listener {
        override fun onCustomCommand(
            controller: MediaController,
            command: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (command.customAction == CAMBIO) fetchExtras()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onDisconnected(controller: MediaController) {
            this@MusicLink.controller = null
            _state.value = null
        }
    }

    fun connect() {
        if (future != null || !installed) return
        val token = SessionToken(app, ComponentName(PLAYER_PKG, "$PLAYER_PKG.PlaybackService"))
        val f = MediaController.Builder(app, token).setListener(controllerListener).buildAsync()
        future = f
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: run { future = null; return@addListener }
            if (future !== f) { c.release(); return@addListener }
            controller = c
            c.addListener(playerListener)
            fetchExtras()
            publish()
            if (c.isPlaying) main.post(ticker)
        }, ContextCompat.getMainExecutor(app))
    }

    fun disconnect() {
        main.removeCallbacks(ticker)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
    }

    private fun fetchExtras() {
        val c = controller ?: return
        if (!c.isSessionCommandAvailable(ESTADO)) return
        val f = c.sendCustomCommand(ESTADO, Bundle.EMPTY)
        f.addListener({
            val b = runCatching { f.get() }.getOrNull()?.extras ?: return@addListener
            art = b.getByteArray("art")?.let { bytes ->
                runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
            }
            bars = b.getFloatArray("bars")
            if (b.containsKey("c1")) _accent.value = Accent(b.getInt("c1"), b.getInt("c2"))
            publish()
        }, ContextCompat.getMainExecutor(app))
    }

    private fun publish() {
        val c = controller ?: run { _state.value = null; return }
        val md = c.mediaMetadata
        val hasQueue = c.mediaItemCount > 0
        if (!hasQueue) {
            art = null; bars = null
            _accent.value = Accent.Default
        }
        _state.value = NowPlaying(
            hasQueue = hasQueue,
            title = md.title?.toString().orEmpty(),
            artist = md.artist?.toString().orEmpty(),
            isPlaying = c.isPlaying,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = c.duration.takeIf { it > 0 } ?: 0L,
            art = art,
            bars = bars,
        )
    }

    fun playPause() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            // Con la cola vacía el Reproductor reanuda la última cola guardada.
            if (c.playbackState == Player.STATE_IDLE && c.mediaItemCount > 0) c.prepare()
            c.play()
            if (c.mediaItemCount == 0) main.postDelayed({
                if ((controller?.mediaItemCount ?: 0) == 0) openPlayer()
            }, 1500)
        }
    }

    fun openPlayer() {
        app.packageManager.getLaunchIntentForPackage(PLAYER_PKG)?.let {
            runCatching { app.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }
    fun seekTo(fraction: Float) {
        val c = controller ?: return
        if (c.duration > 0) c.seekTo((c.duration * fraction).toLong())
    }
}
