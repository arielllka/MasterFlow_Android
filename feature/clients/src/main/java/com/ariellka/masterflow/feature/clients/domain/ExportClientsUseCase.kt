package com.ariellka.masterflow.feature.clients.domain

import com.ariellka.masterflow.Client
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ExportClientsUseCase @Inject constructor(private val store: ClientExportStore) {
    suspend operator fun invoke(clients: List<Client>, columns: List<String>): ClientExport = withContext(Dispatchers.Default) {
        require(clients.isNotEmpty() && columns.size == 3)
        val csv = buildString {
            append('\uFEFF')
            append(columns.joinToString(",", transform = ::cell)).append("\r\n")
            clients.forEach { client ->
                append(listOf(client.name, client.phone, client.email).joinToString(",", transform = ::cell))
                append("\r\n")
            }
        }
        store.saveCsv(csv)
    }

    private fun cell(value: String): String {
        val text = if (value.firstOrNull() in listOf('=', '+', '-', '@', '\t', '\r')) "'$value" else value
        return "\"${text.replace("\"", "\"\"")}\""
    }
}
