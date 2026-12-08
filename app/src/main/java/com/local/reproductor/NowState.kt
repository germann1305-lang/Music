package com.local.reproductor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Colores de acento sacados de la portada actual. */
data class Accent(val primary: Int, val secondary: Int) {
    companion object {
        val Default = Accent(0xFFFF5C7A.toInt(), 0xFFFFB547.toInt())
    }
}

/** Onda (envolvente de volumen) de una canción, normalizada de 0 a 1. */
class Waveform(val songId: Long, val bars: FloatArray)

/**
 * Estado compartido de la canción actual entre el servicio, la app, el widget y
 * la pantalla de bloqueo: color de acento y onda de la canción.
 */
object NowState {
    const val BARS = 96

    private val _accent = MutableStateFlow(Accent.Default)
    val accent: StateFlow<Accent> = _accent.asStateFlow()
    @Volatile private var autoAccent = Accent.Default
    @Volatile private var fixedAccent: Int = 0

    /** Color predominante elegido por el usuario (0 = automático, sale de la portada). */
    fun setFixedAccent(color: Int) {
        fixedAccent = color
        publishAccent()
    }

    private fun publishAccent() {
        val f = fixedAccent
        _accent.value = if (f == 0) autoAccent else accentFromColor(f)
    }

    private fun accentFromColor(c: Int): Accent {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(c, hsl)
        val h2 = hsl.copyOf()
        h2[0] = (h2[0] + 24f) % 360f
        h2[2] = min(0.8f, h2[2] + 0.08f)
        return Accent(c, ColorUtils.HSLToColor(h2))
    }

    private val _waveform = MutableStateFlow<Waveform?>(null)
    val waveform: StateFlow<Waveform?> = _waveform.asStateFlow()

    /** Cambia cada vez que se registra una reproducción (para refrescar Inicio). */
    private val _historyTick = MutableStateFlow(0)
    val historyTick: StateFlow<Int> = _historyTick.asStateFlow()
    fun historyChanged() { _historyTick.value++ }

    @Volatile var artBitmap: Bitmap? = null
        private set

    private val worker = Executors.newSingleThreadExecutor()
    private val memory = ConcurrentHashMap<Long, FloatArray>()
    @Volatile private var currentId: Long? = null
    @Volatile private var currentArt: String? = null

    /** Llamar cuando cambia la canción. Calcula acento y onda en segundo plano. */
    fun onSongChanged(ctx: Context, songId: Long?, audioUri: Uri?, artUri: Uri?, done: () -> Unit) {
        val app = ctx.applicationContext
        val artKey = artUri?.toString()
        if (artKey != currentArt) {
            currentArt = artKey
            worker.execute {
                val bmp = artUri?.let { loadBitmap(app, it, 384) }
                if (currentArt == artKey) {
                    artBitmap = bmp
                    autoAccent = bmp?.let { accentFrom(it) } ?: Accent.Default
                    publishAccent()
                    done()
                }
            }
        }
        if (songId != currentId) {
            currentId = songId
            if (songId == null || audioUri == null) {
                _waveform.value = null
                return
            }
            memory[songId]?.let {
                _waveform.value = Waveform(songId, it)
                done()
                return
            }
            _waveform.value = null
            worker.execute {
                if (currentId != songId) return@execute
                val bars = loadOrCompute(app, songId, audioUri)
                if (bars != null) memory[songId] = bars
                if (currentId == songId) {
                    _waveform.value = bars?.let { Waveform(songId, it) }
                    done()
                }
            }
        }
    }

    private fun accentFrom(bmp: Bitmap): Accent = runCatching {
        val p = Palette.from(bmp).maximumColorCount(16).generate()
        val base = p.vibrantSwatch?.rgb ?: p.lightVibrantSwatch?.rgb
            ?: p.dominantSwatch?.rgb ?: return Accent.Default
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(base, hsl)
        if (hsl[1] < 0.12f) return Accent.Default // portada en blanco y negro
        hsl[1] = max(hsl[1], 0.6f)
        hsl[2] = hsl[2].coerceIn(0.6f, 0.7f)
        val a1 = ColorUtils.HSLToColor(hsl)
        val h2 = hsl.copyOf()
        h2[0] = (h2[0] + 38f) % 360f
        h2[2] = min(0.74f, h2[2] + 0.05f)
        Accent(a1, ColorUtils.HSLToColor(h2))
    }.getOrDefault(Accent.Default)

    // ---------- Onda ----------

    private fun cacheFile(ctx: Context, id: Long) = File(File(ctx.filesDir, "ondas").apply { mkdirs() }, "$id.bin")

    private fun loadOrCompute(ctx: Context, id: Long, uri: Uri): FloatArray? {
        val f = cacheFile(ctx, id)
        if (f.exists()) runCatching {
            DataInputStream(f.inputStream().buffered()).use { inp ->
                val n = inp.readInt()
                return FloatArray(n) { inp.readFloat() }
            }
        }
        val bars = extract(ctx, uri, BARS) ?: return null
        runCatching {
            DataOutputStream(f.outputStream().buffered()).use { out ->
                out.writeInt(bars.size)
                bars.forEach { out.writeFloat(it) }
            }
        }
        return bars
    }

    /**
     * Lee el archivo de audio en puntos repartidos a lo largo de la canción y mide
     * el volumen en cada uno. Así se obtiene la forma de la onda sin decodificar todo.
     */
    private fun extract(ctx: Context, uri: Uri, bars: Int): FloatArray? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(ctx, uri, null)
            val track = (0 until ex.trackCount).firstOrNull {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            if (!fmt.containsKey(MediaFormat.KEY_DURATION)) return null
            val dur = fmt.getLong(MediaFormat.KEY_DURATION)
            if (dur <= 0) return null
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()
            val info = MediaCodec.BufferInfo()
            val out = FloatArray(bars)
            for (i in 0 until bars) {
                val t = dur * i / bars + dur / bars / 2
                ex.seekTo(t, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                c.flush()
                var collected = 0
                var sumSq = 0.0
                var inputDone = false
                var guard = 0
                while (collected < 6144 && guard++ < 120) {
                    if (!inputDone) {
                        val inIdx = c.dequeueInputBuffer(4000)
                        if (inIdx >= 0) {
                            val buf = c.getInputBuffer(inIdx)!!
                            val size = ex.readSampleData(buf, 0)
                            if (size < 0) {
                                c.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                c.queueInputBuffer(inIdx, 0, size, ex.sampleTime, 0)
                                ex.advance()
                            }
                        }
                    }
                    val outIdx = c.dequeueOutputBuffer(info, 4000)
                    if (outIdx >= 0) {
                        val ob = c.getOutputBuffer(outIdx)
                        if (ob != null && info.size > 0) {
                            ob.position(info.offset)
                            ob.limit(info.offset + info.size)
                            val sb = ob.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            while (sb.hasRemaining()) {
                                val v = sb.get() / 32768.0
                                sumSq += v * v
                                collected++
                            }
                        }
                        c.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
                out[i] = if (collected > 0) sqrt(sumSq / collected).toFloat() else 0f
            }
            val peak = out.maxOrNull() ?: 0f
            if (peak <= 0f) return null
            for (i in out.indices) out[i] = sqrt(out[i] / peak).coerceIn(0.08f, 1f)
            return out
        } catch (e: Exception) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            ex.release()
        }
    }
}

/** Carga una imagen reducida (para widget, acento y notificaciones). */
fun loadBitmap(ctx: Context, uri: Uri, maxSide: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxSide && bounds.outHeight / (sample * 2) >= maxSide) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
}.getOrNull()
