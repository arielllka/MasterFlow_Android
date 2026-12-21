package com.ariellka.masterflow.ui

import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.NetworkException

import androidx.lifecycle.ViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ariellka.masterflow.data.repository.AppointmentRepository
import com.ariellka.masterflow.data.local.AppointmentSnapshot
import com.ariellka.masterflow.data.repository.ScheduleEditorRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppointmentSaveError { INVALID, CONFLICT, CONNECTION, FAILED }

data class AppointmentEditorState(
    val snapshot: AppointmentSnapshot = AppointmentSnapshot(),
    val saving: Boolean = false,
    val error: AppointmentSaveError? = null,
    val savedId: Int? = null,
    val creatingClient: Boolean = false,
    val clientFailed: Boolean = false,
    val createdClientId: Int? = null
)

@HiltViewModel
class NewAppointmentViewModel @Inject constructor(repository: AppointmentRepository,
    private val editor: ScheduleEditorRepository, private val savedStateHandle: SavedStateHandle) : ViewModel() {
    private val operation = MutableStateFlow(AppointmentEditorState())
    val uiState = combine(repository.snapshots, operation) { snapshot, state -> state.copy(snapshot = snapshot) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppointmentEditorState())

    fun save(clientId: Int, service: String, time: String, duration: String, price: String) {
        if (operation.value.saving || operation.value.savedId != null) return
        operation.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val id = editor.addAppointment(clientId, service, time.trim(),
                    duration.toIntOrNull() ?: throw IllegalArgumentException(),
                    price.toIntOrNull() ?: throw IllegalArgumentException(),
                    requestId("appointment", listOf(clientId.toString(), service, time, duration, price)))
                operation.update { it.copy(saving = false, savedId = id) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val failure = when (error) {
                    is NetworkException -> when (error.error) {
                        is NetworkError.Conflict -> AppointmentSaveError.CONFLICT
                        NetworkError.Connection, NetworkError.Timeout -> AppointmentSaveError.CONNECTION
                        else -> AppointmentSaveError.FAILED
                    }
                    is IllegalArgumentException -> AppointmentSaveError.INVALID
                    else -> AppointmentSaveError.FAILED
                }
                operation.update { it.copy(saving = false, error = failure) }
            }
        }
    }

    fun addClient(name: String, phone: String, email: String, notes: String) {
        if (operation.value.creatingClient) return
        operation.update { it.copy(creatingClient = true, clientFailed = false) }
        viewModelScope.launch {
            try {
                val id = editor.addClient(name, phone, email, notes, requestId("client", listOf(name, phone, email, notes)))
                savedStateHandle.remove<String>("client_payload")
                savedStateHandle.remove<String>("client_request")
                operation.update { it.copy(creatingClient = false, createdClientId = id) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                operation.update { it.copy(creatingClient = false, clientFailed = true) }
            }
        }
    }

    fun clientCreationHandled() {
        operation.update { it.copy(createdClientId = null, clientFailed = false) }
    }

    private fun requestId(key: String, fields: List<String>): String {
        val payload = fields.joinToString("|") { "${it.length}:$it" }
        if (savedStateHandle.get<String>("${key}_payload") != payload) {
            savedStateHandle["${key}_payload"] = payload
            savedStateHandle["${key}_request"] = UUID.randomUUID().toString()
        }
        return checkNotNull(savedStateHandle["${key}_request"])
    }
}
