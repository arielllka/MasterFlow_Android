package com.ariellka.masterflow.data.local


import com.ariellka.masterflow.model.Appointment

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import java.time.LocalTime

@Entity(tableName = "services", indices = [Index("cacheId")])
data class ServiceEntity(@PrimaryKey val id: Int, val name: String, val cacheId: Int = 1)

@Entity(tableName = "clients", indices = [Index("cacheId")])
data class ClientEntity(
    @PrimaryKey val id: Int,
    val name: String,
    val phone: String,
    val email: String,
    val cacheId: Int = 1,
    @ColumnInfo(defaultValue = "''") val notes: String = ""
)

@Entity(tableName = "appointments", indices = [Index("clientId"), Index("serviceId"), Index("cacheId")],
    foreignKeys = [
        ForeignKey(entity = ClientEntity::class, parentColumns = ["id"], childColumns = ["clientId"]),
        ForeignKey(entity = ServiceEntity::class, parentColumns = ["id"], childColumns = ["serviceId"])
    ])
data class AppointmentEntity(
    @PrimaryKey val id: Int,
    val clientId: Int,
    val serviceId: Int,
    val startTime: String,
    val durationMinutes: Int,
    val price: Int,
    val cacheId: Int = 1
)

@Entity(tableName = "sync_metadata")
data class SyncMetadata(@PrimaryKey val id: Int = 1, val lastSuccessfulSync: Long)

data class AppointmentWithDetails(
    @Embedded val appointment: AppointmentEntity,
    @Relation(parentColumn = "clientId", entityColumn = "id") val client: ClientEntity,
    @Relation(parentColumn = "serviceId", entityColumn = "id") val service: ServiceEntity
)

data class CachedSchedule(
    @Embedded val sync: SyncMetadata,
    @Relation(parentColumn = "id", entityColumn = "cacheId", entity = AppointmentEntity::class)
    val appointments: List<AppointmentWithDetails>,
    @Relation(parentColumn = "id", entityColumn = "cacheId") val services: List<ServiceEntity>,
    @Relation(parentColumn = "id", entityColumn = "cacheId") val clients: List<ClientEntity>
)

fun AppointmentWithDetails.toDomain() = Appointment(appointment.id, client.name, service.name,
    LocalTime.parse(appointment.startTime), appointment.durationMinutes, appointment.price,
    client.id, service.id)
