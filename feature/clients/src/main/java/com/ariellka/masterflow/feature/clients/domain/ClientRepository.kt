package com.ariellka.masterflow.feature.clients.domain

import com.ariellka.masterflow.Client
import kotlinx.coroutines.flow.Flow

data class ClientDirectory(
    val clients: List<Client> = emptyList(),
    val appointmentCounts: Map<Int, Int> = emptyMap(),
    val lastSuccessfulSync: Long? = null
)

interface ClientRepository {
    fun observeClients(): Flow<ClientDirectory>
    suspend fun refresh(force: Boolean, reauthorize: Boolean = false)
    suspend fun addClient(name: String, phone: String, email: String, notes: String, requestId: String): Int
}
