package com.ariellka.masterflow.data.local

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

    @Query("INSERT OR IGNORE INTO sync_metadata (id, lastSuccessfulSync) VALUES (1, 0)")
    abstract suspend fun ensureSchedule()

    @Transaction
    open suspend fun cacheCreatedClient(client: ClientEntity) {
        saveClients(listOf(client))
        ensureSchedule()
    }

    @Transaction
    open suspend fun cacheCreatedAppointment(appointment: AppointmentEntity, service: ServiceEntity, client: ClientEntity) {
        saveClients(listOf(client))
        saveServices(listOf(service))
        saveAppointments(listOf(appointment))
        ensureSchedule()
    }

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
