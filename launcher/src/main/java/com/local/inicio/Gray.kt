package com.local.inicio

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Escala de grises del sistema (el filtro de "corrección de color" de Android).
 * Android solo deja cambiarlo con un permiso que se da una vez desde una PC:
 *   adb shell pm grant com.local.inicio android.permission.WRITE_SECURE_SETTINGS
 */
object Gray {
    const val ADB = "adb shell pm grant com.local.inicio android.permission.WRITE_SECURE_SETTINGS"
    private const val ENABLED = "accessibility_display_daltonizer_enabled"
    private const val MODE = "accessibility_display_daltonizer"
    private var applied: Boolean? = null

    fun canUse(ctx: Context) =
        ctx.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    /** Pone o quita el gris según la app que se abrió. */
    fun forApp(ctx: Context, pkg: String) {
        val want = Detox.grayAll.value || (pkg != ctx.packageName && Detox.rule(pkg).mono)
        set(ctx, want)
    }

    fun set(ctx: Context, on: Boolean) {
        if (!canUse(ctx) || applied == on) return
        runCatching {
            val cr = ctx.contentResolver
            if (on) Settings.Secure.putInt(cr, MODE, 0)
            Settings.Secure.putInt(cr, ENABLED, if (on) 1 else 0)
            applied = on
        }
    }

    fun restore(ctx: Context) {
        if (applied == true && !Detox.grayAll.value) set(ctx, false)
    }
}
