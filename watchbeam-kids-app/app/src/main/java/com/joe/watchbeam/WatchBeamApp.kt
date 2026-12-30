package com.joe.watchbeam

import android.app.Application
import com.joe.watchbeam.adb.WatchAdbManager

class WatchBeamApp : Application() {

    lateinit var adbManager: WatchAdbManager
        private set

    override fun onCreate() {
        super.onCreate()
        adbManager = WatchAdbManager(this)
    }
}
