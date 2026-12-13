package com.ariellka.masterflow.feature.clients.domain

import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

class ObserveClientsUseCase @Inject constructor(private val repository: ClientRepository) {
    @OptIn(FlowPreview::class)
    operator fun invoke(query: Flow<String>): Flow<ClientDirectory> = combine(
        repository.observeClients(), query.debounce(300).distinctUntilChanged()
    ) { directory, queryText ->
        val text = queryText.trim()
        val digits = text.filter(Char::isDigit)
        directory.copy(clients = directory.clients.filter { client ->
            text.isEmpty() || client.name.contains(text, ignoreCase = true) ||
                (text.none(Char::isLetter) && digits.isNotEmpty() && client.phone.filter(Char::isDigit).contains(digits))
        })
    }.flowOn(Dispatchers.Default)
}
