package com.ariellka.masterflow.data.local

import com.ariellka.masterflow.background.BackgroundSyncEntity
import com.ariellka.masterflow.background.SyncStatus

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class BackgroundSyncDao {
    @Query("SELECT * FROM background_sync ORDER BY createdAt DESC, rowid DESC LIMIT 1")
    abstract fun observeLatest(): Flow<BackgroundSyncEntity?>

    @Query("SELECT * FROM background_sync WHERE workId = :id")
    abstract suspend fun find(id: String): BackgroundSyncEntity?

    @Upsert abstract suspend fun save(operation: BackgroundSyncEntity)

    @Query("UPDATE background_sync SET progress = :progress, updatedAt = :now WHERE workId = :id AND status = 'RUNNING'")
    abstract suspend fun progress(id: String, progress: Int, now: Long)

    @Query("UPDATE background_sync SET notified = 1 WHERE workId = :id AND status IN ('SUCCEEDED', 'FAILED', 'CANCELLED')")
    abstract suspend fun markNotified(id: String)

    @Transaction
    open suspend fun begin(id: String, createdAt: Long, attempt: Int, now: Long) {
        val old = find(id)
        if (old?.status?.finished == true) return
        save((old ?: BackgroundSyncEntity(id, createdAt = createdAt, updatedAt = now)).copy(
            status = SyncStatus.RUNNING, progress = 0, attempt = attempt, updatedAt = now,
            errorCode = null, temporaryError = false, retryNotBefore = null))
    }

    @Transaction
    open suspend fun finish(id: String, status: SyncStatus, now: Long,
        errorCode: String? = null, temporary: Boolean = false, retryNotBefore: Long? = null) {
        val old = find(id) ?: return
        if (old.status.finished) return
        save(old.copy(status = status, progress = if (status == SyncStatus.SUCCEEDED) 100 else old.progress,
            updatedAt = now, errorCode = errorCode, temporaryError = temporary, retryNotBefore = retryNotBefore))
    }

    @Transaction
    open suspend fun reconcile(id: String, state: SyncStatus, attempt: Int, progress: Int, createdAt: Long, now: Long) {
        val old = find(id) ?: BackgroundSyncEntity(id, createdAt = createdAt, updatedAt = now)
        if (old.status.finished && !state.finished) return
        if (old.status == SyncStatus.RUNNING && state == SyncStatus.ENQUEUED && attempt < old.attempt) return
        val status = if (state == SyncStatus.ENQUEUED && attempt > 0) SyncStatus.RETRYING else state
        val changed = old.copy(status = status, attempt = maxOf(old.attempt, attempt),
            progress = if (status == SyncStatus.SUCCEEDED) 100 else maxOf(old.progress, progress),
            errorCode = if (status == SyncStatus.SUCCEEDED) null else old.errorCode,
            temporaryError = status != SyncStatus.SUCCEEDED && old.temporaryError)
        if (changed != old || find(id) == null) save(changed.copy(updatedAt = now))
    }
}
