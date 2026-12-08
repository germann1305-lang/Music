package com.local.reproductor

import android.os.Handler
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Modo dormir: detiene la música a una hora o al terminar la canción, bajando el volumen poco a poco. */
object SleepTimer {
    data class State(val endsAt: Long? = null, val endOfSong: Boolean = false, val fade: Boolean = true) {
        val active get() = endsAt != null || endOfSong
    }

    private const val FADE_MS = 45_000L
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Lo pone el servicio de reproducción (mismo proceso, hilo principal). */
    var player: ExoPlayer? = null

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val end = _state.value.endsAt ?: return
            val p = player
            val left = end - System.currentTimeMillis()
            if (left <= 0) {
                p?.pause()
                p?.volume = 1f
                _state.value = State(fade = _state.value.fade)
                return
            }
            if (p != null) p.volume = if (_state.value.fade && left < FADE_MS) (left / FADE_MS.toFloat()).coerceIn(0.03f, 1f) else 1f
            handler.postDelayed(this, 400)
        }
    }

    fun start(minutes: Int) = handler.post {
        reset()
        _state.value = State(endsAt = System.currentTimeMillis() + minutes * 60_000L, fade = _state.value.fade)
        handler.post(tick)
    }

    fun extend(minutes: Int) = handler.post {
        val end = _state.value.endsAt ?: return@post
        _state.value = _state.value.copy(endsAt = end + minutes * 60_000L)
        player?.volume = 1f
    }

    fun endOfSong() = handler.post {
        reset()
        player?.pauseAtEndOfMediaItems = true
        _state.value = State(endOfSong = true, fade = _state.value.fade)
    }

    fun cancel() = handler.post {
        reset()
        _state.value = State(fade = _state.value.fade)
    }

    fun setFade(on: Boolean) = handler.post {
        _state.value = _state.value.copy(fade = on)
        if (!on) player?.volume = 1f
    }

    /** El servicio avisa cuando la música se pausó al final de la canción. */
    fun onPausedAtEnd() {
        if (_state.value.endOfSong) {
            player?.pauseAtEndOfMediaItems = false
            _state.value = State(fade = _state.value.fade)
        }
    }

    private fun reset() {
        handler.removeCallbacks(tick)
        player?.volume = 1f
        player?.pauseAtEndOfMediaItems = false
    }
}
