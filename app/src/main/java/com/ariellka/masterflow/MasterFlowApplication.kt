package com.ariellka.masterflow

import android.app.Application

class MasterFlowApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SyncNotifications(this).createChannel()
        BackgroundSyncManager.get(this).startObserving()
    }
}
