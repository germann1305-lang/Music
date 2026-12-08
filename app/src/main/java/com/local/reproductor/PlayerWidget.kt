package com.local.reproductor

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.util.concurrent.Executors

/** Widget de la pantalla de inicio: portada, canción actual y botones anterior / reproducir / siguiente. */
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

    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var lastArt: String? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE)

    fun push(ctx: Context, player: Player) {
        val md = player.mediaMetadata
        val title = md.title?.toString() ?: ""
        val artist = md.artist?.toString() ?: ""
        val art = md.artworkUri
        prefs(ctx).edit()
            .putString("titulo", title)
            .putString("artista", artist)
            .putBoolean("sonando", player.isPlaying)
            .putString("portada", art?.toString())
            .apply()
        render(ctx, title, artist, player.isPlaying, art)
    }

    fun refreshFromSaved(ctx: Context) {
        val p = prefs(ctx)
        render(
            ctx,
            p.getString("titulo", "") ?: "",
            p.getString("artista", "") ?: "",
            false,
            p.getString("portada", null)?.let(Uri::parse),
        )
    }

    private fun render(ctx: Context, title: String, artist: String, playing: Boolean, art: Uri?) {
        val manager = AppWidgetManager.getInstance(ctx)
        val ids = manager.getAppWidgetIds(ComponentName(ctx, PlayerWidgetProvider::class.java))
        if (ids.isEmpty()) return
        manager.updateAppWidget(ids, views(ctx, title, artist, playing, null))
        val key = art?.toString()
        lastArt = key
        if (art != null) executor.execute {
            val bmp = loadBitmap(ctx, art)
            if (bmp != null && lastArt == key) {
                manager.updateAppWidget(ids, views(ctx, title, artist, playing, bmp))
            }
        }
    }

    private fun views(ctx: Context, title: String, artist: String, playing: Boolean, art: Bitmap?) =
        RemoteViews(ctx.packageName, R.layout.widget_player).apply {
            setTextViewText(R.id.w_title, title.ifBlank { "Reproductor" })
            setTextViewText(R.id.w_artist, artist.ifBlank { "Toca ▶ para reanudar" })
            if (art != null) setImageViewBitmap(R.id.w_art, art) else setImageViewResource(R.id.w_art, R.drawable.ic_music)
            setImageViewResource(
                R.id.w_play,
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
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

    private fun action(ctx: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code,
            Intent(ctx, WidgetActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun loadBitmap(ctx: Context, uri: Uri): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 256 && bounds.outHeight / (sample * 2) >= 256) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull()
}
