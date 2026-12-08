package com.local.reproductor

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Analiza el audio que se está reproduciendo (sin micrófono ni permisos extra)
 * y publica niveles por banda de frecuencia para dibujar el espectro.
 */
@OptIn(UnstableApi::class)
object Spectrum : TeeAudioProcessor.AudioBufferSink {
    const val BANDS = 40
    private const val N = 2048

    private val _levels = MutableStateFlow(FloatArray(BANDS))
    val levels: StateFlow<FloatArray> = _levels.asStateFlow()

    @Volatile private var sampleRate = 44100
    @Volatile private var channels = 2
    @Volatile private var encoding = C.ENCODING_PCM_16BIT

    private val window = FloatArray(N)
    private var filled = 0
    private val re = FloatArray(N)
    private val im = FloatArray(N)
    private val hann = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        sampleRate = sampleRateHz.coerceAtLeast(8000)
        channels = channelCount.coerceAtLeast(1)
        this.encoding = encoding
        filled = 0
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        val b = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val ch = channels
        when (encoding) {
            C.ENCODING_PCM_16BIT -> while (b.remaining() >= 2 * ch) {
                var s = 0f
                repeat(ch) { s += b.short / 32768f }
                push(s / ch)
            }
            C.ENCODING_PCM_FLOAT -> while (b.remaining() >= 4 * ch) {
                var s = 0f
                repeat(ch) { s += b.float }
                push(s / ch)
            }
            else -> return
        }
    }

    private fun push(v: Float) {
        window[filled++] = v
        if (filled == N) {
            analyze()
            // Ventanas solapadas a la mitad para que se mueva más fluido.
            System.arraycopy(window, N / 2, window, 0, N / 2)
            filled = N / 2
        }
    }

    private fun analyze() {
        for (i in 0 until N) {
            re[i] = window[i] * hann[i]
            im[i] = 0f
        }
        fft(re, im)
        val out = FloatArray(BANDS)
        val minF = 40.0
        val maxF = min(16000.0, sampleRate / 2.0)
        for (band in 0 until BANDS) {
            val f0 = minF * (maxF / minF).pow(band.toDouble() / BANDS)
            val f1 = minF * (maxF / minF).pow((band + 1.0) / BANDS)
            val i0 = (f0 * N / sampleRate).toInt().coerceIn(1, N / 2 - 1)
            val i1 = (f1 * N / sampleRate).toInt().coerceIn(i0, N / 2 - 1)
            var m = 0f
            for (k in i0..i1) {
                val mag = sqrt(re[k] * re[k] + im[k] * im[k])
                if (mag > m) m = mag
            }
            val db = 20f * log10(m / (N / 4f) + 1e-9f)
            out[band] = ((db + 60f) / 60f).coerceIn(0f, 1f)
        }
        _levels.value = out
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang).toFloat()
            val wi = sin(ang).toFloat()
            val half = len / 2
            var i = 0
            while (i < n) {
                var cr = 1f
                var ci = 0f
                for (k in 0 until half) {
                    val a = i + k
                    val b = a + half
                    val xr = re[b] * cr - im[b] * ci
                    val xi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - xr; im[b] = im[a] - xi
                    re[a] += xr; im[a] += xi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }
}
