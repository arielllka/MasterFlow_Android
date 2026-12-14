package com.ariellka.masterflow.feature.clients.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ariellka.masterflow.Client
import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.NetworkException
import com.ariellka.masterflow.feature.clients.domain.ObserveClientsUseCase
import com.ariellka.masterflow.feature.clients.domain.RefreshClientsUseCase
import com.ariellka.masterflow.feature.clients.domain.ExportClientsUseCase
import com.ariellka.masterflow.feature.clients.domain.ClientExport
import com.ariellka.masterflow.feature.clients.domain.CreateClientUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ClientsUiState(
    val clients: List<Client> = emptyList(),
    val appointmentCounts: Map<Int, Int> = emptyMap(),
    val searchQuery: String = "",
    val lastSuccessfulSync: Long? = null,
    val refreshing: Boolean = false,
    val error: NetworkError? = null,
    val retryAt: Long? = null,
    val exporting: Boolean = false,
    val exportFailed: Boolean = false,
    val pendingExport: ClientExport? = null,
    val creating: Boolean = false,
    val createFailed: Boolean = false,
    val createdClientId: Int? = null
) {
    val failed: Boolean get() = error != null
}

@HiltViewModel
class ClientsViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val refreshClients: RefreshClientsUseCase,
    private val exportClients: ExportClientsUseCase,
    private val createClient: CreateClientUseCase,
    observeClients: ObserveClientsUseCase
) : ViewModel() {
    private data class RefreshState(val refreshing: Boolean = false, val error: NetworkError? = null, val retryAt: Long? = null,
        val exporting: Boolean = false, val exportFailed: Boolean = false, val pendingExport: ClientExport? = null,
        val creating: Boolean = false, val createFailed: Boolean = false, val createdClientId: Int? = null)
    private val query = savedStateHandle.getStateFlow("clients_query", "")
    private val refreshState = MutableStateFlow(RefreshState())
    private var refreshJob: Job? = null
    val uiState = combine(observeClients(query), query, refreshState) { directory, text, refresh ->
        ClientsUiState(directory.clients, directory.appointmentCounts, text, directory.lastSuccessfulSync,
            refresh.refreshing, refresh.error, refresh.retryAt, refresh.exporting, refresh.exportFailed, refresh.pendingExport,
            refresh.creating, refresh.createFailed, refresh.createdClientId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ClientsUiState(searchQuery = query.value))

    fun updateQuery(text: String) { savedStateHandle["clients_query"] = text }

    fun addClient(name: String, phone: String, email: String, notes: String) {
        if (refreshState.value.creating) return
        refreshState.update { it.copy(creating = true, createFailed = false) }
        viewModelScope.launch {
            try {
                val payload = listOf(name, phone, email, notes).joinToString("|") { "${it.length}:$it" }
                if (savedStateHandle.get<String>("client_payload") != payload) {
                    savedStateHandle["client_payload"] = payload
                    savedStateHandle["client_request"] = UUID.randomUUID().toString()
                }
                val id = createClient(name, phone, email, notes, checkNotNull(savedStateHandle["client_request"]))
                savedStateHandle.remove<String>("client_payload")
                savedStateHandle.remove<String>("client_request")
                updateQuery("")
                refreshState.update { it.copy(creating = false, createdClientId = id, error = null, retryAt = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                refreshState.update { it.copy(creating = false, createFailed = true) }
            }
        }
    }

    fun clientCreationHandled() {
        refreshState.update { it.copy(createdClientId = null, createFailed = false) }
    }

    fun refresh(force: Boolean = true) {
        if (refreshJob?.isActive == true) return
        if ((refreshState.value.retryAt ?: 0) > System.currentTimeMillis()) return
        val reauthorize = refreshState.value.error == NetworkError.Unauthorized
        refreshJob = viewModelScope.launch {
            refreshState.update { it.copy(refreshing = true, error = null, retryAt = null) }
            try {
                refreshClients(force, reauthorize)
                refreshState.update { it.copy(refreshing = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val failure = (error as? NetworkException)?.error ?: NetworkError.Connection
                val retryAt = (failure as? NetworkError.RateLimited)?.let {
                    val now = System.currentTimeMillis()
                    now + it.retryAfterMillis.coerceIn(0, Long.MAX_VALUE - now)
                }
                refreshState.update { it.copy(refreshing = false, error = failure, retryAt = retryAt) }
            }
        }
    }

    fun shareClients(columns: List<String>) {
        val clients = uiState.value.clients
        if (clients.isEmpty() || refreshState.value.exporting) return
        refreshState.update { it.copy(exporting = true, exportFailed = false) }
        viewModelScope.launch {
            try {
                val file = exportClients(clients, columns)
                refreshState.update { it.copy(exporting = false, pendingExport = file) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                refreshState.update { it.copy(exporting = false, exportFailed = true) }
            }
        }
    }

    fun exportHandled(uri: String, failed: Boolean = false) {
        refreshState.update { if (it.pendingExport?.uri == uri) it.copy(pendingExport = null, exportFailed = failed) else it }
    }
}
