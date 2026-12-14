package com.ariellka.masterflow.feature.clients.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ariellka.masterflow.feature.clients.R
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
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.clients_share)
    val columns = listOf(stringResource(R.string.clients_column_name), stringResource(R.string.clients_column_phone),
        stringResource(R.string.clients_column_email))
    LaunchedEffect(viewModel) { viewModel.refresh(force = false) }
    LaunchedEffect(state.pendingExport?.uri) {
        state.pendingExport?.let { file ->
            val uri = Uri.parse(file.uri)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = file.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(shareTitle, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                context.startActivity(Intent.createChooser(send, shareTitle))
                viewModel.exportHandled(file.uri)
            } catch (_: ActivityNotFoundException) {
                viewModel.exportHandled(file.uri, failed = true)
            } catch (_: SecurityException) {
                viewModel.exportHandled(file.uri, failed = true)
            }
        }
    }
    ClientsScreen(state, onBack, viewModel::updateQuery, {
        if (state.error == NetworkError.LocalNetworkPermissionRequired) onRequestNetworkAccess { viewModel.refresh() }
        else viewModel.refresh()
    }, { viewModel.shareClients(columns) }, onAddClient = { viewModel.clientCreationHandled(); showNewClient = true })
}
