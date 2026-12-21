package com.ariellka.masterflow

import com.ariellka.masterflow.model.Appointment
import com.ariellka.masterflow.model.Service

import com.ariellka.masterflow.data.remote.AppointmentRemoteDataSource
import com.ariellka.masterflow.data.remote.NetworkClient
import com.ariellka.masterflow.data.remote.SessionToken
import com.ariellka.masterflow.data.remote.retryAfterMillis

import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AppointmentRemoteDataSourceTest {
    private val server = MockWebServer()
    private val token = SessionToken().apply { value = "test-token" }
    private val client = OkHttpClient.Builder().retryOnConnectionFailure(false)
        .readTimeout(2, TimeUnit.SECONDS).callTimeout(3, TimeUnit.SECONDS).build()
    private lateinit var source: AppointmentRemoteDataSource
    private val record = """{"id":42,"clientName":"Анна К.","serviceName":"Услуга","startTime":"16:30","durationMinutes":60,"price":3}"""

    @Before fun setUp() {
        server.start()
        source = NetworkClient.create(server.url("/api/").toString(), token, client)
    }

    @After fun tearDown() {
        server.shutdown()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    private fun page(next: String? = null) = """{
        "items":[$record],"nextCursor":${next?.let { "\"$it\"" } ?: "null"},
        "dayCount":8,"dayRevenue":24,"nextAppointment":$record,"dayPreview":[$record],"extraField":true
    }"""

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private suspend fun failure(block: suspend () -> Unit): NetworkError {
        try {
            block()
            fail("Expected a network failure")
        } catch (error: NetworkException) {
            assertNull(error.message)
            return error.error
        }
        error("Unreachable")
    }

    @Test fun requestContainsMethodPathQueriesAndAuthorizationAndMapsDto() = runBlocking {
        server.enqueue(json(page()))
        val result = source.page("Анна К.", 1, null)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("GET", request.method)
        assertEquals("/api/appointments", request.requestUrl!!.encodedPath)
        assertEquals("Анна К.", request.requestUrl!!.queryParameter("q"))
        assertEquals("1", request.requestUrl!!.queryParameter("serviceId"))
        assertEquals("3", request.requestUrl!!.queryParameter("limit"))
        assertNull(request.requestUrl!!.queryParameter("cursor"))
        assertEquals("Bearer test-token", request.getHeader("Authorization"))
        assertEquals("application/json", request.getHeader("Accept"))
        assertEquals(Appointment(42, "Анна К.", "Услуга", LocalTime.of(16, 30), 60, 3), result.items.single())
        assertEquals(8, result.dayCount)
        assertEquals(24, result.dayRevenue)
    }

    @Test fun servicesAndDetailUseTheirOwnEndpoints() = runBlocking {
        server.enqueue(json("""[{"id":1,"name":"Услуга"}]"""))
        assertEquals(listOf(Service(1, "Услуга")), source.services())
        assertEquals("/api/services", server.takeRequest().path)
        server.enqueue(json(record))
        assertEquals(42, source.appointment(42).id)
        assertEquals("/api/appointments/42", server.takeRequest().path)
        server.enqueue(json("""[{"id":1,"name":"Анна К.","phone":"123","email":"anna@example.com","notes":"Напомнить"}]"""))
        assertEquals(Client(1, "Анна К.", "123", "anna@example.com", "Напомнить"), source.clients().single())
        assertEquals("/api/clients", server.takeRequest().path)
    }

    @Test fun sessionIsObtainedWithPostWithoutAnOldToken() = runBlocking {
        token.value = null
        server.enqueue(json("""{"token":"new-token"}"""))
        server.enqueue(json(page()))
        source.page("", 0, null)
        val login = server.takeRequest()
        assertEquals("POST", login.method)
        assertEquals("/api/session", login.path)
        assertNull(login.getHeader("Authorization"))
        assertEquals("Bearer new-token", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun unauthorizedNotFoundConflictAndServerErrorsKeepTheirMeaning() = runBlocking {
        val cases = listOf(401 to NetworkError.Unauthorized, 404 to NetworkError.NotFound,
            409 to NetworkError.Conflict("schedule_changed"), 500 to NetworkError.Server(500),
            418 to NetworkError.Unexpected(418))
        for ((code, expected) in cases) {
            server.enqueue(json("""{"code":"schedule_changed","message":"private server details"}""").setResponseCode(code))
            assertEquals(expected, failure { source.page("", 0, null) })
        }
        assertEquals(cases.size, server.requestCount)
    }

    @Test fun emptyHtmlAndMalformedErrorBodiesDoNotHideHttpStatus() = runBlocking {
        for (body in listOf("", "<html>proxy failure</html>", "{broken", "x".repeat(10_000))) {
            server.enqueue(MockResponse().setResponseCode(409).setBody(body))
            assertEquals(NetworkError.Conflict(null), failure { source.page("", 0, null) })
        }
    }

    @Test fun rateLimitUsesRetryAfterAndDoesNotRetryAutomatically() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "7"))
        assertEquals(NetworkError.RateLimited(7_000), failure { source.page("", 0, null) })
        assertEquals(1, server.requestCount)
    }

    @Test fun retryAfterSupportsHttpDateAndSafeFallback() {
        val clock = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC)
        assertEquals(10_000, retryAfterMillis("Mon, 30 Nov 2026 12:00:10 GMT", clock))
        assertEquals(5_000, retryAfterMillis(null, clock))
        assertEquals(5_000, retryAfterMillis("wrong", clock))
        assertEquals(1_000, retryAfterMillis("-1", clock))
    }

    @Test fun malformedJsonAndInvalidDomainFieldsBecomeSafeDataErrors() = runBlocking {
        for (body in listOf("{", "{}", page().replace("16:30", "99:99"), page().replace("\"price\":3", "\"price\":-1"))) {
            server.enqueue(json(body))
            assertEquals(NetworkError.InvalidData, failure { source.page("", 0, null) })
        }
    }

    @Test fun readTimeoutCompletesWithoutCrashing() = runBlocking {
        val fastClient = client.newBuilder().readTimeout(100, TimeUnit.MILLISECONDS)
            .callTimeout(200, TimeUnit.MILLISECONDS).build()
        val fastSource = NetworkClient.create(server.url("/api/").toString(), token, fastClient)
        server.enqueue(json(page()).setBodyDelay(1, TimeUnit.SECONDS))
        assertEquals(NetworkError.Timeout, failure { fastSource.page("", 0, null) })
        assertEquals(1, server.requestCount)
    }

    @Test fun transientGetFailureIsRetriedAndCanRecover() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(json(page()))
        assertEquals(42, source.page("", 0, null).items.single().id)
        assertEquals(2, server.requestCount)
    }

    @Test fun automaticRetriesHaveABoundAndDoNotRetryPost() = runBlocking {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(502)) }
        assertEquals(NetworkError.Server(502), failure { source.page("", 0, null) })
        assertEquals(3, server.requestCount)
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(NetworkError.Server(503), failure { source.authorize() })
        assertEquals(4, server.requestCount)
        assertEquals("GET", server.takeRequest().method)
        server.takeRequest()
        server.takeRequest()
        assertEquals("POST", server.takeRequest().method)
    }

    @Test fun cancellingCoroutineCancelsHttpCallWithoutRetryOrOrdinaryError() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        var ordinaryError = false
        val job = launch(Dispatchers.Default) {
            try { source.page("old", 0, null) }
            catch (error: NetworkException) { ordinaryError = true }
        }
        assertNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        job.cancelAndJoin()
        withTimeout(2_000) { while (client.dispatcher.runningCallsCount() != 0) delay(10) }
        assertTrue(job.isCancelled)
        assertFalse(ordinaryError)
        assertEquals(1, server.requestCount)
    }

    @Test fun nextPageUsesServerCursorAndKeepsSearchParameters() = runBlocking {
        server.enqueue(json(page("next-page")))
        server.enqueue(json(page()))
        val first = source.page("Анна", 2, null)
        val next = source.page("Анна", 2, first.nextCursor)
        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("next-page", request.requestUrl!!.queryParameter("cursor"))
        assertEquals("Анна", request.requestUrl!!.queryParameter("q"))
        assertEquals("2", request.requestUrl!!.queryParameter("serviceId"))
        assertNull(next.nextCursor)
    }
}
