package com.ariellka.masterflow.feature.clients.data

import android.content.Context
import androidx.core.content.FileProvider
import com.ariellka.masterflow.feature.clients.domain.ClientExport
import com.ariellka.masterflow.feature.clients.domain.ClientExportStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class AndroidClientExportStore @Inject constructor(@param:ApplicationContext private val context: Context) : ClientExportStore {
    override suspend fun saveCsv(contents: String): ClientExport = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "client_exports")
        check(directory.isDirectory || directory.mkdirs())
        val oldest = System.currentTimeMillis() - 24 * 60 * 60 * 1_000L
        directory.listFiles()?.filter { it.isFile && it.name.startsWith("clients-") && it.lastModified() < oldest }
            ?.forEach { it.delete() }
        val file = File(directory, "clients-${UUID.randomUUID()}.csv")
        file.writeText(contents, Charsets.UTF_8)
        currentCoroutineContext().ensureActive()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.client-files", file)
        ClientExport(uri.toString())
    }
}
