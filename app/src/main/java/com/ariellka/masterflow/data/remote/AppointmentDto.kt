package com.ariellka.masterflow.data.remote

import com.ariellka.masterflow.data.repository.AppointmentPage

import com.ariellka.masterflow.model.Appointment
import com.ariellka.masterflow.Client
import com.ariellka.masterflow.model.Service

import java.time.LocalTime
import kotlinx.serialization.Serializable

@Serializable
data class AppointmentDto(
    val id: Int,
    val clientName: String,
    val serviceName: String,
    val startTime: String,
    val durationMinutes: Int,
    val price: Int,
    val clientId: Int = 0,
    val serviceId: Int = 0
)

@Serializable
data class ServiceDto(val id: Int, val name: String)

@Serializable
data class ClientDto(val id: Int, val name: String, val phone: String, val email: String, val notes: String = "")

@Serializable
data class AppointmentPageDto(
    val items: List<AppointmentDto>,
    val nextCursor: String? = null,
    val dayCount: Int,
    val dayRevenue: Int,
    val nextAppointment: AppointmentDto? = null,
    val dayPreview: List<AppointmentDto>
)

@Serializable
data class SessionDto(val token: String)

@Serializable
data class ApiErrorDto(val code: String? = null)

@Serializable
data class CreateClientDto(val name: String, val phone: String, val email: String, val notes: String)

@Serializable
data class CreateAppointmentDto(val clientId: Int, val serviceName: String, val startTime: String,
    val durationMinutes: Int, val price: Int)

fun AppointmentDto.toDomain(): Appointment {
    require(id > 0 && clientName.isNotBlank() && serviceName.isNotBlank())
    require(durationMinutes > 0 && price >= 0)
    return Appointment(id, clientName, serviceName, LocalTime.parse(startTime), durationMinutes, price, clientId, serviceId)
}

fun ClientDto.toDomain(): Client {
    require(id > 0 && name.isNotBlank())
    return Client(id, name, phone, email, notes)
}

fun ServiceDto.toDomain(): Service {
    require(id > 0 && name.isNotBlank())
    return Service(id, name)
}

fun AppointmentPageDto.toDomain(): AppointmentPage {
    require(dayCount >= 0 && dayRevenue >= 0 && (nextCursor == null || nextCursor.isNotBlank()))
    return AppointmentPage(items.map { it.toDomain() }, nextCursor, dayCount, dayRevenue,
        nextAppointment?.toDomain(), dayPreview.map { it.toDomain() })
}
