package com.ariellka.masterflow

import com.ariellka.masterflow.data.local.AppointmentDao

import com.ariellka.masterflow.background.BackgroundSyncEntity
import com.ariellka.masterflow.background.BackgroundSyncManager
import com.ariellka.masterflow.background.SyncNotifications
import com.ariellka.masterflow.background.SyncStatus
import com.ariellka.masterflow.background.toDomain
import com.ariellka.masterflow.data.local.toDomain
import com.ariellka.masterflow.data.remote.toDomain
import com.ariellka.masterflow.model.Appointment
import com.ariellka.masterflow.model.Service

import com.ariellka.masterflow.data.remote.AppointmentDataSource
import com.ariellka.masterflow.data.repository.AppointmentPage
import com.ariellka.masterflow.data.repository.AppointmentRepository
import com.ariellka.masterflow.data.local.BackgroundSyncDao
import com.ariellka.masterflow.data.MasterFlowDatabase
import com.ariellka.masterflow.data.local.RoomAppointmentLocalDataSource

import android.app.NotificationManager
import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class BackgroundSyncTest {
    private lateinit var context: Context
    private lateinit var db: MasterFlowDatabase
    private lateinit var dao: BackgroundSyncDao
    private lateinit var local: RoomAppointmentLocalDataSource
    private lateinit var repo: AppointmentRepository
    private val client = Client(1, "Анна", "123", "anna@example.com")
    private val service = Service(1, "Услуга")
    private val record = Appointment(1, client.name, service.name, LocalTime.of(14, 30), 60, 3, 1, 1)
    private var calls = 0
    private var error: NetworkError? = null
    private var slow = false
    private val entered = CompletableDeferred<Unit>()

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, MasterFlowDatabase::class.java).allowMainThreadQueries().build()
        dao = db.backgroundSyncDao()
        local = RoomAppointmentLocalDataSource(db.appointmentDao())
        repo = AppointmentRepository(object : AppointmentDataSource {
            override suspend fun page(query: String, serviceId: Int, cursor: String?): AppointmentPage {
                calls++
                entered.complete(Unit)
                if (slow) awaitCancellation()
                error?.let { throw NetworkException(it) }
                return AppointmentPage(listOf(record), null, 1, 3, record, listOf(record))
            }
            override suspend fun services() = listOf(service)
            override suspend fun clients() = listOf(client)
            override suspend fun appointment(id: Int) = record
            override suspend fun authorize() {}
        }, local)
    }

    @After fun tearDown() { db.close() }

    private fun worker(id: UUID = UUID.randomUUID(), attempt: Int = 0, requestedAt: Long = System.currentTimeMillis()): SyncWorker =
        TestListenableWorkerBuilder<SyncWorker>(context).setId(id).setRunAttemptCount(attempt)
            .setInputData(workDataOf(BackgroundSyncManager.CREATED_KEY to requestedAt))
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                    SyncWorker(appContext, workerParameters, repo, dao)
            }).build()

    @Test fun successSavesDataProgressAndResultNotification() = runBlocking {
        val work = worker()
        assertEquals(ListenableWorker.Result.success(), work.doWork())
        val operation = dao.find(work.id.toString())!!
        assertEquals(SyncStatus.SUCCEEDED, operation.status)
        assertEquals(100, operation.progress)
        assertEquals(1, operation.attempt)
        assertEquals(record, local.observe().first().appointments.single())
        assertTrue(SyncNotifications(context).showResult(operation.toDomain()))
        val notifications = context.getSystemService(NotificationManager::class.java)
        assertNotNull(notifications.getNotificationChannel(SyncNotifications.CHANNEL_ID))
        assertTrue(notifications.activeNotifications.any { it.id == SyncNotifications.NOTIFICATION_ID })
    }

    @Test fun temporaryFailureRetriesButStopsAfterThreeAttempts() = runBlocking {
        error = NetworkError.Server(500)
        val id = UUID.randomUUID()
        assertEquals(ListenableWorker.Result.retry(), worker(id).doWork())
        assertEquals(SyncStatus.RETRYING, dao.find(id.toString())!!.status)
        assertEquals(ListenableWorker.Result.failure(), worker(id, attempt = 2).doWork())
        val failed = dao.find(id.toString())!!
        assertEquals(SyncStatus.FAILED, failed.status)
        assertEquals(3, failed.attempt)
        assertTrue(failed.temporaryError)
        assertNull(local.observe().first().lastSuccessfulSync)
    }

    @Test fun permanentFailureDoesNotRetryOrDeleteTheCache() = runBlocking {
        local.replace(listOf(record), listOf(service), listOf(client), 1)
        error = NetworkError.Unauthorized
        val work = worker()
        assertEquals(ListenableWorker.Result.failure(), work.doWork())
        val operation = dao.find(work.id.toString())!!
        assertEquals("unauthorized", operation.errorCode)
        assertFalse(operation.temporaryError)
        assertEquals(record, local.observe().first().appointments.single())
        assertEquals(1, calls)
    }

    @Test fun rateLimitPersistsTheTimeBeforeManualRetryIsAllowed() = runBlocking {
        error = NetworkError.RateLimited(60_000)
        val before = System.currentTimeMillis()
        val work = worker()
        assertEquals(ListenableWorker.Result.failure(), work.doWork())
        val operation = dao.find(work.id.toString())!!
        assertEquals("rate_limited", operation.errorCode)
        assertTrue(operation.temporaryError)
        assertTrue(operation.retryNotBefore!! >= before + 60_000)
        assertEquals(1, calls)
    }

    @Test fun cancellationPropagatesWithoutBeingRecordedAsAFailure() = runBlocking {
        slow = true
        val work = worker()
        val job = launch { work.doWork(); fail("Cancellation must propagate") }
        withTimeout(5_000) { entered.await() }
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertNull(dao.find(work.id.toString())!!.errorCode)
        assertNull(local.observe().first().lastSuccessfulSync)
    }

    @Test fun restartAfterCacheCommitDoesNotDownloadTheSameUpdateAgain() = runBlocking {
        val requestedAt = System.currentTimeMillis() - 10
        repo.refresh(force = true)
        val id = UUID.randomUUID()
        dao.save(BackgroundSyncEntity(id.toString(), SyncStatus.RUNNING, 90, 1, requestedAt, requestedAt))
        val restarted = worker(id, attempt = 1, requestedAt = requestedAt)
        assertEquals(ListenableWorker.Result.success(), restarted.doWork())
        assertEquals(1, calls)
        assertEquals(SyncStatus.SUCCEEDED, dao.find(id.toString())!!.status)
        assertEquals(100, dao.find(id.toString())!!.progress)
    }

    @Test fun uniqueWorkWaitsForConstraintsAndCancellationIsRestoredFromWorkManager() = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
        val wm = WorkManager.getInstance(context)
        val firstScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val secondScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val first = BackgroundSyncManager(wm, dao, SyncNotifications(context), firstScope)
            val id = first.enqueue()
            assertEquals(id, first.enqueue())
            val workInfo = withTimeout(5_000) { wm.getWorkInfoByIdFlow(id).first { it != null } }!!
            assertEquals(WorkInfo.State.ENQUEUED, workInfo.state)
            assertEquals(0, workInfo.runAttemptCount)
            assertEquals(1, wm.getWorkInfosForUniqueWorkFlow(BackgroundSyncManager.WORK_NAME).first().size)
            firstScope.coroutineContext[Job]!!.cancelAndJoin()
            // Новый наблюдатель восстанавливает состояние из сохранённого WorkInfo.
            val restored = BackgroundSyncManager(wm, dao, SyncNotifications(context), secondScope)
            restored.startObserving()
            restored.cancel(id.toString())
            val cancelled = withTimeout(5_000) { dao.observeLatest().first { it?.status == SyncStatus.CANCELLED } }!!
            assertEquals(id.toString(), cancelled.workId)
        } finally {
            firstScope.coroutineContext[Job]!!.cancelAndJoin()
            secondScope.coroutineContext[Job]!!.cancelAndJoin()
            WorkManagerTestInitHelper.closeWorkDatabase()
        }
    }
}
