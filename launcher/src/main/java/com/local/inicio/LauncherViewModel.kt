package com.local.inicio

import android.app.Application
import android.content.pm.LauncherApps
import android.os.UserHandle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    val music = MusicLink(app)

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps = _apps.asStateFlow()

    private val _favorites = MutableStateFlow(prefs.favorites)
    val favorites = _favorites.asStateFlow()

    private val _hidden = MutableStateFlow(prefs.hidden)
    val hidden = _hidden.asStateFlow()

    private val _fullBlack = MutableStateFlow(prefs.fullBlack)
    val fullBlack = _fullBlack.asStateFlow()

    private val _showMusic = MutableStateFlow(prefs.showMusic)
    val showMusic = _showMusic.asStateFlow()

    private val _autoKeyboard = MutableStateFlow(prefs.autoKeyboard)
    val autoKeyboard = _autoKeyboard.asStateFlow()

    private val _showSeconds = MutableStateFlow(prefs.showSeconds)
    val showSeconds = _showSeconds.asStateFlow()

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

    fun reload() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { AppRepository.load(getApplication(), prefs.renames) }
            _apps.value = list
        }
    }

    fun isFavorite(key: String) = key in _favorites.value

    fun toggleFavorite(key: String) {
        val cur = _favorites.value
        val next = if (key in cur) cur - key else cur + key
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

    fun setFullBlack(v: Boolean) { _fullBlack.value = v; prefs.fullBlack = v }
    fun setShowMusic(v: Boolean) {
        _showMusic.value = v; prefs.showMusic = v
        if (v) music.connect() else music.disconnect()
    }
    fun setAutoKeyboard(v: Boolean) { _autoKeyboard.value = v; prefs.autoKeyboard = v }
    fun setShowSeconds(v: Boolean) { _showSeconds.value = v; prefs.showSeconds = v }

    fun launch(entry: AppEntry, bounds: android.graphics.Rect? = null) {
        runCatching { launcherApps.startMainActivity(entry.component, entry.user, bounds, null) }
    }

    fun appInfo(entry: AppEntry) {
        runCatching { launcherApps.startAppDetailsActivity(entry.component, entry.user, null, null) }
    }

    override fun onCleared() {
        launcherApps.unregisterCallback(appsCallback)
        music.disconnect()
    }
}
