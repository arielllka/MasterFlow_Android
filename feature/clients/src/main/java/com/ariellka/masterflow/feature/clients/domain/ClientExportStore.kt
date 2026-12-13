package com.ariellka.masterflow.feature.clients.domain

data class ClientExport(val uri: String, val mimeType: String = "text/csv")

interface ClientExportStore {
    suspend fun saveCsv(contents: String): ClientExport
}
