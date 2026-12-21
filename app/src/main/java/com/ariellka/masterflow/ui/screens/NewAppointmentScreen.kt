package com.ariellka.masterflow.ui.screens

import com.ariellka.masterflow.data.defaults.dashboardCurrency
import com.ariellka.masterflow.R
import com.ariellka.masterflow.ui.AppointmentEditorState
import com.ariellka.masterflow.ui.AppointmentSaveError
import com.ariellka.masterflow.ui.NewAppointmentViewModel

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ariellka.masterflow.feature.clients.ui.NewClientDialog
import com.ariellka.masterflow.ui.theme.FlowCorners
import com.ariellka.masterflow.ui.theme.FlowSpace

@Composable
fun NewAppointmentRoute(onBack: () -> Unit, onSaved: () -> Unit,
    onRequestNetworkAccess: (() -> Unit) -> Unit = { it() },
    viewModel: NewAppointmentViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.savedId) { if (state.savedId != null) onSaved() }
    NewAppointmentScreen(state, onBack, { client, service, time, duration, price ->
        onRequestNetworkAccess { viewModel.save(client, service, time, duration, price) }
    }, { name, phone, email, notes -> onRequestNetworkAccess { viewModel.addClient(name, phone, email, notes) } },
        viewModel::clientCreationHandled)
}

@Composable
fun NewAppointmentScreen(state: AppointmentEditorState, onBack: () -> Unit,
    onSave: (Int, String, String, String, String) -> Unit,
    onAddClient: (String, String, String, String) -> Unit,
    onClientHandled: () -> Unit) {
    var clientId by rememberSaveable { mutableIntStateOf(0) }
    var service by rememberSaveable { mutableStateOf("") }
    var time by rememberSaveable { mutableStateOf("") }
    var duration by rememberSaveable { mutableStateOf("60") }
    var price by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var showNewClient by rememberSaveable { mutableStateOf(false) }
    var clientsExpanded by remember { mutableStateOf(false) }
    var servicesExpanded by remember { mutableStateOf(false) }
    val client = state.snapshot.clients.firstOrNull { it.id == clientId }
    val timeValid = time.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d"))
    val durationValid = (duration.toIntOrNull() ?: 0) in 1..1440
    val priceValid = price.toIntOrNull()?.let { it >= 0 } == true
    val valid = client != null && service.isNotBlank() && timeValid && durationValid && priceValid
    LaunchedEffect(state.createdClientId) {
        state.createdClientId?.let {
            clientId = it
            showNewClient = false
            onClientHandled()
        }
    }
    if (showNewClient) NewClientDialog(state.creatingClient, state.clientFailed,
        onDismiss = { if (!state.creatingClient) { showNewClient = false; onClientHandled() } }, onSave = onAddClient)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = FlowSpace.contentWidth).fillMaxSize().imePadding()
            .verticalScroll(rememberScrollState()).padding(FlowSpace.page),
            verticalArrangement = Arrangement.spacedBy(FlowSpace.medium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, enabled = !state.saving) {
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                }
                Text(stringResource(R.string.new_appointment), style = MaterialTheme.typography.titleLarge)
            }
            Text(stringResource(R.string.appointment_today), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.appointment_client), style = MaterialTheme.typography.labelLarge)
            Box {
                OutlinedButton(onClick = { clientsExpanded = true }, enabled = !state.saving && state.snapshot.clients.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(), shape = FlowCorners.button) {
                    Text(client?.name ?: stringResource(R.string.appointment_choose_client))
                }
                DropdownMenu(expanded = clientsExpanded, onDismissRequest = { clientsExpanded = false },
                    modifier = Modifier.heightIn(max = 280.dp)) {
                    state.snapshot.clients.forEach { item ->
                        DropdownMenuItem(text = { Text(item.name) }, onClick = { clientId = item.id; clientsExpanded = false })
                    }
                }
            }
            TextButton(onClick = { onClientHandled(); showNewClient = true }, enabled = !state.saving) {
                Text(stringResource(R.string.appointment_add_client))
            }
            OutlinedTextField(service, { service = it.take(100) }, label = { Text(stringResource(R.string.appointment_service_label)) },
                enabled = !state.saving, singleLine = true, isError = submitted && service.isBlank(), modifier = Modifier.fillMaxWidth())
            if (state.snapshot.services.isNotEmpty()) Box {
                TextButton(onClick = { servicesExpanded = true }, enabled = !state.saving) {
                    Text(stringResource(R.string.appointment_choose_service))
                }
                DropdownMenu(expanded = servicesExpanded, onDismissRequest = { servicesExpanded = false },
                    modifier = Modifier.heightIn(max = 280.dp)) {
                    state.snapshot.services.forEach { item ->
                        DropdownMenuItem(text = { Text(item.name) }, onClick = { service = item.name; servicesExpanded = false })
                    }
                }
            }
            OutlinedTextField(time, { time = it.take(5) }, label = { Text(stringResource(R.string.appointment_time_label)) },
                placeholder = { Text("14:30") }, enabled = !state.saving, singleLine = true,
                isError = submitted && !timeValid, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(duration, { duration = it.filter(Char::isDigit).take(4) },
                label = { Text(stringResource(R.string.appointment_duration_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = !state.saving,
                singleLine = true, isError = submitted && !durationValid, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(price, { price = it.filter(Char::isDigit).take(9) },
                label = { Text(stringResource(R.string.appointment_price_label, dashboardCurrency)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = !state.saving,
                singleLine = true, isError = submitted && !priceValid, modifier = Modifier.fillMaxWidth())
            if (submitted && !valid) Text(stringResource(R.string.appointment_check_fields), color = MaterialTheme.colorScheme.error)
            state.error?.let { error ->
                Text(stringResource(when (error) {
                    AppointmentSaveError.INVALID -> R.string.appointment_invalid
                    AppointmentSaveError.CONFLICT -> R.string.appointment_conflict
                    AppointmentSaveError.CONNECTION -> R.string.appointment_connection_error
                    AppointmentSaveError.FAILED -> R.string.appointment_save_error
                }), color = MaterialTheme.colorScheme.error)
            }
            if (state.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(onClick = {
                submitted = true
                if (valid) onSave(clientId, service.trim(), time, duration, price)
            }, enabled = !state.saving && !state.creatingClient && state.savedId == null,
                modifier = Modifier.fillMaxWidth().heightIn(min = FlowSpace.button), shape = FlowCorners.button) {
                Text(stringResource(R.string.appointment_save))
            }
        }
    }
}
