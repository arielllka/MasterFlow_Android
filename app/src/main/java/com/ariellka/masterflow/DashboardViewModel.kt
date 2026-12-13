package com.ariellka.masterflow

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class)
class DashboardViewModel(
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val repository: AppointmentRepository,
    private val timeoutMillis: Long = LOAD_TIMEOUT_MILLIS,
    private val backgroundSyncManager: BackgroundSyncManager? = null
) : ViewModel() {
    val query: StateFlow<String> = savedStateHandle.getStateFlow(SEARCH_QUERY_KEY, "")
    private val selectedService = savedStateHandle.getStateFlow(SERVICE_FILTER_KEY, 0)
    private val results = MutableStateFlow(DashboardUiState())
    private val navigation = MutableStateFlow<DashboardNavigation?>(null)
    private var cached = AppointmentSnapshot()
    private var initialized = false
    private var navigationId = 0L
    private var syncJob: Job? = null
    private var cooldownJob: Job? = null
    private var shownCount = PAGE_SIZE
    private var effectiveQuery = query.value.trim().lowercase(Locale.ROOT)
    private var effectiveService = selectedService.value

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
        startObserving()
        synchronize(force = false)
    }

    private fun startObserving() {
        if (!initialized) {
            initialized = true
            backgroundSyncManager?.let { manager ->
                viewModelScope.launch {
                    manager.operations.collect { operation -> results.update { it.copy(backgroundSync = operation) } }
                }
            }
            viewModelScope.launch {
                repository.snapshots.collect { snapshot ->
                    cached = snapshot
                    publishSnapshot()
                }
            }
            viewModelScope.launch {
                val search = query.map { it.trim().lowercase(Locale.ROOT) }
                    .debounce(SEARCH_DEBOUNCE_MILLIS.milliseconds).distinctUntilChanged()
                combine(search, selectedService) { text, service -> text to service }
                    .collectLatest { (text, service) ->
                        effectiveQuery = text
                        effectiveService = service
                        shownCount = PAGE_SIZE
                        publishSnapshot()
                    }
            }
        }
    }

    fun refreshIfStale() {
        publishSnapshot()
        if (results.value.backgroundSync?.status?.finished == false) return
        if (results.value.error == null && repository.isStale(cached)) synchronize(force = false)
    }

    fun onAction(action: DashboardAction) {
        when (action) {
            DashboardAction.StartBackgroundSync -> backgroundAction { it.enqueue() }
            DashboardAction.CancelBackgroundSync -> results.value.backgroundSync?.let { operation ->
                backgroundAction { it.cancel(operation.workId) }
            }
            DashboardAction.RefreshSyncNotifications -> backgroundAction { it.refreshNotifications() }
            DashboardAction.Refresh, DashboardAction.Retry -> refresh()
            DashboardAction.Reauthorize -> synchronize(force = true, reauthorize = true)
            DashboardAction.LoadMore -> {
                shownCount += PAGE_SIZE
                publishSnapshot()
            }
            is DashboardAction.LoadDetail -> {
                results.update { it.copy(detailId = action.id) }
                publishSnapshot()
            }
            DashboardAction.RetryDetail -> refresh()
            is DashboardAction.QueryChanged -> savedStateHandle[SEARCH_QUERY_KEY] = action.query
            DashboardAction.ClearQuery -> savedStateHandle[SEARCH_QUERY_KEY] = ""
            is DashboardAction.ServiceChanged -> savedStateHandle[SERVICE_FILTER_KEY] = action.serviceId
            DashboardAction.ClearFilters -> {
                savedStateHandle[SEARCH_QUERY_KEY] = ""
                savedStateHandle[SERVICE_FILTER_KEY] = 0
            }
            is DashboardAction.OpenScreen -> publishNavigation(action.destination)
            is DashboardAction.OpenAppointment -> {
                if (results.value.appointmentsById.containsKey(action.id)) {
                    publishNavigation(AppDestination.Detail(action.id))
                }
            }
            is DashboardAction.NavigationHandled -> navigation.update {
                if (it?.id == action.id) null else it
            }
        }
    }

    fun refresh() {
        startObserving()
        synchronize(force = true)
    }

    private fun synchronize(force: Boolean, reauthorize: Boolean = false) {
        if (results.value.backgroundSync?.status?.finished == false) return
        if (syncJob?.isActive == true || results.value.retryAfterSeconds > 0) return
        syncJob = viewModelScope.launch {
            cached = repository.snapshots.first()
            publishSnapshot()
            if (!force && !repository.isStale(cached)) return@launch
            results.update { it.copy(isRefreshing = true, error = null, timedOut = false) }
            publishSnapshot()
            try {
                withTimeout(timeoutMillis.milliseconds) {
                    if (reauthorize) repository.authorize()
                    repository.refresh(force)
                }
            } catch (error: Exception) {
                if (error !is CancellationException || error is TimeoutCancellationException) {
                    Log.e("MasterFlow", "Не удалось обновить расписание", error)
                }
                val failure = when (error) {
                    is TimeoutCancellationException -> NetworkError.Timeout
                    is CancellationException -> throw error
                    is NetworkException -> error.error
                    else -> NetworkError.Connection
                }
                results.update { it.copy(error = failure, timedOut = failure == NetworkError.Timeout) }
                startCooldown(failure)
            } finally {
                results.update { it.copy(isRefreshing = false) }
                publishSnapshot()
            }
        }
    }

    private fun publishSnapshot() {
        val hasCache = cached.lastSuccessfulSync != null
        val records = cached.appointments
        val serviceName = cached.services.firstOrNull { it.id == effectiveService }?.name
        val matching = records.filter { record ->
            record.clientName.lowercase(Locale.ROOT).contains(effectiveQuery) &&
                (effectiveService == 0 || record.serviceId == effectiveService || record.serviceName == serviceName)
        }
        results.update { old ->
            val status = when {
                !hasCache && old.error in listOf(NetworkError.Connection, NetworkError.Timeout) -> DashboardStatus.OFFLINE
                !hasCache && old.error != null -> DashboardStatus.ERROR
                !hasCache -> DashboardStatus.LOADING
                records.isEmpty() -> DashboardStatus.EMPTY
                matching.isEmpty() -> DashboardStatus.EMPTY_SEARCH
                else -> DashboardStatus.CONTENT
            }
            val detail = records.firstOrNull { it.id == old.detailId }
            old.copy(
                status = status,
                appointments = records,
                appointmentsById = records.associateBy { it.id },
                scheduleAppointments = matching.take(shownCount),
                services = cached.services,
                clients = cached.clients,
                appointmentCount = records.size,
                totalRevenue = records.sumOf { it.price },
                nextAppointment = records.firstOrNull(),
                nextCursor = shownCount.toString().takeIf { shownCount < matching.size },
                lastSuccessfulSync = cached.lastSuccessfulSync,
                isStale = hasCache && (repository.isStale(cached) || old.error != null),
                detailAppointment = detail,
                detailLoading = old.detailId != null && !hasCache && old.error == null,
                detailError = when {
                    old.detailId == null -> null
                    hasCache && detail == null -> NetworkError.NotFound
                    !hasCache -> old.error
                    else -> null
                }
            )
        }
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

    private fun publishNavigation(destination: AppDestination) {
        navigation.value = DashboardNavigation(++navigationId, destination)
    }

    private fun backgroundAction(action: suspend (BackgroundSyncManager) -> Unit) {
        val manager = backgroundSyncManager ?: return
        viewModelScope.launch {
            results.update { it.copy(backgroundActionPending = true, backgroundActionError = false) }
            try {
                action(manager)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                results.update { it.copy(backgroundActionError = true) }
            } finally {
                results.update { it.copy(backgroundActionPending = false) }
            }
        }
    }

    companion object {
        const val SEARCH_QUERY_KEY = "schedule_search_query"
        const val SERVICE_FILTER_KEY = "schedule_service_filter"
        const val SEARCH_DEBOUNCE_MILLIS = 300L
        const val LOAD_TIMEOUT_MILLIS = 15_000L
        const val PAGE_SIZE = 3

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val local = RoomAppointmentLocalDataSource(MasterFlowDatabase.get(app).appointmentDao())
                DashboardViewModel(createSavedStateHandle(), AppointmentRepository(NetworkClient.create(), local),
                    backgroundSyncManager = BackgroundSyncManager.get(app))
            }
        }
    }
}
