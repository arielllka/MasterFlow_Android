package com.ariellka.masterflow

import com.ariellka.masterflow.background.BackgroundSyncManager
import com.ariellka.masterflow.background.SyncNotifications
import com.ariellka.masterflow.background.SyncStatus

import com.ariellka.masterflow.data.repository.AppointmentRepository
import com.ariellka.masterflow.data.local.BackgroundSyncDao

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import androidx.hilt.work.HiltWorker
import com.ariellka.masterflow.di.SyncRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    @param:SyncRepository private val repository: AppointmentRepository,
    private val dao: BackgroundSyncDao,
    private val notifications: SyncNotifications = SyncNotifications(context)
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val key = id.toString()
        val previous = dao.find(key)
        if (previous?.status == SyncStatus.SUCCEEDED) return Result.success()
        if (previous?.status == SyncStatus.CANCELLED || previous?.status == SyncStatus.FAILED) return Result.failure()
        val requestedAt = inputData.getLong(BackgroundSyncManager.CREATED_KEY, System.currentTimeMillis())
        dao.begin(key, requestedAt, (runAttemptCount + 1).coerceAtMost(MAX_ATTEMPTS), System.currentTimeMillis())
        if (runAttemptCount >= MAX_ATTEMPTS) {
            dao.finish(key, SyncStatus.FAILED, System.currentTimeMillis(), previous?.errorCode ?: "unexpected", true)
            return Result.failure()
        }
        try {
            withTimeout(60_000) {
                repository.refresh(force = true, requestedAt = requestedAt) { progress ->
                    dao.progress(key, progress, System.currentTimeMillis())
                    setProgress(workDataOf(BackgroundSyncManager.PROGRESS_KEY to progress))
                    notifications.showRunning(progress)
                }
            }
            dao.finish(key, SyncStatus.SUCCEEDED, System.currentTimeMillis())
            return Result.success()
        } catch (error: Exception) {
            val failure = when (error) {
                is TimeoutCancellationException -> NetworkError.Timeout
                is CancellationException -> throw error
                is NetworkException -> error.error
                else -> NetworkError.InvalidData
            }
            val temporary = failure == NetworkError.Connection || failure == NetworkError.Timeout ||
                failure is NetworkError.Server || failure is NetworkError.RateLimited
            val retry = temporary && failure !is NetworkError.RateLimited && runAttemptCount + 1 < MAX_ATTEMPTS
            val now = System.currentTimeMillis()
            val retryAt = if (failure is NetworkError.RateLimited) now + failure.retryAfterMillis.coerceAtMost(Long.MAX_VALUE - now) else null
            dao.finish(key, if (retry) SyncStatus.RETRYING else SyncStatus.FAILED, now,
                errorCode(failure), temporary, retryAt)
            return if (retry) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val MAX_ATTEMPTS = 3

        private fun errorCode(error: NetworkError): String = when (error) {
            NetworkError.LocalNetworkPermissionRequired -> "permission"
            NetworkError.Connection -> "connection"
            NetworkError.Timeout -> "timeout"
            NetworkError.Unauthorized -> "unauthorized"
            NetworkError.NotFound -> "not_found"
            NetworkError.InvalidData -> "invalid_data"
            is NetworkError.Conflict -> "conflict"
            is NetworkError.RateLimited -> "rate_limited"
            is NetworkError.Server -> "server"
            is NetworkError.Unexpected -> "unexpected"
        }
    }
}
