package com.kolla.tweaks

import android.app.Application

class KollaApp : Application() {
    lateinit var container: KollaContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = KollaContainer(this)
    }
}
