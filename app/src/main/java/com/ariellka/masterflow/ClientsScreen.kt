package com.ariellka.masterflow

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.ariellka.masterflow.ui.theme.FlowCorners
import com.ariellka.masterflow.ui.theme.FlowSpace

@Composable
fun ClientsScreen(uiState: DashboardUiState, onAction: (DashboardAction) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(FlowSpace.page), verticalArrangement = Arrangement.spacedBy(FlowSpace.medium)) {
        CatalogHeader(stringResource(R.string.clients), uiState, onAction, onBack)
        CacheStatus(uiState, onAction)
        if (uiState.lastSuccessfulSync == null && uiState.clients.isEmpty()) {
            CatalogState(uiState, onAction, onBack, Modifier.weight(1f))
        } else if (uiState.clients.isEmpty()) {
            FlowStateScreen(AppLinks.EMPTY, onBack, {}, Modifier.weight(1f), showPrimaryAction = false, showBackButton = false)
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("clients-list"),
                verticalArrangement = Arrangement.spacedBy(FlowSpace.medium)) {
                items(uiState.clients, key = { it.id }) { client ->
                    Surface(shape = FlowCorners.card, color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().testTag("client-${client.id}")) {
                        Column(Modifier.padding(FlowSpace.page), verticalArrangement = Arrangement.spacedBy(FlowSpace.small)) {
                            Text(client.name, style = MaterialTheme.typography.titleMedium)
                            ClientInformation(client)
                            Text(stringResource(R.string.client_appointments,
                                uiState.appointments.count { it.clientId == client.id }), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ClientInformation(client: Client) {
    if (client.phone.isNotBlank()) Text(stringResource(R.string.client_phone, client.phone), style = MaterialTheme.typography.bodyMedium)
    if (client.email.isNotBlank()) Text(stringResource(R.string.client_email, client.email), style = MaterialTheme.typography.bodyMedium)
    if (client.notes.isNotBlank()) Text(stringResource(R.string.client_notes, client.notes), style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun ServicesScreen(uiState: DashboardUiState, onAction: (DashboardAction) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(FlowSpace.page), verticalArrangement = Arrangement.spacedBy(FlowSpace.medium)) {
        CatalogHeader(stringResource(R.string.services), uiState, onAction, onBack)
        CacheStatus(uiState, onAction)
        if (uiState.lastSuccessfulSync == null && uiState.services.isEmpty()) {
            CatalogState(uiState, onAction, onBack, Modifier.weight(1f))
        } else if (uiState.services.isEmpty()) {
            FlowStateScreen(AppLinks.EMPTY, onBack, {}, Modifier.weight(1f), showPrimaryAction = false, showBackButton = false)
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(FlowSpace.medium)) {
                items(uiState.services, key = { it.id }) { service ->
                    Surface(shape = FlowCorners.card, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(FlowSpace.page), verticalArrangement = Arrangement.spacedBy(FlowSpace.small)) {
                            Text(service.name, style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.client_appointments,
                                uiState.appointments.count { it.serviceId == service.id }), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogHeader(title: String, state: DashboardUiState, onAction: (DashboardAction) -> Unit, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("back")) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = { onAction(DashboardAction.Refresh) }, enabled = !state.isRefreshing && state.retryAfterSeconds == 0) {
            Icon(painterResource(R.drawable.ic_refresh), stringResource(R.string.refresh))
        }
    }
}

@Composable
private fun CatalogState(state: DashboardUiState, onAction: (DashboardAction) -> Unit, onBack: () -> Unit, modifier: Modifier) {
    when (state.status) {
        DashboardStatus.OFFLINE -> OfflineScreen(onBack, { onAction(DashboardAction.Retry) }, modifier, false)
        DashboardStatus.ERROR -> NetworkErrorScreen(state.error, state.retryAfterSeconds, onBack,
            { onAction(if (state.error == NetworkError.Unauthorized) DashboardAction.Reauthorize else DashboardAction.Retry) }, modifier, false)
        else -> FlowStateScreen(AppLinks.LOADING, onBack, {}, modifier, showBackButton = false)
    }
}
