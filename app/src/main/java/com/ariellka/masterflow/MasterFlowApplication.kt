package com.ariellka.masterflow

import android.app.Application

class MasterFlowApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notifications.createChannel()
        container.backgroundSyncManager.startObserving()
    }
}
