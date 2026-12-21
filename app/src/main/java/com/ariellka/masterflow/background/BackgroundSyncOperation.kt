package com.ariellka.masterflow.background


import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class SyncStatus {
    ENQUEUED, RUNNING, RETRYING, SUCCEEDED, FAILED, CANCELLED;
    val finished: Boolean get() = this == SUCCEEDED || this == FAILED || this == CANCELLED
}

data class BackgroundSyncOperation(
    val workId: String,
    val status: SyncStatus,
    val progress: Int,
    val attempt: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val errorCode: String?,
    val temporaryError: Boolean,
    val retryNotBefore: Long?
)

@Entity(tableName = "background_sync", indices = [Index("createdAt")])
data class BackgroundSyncEntity(
    @PrimaryKey val workId: String,
    val status: SyncStatus = SyncStatus.ENQUEUED,
    val progress: Int = 0,
    val attempt: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val errorCode: String? = null,
    val temporaryError: Boolean = false,
    val retryNotBefore: Long? = null,
    val notified: Boolean = false
)

fun BackgroundSyncEntity.toDomain() = BackgroundSyncOperation(workId, status, progress, attempt,
    createdAt, updatedAt, errorCode, temporaryError, retryNotBefore)
