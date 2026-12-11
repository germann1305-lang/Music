package com.local.inicio

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat

/**
 * Ventanas flotantes del servicio de bloqueo (no necesitan el permiso de
 * "mostrar sobre otras apps" porque las dibuja el servicio de accesibilidad):
 * la barra de tiempo arriba y los avisos a pantalla completa.
 */
class Overlays(private val ctx: Context) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val font: Typeface? = runCatching { ResourcesCompat.getFont(ctx, R.font.space_grotesk) }.getOrNull()
    private val accent: Accent
        get() {
            val p = Prefs(ctx)
            if (p.fullBlack) return Accent(0xFFFFFFFF.toInt(), 0xFFB5B5B5.toInt())
            return p.fixedAccent.let { if (it != 0) accentFromColor(it) else Accent.Default }
        }

    private var bar: BarView? = null
    private var prompt: View? = null
    var promptPkg: String? = null
        private set

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics)

    // ---------- Barra de tiempo ----------

    fun showBar() {
        if (bar != null) return
        val v = BarView(ctx, accent)
        val lp = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(4f).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP }
        if (runCatching { wm.addView(v, lp) }.isSuccess) bar = v
    }

    fun setBar(fraction: Float, remainingMs: Long) {
        bar?.let { it.fraction = fraction.coerceIn(0f, 1f); it.invalidate() }
    }

    fun hideBar() {
        bar?.let { runCatching { wm.removeView(it) } }
        bar = null
    }

    private class BarView(ctx: Context, private val accent: Accent) : View(ctx) {
        var fraction = 0f
        private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            c.drawRect(0f, 0f, w, h, track)
            fill.shader = LinearGradient(0f, 0f, w, 0f, accent.primary, accent.secondary, Shader.TileMode.CLAMP)
            c.drawRoundRect(RectF(0f, 0f, w * fraction, h), h / 2, h / 2, fill)
        }
    }

    // ---------- Avisos ----------

    fun askTime(pkg: String, onChoose: (Int) -> Unit, onNo: () -> Unit) {
        val box = card(appLabel(pkg), "¿Cuánto tiempo la quieres usar?")
        val row1 = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val row2 = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf(1, 5, 10).forEach { m -> row1.addView(chip("$m min") { onChoose(m) }) }
        listOf(15, 30).forEach { m -> row2.addView(chip("$m min") { onChoose(m) }) }
        box.addView(row1); box.addView(row2)
        box.addView(textButton("Mejor no") { removePrompt(); onNo() })
        showPrompt(pkg, box)
    }

    fun timeUp(pkg: String, allowMore: Boolean, onExit: () -> Unit, onExitBlock: () -> Unit, onMore: () -> Unit) {
        val box = card("Se acabó tu tiempo", "en ${appLabel(pkg)}")
        box.addView(primaryButton("Salir") { onExit() })
        box.addView(chip("Salir y bloquear 5 min", wide = true) { onExitBlock() })
        if (allowMore) box.addView(textButton("5 minutos más") { onMore() })
        showPrompt(pkg, box)
    }

    fun removePrompt() {
        prompt?.let { runCatching { wm.removeView(it) } }
        prompt = null
        promptPkg = null
    }

    private fun showPrompt(pkg: String, content: View) {
        removePrompt()
        val root = FrameLayout(ctx).apply {
            setBackgroundColor(0xF20A0A0F.toInt())
            addView(content, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
            ).apply { val m = dp(28f).toInt(); setMargins(m, 0, m, 0) })
            isClickable = true
        }
        val lp = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )
        if (runCatching { wm.addView(root, lp) }.isSuccess) {
            prompt = root
            promptPkg = pkg
        }
    }

    private fun appLabel(pkg: String): String = runCatching {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    private fun card(title: String, subtitle: String) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        val p = dp(24f).toInt()
        setPadding(p, p, p, p)
        background = GradientDrawable().apply { setColor(0xFF14141C.toInt()); cornerRadius = dp(28f) }
        addView(TextView(ctx).apply {
            text = title; typeface = font; textSize = 28f; setTextColor(0xFFF4F3F8.toInt()); gravity = Gravity.CENTER
        })
        addView(TextView(ctx).apply {
            text = subtitle; textSize = 16f; setTextColor(0xFF9A98AE.toInt()); gravity = Gravity.CENTER
            setPadding(0, dp(6f).toInt(), 0, dp(18f).toInt())
        })
    }

    private fun chip(label: String, wide: Boolean = false, onClick: () -> Unit) = TextView(ctx).apply {
        text = label; typeface = font; textSize = 17f; setTextColor(0xFFF4F3F8.toInt()); gravity = Gravity.CENTER
        val h = dp(18f).toInt(); val v = dp(12f).toInt()
        setPadding(h, v, h, v)
        background = GradientDrawable().apply { setColor(0xFF1C1C27.toInt()); cornerRadius = dp(18f); setStroke(dp(1f).toInt(), 0xFF262633.toInt()) }
        layoutParams = LinearLayout.LayoutParams(
            if (wide) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { val m = dp(5f).toInt(); setMargins(m, m, m, m) }
        setOnClickListener { onClick() }
    }

    private fun primaryButton(label: String, onClick: () -> Unit) = TextView(ctx).apply {
        val a = accent
        text = label; typeface = font; textSize = 18f; setTextColor(0xFF1A0B10.toInt()); gravity = Gravity.CENTER
        val v = dp(14f).toInt()
        setPadding(0, v, 0, v)
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(a.primary, a.secondary)).apply { cornerRadius = dp(20f) }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { val m = dp(5f).toInt(); setMargins(m, m, m, m) }
        setOnClickListener { onClick() }
    }

    private fun textButton(label: String, onClick: () -> Unit) = TextView(ctx).apply {
        text = label; textSize = 15f; setTextColor(0xFF9A98AE.toInt()); gravity = Gravity.CENTER
        val v = dp(14f).toInt()
        setPadding(v, v, v, v)
        setOnClickListener { onClick() }
    }
}
