package com.ariellka.masterflow.data.repository

import android.content.Context
import androidx.core.content.FileProvider
import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.NetworkException
import com.ariellka.masterflow.data.remote.AppointmentRemoteDataSource
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ScheduleReportRepository @Inject constructor(@param:ApplicationContext private val context: Context,
    private val remote: AppointmentRemoteDataSource, private val mutex: Mutex) {
    suspend fun download(): String = withContext(Dispatchers.IO) { mutex.withLock {
        val directory = File(context.filesDir, "schedule_reports")
        check(directory.isDirectory || directory.mkdirs())
        val oldest = System.currentTimeMillis() - 24 * 60 * 60 * 1_000L
        directory.listFiles()?.filter { it.isFile && it.name.startsWith("schedule-") && it.lastModified() < oldest }
            ?.forEach { it.delete() }
        val name = "schedule-${UUID.randomUUID()}"
        val partial = File(directory, "$name.part")
        val file = File(directory, "$name.csv")
        try {
            remote.scheduleReport().use { body ->
                if (body.contentType()?.subtype != "csv") throw NetworkException(NetworkError.InvalidData)
                val expected = body.contentLength()
                if (expected > MAX_BYTES) throw NetworkException(NetworkError.InvalidData)
                var total = 0L
                body.byteStream().use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = try { input.read(buffer) } catch (error: IOException) {
                                throw NetworkException(if (error is InterruptedIOException) NetworkError.Timeout
                                    else NetworkError.Connection, error)
                            }
                            if (count < 0) break
                            total += count
                            if (total > MAX_BYTES) throw NetworkException(NetworkError.InvalidData)
                            output.write(buffer, 0, count)
                        }
                    }
                }
                if (total == 0L || (expected >= 0 && total != expected)) throw NetworkException(NetworkError.InvalidData)
            }
            currentCoroutineContext().ensureActive()
            check(partial.renameTo(file))
            FileProvider.getUriForFile(context, "${context.packageName}.schedule-files", file).toString()
        } catch (error: Exception) {
            partial.delete()
            file.delete()
            throw error
        }
    } }

    companion object { private const val MAX_BYTES = 5 * 1024 * 1024L }
}