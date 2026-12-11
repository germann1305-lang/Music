package com.local.inicio

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val vm: LauncherViewModel by viewModels()
    /** Sube cada vez que se toca el botón de inicio estando ya en Inicio. */
    private val homePresses = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Atrás en la pantalla principal no hace nada (es la pantalla de inicio).
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {}
        })
        setContent { Root(vm, homePresses) }
    }

    override fun onStart() {
        super.onStart()
        vm.reload()
        if (vm.showMusic.value) vm.music.connect()
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
        Gray.forApp(this, packageName)
    }

    override fun onStop() {
        vm.music.disconnect()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homePresses.value++
    }
}
