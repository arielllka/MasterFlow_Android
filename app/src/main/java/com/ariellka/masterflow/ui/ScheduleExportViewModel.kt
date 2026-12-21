package com.ariellka.masterflow.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.NetworkException
import com.ariellka.masterflow.data.repository.ScheduleReportRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ScheduleExportState(
    val downloading: Boolean = false,
    val uri: String? = null,
    val error: NetworkError? = null,
    val fileError: Boolean = false,
    val retryAt: Long? = null
)

@HiltViewModel
class ScheduleExportViewModel @Inject constructor(private val repository: ScheduleReportRepository) : ViewModel() {
    private val state = MutableStateFlow(ScheduleExportState())
    val uiState = state.asStateFlow()
    private var job: Job? = null

    fun download() {
        if (state.value.downloading || state.value.uri != null) return
        if ((state.value.retryAt ?: 0) > System.currentTimeMillis()) return
        state.value = ScheduleExportState(downloading = true)
        job = viewModelScope.launch {
            try {
                val uri = repository.download()
                state.update { it.copy(uri = uri) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: NetworkException) {
                val retryAt = (error.error as? NetworkError.RateLimited)?.let {
                    val now = System.currentTimeMillis()
                    now + it.retryAfterMillis.coerceIn(0, Long.MAX_VALUE - now)
                }
                state.update { it.copy(error = error.error, retryAt = retryAt) }
            } catch (_: Exception) {
                state.update { it.copy(fileError = true) }
            } finally {
                state.update { it.copy(downloading = false) }
            }
        }
    }

    fun cancel() { job?.cancel() }

    fun handled(uri: String, failed: Boolean = false) {
        state.update { if (it.uri == uri) it.copy(uri = null, fileError = failed) else it }
    }
}