package com.example

import android.app.Application
import com.example.core.AppContainer

class MyGoodLockApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.safetyNotificationHelper.ensureChannel()
        container.warmUpStateObservers()
    }
}
