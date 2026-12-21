package com.ariellka.masterflow.ui

import com.ariellka.masterflow.AppDestination
import com.ariellka.masterflow.background.BackgroundSyncOperation
import com.ariellka.masterflow.Client
import com.ariellka.masterflow.data.defaults.dashboardCurrency
import com.ariellka.masterflow.data.defaults.dashboardDate
import com.ariellka.masterflow.model.Appointment
import com.ariellka.masterflow.model.Service
import com.ariellka.masterflow.NetworkError

import java.time.LocalDate

enum class DashboardStatus { LOADING, CONTENT, EMPTY, EMPTY_SEARCH, ERROR, OFFLINE }

data class DashboardUiState(
    val status: DashboardStatus = DashboardStatus.LOADING,
    val date: LocalDate = dashboardDate,
    val currency: String = dashboardCurrency,
    val appointments: List<Appointment> = emptyList(),
    val appointmentsById: Map<Int, Appointment> = emptyMap(),
    val scheduleAppointments: List<Appointment> = emptyList(),
    val services: List<Service> = emptyList(),
    val clients: List<Client> = emptyList(),
    val selectedServiceId: Int = 0,
    val appointmentCount: Int = 0,
    val totalRevenue: Int = 0,
    val nextAppointment: Appointment? = null,
    val searchQuery: String = "",
    val timedOut: Boolean = false,
    val error: NetworkError? = null,
    val nextCursor: String? = null,
    val isRefreshing: Boolean = false,
    val isStale: Boolean = false,
    val lastSuccessfulSync: Long? = null,
    val retryAfterSeconds: Int = 0,
    val detailId: Int? = null,
    val detailAppointment: Appointment? = null,
    val detailLoading: Boolean = false,
    val detailError: NetworkError? = null,
    val backgroundSync: BackgroundSyncOperation? = null,
    val backgroundActionPending: Boolean = false,
    val backgroundActionError: Boolean = false,
    val pendingNavigation: DashboardNavigation? = null
)

data class DashboardNavigation(val id: Long, val destination: AppDestination)

sealed interface DashboardAction {
    data object StartBackgroundSync : DashboardAction
    data object CancelBackgroundSync : DashboardAction
    data object RefreshSyncNotifications : DashboardAction
    data object Refresh : DashboardAction
    data object Retry : DashboardAction
    data object Reauthorize : DashboardAction
    data object LoadMore : DashboardAction
    data class LoadDetail(val id: Int) : DashboardAction
    data object RetryDetail : DashboardAction
    data class QueryChanged(val query: String) : DashboardAction
    data object ClearQuery : DashboardAction
    data class ServiceChanged(val serviceId: Int) : DashboardAction
    data object ClearFilters : DashboardAction
    data class OpenScreen(val destination: AppDestination) : DashboardAction
    data class OpenAppointment(val id: Int) : DashboardAction
    data class NavigationHandled(val id: Long) : DashboardAction
}
