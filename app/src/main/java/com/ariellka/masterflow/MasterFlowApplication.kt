package com.ariellka.masterflow

import com.ariellka.masterflow.background.BackgroundSyncManager
import com.ariellka.masterflow.background.SyncNotifications

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class MasterFlowApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var backgroundSyncManager: Lazy<BackgroundSyncManager>
    @Inject lateinit var notifications: SyncNotifications

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        notifications.createChannel()
        backgroundSyncManager.get().startObserving()
    }
}
