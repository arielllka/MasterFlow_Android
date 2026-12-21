package com.ariellka.masterflow

import com.ariellka.masterflow.model.Appointment
import com.ariellka.masterflow.model.Service

import com.ariellka.masterflow.data.local.AppointmentLocalDataSource
import com.ariellka.masterflow.data.local.AppointmentSnapshot

import kotlinx.coroutines.flow.MutableStateFlow

class MemoryLocalDataSource(initial: AppointmentSnapshot = AppointmentSnapshot()) : AppointmentLocalDataSource {
    val state = MutableStateFlow(initial)
    override fun observe() = state
    override suspend fun replace(
        appointments: List<Appointment>, services: List<Service>, clients: List<Client>, synchronizedAt: Long
    ) {
        state.value = AppointmentSnapshot(appointments.sortedWith(compareBy({ it.startTime }, { it.id })),
            services, clients, synchronizedAt)
    }
}
