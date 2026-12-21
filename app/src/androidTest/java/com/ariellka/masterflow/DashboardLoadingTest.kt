package com.ariellka.masterflow

import com.ariellka.masterflow.data.defaults.appointments

import com.ariellka.masterflow.model.Appointment
import com.ariellka.masterflow.model.Service
import com.ariellka.masterflow.ui.DashboardStatus
import com.ariellka.masterflow.ui.DashboardUiState
import com.ariellka.masterflow.ui.DashboardViewModel

import com.ariellka.masterflow.data.remote.AppointmentDataSource
import com.ariellka.masterflow.data.local.AppointmentLocalDataSource
import com.ariellka.masterflow.data.repository.AppointmentPage
import com.ariellka.masterflow.data.repository.AppointmentRepository
import com.ariellka.masterflow.data.local.AppointmentSnapshot

import android.os.SystemClock
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DashboardLoadingTest {
    private val store = ViewModelStore()
    private var modelId = 0

    @After fun tearDown() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { store.clear() }
    }

    private fun model(timeout: Long = 10_000, loader: suspend () -> List<Appointment>): DashboardViewModel {
        val state = kotlinx.coroutines.flow.MutableStateFlow(AppointmentSnapshot())
        val local = object : AppointmentLocalDataSource {
            override fun observe() = state
            override suspend fun replace(appointments: List<Appointment>, services: List<Service>, clients: List<Client>, synchronizedAt: Long) {
                state.value = AppointmentSnapshot(appointments, services, clients, synchronizedAt)
            }
        }
        val remote = object : AppointmentDataSource {
            override suspend fun page(query: String, serviceId: Int, cursor: String?): AppointmentPage {
                val records = loader()
                return AppointmentPage(records, null, records.size, records.sumOf { it.price }, records.firstOrNull(), records)
            }
            override suspend fun services() = com.ariellka.masterflow.model.services
            override suspend fun clients() = emptyList<Client>()
            override suspend fun appointment(id: Int) = loader().first { it.id == id }
            override suspend fun authorize() {}
        }
        return DashboardViewModel(repository = AppointmentRepository(remote, local), timeoutMillis = timeout)
    }

    private fun start(model: DashboardViewModel) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            store.put("loading-${modelId++}", model)
            model.viewModelScope.launch { model.uiState.collect {} }
            model.refresh()
        }
    }

    private fun awaitResult(model: DashboardViewModel, expected: DashboardStatus): DashboardUiState {
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (model.uiState.value.status != expected && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(20)
        }
        return model.uiState.value
    }

    @Test fun successfulEmptyResultBecomesEmpty() {
        val model = model { emptyList() }
        start(model)
        assertEquals(DashboardStatus.EMPTY, awaitResult(model, DashboardStatus.EMPTY).status)
    }

    @Test fun slowLoadTimesOutAndRetryCanRecover() {
        var slow = true
        val model = model(timeout = 200) { if (slow) delay(5_000); appointments }
        start(model)
        val failure = awaitResult(model, DashboardStatus.OFFLINE)
        assertEquals(DashboardStatus.OFFLINE, failure.status)
        assertTrue(failure.timedOut)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { slow = false; model.refresh() }
        assertEquals(DashboardStatus.CONTENT, awaitResult(model, DashboardStatus.CONTENT).status)
    }

    @Test fun failedLoadBecomesError() {
        val model = model { throw NetworkException(NetworkError.Server(500)) }
        start(model)
        val failure = awaitResult(model, DashboardStatus.ERROR)
        assertEquals(DashboardStatus.ERROR, failure.status)
        assertTrue(!failure.timedOut)
    }
}
