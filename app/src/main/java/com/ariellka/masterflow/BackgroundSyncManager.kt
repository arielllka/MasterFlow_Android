package com.ariellka.masterflow

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class BackgroundSyncManager(
    private val workManager: WorkManager,
    private val dao: BackgroundSyncDao,
    private val notifications: SyncNotifications,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val enqueueMutex = Mutex()
    private var observing = false
    val operations = dao.observeLatest().map { it?.toDomain() }

    @Synchronized
    fun startObserving() {
        if (observing) return
        observing = true
        scope.launch {
            workManager.getWorkInfosForUniqueWorkFlow(WORK_NAME).collect { infos ->
                infos.forEach { info ->
                    val createdAt = info.tags.firstOrNull { it.startsWith(CREATED_TAG) }
                        ?.removePrefix(CREATED_TAG)?.toLongOrNull() ?: return@forEach
                    val state = when (info.state) {
                        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> SyncStatus.ENQUEUED
                        WorkInfo.State.RUNNING -> SyncStatus.RUNNING
                        WorkInfo.State.SUCCEEDED -> SyncStatus.SUCCEEDED
                        WorkInfo.State.FAILED -> SyncStatus.FAILED
                        WorkInfo.State.CANCELLED -> SyncStatus.CANCELLED
                    }
                    dao.reconcile(info.id.toString(), state, info.runAttemptCount,
                        info.progress.getInt(PROGRESS_KEY, 0), createdAt, System.currentTimeMillis())
                }
            }
        }
        scope.launch {
            dao.observeLatest().collect { operation ->
                if (operation != null && operation.status.finished && !operation.notified &&
                    notifications.showResult(operation.toDomain())) dao.markNotified(operation.workId)
            }
        }
    }

    suspend fun enqueue(): UUID = enqueueMutex.withLock {
        startObserving()
        val active = workManager.getWorkInfosForUniqueWorkFlow(WORK_NAME).first().firstOrNull { !it.state.isFinished }
        if (active != null) return@withLock active.id
        val previous = dao.observeLatest().first()
        if (previous?.retryNotBefore != null && previous.retryNotBefore > System.currentTimeMillis()) {
            return@withLock UUID.fromString(previous.workId)
        }
        val createdAt = System.currentTimeMillis()
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .setInputData(workDataOf(CREATED_KEY to createdAt))
            .addTag("$CREATED_TAG$createdAt").build()
        workManager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request).await()
        val accepted = workManager.getWorkInfosForUniqueWorkFlow(WORK_NAME).first()
        if (accepted.none { it.id == request.id }) {
            return@withLock accepted.first { !it.state.isFinished }.id
        }
        dao.reconcile(request.id.toString(), SyncStatus.ENQUEUED, 0, 0, createdAt, createdAt)
        request.id
    }

    suspend fun cancel(workId: String) {
        workManager.cancelWorkById(UUID.fromString(workId)).await()
    }

    suspend fun refreshNotifications() {
        val operation = dao.observeLatest().first() ?: return
        if (operation.status.finished && !operation.notified && notifications.showResult(operation.toDomain())) {
            dao.markNotified(operation.workId)
        }
    }

    companion object {
        const val WORK_NAME = "masterflow-background-sync"
        const val CREATED_KEY = "requested_at"
        const val CREATED_TAG = "sync-created:"
        const val PROGRESS_KEY = "progress"
        @Volatile private var instance: BackgroundSyncManager? = null

        fun get(context: Context): BackgroundSyncManager = instance ?: synchronized(this) {
            instance ?: BackgroundSyncManager(WorkManager.getInstance(context.applicationContext),
                MasterFlowDatabase.get(context).backgroundSyncDao(), SyncNotifications(context.applicationContext))
                .also { instance = it }
        }
    }
}
