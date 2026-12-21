package com.ariellka.masterflow.data.remote

import com.ariellka.masterflow.data.repository.AppointmentPage

import com.ariellka.masterflow.model.Appointment
import com.ariellka.masterflow.Client
import com.ariellka.masterflow.model.Service
import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.NetworkException

import java.io.IOException
import java.io.InterruptedIOException
import java.time.Clock
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import okhttp3.ResponseBody
import retrofit2.Response

interface AppointmentDataSource {
    suspend fun page(query: String, serviceId: Int, cursor: String?): AppointmentPage
    suspend fun services(): List<Service>
    suspend fun clients(): List<Client>
    suspend fun appointment(id: Int): Appointment
    suspend fun authorize()
}

class AppointmentRemoteDataSource(
    private val api: AppointmentApi,
    private val token: SessionToken,
    private val clock: Clock = Clock.systemUTC(),
    private val retryDelayMillis: Long = 250,
    private val maxGetRetries: Int = 2,
    private val canAccessNetwork: () -> Boolean = { true },
    private val prepareRequest: suspend () -> Unit = {}
) : AppointmentDataSource {
    private val sessionMutex = Mutex()

    override suspend fun authorize() = sessionMutex.withLock {
        token.value = request(retryGet = false) { api.authorize() }.token.also {
            if (it.isBlank()) throw NetworkException(NetworkError.InvalidData)
        }
    }

    private suspend fun ensureSession() {
        sessionMutex.withLock {
            if (token.value == null) {
                val session = request(retryGet = false) { api.authorize() }
                if (session.token.isBlank()) throw NetworkException(NetworkError.InvalidData)
                token.value = session.token
            }
        }
    }

    override suspend fun page(query: String, serviceId: Int, cursor: String?): AppointmentPage {
        ensureSession()
        return mapData { request { api.appointments(query, serviceId.takeIf { it != 0 }, cursor, 3) }.toDomain() }
    }

    override suspend fun services(): List<Service> {
        ensureSession()
        return mapData { request { api.services() }.map { it.toDomain() } }
    }

    override suspend fun clients(): List<Client> {
        ensureSession()
        return mapData { request { api.clients() }.map { it.toDomain() } }
    }

    override suspend fun appointment(id: Int): Appointment {
        ensureSession()
        return mapData { request { api.appointment(id) }.toDomain() }
    }

    suspend fun createClient(client: CreateClientDto, requestId: String): Client = write {
        api.createClient(client, requestId)
    }.toDomain()

    suspend fun createAppointment(appointment: CreateAppointmentDto, requestId: String): Appointment = write {
        api.createAppointment(appointment, requestId)
    }.toDomain()

    suspend fun scheduleReport(): ResponseBody {
        ensureSession()
        return try {
            request { api.scheduleReport() }
        } catch (error: NetworkException) {
            if (error.error != NetworkError.Unauthorized) throw error
            authorize()
            request { api.scheduleReport() }
        }
    }

    private suspend fun <T> write(call: suspend () -> Response<T>): T {
        ensureSession()
        return try {
            request(retryGet = false, call = call)
        } catch (error: NetworkException) {
            if (error.error != NetworkError.Unauthorized) throw error
            authorize()
            request(retryGet = false, call = call)
        }
    }

    private suspend fun <T> mapData(block: suspend () -> T): T = try {
        block()
    } catch (error: IllegalArgumentException) {
        throw NetworkException(NetworkError.InvalidData)
    } catch (error: java.time.DateTimeException) {
        throw NetworkException(NetworkError.InvalidData)
    }

    private suspend fun <T> request(retryGet: Boolean = true, call: suspend () -> Response<T>): T =
        withContext(Dispatchers.IO) { executeRequest(retryGet, call) }

    private suspend fun <T> executeRequest(retryGet: Boolean, call: suspend () -> Response<T>): T {
        var retries = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            prepareRequest()
            if (!canAccessNetwork()) throw NetworkException(NetworkError.LocalNetworkPermissionRequired)
            val response = try {
                call()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: SerializationException) {
                throw NetworkException(NetworkError.InvalidData)
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                if (retryGet && error !is InterruptedIOException && retries < maxGetRetries) {
                    delay(retryDelayMillis * (1L shl retries++))
                    continue
                }
                throw NetworkException(if (error is InterruptedIOException) NetworkError.Timeout else NetworkError.Connection, error)
            }
            if (response.isSuccessful) return response.body() ?: throw NetworkException(NetworkError.InvalidData)
            val error = runCatching { response.errorBody()?.use { body ->
                val source = body.source()
                source.request(4097)
                if (source.buffer.size in 1..4096) {
                    NetworkClient.json.decodeFromString<ApiErrorDto>(source.readUtf8())
                } else null
            } }.getOrNull()
            currentCoroutineContext().ensureActive()
            if (retryGet && response.code() in listOf(502, 503, 504) && retries < maxGetRetries) {
                delay(retryDelayMillis * (1L shl retries++))
                continue
            }
            throw NetworkException(when (response.code()) {
                401 -> NetworkError.Unauthorized
                404 -> NetworkError.NotFound
                409 -> NetworkError.Conflict(error?.code)
                429 -> NetworkError.RateLimited(retryAfterMillis(response.headers()["Retry-After"], clock))
                in 500..599 -> NetworkError.Server(response.code())
                else -> NetworkError.Unexpected(response.code())
            })
        }
    }

    private companion object {
        const val MAX_RETRIES = 2
    }
}

internal fun retryAfterMillis(header: String?, clock: Clock): Long {
    header?.trim()?.toLongOrNull()?.let { seconds ->
        return seconds.coerceIn(1, Long.MAX_VALUE / 1000) * 1000
    }
    return runCatching {
        Duration.between(clock.instant(), ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant())
            .toMillis().coerceAtLeast(1000)
    }.getOrDefault(5_000)
}
