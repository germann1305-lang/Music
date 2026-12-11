package com.local.reproductor

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var store: LibraryStore
    private val handler = Handler(Looper.getMainLooper())

    // Mientras suena, actualiza la onda del widget cada segundo.
    private val ticker = object : Runnable {
        override fun run() {
            val p = session?.player ?: return
            if (p.isPlaying) {
                PlayerWidget.progress(this@PlaybackService, p)
                Headphones.tick(this@PlaybackService)
                handler.postDelayed(this, 1000)
            }
        }
    }

    // Al apagar la pantalla mientras suena, prepara el reproductor de pantalla de bloqueo.
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val p = session?.player ?: return
            if (!p.isPlaying || !store.lockScreenPlayer) return
            if (!Settings.canDrawOverlays(context)) return
            runCatching {
                startActivity(
                    Intent(context, LockScreenActivity::class.java).addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or
                            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    )
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = LibraryStore(this)

        // Pasa el audio por el analizador del espectro antes de enviarlo a la bocina.
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf<AudioProcessor>(TeeAudioProcessor(Spectrum)))
                .build()
        }

        val player = ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true) // pausa al desconectar audífonos
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        Eq.attach(this, player.audioSessionId)
        SleepTimer.player = player

        player.addListener(object : Player.Listener {
            private var lastCounted: String? = null

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) SleepTimer.onPausedAtEnd()
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                Eq.attach(this@PlaybackService, audioSessionId)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Cambiar solo la portada de la canción actual no cuenta como otra reproducción.
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && mediaItem?.mediaId == lastCounted) return
                lastCounted = mediaItem?.mediaId
                mediaItem?.mediaId?.toLongOrNull()?.let { id ->
                    store.recordPlay(id)
                    NowState.historyChanged()
                }
            }

            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_MEDIA_METADATA_CHANGED,
                        Player.EVENT_TIMELINE_CHANGED,
                    )
                ) {
                    val item = p.currentMediaItem
                    NowState.onSongChanged(
                        this@PlaybackService,
                        item?.mediaId?.toLongOrNull(),
                        item?.localConfiguration?.uri ?: item?.requestMetadata?.mediaUri,
                        p.mediaMetadata.artworkUri,
                    ) {
                        handler.post {
                            session?.player?.let { PlayerWidget.push(this@PlaybackService, it) }
                            InicioLink.notifyChanged(session)
                        }
                    }
                    PlayerWidget.push(this@PlaybackService, p)
                    saveQueue(p)
                    handler.removeCallbacks(ticker)
                    if (p.isPlaying) handler.post(ticker)
                }
            }
        })

        ContextCompat.registerReceiver(
            this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(object : MediaSession.Callback {
                // La app Inicio (launcher) puede pedir portada, colores y onda.
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): MediaSession.ConnectionResult {
                    val base = super.onConnect(session, controller)
                    return if (base.isAccepted && InicioLink.isInicio(controller)) InicioLink.connect(session, base) else base
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle
                ): ListenableFuture<SessionResult> =
                    if (customCommand.customAction == InicioLink.ESTADO.customAction) Futures.immediateFuture(InicioLink.snapshot())
                    else super.onCustomCommand(session, controller, customCommand, args)

                // Los MediaItem que llegan desde el controlador pierden su URI; la reconstruimos.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>
                ): ListenableFuture<MutableList<MediaItem>> =
                    Futures.immediateFuture(
                        mediaItems.map { item ->
                            val uri = item.requestMetadata.mediaUri
                            if (uri != null) item.buildUpon().setUri(uri).build() else item
                        }.toMutableList()
                    )

                // Reanudar desde audífonos Bluetooth, pantalla de bloqueo o widget con la última cola.
                override fun onPlaybackResumption(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                    val restored = store.restoreQueueItems()
                        ?: return Futures.immediateFailedFuture(IllegalStateException("Sin cola guardada"))
                    return Futures.immediateFuture(
                        MediaSession.MediaItemsWithStartPosition(restored.first, restored.second, restored.third)
                    )
                }
            })
            .build()
    }

    private fun saveQueue(p: Player) {
        if (p.mediaItemCount == 0) return
        val ids = (0 until p.mediaItemCount).mapNotNull { p.getMediaItemAt(it).mediaId.toLongOrNull() }
        store.saveQueue(ids, p.currentMediaItemIndex, p.currentPosition)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        runCatching { unregisterReceiver(screenOff) }
        Eq.release()
        SleepTimer.cancel()
        SleepTimer.player = null
        Headphones.flush(this)
        session?.run {
            saveQueue(player)
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
