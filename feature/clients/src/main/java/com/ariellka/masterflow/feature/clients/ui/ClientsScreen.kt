package com.ariellka.masterflow.feature.clients.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ariellka.masterflow.feature.clients.R
import com.ariellka.masterflow.NetworkError
import kotlinx.coroutines.delay

@Composable
fun ClientsScreen(state: ClientsUiState, onBack: () -> Unit,
    onQueryChanged: (String) -> Unit = {}, onRefresh: () -> Unit = {}, onShare: () -> Unit = {},
    onAddClient: () -> Unit = {}) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.retryAt) {
        now = System.currentTimeMillis()
        while (now < (state.retryAt ?: 0)) { delay(1_000); now = System.currentTimeMillis() }
    }
    val retryAllowed = now >= (state.retryAt ?: 0)
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("back")) {
                Icon(painterResource(R.drawable.clients_ic_back), stringResource(R.string.clients_back))
            }
            Text(stringResource(R.string.clients_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onRefresh, enabled = !state.refreshing && retryAllowed) {
                Icon(painterResource(R.drawable.clients_ic_refresh), stringResource(R.string.clients_refresh))
            }
        }
        Button(onClick = onAddClient, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.clients_add))
        }
        OutlinedTextField(value = state.searchQuery, onValueChange = onQueryChanged,
            label = { Text(stringResource(R.string.clients_search)) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("clients-search"))
        TextButton(onClick = onShare, enabled = state.clients.isNotEmpty() && !state.exporting,
            modifier = Modifier.align(Alignment.End).testTag("share-clients")) {
            Text(stringResource(if (state.exporting) R.string.clients_exporting else R.string.clients_share))
        }
        if (state.exportFailed) Text(stringResource(R.string.clients_export_error), color = MaterialTheme.colorScheme.error)
        if (state.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (state.failed) {
            val errorText = when (state.error) {
                NetworkError.LocalNetworkPermissionRequired -> R.string.clients_network_permission
                NetworkError.Unauthorized -> R.string.clients_session_expired
                NetworkError.InvalidData -> R.string.clients_invalid_data
                is NetworkError.RateLimited -> R.string.clients_rate_limited
                else -> if (state.lastSuccessfulSync == null) R.string.clients_load_error else R.string.clients_refresh_error
            }
            Text(stringResource(errorText),
                color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onRefresh, enabled = retryAllowed) {
                Text(stringResource(if (state.error == NetworkError.LocalNetworkPermissionRequired) R.string.clients_allow_network
                    else if (state.error == NetworkError.Unauthorized) R.string.clients_sign_in else R.string.clients_retry))
            }
        }
        if (state.lastSuccessfulSync == null && !state.failed) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (state.lastSuccessfulSync == null) {
            Spacer(Modifier.weight(1f))
        } else if (state.clients.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(stringResource(if (state.searchQuery.isBlank()) R.string.clients_empty else R.string.clients_not_found),
                    style = MaterialTheme.typography.titleMedium)
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("clients-list"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(state.clients, key = { it.id }) { client ->
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().testTag("client-${client.id}")) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(client.name, style = MaterialTheme.typography.titleMedium)
                            if (client.phone.isNotBlank()) Text(stringResource(R.string.clients_phone, client.phone))
                            if (client.email.isNotBlank()) Text(stringResource(R.string.clients_email, client.email))
                            if (client.notes.isNotBlank()) Text(stringResource(R.string.clients_notes, client.notes))
                            Text(stringResource(R.string.clients_appointments, state.appointmentCounts[client.id] ?: 0),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
