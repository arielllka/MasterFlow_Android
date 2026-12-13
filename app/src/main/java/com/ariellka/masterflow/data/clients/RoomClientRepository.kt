package com.ariellka.masterflow.data.clients

import com.ariellka.masterflow.data.AppointmentRepository
import com.ariellka.masterflow.feature.clients.domain.ClientDirectory
import com.ariellka.masterflow.feature.clients.domain.ClientRepository
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

class RoomClientRepository @Inject constructor(private val repository: AppointmentRepository) : ClientRepository {
    override fun observeClients() = repository.snapshots.map { snapshot ->
        ClientDirectory(snapshot.clients, snapshot.appointments.groupingBy { it.clientId }.eachCount(),
            snapshot.lastSuccessfulSync)
    }.flowOn(Dispatchers.Default)

    override suspend fun refresh(force: Boolean, reauthorize: Boolean) {
        if (reauthorize) repository.authorize()
        repository.refresh(force)
    }
}
