package com.ariellka.masterflow

import com.ariellka.masterflow.feature.clients.domain.ClientDirectory
import com.ariellka.masterflow.feature.clients.domain.ClientRepository
import com.ariellka.masterflow.feature.clients.domain.CreateClientUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CreateClientUseCaseTest {
    private class Repository : ClientRepository {
        val response = CompletableDeferred<Int>()
        val requests = mutableListOf<List<String>>()
        override fun observeClients() = flowOf(ClientDirectory())
        override suspend fun refresh(force: Boolean, reauthorize: Boolean) = Unit
        override suspend fun addClient(name: String, phone: String, email: String, notes: String, requestId: String): Int {
            requests += listOf(name, phone, email, notes, requestId)
            return response.await()
        }
    }

    @Test fun creationWaitsForRepositoryAndReturnsCreatedId() = runTest(StandardTestDispatcher()) {
        val repository = Repository()
        val create = CreateClientUseCase(repository)
        val result = async { create("Анна", "+79001234567", "anna@example.com", "Первый визит", "request-1") }

        runCurrent()
        assertFalse(result.isCompleted)
        assertEquals(listOf(listOf("Анна", "+79001234567", "anna@example.com", "Первый визит", "request-1")), repository.requests)

        repository.response.complete(42)
        runCurrent()
        assertEquals(42, result.await())
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test fun serverFailureIsReturnedToCallerWithoutRepeatingCreation() = runTest(StandardTestDispatcher()) {
        val repository = Repository()
        val create = CreateClientUseCase(repository)
        val result = async { runCatching { create("Анна", "", "", "", "request-2") } }
        val error = NetworkException(NetworkError.Server(503))

        runCurrent()
        repository.response.completeExceptionally(error)
        runCurrent()

        assertSame(error, result.await().exceptionOrNull())
        assertEquals(1, repository.requests.size)
    }
}
