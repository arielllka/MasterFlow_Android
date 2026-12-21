package com.ariellka.masterflow.ui.screens

import com.ariellka.masterflow.background.SyncNotifications
import com.ariellka.masterflow.background.SyncStatus
import com.ariellka.masterflow.R
import com.ariellka.masterflow.SyncWorker
import com.ariellka.masterflow.ui.DashboardAction
import com.ariellka.masterflow.ui.DashboardUiState

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ariellka.masterflow.ui.theme.FlowCorners
import com.ariellka.masterflow.ui.theme.FlowSpace
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

@Composable
fun BackgroundSyncScreen(uiState: DashboardUiState, onAction: (DashboardAction) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val preview = LocalInspectionMode.current
    val operation = uiState.backgroundSync
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var notificationsEnabled by remember { mutableStateOf(preview || SyncNotifications(context).enabled()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (!preview) {
            notificationsEnabled = SyncNotifications(context).enabled()
            onAction(DashboardAction.RefreshSyncNotifications)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        now = System.currentTimeMillis()
        if (!preview) {
            notificationsEnabled = SyncNotifications(context).enabled()
            onAction(DashboardAction.RefreshSyncNotifications)
        }
    }
    LaunchedEffect(operation?.retryNotBefore) {
        now = System.currentTimeMillis()
        while (operation?.retryNotBefore != null && now < operation.retryNotBefore) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }
    val active = operation != null && !operation.status.finished
    val waitingSeconds = operation?.retryNotBefore?.let { ((it - now + 999).coerceAtLeast(0) / 1000) } ?: 0
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = FlowSpace.contentWidth).fillMaxSize().verticalScroll(rememberScrollState())
            .padding(FlowSpace.page).testTag("background-sync-screen"),
            verticalArrangement = Arrangement.spacedBy(FlowSpace.large)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("back")) {
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                }
                Text(stringResource(R.string.background_sync), style = MaterialTheme.typography.titleLarge)
            }
            Text(stringResource(R.string.sync_description), style = MaterialTheme.typography.bodyMedium)
            if (operation == null) {
                Text(stringResource(R.string.sync_not_started))
            } else {
                Surface(shape = FlowCorners.card, color = MaterialTheme.colorScheme.surfaceVariant) {
                    Column(Modifier.fillMaxWidth().padding(FlowSpace.page), verticalArrangement = Arrangement.spacedBy(FlowSpace.medium)) {
                        Text(stringResource(when (operation.status) {
                            SyncStatus.ENQUEUED -> R.string.sync_queued
                            SyncStatus.RUNNING -> R.string.sync_running
                            SyncStatus.RETRYING -> R.string.sync_retrying
                            SyncStatus.SUCCEEDED -> R.string.sync_succeeded
                            SyncStatus.FAILED -> R.string.sync_failed
                            SyncStatus.CANCELLED -> R.string.sync_cancelled
                        }), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("sync-status"))
                        LinearProgressIndicator(progress = { operation.progress / 100f }, modifier = Modifier.fillMaxWidth())
                        Text(stringResource(R.string.sync_progress, operation.progress), modifier = Modifier.testTag("sync-progress"))
                        Text(stringResource(R.string.sync_attempt, operation.attempt, SyncWorker.MAX_ATTEMPTS))
                        Text(stringResource(R.string.sync_work_id), style = MaterialTheme.typography.labelSmall)
                        SelectionContainer { Text(operation.workId, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("sync-id")) }
                        Text(stringResource(R.string.cache_updated_at, Instant.ofEpochMilli(operation.updatedAt)
                            .atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM HH:mm:ss"))),
                            style = MaterialTheme.typography.bodySmall)
                        if (operation.errorCode != null) {
                            Text(stringResource(syncErrorMessage(operation.errorCode)), color = MaterialTheme.colorScheme.error)
                            Text(stringResource(if (operation.temporaryError) R.string.sync_temporary_error else R.string.sync_permanent_error),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (waitingSeconds > 0) Text(stringResource(R.string.sync_retry_in, waitingSeconds))
                    }
                }
            }
            if (uiState.backgroundActionError) Text(stringResource(R.string.sync_action_error), color = MaterialTheme.colorScheme.error)
            Button(onClick = { onAction(DashboardAction.StartBackgroundSync) },
                enabled = !active && !uiState.backgroundActionPending && waitingSeconds == 0L,
                modifier = Modifier.fillMaxWidth().testTag("sync-start"), shape = FlowCorners.button) {
                Text(stringResource(if (operation?.errorCode == "permission") R.string.allow_local_network
                    else if (operation?.status == SyncStatus.FAILED || operation?.status == SyncStatus.CANCELLED)
                        R.string.retry else R.string.sync_start))
            }
            if (active) OutlinedButton(onClick = { onAction(DashboardAction.CancelBackgroundSync) },
                enabled = !uiState.backgroundActionPending, modifier = Modifier.fillMaxWidth().testTag("sync-cancel")) {
                Text(stringResource(R.string.sync_cancel))
            }
            if (!notificationsEnabled) {
                Text(stringResource(R.string.sync_notifications_disabled), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                            Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }
                }) { Text(stringResource(R.string.sync_allow_notifications)) }
            }
        }
    }
}

private fun syncErrorMessage(code: String): Int = when (code) {
    "permission" -> R.string.local_network_required
    "connection" -> R.string.network_connection_message
    "timeout" -> R.string.timeout_message
    "server" -> R.string.server_error_message
    "unauthorized" -> R.string.auth_error_message
    "not_found" -> R.string.appointment_not_found_message
    "conflict" -> R.string.conflict_message
    "rate_limited" -> R.string.rate_limit_message
    "invalid_data" -> R.string.invalid_data_message
    else -> R.string.error_message
}
