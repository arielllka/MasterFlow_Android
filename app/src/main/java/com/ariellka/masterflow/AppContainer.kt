package com.ariellka.masterflow

import android.content.Context
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

class AppContainer(context: Context) {
    val database = MasterFlowDatabase.get(context)
    val repository = AppointmentRepository(NetworkClient.create(), RoomAppointmentLocalDataSource(database.appointmentDao()))
    val backgroundSyncManager = BackgroundSyncManager.get(context)
    val themePreferences = ThemePreferences(context)
    val notifications = SyncNotifications(context)
    val dashboardFactory = viewModelFactory {
        initializer {
            DashboardViewModel(createSavedStateHandle(), repository, backgroundSyncManager = backgroundSyncManager)
        }
    }
}
