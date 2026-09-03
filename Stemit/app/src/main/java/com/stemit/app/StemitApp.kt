        package com.stemit.app

import android.app.Application

class StemitApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    companion object {
        lateinit var instance: StemitApp
            private set
    }
}
