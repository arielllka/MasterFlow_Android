package com.ariellka.masterflow.ui.components

import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.R
import com.ariellka.masterflow.ui.DashboardAction
import com.ariellka.masterflow.ui.DashboardUiState
import com.ariellka.masterflow.ui.screens.FlowStateScreen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ariellka.masterflow.ui.theme.FlowCorners
import com.ariellka.masterflow.ui.theme.FlowSpace
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun CacheStatus(uiState: DashboardUiState, onAction: (DashboardAction) -> Unit, modifier: Modifier = Modifier) {
    if (uiState.lastSuccessfulSync == null) return
    Surface(modifier.fillMaxWidth().testTag("cache-status"), shape = FlowCorners.button,
        color = if (uiState.isStale) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(FlowSpace.small), verticalArrangement = Arrangement.spacedBy(FlowSpace.tiny)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FlowSpace.small)) {
                if (uiState.isRefreshing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(if (uiState.isRefreshing) R.string.cache_refreshing
                    else if (uiState.isStale) R.string.cache_stale else R.string.cache_saved),
                    style = MaterialTheme.typography.bodySmall)
            }
            if (uiState.lastSuccessfulSync == 0L) {
                Text(stringResource(R.string.cache_local_only), style = MaterialTheme.typography.labelSmall)
            } else {
                val updated = Instant.ofEpochMilli(uiState.lastSuccessfulSync).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("dd.MM HH:mm:ss"))
                Text(stringResource(R.string.cache_updated_at, updated), style = MaterialTheme.typography.labelSmall)
            }
            if (uiState.error != null) {
                Text(stringResource(if (uiState.error == NetworkError.Connection || uiState.error == NetworkError.Timeout)
                    R.string.cache_offline_message else R.string.cache_refresh_failed), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    onAction(if (uiState.error == NetworkError.Unauthorized) DashboardAction.Reauthorize else DashboardAction.Retry)
                }, enabled = !uiState.isRefreshing && uiState.retryAfterSeconds == 0) {
                    Text(if (uiState.retryAfterSeconds > 0) stringResource(R.string.retry_after_seconds, uiState.retryAfterSeconds)
                        else stringResource(if (uiState.error == NetworkError.Unauthorized) R.string.reauthorize else R.string.retry))
                }
            }
        }
    }
}

@Composable
fun OfflineScreen(onBack: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier, showBackButton: Boolean = true,
    onBackgroundSync: (() -> Unit)? = null) {
    FlowStateScreen("offline", onBack, onRetry, modifier, showBackButton = showBackButton,
        titleResId = R.string.offline_title, messageResId = R.string.offline_message, onBackgroundSync = onBackgroundSync)
}
