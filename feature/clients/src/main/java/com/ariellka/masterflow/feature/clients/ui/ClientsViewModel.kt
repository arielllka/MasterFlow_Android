package com.ariellka.masterflow.feature.clients.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ariellka.masterflow.Client
import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.NetworkException
import com.ariellka.masterflow.feature.clients.domain.ObserveClientsUseCase
import com.ariellka.masterflow.feature.clients.domain.RefreshClientsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ClientsUiState(
    val clients: List<Client> = emptyList(),
    val appointmentCounts: Map<Int, Int> = emptyMap(),
    val searchQuery: String = "",
    val lastSuccessfulSync: Long? = null,
    val refreshing: Boolean = false,
    val error: NetworkError? = null,
    val retryAt: Long? = null
) {
    val failed: Boolean get() = error != null
}

@HiltViewModel
class ClientsViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val refreshClients: RefreshClientsUseCase,
    observeClients: ObserveClientsUseCase
) : ViewModel() {
    private data class RefreshState(val refreshing: Boolean = false, val error: NetworkError? = null, val retryAt: Long? = null)
    private val query = savedStateHandle.getStateFlow("clients_query", "")
    private val refreshState = MutableStateFlow(RefreshState())
    private var refreshJob: Job? = null
    val uiState = combine(observeClients(query), query, refreshState) { directory, text, refresh ->
        ClientsUiState(directory.clients, directory.appointmentCounts, text, directory.lastSuccessfulSync,
            refresh.refreshing, refresh.error, refresh.retryAt)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ClientsUiState(searchQuery = query.value))

    fun updateQuery(text: String) { savedStateHandle["clients_query"] = text }

    fun refresh(force: Boolean = true) {
        if (refreshJob?.isActive == true) return
        if ((refreshState.value.retryAt ?: 0) > System.currentTimeMillis()) return
        val reauthorize = refreshState.value.error == NetworkError.Unauthorized
        refreshJob = viewModelScope.launch {
            refreshState.value = RefreshState(refreshing = true)
            try {
                refreshClients(force, reauthorize)
                refreshState.value = RefreshState()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val failure = (error as? NetworkException)?.error ?: NetworkError.Connection
                val retryAt = (failure as? NetworkError.RateLimited)?.let {
                    val now = System.currentTimeMillis()
                    now + it.retryAfterMillis.coerceIn(0, Long.MAX_VALUE - now)
                }
                refreshState.value = RefreshState(error = failure, retryAt = retryAt)
            }
        }
    }
}
