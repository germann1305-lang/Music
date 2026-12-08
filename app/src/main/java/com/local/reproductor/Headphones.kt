package com.local.reproductor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.time.LocalDate

enum class PhonesKind(val label: String) { BLUETOOTH("Bluetooth"), WIRED("Con cable"), USB("USB") }

/** Audífonos conectados ahora mismo. */
data class Phones(
    val name: String,
    val kind: PhonesKind,
    val address: String?,
    val maxSampleRate: Int?,
    val battery: Int?,            // null si el teléfono no lo informa
)

object Headphones {
    private val BT = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO) +
        (if (Build.VERSION.SDK_INT >= 31) setOf(AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER) else emptySet())
    private val WIRED = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET)
    private val USB = setOf(AudioDeviceInfo.TYPE_USB_HEADSET)

    /** Los audífonos por los que sale el audio (Bluetooth primero). */
    fun current(ctx: Context): Phones? {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return null
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val d = outs.firstOrNull { it.type in BT && it.type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            ?: outs.firstOrNull { it.type in WIRED }
            ?: outs.firstOrNull { it.type in USB }
            ?: return null
        val kind = when (d.type) { in BT -> PhonesKind.BLUETOOTH; in WIRED -> PhonesKind.WIRED; else -> PhonesKind.USB }
        val address = if (Build.VERSION.SDK_INT >= 28) d.address.takeIf { it.isNotBlank() } else null
        val name = d.productName?.toString()?.takeIf { it.isNotBlank() && it != Build.MODEL }
            ?: if (kind == PhonesKind.WIRED) "Audífonos con cable" else "Audífonos"
        return Phones(
            name = name,
            kind = kind,
            address = address,
            maxSampleRate = d.sampleRates.maxOrNull(),
            battery = if (kind == PhonesKind.BLUETOOTH) battery(ctx, address) else null,
        )
    }

    fun canReadBattery(ctx: Context) = Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Android no tiene una función pública para la batería; la mayoría de los teléfonos (Samsung incluido) sí la dan así. */
    @SuppressLint("MissingPermission", "DiscouragedPrivateApi")
    private fun battery(ctx: Context, address: String?): Int? {
        if (address == null || !canReadBattery(ctx)) return null
        return runCatching {
            val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return null
            val dev = adapter.getRemoteDevice(address)
            (dev.javaClass.getMethod("getBatteryLevel").invoke(dev) as Int).takeIf { it in 0..100 }
        }.getOrNull()
    }

    // ---- Tiempo escuchado con cada par de audífonos ----
    private var pending = mutableMapOf<String, Int>()
    private var ticks = 0

    /** El servicio lo llama cada segundo mientras suena música. */
    fun tick(ctx: Context) {
        val name = current(ctx)?.name ?: return
        pending[name] = (pending[name] ?: 0) + 1
        if (++ticks >= 30) flush(ctx)
    }

    fun flush(ctx: Context) {
        ticks = 0
        if (pending.isEmpty()) return
        val prefs = ctx.getSharedPreferences("audifonos", Context.MODE_PRIVATE)
        val o = runCatching { JSONObject(prefs.getString("tiempo", "{}")!!) }.getOrDefault(JSONObject())
        val today = LocalDate.now().toString()
        pending.forEach { (name, secs) ->
            val e = o.optJSONObject(name) ?: JSONObject()
            if (e.optString("dia") != today) { e.put("dia", today); e.put("hoy", 0) }
            e.put("hoy", e.optLong("hoy") + secs)
            e.put("total", e.optLong("total") + secs)
            e.put("ultima", System.currentTimeMillis())
            o.put(name, e)
        }
        pending = mutableMapOf()
        prefs.edit().putString("tiempo", o.toString()).apply()
    }

    data class Usage(val todaySecs: Long, val totalSecs: Long)

    fun usage(ctx: Context, name: String): Usage {
        flush(ctx)
        val prefs = ctx.getSharedPreferences("audifonos", Context.MODE_PRIVATE)
        val e = runCatching { JSONObject(prefs.getString("tiempo", "{}")!!).optJSONObject(name) }.getOrNull()
            ?: return Usage(0, 0)
        val today = if (e.optString("dia") == LocalDate.now().toString()) e.optLong("hoy") else 0
        return Usage(today, e.optLong("total"))
    }
}

/** Observa los audífonos conectados y su batería. */
@Composable
fun rememberHeadphones(refreshKey: Int = 0): State<Phones?> {
    val ctx = LocalContext.current
    val state = remember { mutableStateOf(Headphones.current(ctx)) }
    DisposableEffect(refreshKey) {
        val am = ctx.getSystemService(AudioManager::class.java)
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { state.value = Headphones.current(ctx) }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { state.value = Headphones.current(ctx) }
        }
        am?.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
        val battery = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { state.value = Headphones.current(ctx) }
        }
        ContextCompat.registerReceiver(
            ctx, battery, IntentFilter("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"), ContextCompat.RECEIVER_EXPORTED
        )
        state.value = Headphones.current(ctx)
        onDispose {
            am?.unregisterAudioDeviceCallback(cb)
            runCatching { ctx.unregisterReceiver(battery) }
        }
    }
    // Por si el teléfono no avisa los cambios de batería.
    LaunchedEffect(refreshKey) {
        while (true) { delay(20_000); state.value = Headphones.current(ctx) }
    }
    return state
}
