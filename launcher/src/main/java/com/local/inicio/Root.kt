package com.local.inicio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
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
    val accent by vm.music.accent.collectAsState()
    InicioTheme(black, accent) {
        var drawer by rememberSaveable { mutableStateOf(false) }
        var settings by remember { mutableStateOf(false) }
        val home by homePresses.collectAsState()
        LaunchedEffect(home) {
            drawer = false
            settings = false
        }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            HomeScreen(vm, onOpenDrawer = { drawer = true }, onSettings = { settings = true })
            AnimatedVisibility(
                visible = drawer,
                enter = slideInVertically { it / 4 } + fadeIn(),
                exit = slideOutVertically { it / 4 } + fadeOut(),
            ) {
                AppDrawer(vm, onClose = { drawer = false })
            }
        }
        if (settings) SettingsSheet(vm, onDismiss = { settings = false })
    }
}
