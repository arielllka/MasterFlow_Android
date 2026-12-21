package com.ariellka.masterflow.data.repository

import com.ariellka.masterflow.data.local.AppointmentDao

import com.ariellka.masterflow.data.local.AppointmentEntity
import com.ariellka.masterflow.data.local.ClientEntity
import com.ariellka.masterflow.data.local.ServiceEntity
import com.ariellka.masterflow.data.remote.AppointmentRemoteDataSource
import com.ariellka.masterflow.data.remote.CreateAppointmentDto
import com.ariellka.masterflow.data.remote.CreateClientDto

import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ScheduleEditorRepository @Inject constructor(private val dao: AppointmentDao,
    private val remote: AppointmentRemoteDataSource, private val mutex: Mutex) {
    suspend fun addClient(name: String, phone: String, email: String, notes: String, requestId: String): Int = withContext(Dispatchers.IO) {
        require(name.trim().isNotEmpty() && name.length <= 100 && notes.length <= 2000)
        require(phone.isBlank() || phone.count { it.isDigit() } in 7..15)
        require(email.isBlank() || email.matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")))
        mutex.withLock {
            val client = remote.createClient(CreateClientDto(name.trim(), phone.trim(), email.trim(), notes.trim()), requestId)
            dao.cacheCreatedClient(ClientEntity(client.id, client.name, client.phone, client.email, notes = client.notes))
            client.id
        }
    }

    suspend fun addAppointment(clientId: Int, serviceName: String, startTime: String,
        durationMinutes: Int, price: Int, requestId: String): Int = withContext(Dispatchers.IO) {
        require(serviceName.trim().isNotEmpty() && serviceName.length <= 100)
        require(durationMinutes in 1..1440 && price >= 0)
        require(startTime.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d")))
        val time = java.time.LocalTime.parse(startTime)
        require(time.hour * 60 + time.minute + durationMinutes <= 1440)
        mutex.withLock {
            val record = remote.createAppointment(CreateAppointmentDto(clientId, serviceName.trim(), startTime,
                durationMinutes, price), requestId)
            val client = remote.clients().first { it.id == record.clientId }
            dao.cacheCreatedAppointment(AppointmentEntity(record.id, record.clientId, record.serviceId,
                record.startTime.toString(), record.durationMinutes, record.price),
                ServiceEntity(record.serviceId, record.serviceName),
                ClientEntity(client.id, client.name, client.phone, client.email, notes = client.notes))
            record.id
        }
    }
}
