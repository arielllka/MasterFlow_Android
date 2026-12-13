package com.ariellka.masterflow.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class AppointmentDao {
    @Transaction
    @Query("SELECT * FROM sync_metadata WHERE id = 1")
    abstract fun observeSchedule(): Flow<CachedSchedule?>

    @Upsert abstract suspend fun saveServices(items: List<ServiceEntity>)
    @Upsert abstract suspend fun saveClients(items: List<ClientEntity>)
    @Upsert abstract suspend fun saveAppointments(items: List<AppointmentEntity>)
    @Upsert abstract suspend fun saveSync(sync: SyncMetadata)
    @Query("DELETE FROM appointments") abstract suspend fun clearAppointments()
    @Query("DELETE FROM services") abstract suspend fun clearServices()
    @Query("DELETE FROM clients") abstract suspend fun clearClients()

    @Transaction
    open suspend fun replaceSchedule(
        appointments: List<AppointmentEntity>,
        services: List<ServiceEntity>,
        clients: List<ClientEntity>,
        synchronizedAt: Long
    ) {
        clearAppointments()
        clearServices()
        clearClients()
        saveServices(services)
        saveClients(clients)
        saveAppointments(appointments)
        saveSync(SyncMetadata(lastSuccessfulSync = synchronizedAt))
    }
}
