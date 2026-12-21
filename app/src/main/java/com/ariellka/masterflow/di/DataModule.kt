package com.ariellka.masterflow.di

import com.ariellka.masterflow.data.preferences.ServerSettings
import com.ariellka.masterflow.data.remote.AppointmentRemoteDataSource

import com.ariellka.masterflow.data.local.AppointmentDao
import com.ariellka.masterflow.data.remote.AppointmentDataSource
import com.ariellka.masterflow.data.local.AppointmentLocalDataSource
import com.ariellka.masterflow.data.repository.AppointmentRepository
import com.ariellka.masterflow.data.local.BackgroundSyncDao
import com.ariellka.masterflow.data.MasterFlowDatabase
import com.ariellka.masterflow.data.remote.NetworkClient
import com.ariellka.masterflow.data.local.RoomAppointmentLocalDataSource
import com.ariellka.masterflow.data.remote.SessionToken

import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.room.Room
import androidx.work.WorkManager
import com.ariellka.masterflow.background.BackgroundSyncManager
import com.ariellka.masterflow.ui.DashboardViewModel
import com.ariellka.masterflow.background.SyncNotifications
import com.ariellka.masterflow.data.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): MasterFlowDatabase =
        Room.databaseBuilder(context, MasterFlowDatabase::class.java, "masterflow.db")
            .addMigrations(MasterFlowDatabase.MIGRATION_1_2, MasterFlowDatabase.MIGRATION_2_3).build()

    @Provides fun appointmentDao(database: MasterFlowDatabase) = database.appointmentDao()
    @Provides fun backgroundSyncDao(database: MasterFlowDatabase) = database.backgroundSyncDao()
    @Provides @Singleton fun sessionToken() = SessionToken()
    @Provides @Singleton fun synchronizationMutex() = Mutex()

    @Provides @Singleton
    fun networkAccess(@ApplicationContext context: Context): () -> Boolean = {
        Build.VERSION.SDK_INT < 37 || ContextCompat.checkSelfPermission(context,
            Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
    }

    @Provides @Singleton
    fun remote(token: SessionToken, canAccessNetwork: () -> Boolean, settings: ServerSettings): AppointmentRemoteDataSource =
        NetworkClient.create(token = token, canAccessNetwork = canAccessNetwork,
            serverAddress = settings::current, prepareRequest = settings::prepare)

    @Provides
    fun readSource(remote: AppointmentRemoteDataSource): AppointmentDataSource = remote

    @Provides @Singleton
    fun local(dao: AppointmentDao): AppointmentLocalDataSource = RoomAppointmentLocalDataSource(dao)

    @Provides @Singleton
    fun repository(remote: AppointmentDataSource, local: AppointmentLocalDataSource, mutex: Mutex) =
        AppointmentRepository(remote, local, syncMutex = mutex)

    @Provides @Singleton @SyncRepository
    fun syncRepository(token: SessionToken, local: AppointmentLocalDataSource, mutex: Mutex,
        canAccessNetwork: () -> Boolean, settings: ServerSettings) =
        AppointmentRepository(NetworkClient.create(token = token, maxGetRetries = 0, canAccessNetwork = canAccessNetwork,
            serverAddress = settings::current, prepareRequest = settings::prepare),
            local, syncMutex = mutex)

    @Provides @Singleton
    fun workManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)

    @Provides @Singleton @ApplicationScope
    fun applicationScope() = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Provides @Singleton
    fun syncManager(workManager: WorkManager, dao: BackgroundSyncDao, notifications: SyncNotifications,
        @ApplicationScope scope: CoroutineScope) = BackgroundSyncManager(workManager, dao, notifications, scope)

    @Provides @DashboardTimeout
    fun dashboardTimeout(): Long = DashboardViewModel.LOAD_TIMEOUT_MILLIS
}
