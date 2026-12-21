package com.ariellka.masterflow.data.local


import com.ariellka.masterflow.model.Appointment
import com.ariellka.masterflow.Client
import com.ariellka.masterflow.model.Service
import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.NetworkException

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

data class AppointmentSnapshot(
    val appointments: List<Appointment> = emptyList(),
    val services: List<Service> = emptyList(),
    val clients: List<Client> = emptyList(),
    val lastSuccessfulSync: Long? = null
)

interface AppointmentLocalDataSource {
    fun observe(): Flow<AppointmentSnapshot>
    suspend fun replace(
        appointments: List<Appointment>, services: List<Service>, clients: List<Client>, synchronizedAt: Long
    )
}

class RoomAppointmentLocalDataSource(private val dao: AppointmentDao) : AppointmentLocalDataSource {
    override fun observe(): Flow<AppointmentSnapshot> = dao.observeSchedule().map { cache ->
        if (cache == null) AppointmentSnapshot() else AppointmentSnapshot(
            cache.appointments.map { it.toDomain() }.sortedWith(compareBy({ it.startTime }, { it.id })),
            cache.services.map { Service(it.id, it.name) }.sortedBy { it.id },
            cache.clients.map { Client(it.id, it.name, it.phone, it.email, it.notes) }.sortedBy { it.id },
            cache.sync.lastSuccessfulSync
        )
    }.flowOn(Dispatchers.Default)

    override suspend fun replace(
        appointments: List<Appointment>, services: List<Service>, clients: List<Client>, synchronizedAt: Long
    ) = withContext(Dispatchers.IO) {
        val records = appointments.map { record ->
            val clientId = record.clientId.takeIf { it > 0 }
                ?: clients.firstOrNull { it.name == record.clientName }?.id
                ?: throw NetworkException(NetworkError.InvalidData)
            val serviceId = record.serviceId.takeIf { it > 0 }
                ?: services.firstOrNull { it.name == record.serviceName }?.id
                ?: throw NetworkException(NetworkError.InvalidData)
            if (clients.none { it.id == clientId } || services.none { it.id == serviceId }) {
                throw NetworkException(NetworkError.InvalidData)
            }
            AppointmentEntity(record.id, clientId, serviceId, record.startTime.toString(), record.durationMinutes, record.price)
        }
        dao.replaceSchedule(records, services.map { ServiceEntity(it.id, it.name) },
            clients.map { ClientEntity(it.id, it.name, it.phone, it.email, notes = it.notes) }, synchronizedAt)
    }
}
