package com.ariellka.masterflow.data.repository

import com.ariellka.masterflow.data.repository.AppointmentRepository
import com.ariellka.masterflow.data.repository.ScheduleEditorRepository
import com.ariellka.masterflow.feature.clients.domain.ClientDirectory
import com.ariellka.masterflow.feature.clients.domain.ClientRepository
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

class RoomClientRepository @Inject constructor(private val repository: AppointmentRepository,
    private val editor: ScheduleEditorRepository) : ClientRepository {
    override suspend fun addClient(name: String, phone: String, email: String, notes: String, requestId: String) =
        editor.addClient(name, phone, email, notes, requestId)

    override fun observeClients() = repository.snapshots.map { snapshot ->
        ClientDirectory(snapshot.clients, snapshot.appointments.groupingBy { it.clientId }.eachCount(),
            snapshot.lastSuccessfulSync)
    }.flowOn(Dispatchers.Default)

    override suspend fun refresh(force: Boolean, reauthorize: Boolean) {
        if (reauthorize) repository.authorize()
        repository.refresh(force)
    }
}
