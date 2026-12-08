package com.local.reproductor

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.os.Build
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

/** Widget de la pantalla de inicio: portada, canción, onda con el avance y controles. */
class PlayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        PlayerWidget.refreshFromSaved(context)
    }
}

/** Recibe los toques de los botones del widget y los manda al reproductor. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = context.applicationContext
        val pending = goAsync()
        val future = MediaController.Builder(
            app, SessionToken(app, ComponentName(app, PlaybackService::class.java))
        ).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull()
            if (c == null) {
                pending.finish()
                return@addListener
            }
            when (action) {
                PlayerWidget.ACTION_PREV -> c.seekToPrevious()
                PlayerWidget.ACTION_NEXT -> c.seekToNext()
                PlayerWidget.ACTION_PLAY -> if (c.isPlaying) c.pause() else {
                    if (c.mediaItemCount == 0) {
                        LibraryStore(app).restoreQueueItems()?.let { (items, index, pos) ->
                            c.setMediaItems(items, index, pos)
                        }
                    }
                    c.prepare()
                    c.play()
                }
            }
            Handler(Looper.getMainLooper()).postDelayed({
                c.release()
                pending.finish()
            }, 600)
        }, ContextCompat.getMainExecutor(app))
    }
}

object PlayerWidget {
    const val ACTION_PREV = "com.local.reproductor.WIDGET_PREV"
    const val ACTION_PLAY = "com.local.reproductor.WIDGET_PLAY"
    const val ACTION_NEXT = "com.local.reproductor.WIDGET_NEXT"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE)

    private fun ids(ctx: Context): IntArray =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, PlayerWidgetProvider::class.java))

    /** Redibuja todo el widget con el estado del reproductor. */
    fun push(ctx: Context, player: Player) {
        val md = player.mediaMetadata
        val title = md.title?.toString() ?: ""
        val artist = md.artist?.toString() ?: ""
        prefs(ctx).edit().putString("titulo", title).putString("artista", artist).apply()
        val ids = ids(ctx)
        if (ids.isEmpty()) return
        AppWidgetManager.getInstance(ctx).updateAppWidget(
            ids, views(ctx, title, artist, player.isPlaying, player.currentPosition, player.duration)
        )
    }

    /** Solo actualiza la onda y los tiempos (se llama cada segundo mientras suena). */
    fun progress(ctx: Context, player: Player) {
        val ids = ids(ctx)
        if (ids.isEmpty()) return
        val rv = RemoteViews(ctx.packageName, R.layout.widget_player)
        setProgress(ctx, rv, player.currentPosition, player.duration)
        AppWidgetManager.getInstance(ctx).partiallyUpdateAppWidget(ids, rv)
    }

    fun refreshFromSaved(ctx: Context) {
        val p = prefs(ctx)
        val ids = ids(ctx)
        if (ids.isEmpty()) return
        AppWidgetManager.getInstance(ctx).updateAppWidget(
            ids, views(ctx, p.getString("titulo", "") ?: "", p.getString("artista", "") ?: "", false, 0, 0)
        )
    }

    private fun views(ctx: Context, title: String, artist: String, playing: Boolean, pos: Long, dur: Long) =
        RemoteViews(ctx.packageName, R.layout.widget_player).apply {
            setTextViewText(R.id.w_title, title.ifBlank { "Reproductor" })
            setTextViewText(R.id.w_artist, artist.ifBlank { "Toca ▶ para reanudar" })
            val art = NowState.artBitmap
            if (art != null) setImageViewBitmap(R.id.w_art, art) else setImageViewResource(R.id.w_art, R.drawable.ic_music)
            setImageViewResource(R.id.w_play, if (playing) R.drawable.ic_w_pause else R.drawable.ic_w_play)
            setProgress(ctx, this, pos, dur)
            if (Build.VERSION.SDK_INT >= 31) {
                setColorStateList(R.id.w_play, "setBackgroundTintList", ColorStateList.valueOf(widgetAccent(ctx).primary))
            }
            setOnClickPendingIntent(R.id.w_prev, action(ctx, ACTION_PREV, 1))
            setOnClickPendingIntent(R.id.w_play, action(ctx, ACTION_PLAY, 2))
            setOnClickPendingIntent(R.id.w_next, action(ctx, ACTION_NEXT, 3))
            setOnClickPendingIntent(
                R.id.w_root,
                PendingIntent.getActivity(
                    ctx, 0, Intent(ctx, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        }

    /** En Full Black la onda y el botón van en blanco y grises. */
    private fun widgetAccent(ctx: Context): Accent =
        if (LibraryStore(ctx).theme == ThemeMode.BLACK) Accent(Color.WHITE, Color.rgb(181, 181, 181))
        else NowState.accent.value

    private fun setProgress(ctx: Context, rv: RemoteViews, pos: Long, dur: Long) {
        val frac = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
        rv.setImageViewBitmap(R.id.w_wave, waveBitmap(NowState.waveform.value?.bars, frac, widgetAccent(ctx)))
        rv.setTextViewText(R.id.w_pos, formatTime(pos))
        rv.setTextViewText(R.id.w_dur, if (dur > 0) formatTime(dur) else "")
    }

    private const val WAVE_W = 640
    private const val WAVE_H = 72
    private const val WAVE_N = 56

    /** Dibuja la onda: lo que ya sonó con el color de la portada y lo demás tenue. */
    private fun waveBitmap(bars: FloatArray?, frac: Float, accent: Accent): Bitmap {
        val bmp = Bitmap.createBitmap(WAVE_W, WAVE_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val gap = 4f
        val w = (WAVE_W - gap * (WAVE_N - 1)) / WAVE_N
        val played = (WAVE_N * frac).toInt()
        val rect = RectF()
        for (i in 0 until WAVE_N) {
            val v = bars?.let { it[i * it.size / WAVE_N] } ?: 0.15f
            val h = (v * WAVE_H).coerceAtLeast(6f)
            val x = i * (w + gap)
            rect.set(x, (WAVE_H - h) / 2f, x + w, (WAVE_H + h) / 2f)
            p.color = if (i < played) {
                ColorUtils.blendARGB(accent.primary, accent.secondary, i / WAVE_N.toFloat())
            } else Color.argb(56, 255, 255, 255)
            c.drawRoundRect(rect, w / 2, w / 2, p)
        }
        if (frac > 0f) {
            p.color = Color.WHITE
            val x = WAVE_W * frac
            c.drawRoundRect(RectF(x - 1.5f, 0f, x + 1.5f, WAVE_H.toFloat()), 1.5f, 1.5f, p)
        }
        return bmp
    }

    private fun action(ctx: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code,
            Intent(ctx, WidgetActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
