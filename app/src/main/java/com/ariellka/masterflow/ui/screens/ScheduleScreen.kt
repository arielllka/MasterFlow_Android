package com.ariellka.masterflow.ui.screens

import com.ariellka.masterflow.AppDestination
import com.ariellka.masterflow.model.Service
import com.ariellka.masterflow.navigation.AppLinks
import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.R
import com.ariellka.masterflow.ui.components.CacheStatus
import com.ariellka.masterflow.ui.components.OfflineScreen
import com.ariellka.masterflow.ui.DashboardAction
import com.ariellka.masterflow.ui.DashboardStatus
import com.ariellka.masterflow.ui.DashboardUiState
import com.ariellka.masterflow.ui.ScheduleExportState
import com.ariellka.masterflow.ui.components.ScheduleExportAction

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import com.ariellka.masterflow.ui.theme.FlowCorners
import com.ariellka.masterflow.ui.theme.FlowSpace
import java.time.format.DateTimeFormatter

@Composable
fun ScheduleScreen(
    uiState: DashboardUiState,
    onAction: (DashboardAction) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    exportState: ScheduleExportState = ScheduleExportState(),
    onExport: () -> Unit = {},
    onCancelExport: () -> Unit = {}
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val locale = LocalConfiguration.current.locales[0]
    val date = uiState.date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale))
        .replaceFirstChar { it.titlecase(locale) }

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = FlowSpace.contentWidth).fillMaxSize().imePadding().padding(FlowSpace.page),
            verticalArrangement = Arrangement.spacedBy(FlowSpace.medium)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("back")) {
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                }
                Text(stringResource(R.string.schedule), style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() })
                IconButton(onClick = { onAction(DashboardAction.Refresh) }, enabled = !uiState.isRefreshing && uiState.retryAfterSeconds == 0,
                    modifier = Modifier.testTag("schedule-refresh")) {
                    Icon(painterResource(R.drawable.ic_refresh), stringResource(R.string.refresh))
                }
            }
            Text(stringResource(R.string.today_schedule), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { onAction(DashboardAction.OpenScreen(AppDestination.NewAppointment)) }) {
                Text(stringResource(R.string.new_appointment))
            }
            Text(date, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = { onAction(DashboardAction.QueryChanged(it)) },
                modifier = Modifier.fillMaxWidth().testTag("schedule-search"),
                label = { Text(stringResource(R.string.search_by_client)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onAction(DashboardAction.ClearQuery) }, modifier = Modifier.testTag("clear-search")) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear_search))
                        }
                    }
                },
                singleLine = true,
                shape = FlowCorners.button,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() })
            )

            ServiceFilter(uiState.services, uiState.selectedServiceId) {
                keyboard?.hide()
                onAction(DashboardAction.ServiceChanged(it))
            }
            ScheduleExportAction(exportState, onExport, onCancelExport)
            CacheStatus(uiState, onAction)

            when (uiState.status) {
                DashboardStatus.LOADING -> FlowStateScreen(
                    AppLinks.LOADING, onBack, {}, Modifier.weight(1f), showBackButton = false
                )
                DashboardStatus.OFFLINE -> OfflineScreen(onBack, { onAction(DashboardAction.Retry) }, Modifier.weight(1f), false)
                DashboardStatus.ERROR -> NetworkErrorScreen(
                    uiState.error, uiState.retryAfterSeconds, onBack,
                    { onAction(if (uiState.error == NetworkError.Unauthorized) DashboardAction.Reauthorize else DashboardAction.Retry) },
                    Modifier.weight(1f), showBackButton = false
                )
                DashboardStatus.EMPTY -> FlowStateScreen(
                    AppLinks.EMPTY, onBack, {}, Modifier.weight(1f),
                    showPrimaryAction = false, showBackButton = false
                )
                DashboardStatus.EMPTY_SEARCH -> {
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).testTag("search-empty"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(FlowSpace.medium, Alignment.CenterVertically)
                    ) {
                        Text(stringResource(R.string.search_no_results), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.search_no_results_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { onAction(DashboardAction.ClearFilters) }) {
                            Text(stringResource(R.string.clear_filters))
                        }
                    }
                }
                DashboardStatus.CONTENT -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth().testTag("schedule-appointments"),
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(FlowSpace.medium),
                        contentPadding = PaddingValues(bottom = FlowSpace.small)
                    ) {
                        items(uiState.scheduleAppointments, key = { it.id }) { appointment ->
                            Surface(
                                onClick = { onAction(DashboardAction.OpenAppointment(appointment.id)) },
                                modifier = Modifier.fillMaxWidth().testTag("appointment-${appointment.id}"),
                                shape = FlowCorners.card,
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Column(Modifier.padding(FlowSpace.page),
                                    verticalArrangement = Arrangement.spacedBy(FlowSpace.small)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(appointment.startTime.format(DateTimeFormatter.ofPattern("HH:mm")),
                                            style = MaterialTheme.typography.labelLarge)
                                        Spacer(Modifier.weight(1f))
                                        Text("${uiState.currency}${appointment.price}", style = MaterialTheme.typography.labelLarge)
                                    }
                                    AppointmentRow(appointment)
                                }
                            }
                        }
                        item(key = "pagination") {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                when {
                                    uiState.nextCursor != null -> TextButton(
                                        onClick = { onAction(DashboardAction.LoadMore) },
                                        enabled = uiState.retryAfterSeconds == 0,
                                        modifier = Modifier.testTag("load-more")
                                    ) { Text(stringResource(R.string.load_more)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServiceFilter(options: List<Service>, selectedId: Int, onSelected: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = options.find { it.id == selectedId }?.name ?: stringResource(R.string.all_services)
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(stringResource(R.string.filter_service)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            shape = FlowCorners.button,
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth().testTag("service-filter")
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.all_services)) },
                onClick = { expanded = false; onSelected(0) }
            )
            options.forEach { service ->
                DropdownMenuItem(
                    text = { Text(service.name) },
                    onClick = { expanded = false; onSelected(service.id) }
                )
            }
        }
    }
}
