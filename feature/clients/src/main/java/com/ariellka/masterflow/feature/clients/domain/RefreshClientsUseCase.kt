package com.ariellka.masterflow.feature.clients.domain

import javax.inject.Inject

class RefreshClientsUseCase @Inject constructor(private val repository: ClientRepository) {
    suspend operator fun invoke(force: Boolean, reauthorize: Boolean) {
        repository.refresh(force || reauthorize, reauthorize)
    }
}
