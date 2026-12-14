package com.ariellka.masterflow.feature.clients.domain

import javax.inject.Inject

class CreateClientUseCase @Inject constructor(private val repository: ClientRepository) {
    suspend operator fun invoke(name: String, phone: String, email: String, notes: String, requestId: String): Int =
        repository.addClient(name, phone, email, notes, requestId)
}
