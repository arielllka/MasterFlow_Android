package com.ariellka.masterflow

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class AppointmentPage(
    val items: List<Appointment>,
    val nextCursor: String?,
    val dayCount: Int,
    val dayRevenue: Int,
    val nextAppointment: Appointment?,
    val dayPreview: List<Appointment>
)

data class AppointmentSearchResult(val page: AppointmentPage, val services: List<Service>)

class AppointmentRepository(private val source: AppointmentDataSource = NetworkClient.create()) {
    suspend fun search(query: String, serviceId: Int): AppointmentSearchResult = coroutineScope {
        // Для списка и фильтра нужны оба источника; ошибка одного отменяет всю загрузку.

        //val blaBlaJob = launch { }
        val records = async { source.page(query, serviceId, null) }
        val serviceCatalog = async { source.services() }
        AppointmentSearchResult(records.await(), serviceCatalog.await())
    }

    suspend fun nextPage(query: String, serviceId: Int, cursor: String): AppointmentPage =
        source.page(query, serviceId, cursor)

    suspend fun appointment(id: Int): Appointment = source.appointment(id)

    suspend fun authorize() = source.authorize()
}
