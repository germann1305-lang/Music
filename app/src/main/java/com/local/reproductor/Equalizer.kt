package com.local.reproductor

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lo que muestra la pantalla del ecualizador. */
data class EqUi(
    val enabled: Boolean,
    val freqsHz: List<Int>,        // frecuencia central de cada banda
    val levels: List<Int>,         // nivel de cada banda en milibeles
    val minLevel: Int,
    val maxLevel: Int,
    val presets: List<String>,
    val preset: Int,               // -1 = personalizado
    val bass: Int,                 // refuerzo de bajos 0..1000 (-1 si el teléfono no lo tiene)
)

/**
 * Ecualizador del sistema enganchado a la sesión de audio del reproductor.
 * Guarda los ajustes para que se mantengan al cerrar la app.
 */
object Eq {
    private var eq: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var prefs: android.content.SharedPreferences? = null

    private val _ui = MutableStateFlow<EqUi?>(null)
    val ui: StateFlow<EqUi?> = _ui.asStateFlow()

    fun attach(ctx: Context, sessionId: Int) {
        release()
        val p = ctx.applicationContext.getSharedPreferences("ecualizador", Context.MODE_PRIVATE)
        prefs = p
        val e = runCatching { Equalizer(0, sessionId) }.getOrNull() ?: return
        eq = e
        bassBoost = runCatching { BassBoost(0, sessionId).takeIf { it.strengthSupported } }.getOrNull()
        runCatching {
            val saved = p.getString("niveles", null)?.split(",")?.mapNotNull { it.toIntOrNull() }
            val preset = p.getInt("preset", -1)
            if (preset >= 0 && preset < e.numberOfPresets) e.usePreset(preset.toShort())
            else if (saved != null && saved.size == e.numberOfBands.toInt()) {
                saved.forEachIndexed { i, v -> e.setBandLevel(i.toShort(), v.toShort()) }
            }
            e.enabled = p.getBoolean("activo", false)
            bassBoost?.let { b ->
                b.setStrength(p.getInt("bajos", 0).toShort())
                b.enabled = e.enabled && p.getInt("bajos", 0) > 0
            }
        }
        publish()
    }

    fun release() {
        runCatching { eq?.release() }
        runCatching { bassBoost?.release() }
        eq = null
        bassBoost = null
        _ui.value = null
    }

    fun setEnabled(on: Boolean) {
        val e = eq ?: return
        runCatching {
            e.enabled = on
            bassBoost?.enabled = on && (prefs?.getInt("bajos", 0) ?: 0) > 0
        }
        prefs?.edit()?.putBoolean("activo", on)?.apply()
        publish()
    }

    fun setLevel(band: Int, level: Int) {
        val e = eq ?: return
        runCatching { e.setBandLevel(band.toShort(), level.toShort()) }
        val levels = (0 until e.numberOfBands).map { e.getBandLevel(it.toShort()).toInt() }
        prefs?.edit()?.putString("niveles", levels.joinToString(","))?.putInt("preset", -1)?.apply()
        publish(preset = -1)
    }

    fun usePreset(i: Int) {
        val e = eq ?: return
        runCatching { e.usePreset(i.toShort()) }
        val levels = (0 until e.numberOfBands).map { e.getBandLevel(it.toShort()).toInt() }
        prefs?.edit()?.putInt("preset", i)?.putString("niveles", levels.joinToString(","))?.apply()
        publish(preset = i)
    }

    fun reset() {
        val e = eq ?: return
        for (i in 0 until e.numberOfBands) runCatching { e.setBandLevel(i.toShort(), 0) }
        prefs?.edit()?.putString("niveles", null)?.putInt("preset", -1)?.apply()
        setBass(0)
        publish(preset = -1)
    }

    fun setBass(strength: Int) {
        val b = bassBoost ?: return
        runCatching {
            b.setStrength(strength.toShort())
            b.enabled = (eq?.enabled == true) && strength > 0
        }
        prefs?.edit()?.putInt("bajos", strength)?.apply()
        publish()
    }

    private fun publish(preset: Int? = null) {
        val e = eq ?: return
        runCatching {
            val range = e.bandLevelRange
            val n = e.numberOfBands.toInt()
            _ui.value = EqUi(
                enabled = e.enabled,
                freqsHz = (0 until n).map { e.getCenterFreq(it.toShort()) / 1000 },
                levels = (0 until n).map { e.getBandLevel(it.toShort()).toInt() },
                minLevel = range[0].toInt(),
                maxLevel = range[1].toInt(),
                presets = (0 until e.numberOfPresets).map { e.getPresetName(it.toShort()) },
                preset = preset ?: (prefs?.getInt("preset", -1) ?: -1),
                bass = if (bassBoost == null) -1 else (prefs?.getInt("bajos", 0) ?: 0),
            )
        }
    }
}
