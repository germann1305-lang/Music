package com.local.inicio

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Servicio de accesibilidad de Inicio: sabe qué app está abierta para bloquearla,
 * contar el tiempo de uso, mostrar la barra de tiempo y el aviso cuando se acaba,
 * cerrar videos cortos y sitios bloqueados y poner el monocromo por app.
 * No lee ni guarda el contenido de las apps; solo el nombre de la app abierta.
 */
class GuardService : AccessibilityService() {
    companion object {
        @Volatile var running = false
            private set

        private val SHORTS = mapOf(
            "com.google.android.youtube" to listOf(
                "com.google.android.youtube:id/reel_recycler",
                "com.google.android.youtube:id/reel_watch_player",
                "com.google.android.youtube:id/reel_player_page_container",
            ),
            "com.instagram.android" to listOf(
                "com.instagram.android:id/clips_viewer_view_pager",
                "com.instagram.android:id/clips_viewer_pager",
                "com.instagram.android:id/clips_video_container",
            ),
            "com.facebook.katana" to listOf(
                "com.facebook.katana:id/reels_viewer_container",
            ),
        )

        private val BROWSERS = mapOf(
            "com.android.chrome" to "com.android.chrome:id/url_bar",
            "com.chrome.beta" to "com.chrome.beta:id/url_bar",
            "com.sec.android.app.sbrowser" to "com.sec.android.app.sbrowser:id/location_bar_edit_text",
            "org.mozilla.firefox" to "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
            "com.microsoft.emmx" to "com.microsoft.emmx:id/url_bar",
            "com.brave.browser" to "com.brave.browser:id/url_bar",
            "com.opera.browser" to "com.opera.browser:id/url_field",
            "com.duckduckgo.mobile.android" to "com.duckduckgo.mobile.android:id/omnibarTextInput",
        )
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var overlays: Overlays
    private var fgPkg: String? = null
    private var fgSince = 0L
    private var screenOn = true
    private var imes: Set<String> = emptySet()
    private var lastContentCheck = 0L
    private var lastBlock = 0L
    private var lastFlush = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> { flush(); screenOn = false }
                Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_ON -> {
                    if (!screenOn) { screenOn = true; fgSince = System.currentTimeMillis() }
                }
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            check()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Detox.init(this)
        overlays = Overlays(this)
        running = true
        imes = runCatching {
            getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
        ContextCompat.registerReceiver(
            this, screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        handler.post(tick)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (isIgnored(pkg, e)) return
                if (pkg != fgPkg) onForeground(pkg)
                checkContent(pkg, force = true)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if (pkg == fgPkg) checkContent(pkg, force = false)
        }
    }

    private fun isIgnored(pkg: String, e: AccessibilityEvent): Boolean {
        if (pkg == "com.android.systemui" || pkg == "android" || pkg in imes) return true
        // Nuestras propias ventanas flotantes no cuentan como "abrir Inicio".
        if (pkg == packageName && e.className?.startsWith("com.local.inicio") != true) return true
        return false
    }

    private fun onForeground(pkg: String) {
        flush()
        val prev = fgPkg
        fgPkg = pkg
        fgSince = System.currentTimeMillis()
        // Al salir de una app cuyo tiempo ya se acabó, la próxima vez vuelve a preguntar.
        if (prev != null) Detox.sessions.value[prev]?.let { if (it <= fgSince) Detox.endSession(prev) }
        if (overlays.promptPkg != null && overlays.promptPkg != pkg) overlays.removePrompt()
        Gray.forApp(this, pkg)
        evaluate(pkg)
    }

    /** Decide qué mostrar al entrar a una app. */
    private fun evaluate(pkg: String) {
        if (pkg == packageName) { overlays.hideBar(); return }
        Detox.blockReason(pkg)?.let { block(pkg, it); return }
        val rule = Detox.rule(pkg)
        val now = System.currentTimeMillis()
        val session = Detox.sessions.value[pkg]
        when {
            session != null && session > now -> overlays.showBar()
            rule.mindful -> {
                if (session != null) Detox.endSession(pkg)
                overlays.hideBar()
                if (overlays.promptPkg != pkg) overlays.askTime(pkg, onChoose = { m ->
                    Detox.startSession(pkg, m)
                    overlays.removePrompt()
                    overlays.showBar()
                    updateBar()
                }, onNo = { goHome() })
            }
            rule.dailyLimitMin > 0 -> overlays.showBar()
            else -> overlays.hideBar()
        }
        updateBar()
    }

    /** Cada segundo: tiempo de uso, límites, fin de sesión y la barra. */
    private fun check() {
        val pkg = fgPkg ?: return
        if (!screenOn) return
        val now = System.currentTimeMillis()
        if (now - lastFlush > 5000) flush()
        if (pkg == packageName) return
        Detox.blockReason(pkg, now)?.let { block(pkg, it); return }
        val session = Detox.sessions.value[pkg]
        if (session != null && session <= now && overlays.promptPkg != pkg) {
            overlays.hideBar()
            val strict = Detox.rule(pkg).strict
            overlays.timeUp(
                pkg, allowMore = !strict,
                onExit = { Detox.endSession(pkg); overlays.removePrompt(); goHome() },
                onExitBlock = {
                    Detox.endSession(pkg)
                    Detox.update(pkg) { it.copy(blockedUntil = System.currentTimeMillis() + 5 * 60_000L) }
                    overlays.removePrompt(); goHome()
                },
                onMore = { Detox.startSession(pkg, 5); overlays.removePrompt(); overlays.showBar(); updateBar() },
            )
            return
        }
        updateBar()
    }

    private fun updateBar() {
        val pkg = fgPkg ?: return
        val now = System.currentTimeMillis()
        val session = Detox.sessions.value[pkg]
        val rule = Detox.rule(pkg)
        when {
            session != null && session > now -> {
                val total = (session - Detox.sessionStart(pkg)).coerceAtLeast(1)
                overlays.setBar(1f - (session - now).toFloat() / total, session - now)
            }
            rule.dailyLimitMin > 0 -> {
                val limit = rule.dailyLimitMin * 60_000L
                val used = Detox.usedToday(pkg) + (now - fgSince)
                overlays.setBar(used.toFloat() / limit, (limit - used).coerceAtLeast(0))
            }
        }
    }

    private fun flush() {
        val now = System.currentTimeMillis()
        lastFlush = now
        val pkg = fgPkg ?: return
        if (screenOn && pkg != packageName) Detox.addUsage(pkg, now - fgSince)
        fgSince = now
    }

    private fun checkContent(pkg: String, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastContentCheck < 700) return
        val shortIds = if (Detox.blockShorts.value) SHORTS[pkg] else null
        val urlId = if (Detox.sites.value.isNotEmpty()) BROWSERS[pkg] else null
        if (shortIds == null && urlId == null) return
        lastContentCheck = now
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        if (shortIds != null) {
            val found = shortIds.any { id ->
                runCatching { root.findAccessibilityNodeInfosByViewId(id).any { it.isVisibleToUser } }.getOrDefault(false)
            }
            if (found) {
                performGlobalAction(GLOBAL_ACTION_BACK)
                Toast.makeText(this, "Videos cortos bloqueados", Toast.LENGTH_SHORT).show()
                return
            }
        }
        if (urlId != null) {
            val url = runCatching {
                root.findAccessibilityNodeInfosByViewId(urlId).firstOrNull()?.text?.toString()
            }.getOrNull()?.lowercase() ?: return
            val host = url.removePrefix("https://").removePrefix("http://").substringBefore('/').removePrefix("www.")
            val site = Detox.sites.value.firstOrNull { host == it || host.endsWith(".$it") }
            if (site != null) block(pkg, "El sitio $site está bloqueado")
        }
    }

    private fun block(pkg: String, reason: String) {
        val now = System.currentTimeMillis()
        if (now - lastBlock < 1500) return
        lastBlock = now
        flush()
        overlays.removePrompt()
        overlays.hideBar()
        goHome()
        runCatching {
            startActivity(
                Intent(this, BlockActivity::class.java)
                    .putExtra(BlockActivity.PKG, pkg)
                    .putExtra(BlockActivity.REASON, reason)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            )
        }
    }

    private fun goHome() {
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        flush()
        runCatching { unregisterReceiver(screenReceiver) }
        if (::overlays.isInitialized) { overlays.removePrompt(); overlays.hideBar() }
        Gray.restore(this)
        super.onDestroy()
    }
}
