package com.local.inicio

import android.app.Application

class InicioApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Detox.init(this)
    }
}
