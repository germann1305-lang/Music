package com.local.inicio

import android.app.Application
import android.content.ComponentName
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Build
import android.os.UserHandle
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    val music = MusicLink(app)

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps = _apps.asStateFlow()

    private val _favorites = MutableStateFlow(prefs.favorites)
    val favorites = _favorites.asStateFlow()

    private val _hidden = MutableStateFlow(prefs.hidden)
    val hidden = _hidden.asStateFlow()

    private val _folders = MutableStateFlow(prefs.folders)
    val folders = _folders.asStateFlow()

    private val _fullBlack = MutableStateFlow(prefs.fullBlack)
    val fullBlack = _fullBlack.asStateFlow()

    private val _showMusic = MutableStateFlow(prefs.showMusic)
    val showMusic = _showMusic.asStateFlow()

    private val _autoKeyboard = MutableStateFlow(prefs.autoKeyboard)
    val autoKeyboard = _autoKeyboard.asStateFlow()

    private val _showSeconds = MutableStateFlow(prefs.showSeconds)
    val showSeconds = _showSeconds.asStateFlow()

    private val _fixedAccent = MutableStateFlow(prefs.fixedAccent)
    val fixedAccent = _fixedAccent.asStateFlow()

    private val _font = MutableStateFlow(prefs.font)
    val font = _font.asStateFlow()

    private val _textScale = MutableStateFlow(prefs.textScale)
    val textScale = _textScale.asStateFlow()

    private val _onboarded = MutableStateFlow(prefs.onboarded)
    val onboarded = _onboarded.asStateFlow()

    private val _tutorial = MutableStateFlow(if (prefs.onboarded) prefs.tutorial else -1)
    val tutorial = _tutorial.asStateFlow()

    private val _pauseAll = MutableStateFlow(prefs.pauseAll)
    val pauseAll = _pauseAll.asStateFlow()

    /** App que espera la pausa de 15 segundos antes de abrirse. */
    private val _pending = MutableStateFlow<AppEntry?>(null)
    val pending = _pending.asStateFlow()

    /** Sube cada vez que se abre una app (para cerrar la lista al volver). */
    private val _launched = MutableStateFlow(0)
    val launched = _launched.asStateFlow()

    private val _usageData = MutableStateFlow<UsageData?>(null)
    val usageData = _usageData.asStateFlow()

    /** Mensaje cuando se intenta abrir una app bloqueada desde Inicio. */
    private val _blockedMessage = MutableStateFlow<Pair<String, String>?>(null)
    val blockedMessage = _blockedMessage.asStateFlow()

    /** Sube cada vez que Inicio vuelve a la pantalla (para refrescar permisos). */
    private val _resumeTick = MutableStateFlow(0)
    val resumeTick = _resumeTick.asStateFlow()

    private val launcherApps = app.getSystemService(LauncherApps::class.java)
    private val appsCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reload()
        override fun onPackageAdded(packageName: String, user: UserHandle) = reload()
        override fun onPackageChanged(packageName: String, user: UserHandle) = reload()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reload()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reload()
    }

    init {
        launcherApps.registerCallback(appsCallback)
        reload()
    }

    fun onResume() { _resumeTick.value++ }

    fun reload() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { AppRepository.load(getApplication(), prefs.renames) }
            _apps.value = list
        }
    }

    // ---------- Inicio y carpetas ----------

    fun toggleFavorite(key: String) {
        val cur = _favorites.value
        val next = if (key in cur) cur - key else cur + key
        if (key !in cur) tutorialEvent("fijar")
        _favorites.value = next; prefs.favorites = next
    }

    fun moveFavorite(key: String, delta: Int) {
        val cur = _favorites.value.toMutableList()
        val i = cur.indexOf(key)
        val j = i + delta
        if (i < 0 || j !in cur.indices) return
        cur.removeAt(i); cur.add(j, key)
        _favorites.value = cur; prefs.favorites = cur
    }

    fun setHidden(key: String, hide: Boolean) {
        val next = if (hide) _hidden.value + key else _hidden.value - key
        _hidden.value = next; prefs.hidden = next
        if (hide && key in _favorites.value) toggleFavorite(key)
    }

    fun rename(key: String, name: String?) {
        val m = prefs.renames.toMutableMap()
        if (name.isNullOrBlank()) m.remove(key) else m[key] = name.trim()
        prefs.renames = m
        reload()
    }

    private fun saveFolders(l: List<Folder>) { _folders.value = l; prefs.folders = l }

    fun newFolder(name: String, firstKey: String?): Folder {
        val f = Folder(UUID.randomUUID().toString().take(8), name.trim().ifEmpty { "Carpeta" }, listOfNotNull(firstKey))
        saveFolders(_folders.value.map { it.copy(keys = it.keys - setOfNotNull(firstKey)) } + f)
        return f
    }

    fun addToFolder(folderId: String, key: String) = saveFolders(_folders.value.map {
        if (it.id == folderId) it.copy(keys = (it.keys - key) + key) else it.copy(keys = it.keys - key)
    })

    fun removeFromFolder(folderId: String, key: String) =
        saveFolders(_folders.value.map { if (it.id == folderId) it.copy(keys = it.keys - key) else it })

    fun renameFolder(folderId: String, name: String) =
        saveFolders(_folders.value.map { if (it.id == folderId) it.copy(name = name.trim().ifEmpty { it.name }) else it })

    fun deleteFolder(folderId: String) {
        val f = _folders.value.firstOrNull { it.id == folderId } ?: return
        if (f.key in _favorites.value) toggleFavorite(f.key)
        saveFolders(_folders.value - f)
    }

    // ---------- Apariencia ----------

    fun setFullBlack(v: Boolean) { _fullBlack.value = v; prefs.fullBlack = v }
    fun setShowMusic(v: Boolean) {
        _showMusic.value = v; prefs.showMusic = v
        if (v) music.connect() else music.disconnect()
    }
    fun setAutoKeyboard(v: Boolean) { _autoKeyboard.value = v; prefs.autoKeyboard = v }
    fun setShowSeconds(v: Boolean) { _showSeconds.value = v; prefs.showSeconds = v }
    fun setFixedAccent(v: Int) { _fixedAccent.value = v; prefs.fixedAccent = v }
    fun setFont(v: Int) { _font.value = v; prefs.font = v }
    fun setTextScale(v: Float) { _textScale.value = v; prefs.textScale = v }

    // ---------- Abrir apps ----------

    /** Devuelve true si se abrió; si está bloqueada muestra el motivo; si lleva pausa, la muestra. */
    fun launch(entry: AppEntry, bounds: android.graphics.Rect? = null): Boolean {
        val pkg = entry.component.packageName
        Detox.blockReason(pkg)?.let {
            _blockedMessage.value = entry.label to it
            return false
        }
        if (_pauseAll.value || Detox.rule(pkg).pause) {
            _pending.value = entry
            return false
        }
        runCatching { launcherApps.startMainActivity(entry.component, entry.user, bounds, null) }
        _launched.value++
        return true
    }

    /** Termina la pausa: abre la app o la cancela. */
    fun finishPause(open: Boolean) {
        val e = _pending.value ?: return
        _pending.value = null
        if (open && Detox.blockReason(e.component.packageName) == null) {
            runCatching { launcherApps.startMainActivity(e.component, e.user, null, null) }
            _launched.value++
        }
    }

    fun setPauseAll(v: Boolean) { _pauseAll.value = v; prefs.pauseAll = v }

    fun finishOnboarding() {
        prefs.onboarded = true; _onboarded.value = true
        prefs.tutorial = 0; _tutorial.value = 0
    }

    fun restartOnboarding() { prefs.onboarded = false; _onboarded.value = false; _tutorial.value = -1 }
    fun restartTutorial() { prefs.tutorial = 0; _tutorial.value = 0 }

    /** Avanza el tutorial si [event] es lo que pide el paso actual (o "siguiente"). */
    fun tutorialEvent(event: String) {
        val step = _tutorial.value
        if (step < 0) return
        val expected = Tutorial.steps.getOrNull(step)?.event ?: return
        if (event == "siguiente" || event == expected) {
            val next = if (step + 1 >= Tutorial.steps.size) -1 else step + 1
            _tutorial.value = next; prefs.tutorial = next
        }
    }

    fun skipTutorial() { _tutorial.value = -1; prefs.tutorial = -1 }

    fun loadUsage() {
        viewModelScope.launch {
            _usageData.value = withContext(Dispatchers.IO) { UsageHistory.load(getApplication()) }
        }
    }

    fun usageAccess(): Boolean = UsageHistory.hasAccess(getApplication())

    fun isProductive(pkg: String) = UsageHistory.isProductive(getApplication(), pkg)

    fun dismissBlocked() { _blockedMessage.value = null }

    fun appInfo(entry: AppEntry) {
        runCatching { launcherApps.startAppDetailsActivity(entry.component, entry.user, null, null) }
    }

    /** Atajos de la app (por ejemplo "Nueva pestaña de incógnito" en Chrome). */
    fun shortcuts(entry: AppEntry): List<ShortcutInfo> = runCatching {
        if (!launcherApps.hasShortcutHostPermission()) return emptyList()
        val q = LauncherApps.ShortcutQuery()
            .setPackage(entry.component.packageName)
            .setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )
        launcherApps.getShortcuts(q, entry.user).orEmpty()
            .filter { it.isEnabled }
            .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank }))
            .take(5)
    }.getOrDefault(emptyList())

    fun startShortcut(entry: AppEntry, s: ShortcutInfo) {
        Detox.blockReason(entry.component.packageName)?.let {
            _blockedMessage.value = entry.label to it
            return
        }
        runCatching { launcherApps.startShortcut(s, null, null) }
    }

    // ---------- Permisos de bienestar ----------

    fun guardEnabled(): Boolean {
        val ctx = getApplication<Application>()
        val cn = ComponentName(ctx, GuardService::class.java).flattenToString()
        val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        return list.split(':').any { it.equals(cn, ignoreCase = true) } || GuardService.running
    }

    fun notifAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(getApplication()).contains(getApplication<Application>().packageName)

    fun grayAllowed(): Boolean = Gray.canUse(getApplication())

    fun setGrayAll(v: Boolean) {
        Detox.setGrayAll(v)
        Gray.set(getApplication(), v)
    }

    /** Android 13+ pide "permitir configuración restringida" a las apps instaladas desde un APK. */
    val needsRestrictedHint = Build.VERSION.SDK_INT >= 33

    override fun onCleared() {
        launcherApps.unregisterCallback(appsCallback)
        music.disconnect()
    }
}
