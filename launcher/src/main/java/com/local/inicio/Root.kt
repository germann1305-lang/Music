package com.local.inicio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.StateFlow

@Composable
fun Root(vm: LauncherViewModel, homePresses: StateFlow<Int>) {
    val black by vm.fullBlack.collectAsState()
    val coverAccent by vm.music.accent.collectAsState()
    val fixed by vm.fixedAccent.collectAsState()
    val font by vm.font.collectAsState()
    val scale by vm.textScale.collectAsState()
    val accent = if (fixed != 0) accentFromColor(fixed) else coverAccent
    InicioTheme(black, accent, font, scale) {
        var drawer by rememberSaveable { mutableStateOf(false) }
        var drawerSearch by rememberSaveable { mutableStateOf(false) }
        var screenTime by rememberSaveable { mutableStateOf(false) }
        var settings by remember { mutableStateOf(false) }
        val home by homePresses.collectAsState()
        val launched by vm.launched.collectAsState()
        val onboarded by vm.onboarded.collectAsState()
        val pending by vm.pending.collectAsState()
        LaunchedEffect(home) {
            drawer = false
            settings = false
            screenTime = false
            vm.finishPause(false)
        }
        // Al abrir una app, la lista se cierra para que al volver veas el inicio.
        LaunchedEffect(launched) { if (launched > 0) { drawer = false; screenTime = false } }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            HomeScreen(
                vm,
                onOpenDrawer = { s -> drawerSearch = s; drawer = true },
                onSettings = { settings = true },
                onScreenTime = { screenTime = true },
            )
            AnimatedVisibility(
                visible = drawer,
                enter = slideInVertically { it / 4 } + fadeIn(),
                exit = slideOutVertically { it / 4 } + fadeOut(),
            ) {
                AppDrawer(vm, search = drawerSearch, onClose = { drawer = false }, onSettings = { settings = true })
            }
            AnimatedVisibility(
                visible = screenTime,
                enter = slideInHorizontally { -it / 3 } + fadeIn(),
                exit = slideOutHorizontally { -it / 3 } + fadeOut(),
            ) {
                ScreenTimeScreen(vm, onClose = { screenTime = false }, onSettings = { settings = true })
            }
            pending?.let { app ->
                PauseScreen(app, onOpen = { vm.finishPause(true) }, onCancel = { vm.finishPause(false) })
            }
            if (!onboarded) Onboarding(vm)
        }
        if (settings) SettingsSheet(vm, onDismiss = { settings = false }, onScreenTime = { settings = false; screenTime = true })
        val blocked by vm.blockedMessage.collectAsState()
        blocked?.let { (label, reason) ->
            AlertDialog(
                onDismissRequest = vm::dismissBlocked,
                icon = { Icon(Icons.Rounded.Lock, null) },
                title = { Text(label) },
                text = { Text(reason) },
                confirmButton = { TextButton(onClick = vm::dismissBlocked) { Text("Entendido") } },
            )
        }
    }
}
