package com.local.reproductor

import android.graphics.Bitmap
import android.os.Bundle
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import java.io.ByteArrayOutputStream

/**
 * Enlace con la app "Inicio" (launcher): le pasa la portada, los colores de acento
 * y la onda de la canción actual, porque Inicio no puede leer esos archivos.
 */
object InicioLink {
    private const val PKG = "com.local.inicio"
    val ESTADO = SessionCommand("com.local.reproductor.ESTADO", Bundle.EMPTY)
    val CAMBIO = SessionCommand("com.local.reproductor.CAMBIO", Bundle.EMPTY)

    fun isInicio(c: MediaSession.ControllerInfo) = c.packageName == PKG

    fun connect(session: MediaSession, controller: MediaSession.ConnectionResult): MediaSession.ConnectionResult =
        MediaSession.ConnectionResult.accept(
            controller.availableSessionCommands.buildUpon().add(ESTADO).build(),
            controller.availablePlayerCommands
        )

    fun snapshot(): SessionResult {
        val b = Bundle()
        NowState.artBitmap?.let { bmp ->
            val side = 256
            val scaled = if (bmp.width > side || bmp.height > side) {
                val f = side.toFloat() / maxOf(bmp.width, bmp.height)
                Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt().coerceAtLeast(1), (bmp.height * f).toInt().coerceAtLeast(1), true)
            } else bmp
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
            b.putByteArray("art", out.toByteArray())
        }
        val a = NowState.accent.value
        b.putInt("c1", a.primary)
        b.putInt("c2", a.secondary)
        NowState.waveform.value?.let {
            b.putLong("songId", it.songId)
            b.putFloatArray("bars", it.bars)
        }
        return SessionResult(SessionResult.RESULT_SUCCESS, b)
    }

    /** Avisa a Inicio que hay portada, color u onda nuevos. */
    fun notifyChanged(session: MediaSession?) {
        session ?: return
        session.connectedControllers.filter(::isInicio).forEach {
            runCatching { session.sendCustomCommand(it, CAMBIO, Bundle.EMPTY) }
        }
    }
}
