package com.ariellka.masterflow.data.repository

import com.ariellka.masterflow.data.local.AppointmentLocalDataSource
import com.ariellka.masterflow.data.local.AppointmentSnapshot
import com.ariellka.masterflow.data.remote.AppointmentDataSource

import com.ariellka.masterflow.model.Appointment
import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.NetworkException

import java.time.Clock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class AppointmentPage(
    val items: List<Appointment>,
    val nextCursor: String?,
    val dayCount: Int,
    val dayRevenue: Int,
    val nextAppointment: Appointment?,
    val dayPreview: List<Appointment>
)

class AppointmentRepository(
    private val source: AppointmentDataSource,
    private val local: AppointmentLocalDataSource,
    private val clock: Clock = Clock.systemUTC(),
    val cacheMaxAgeMillis: Long = CACHE_MAX_AGE_MILLIS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val syncMutex: Mutex = Mutex()
) {
    val snapshots = local.observe()

    fun isStale(snapshot: AppointmentSnapshot): Boolean {
        val updatedAt = snapshot.lastSuccessfulSync ?: return true
        val age = clock.millis() - updatedAt
        return age < 0 || age >= cacheMaxAgeMillis
    }

    suspend fun refresh(force: Boolean = true, requestedAt: Long? = null,
        onProgress: suspend (Int) -> Unit = {}) = withContext(ioDispatcher) { syncMutex.withLock {
        val saved = snapshots.first()
        if (requestedAt != null && saved.lastSuccessfulSync != null && saved.lastSuccessfulSync >= requestedAt) {
            onProgress(100)
            return@withLock
        }
        if (!force && !isStale(snapshots.first())) return@withLock
        onProgress(5)
        coroutineScope {
            //val blaBlaJob = launch { }
            val records = async {
                val all = mutableListOf<Appointment>()
                val visitedCursors = mutableSetOf<String?>()
                var cursor: String? = null
                do {
                    currentCoroutineContext().ensureActive()
                    if (!visitedCursors.add(cursor)) throw NetworkException(NetworkError.InvalidData)
                    val page = source.page("", 0, cursor)
                    all.addAll(page.items)
                    onProgress(if (page.dayCount == 0) 80 else (all.size.toLong() * 80 / page.dayCount).toInt().coerceIn(5, 80))
                    cursor = page.nextCursor
                } while (cursor != null)
                if (all.map { it.id }.distinct().size != all.size) throw NetworkException(NetworkError.InvalidData)
                all
            }
            val serviceCatalog = async { source.services() }
            val clientCatalog = async { source.clients() }
            // Сначала полностью получаем сеть, затем атомарно заменяем локальный каталог.
            val loadedRecords = records.await()
            val loadedServices = serviceCatalog.await()
            val loadedClients = clientCatalog.await()
            onProgress(90)
            local.replace(loadedRecords, loadedServices, loadedClients, clock.millis())
            onProgress(100)
        }
    }

    }

    suspend fun authorize() = withContext(ioDispatcher) { source.authorize() }

    companion object {
        const val CACHE_MAX_AGE_MILLIS = 60_000L
    }
}
