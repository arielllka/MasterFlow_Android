package com.ariellka.masterflow.feature.clients.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import com.ariellka.masterflow.NetworkError
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun ClientsRoute(onBack: () -> Unit, viewModel: ClientsViewModel = hiltViewModel(),
    onRequestNetworkAccess: (() -> Unit) -> Unit = { it() }) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showNewClient by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.createdClientId) {
        if (state.createdClientId != null) {
            showNewClient = false
            viewModel.clientCreationHandled()
        }
    }
    if (showNewClient) NewClientDialog(state.creating, state.createFailed,
        onDismiss = { if (!state.creating) { showNewClient = false; viewModel.clientCreationHandled() } },
        onSave = { name, phone, email, notes -> onRequestNetworkAccess { viewModel.addClient(name, phone, email, notes) } })
    LaunchedEffect(viewModel) { viewModel.refresh(force = false) }
    ClientsScreen(state, onBack, viewModel::updateQuery, {
        if (state.error == NetworkError.LocalNetworkPermissionRequired) onRequestNetworkAccess { viewModel.refresh() }
        else viewModel.refresh()
    }, onAddClient = { viewModel.clientCreationHandled(); showNewClient = true })
}
