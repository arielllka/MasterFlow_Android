package com.ariellka.masterflow

import androidx.room.Room
import com.ariellka.masterflow.data.MasterFlowDatabase
import com.ariellka.masterflow.data.local.ClientEntity
import com.ariellka.masterflow.data.remote.NetworkClient
import com.ariellka.masterflow.data.remote.SessionToken
import com.ariellka.masterflow.data.repository.ScheduleEditorRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class ClientCreationRepositoryTest {
    private lateinit var db: MasterFlowDatabase
    private lateinit var server: MockWebServer
    private lateinit var repository: ScheduleEditorRepository
    private lateinit var client: OkHttpClient
    private val response = """{"id":42,"name":"Анна","phone":"+79001234567","email":"anna@example.com","notes":"Первый визит"}"""

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MasterFlowDatabase::class.java).build()
        server = MockWebServer().apply { start() }
        client = OkHttpClient.Builder().retryOnConnectionFailure(false)
            .callTimeout(3, TimeUnit.SECONDS).build()
        val remote = NetworkClient.create(server.url("/api/").toString(),
            SessionToken().apply { value = "test-token" }, client, maxGetRetries = 0)
        repository = ScheduleEditorRepository(db.appointmentDao(), remote, Mutex())
    }

    @After fun tearDown() {
        db.close()
        server.shutdown()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    private fun success() = MockResponse().setResponseCode(201)
        .setHeader("Content-Type", "application/json").setBody(response)

    @Test fun createdClientIsPostedAndSavedWithServerId() = runTest {
        server.enqueue(success())

        val id = repository.addClient(" Анна ", " +79001234567 ", "anna@example.com", " Первый визит ", "request-1")

        assertEquals(42, id)
        val request = checkNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals("POST", request.method)
        assertEquals("/api/clients", request.path)
        assertEquals("Bearer test-token", request.getHeader("Authorization"))
        assertEquals("request-1", request.getHeader("Idempotency-Key"))
        val body = NetworkClient.json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("Анна", body.getValue("name").jsonPrimitive.content)
        assertEquals("+79001234567", body.getValue("phone").jsonPrimitive.content)
        assertEquals("anna@example.com", body.getValue("email").jsonPrimitive.content)
        assertEquals("Первый визит", body.getValue("notes").jsonPrimitive.content)
        val cached = checkNotNull(db.appointmentDao().observeSchedule().first())
        assertEquals(listOf(ClientEntity(42, "Анна", "+79001234567", "anna@example.com", notes = "Первый визит")), cached.clients)
        assertEquals(1, server.requestCount)
    }

    @Test fun serverFailurePreservesClientsAndManualRetrySavesNewClient() = runTest {
        val existing = ClientEntity(7, "Мария", "", "")
        db.appointmentDao().cacheCreatedClient(existing)
        server.enqueue(MockResponse().setResponseCode(503)
            .setHeader("Content-Type", "application/json").setBody("""{"code":"unavailable"}"""))

        val error = runCatching { repository.addClient("Анна", "+79001234567", "anna@example.com", "Первый визит", "request-2") }.exceptionOrNull()

        assertEquals(NetworkError.Server(503), (error as NetworkException).error)
        assertEquals(listOf(existing), checkNotNull(db.appointmentDao().observeSchedule().first()).clients)
        assertEquals(1, server.requestCount)
        server.enqueue(success())
        assertEquals(42, repository.addClient("Анна", "+79001234567", "anna@example.com", "Первый визит", "request-2"))
        val cached = checkNotNull(db.appointmentDao().observeSchedule().first())
        assertEquals(setOf(7, 42), cached.clients.map { it.id }.toSet())
        val first = checkNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        val retry = checkNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals(first.body.readUtf8(), retry.body.readUtf8())
        assertEquals("request-2", retry.getHeader("Idempotency-Key"))
        assertEquals(2, server.requestCount)
    }
}
