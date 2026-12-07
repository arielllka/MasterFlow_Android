package com.ariellka.masterflow

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class)
class DashboardViewModel(
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val repository: AppointmentRepository = AppointmentRepository(),
    private val timeoutMillis: Long = LOAD_TIMEOUT_MILLIS
) : ViewModel() {
    val query: StateFlow<String> = savedStateHandle.getStateFlow(SEARCH_QUERY_KEY, "")
    private val selectedService = savedStateHandle.getStateFlow(SERVICE_FILTER_KEY, 0)
    private val refreshVersion = MutableStateFlow(0)
    private val results = MutableStateFlow(DashboardUiState())
    private val navigation = MutableStateFlow<DashboardNavigation?>(null)
    private var initialized = false
    private var navigationId = 0L
    private var appendJob: Job? = null
    private var detailJob: Job? = null
    private var cooldownJob: Job? = null
    private var loadedParameters: Pair<String, Int>? = null
    private var needsAuthorization = false

    val uiState: StateFlow<DashboardUiState> = combine(
        results, query, selectedService, navigation
    ) { result, text, serviceId, event ->
        result.copy(searchQuery = text, selectedServiceId = serviceId, pendingNavigation = event)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = DashboardUiState(searchQuery = query.value, selectedServiceId = selectedService.value)
    )

    fun loadOnce() {
        if (!initialized) refresh()
    }

    fun onAction(action: DashboardAction) {
        when (action) {
            DashboardAction.Refresh, DashboardAction.Retry -> refresh()
            DashboardAction.Reauthorize -> {
                needsAuthorization = true
                refresh()
            }
            DashboardAction.LoadMore -> loadMore()
            is DashboardAction.LoadDetail -> loadDetail(action.id)
            DashboardAction.RetryDetail -> results.value.detailId?.let { loadDetail(it, force = true) }
            is DashboardAction.QueryChanged -> savedStateHandle[SEARCH_QUERY_KEY] = action.query
            DashboardAction.ClearQuery -> savedStateHandle[SEARCH_QUERY_KEY] = ""
            is DashboardAction.ServiceChanged -> savedStateHandle[SERVICE_FILTER_KEY] = action.serviceId
            DashboardAction.ClearFilters -> {
                savedStateHandle[SEARCH_QUERY_KEY] = ""
                savedStateHandle[SERVICE_FILTER_KEY] = 0
            }
            is DashboardAction.OpenScreen -> publishNavigation(action.destination)
            is DashboardAction.OpenAppointment -> {
                if (uiState.value.appointmentsById.containsKey(action.id)) {
                    publishNavigation(AppDestination.Detail(action.id))
                }
            }
            is DashboardAction.NavigationHandled -> navigation.update {
                if (it?.id == action.id) null else it
            }
        }
    }

    fun refresh() {
        if (results.value.retryAfterSeconds > 0) return
        if (initialized) {
            refreshVersion.update { it + 1 }
            return
        }
        initialized = true
        viewModelScope.launch {
            val searchQuery = query.map { it.trim().lowercase(Locale.ROOT) }
                .debounce(SEARCH_DEBOUNCE_MILLIS.milliseconds).distinctUntilChanged()
            combine(searchQuery, selectedService, refreshVersion) { text, serviceId, _ -> text to serviceId }
                .collectLatest { parameters -> loadFirstPage(parameters) }
        }
    }

    private suspend fun loadFirstPage(parameters: Pair<String, Int>) {
        appendJob?.cancel()
        loadedParameters = null
        // При смене фильтра во время 429 новый запрос тоже ждёт разрешённого срока.
        while (results.value.retryAfterSeconds > 0) delay(1_000)
        results.update { it.copy(status = DashboardStatus.LOADING, error = null, timedOut = false,
            appendLoading = false, appendError = null, nextCursor = null) }
        try {
            val result = withTimeout(timeoutMillis.milliseconds) {
                if (needsAuthorization) {
                    repository.authorize()
                    needsAuthorization = false
                }
                repository.search(parameters.first, parameters.second)
            }
            val page = result.page
            loadedParameters = parameters
            results.update { old -> old.copy(
                status = when {
                    page.dayCount == 0 -> DashboardStatus.EMPTY
                    page.items.isEmpty() -> DashboardStatus.EMPTY_SEARCH
                    else -> DashboardStatus.CONTENT
                },
                appointments = page.dayPreview,
                appointmentsById = (page.dayPreview + page.items).associateBy { it.id },
                scheduleAppointments = page.items,
                services = result.services,
                appointmentCount = page.dayCount,
                totalRevenue = page.dayRevenue,
                nextAppointment = page.nextAppointment,
                nextCursor = page.nextCursor
            ) }
        } catch (error: Exception) {
            val failure = networkError(error)
            results.update { it.copy(status = DashboardStatus.ERROR, error = failure,
                timedOut = failure == NetworkError.Timeout) }
            startCooldown(failure)
        }
    }

    private fun loadMore() {
        val state = results.value
        val parameters = loadedParameters ?: return
        val cursor = state.nextCursor ?: return
        if (state.appendLoading || state.retryAfterSeconds > 0 || parameters != currentParameters()) return
        results.update { it.copy(appendLoading = true, appendError = null) }
        appendJob = viewModelScope.launch {
            try {
                val page = withTimeout(timeoutMillis.milliseconds) {
                    repository.nextPage(parameters.first, parameters.second, cursor)
                }
                if (loadedParameters == parameters && results.value.nextCursor == cursor) {
                    results.update { old -> old.copy(
                        scheduleAppointments = (old.scheduleAppointments + page.items).distinctBy { it.id },
                        appointmentsById = old.appointmentsById + page.items.associateBy { it.id },
                        nextCursor = page.nextCursor,
                        appendLoading = false
                    ) }
                }
            } catch (error: Exception) {
                val failure = networkError(error)
                results.update { it.copy(appendLoading = false, appendError = failure) }
                startCooldown(failure)
            }
        }
    }

    private fun loadDetail(id: Int, force: Boolean = false) {
        if (results.value.retryAfterSeconds > 0) return
        if (!force && results.value.detailId == id && results.value.detailLoading) return
        detailJob?.cancel()
        val reauthorize = results.value.detailError == NetworkError.Unauthorized
        results.update { it.copy(detailId = id, detailLoading = true, detailError = null, detailAppointment = null) }
        detailJob = viewModelScope.launch {
            try {
                val record = withTimeout(timeoutMillis.milliseconds) {
                    if (reauthorize) repository.authorize()
                    repository.appointment(id)
                }
                results.update { it.copy(detailLoading = false, detailAppointment = record) }
            } catch (error: Exception) {
                val failure = networkError(error)
                results.update { it.copy(detailLoading = false, detailError = failure) }
                startCooldown(failure)
            }
        }
    }

    private fun networkError(error: Exception): NetworkError = when (error) {
        is TimeoutCancellationException -> NetworkError.Timeout
        is CancellationException -> throw error
        is NetworkException -> error.error
        else -> NetworkError.Connection
    }

    private fun startCooldown(error: NetworkError) {
        if (error !is NetworkError.RateLimited) return
        cooldownJob?.cancel()
        val seconds = ((error.retryAfterMillis - 1) / 1000 + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        results.update { it.copy(retryAfterSeconds = seconds) }
        cooldownJob = viewModelScope.launch {
            while (results.value.retryAfterSeconds > 0) {
                delay(1_000)
                results.update { it.copy(retryAfterSeconds = (it.retryAfterSeconds - 1).coerceAtLeast(0)) }
            }
        }
    }

    private fun currentParameters() = query.value.trim().lowercase(Locale.ROOT) to selectedService.value

    private fun publishNavigation(destination: AppDestination) {
        navigation.value = DashboardNavigation(++navigationId, destination)
    }

    companion object {
        const val SEARCH_QUERY_KEY = "schedule_search_query"
        const val SERVICE_FILTER_KEY = "schedule_service_filter"
        const val SEARCH_DEBOUNCE_MILLIS = 300L
        const val LOAD_TIMEOUT_MILLIS = 12_000L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { DashboardViewModel(savedStateHandle = createSavedStateHandle()) }
        }
    }
}
