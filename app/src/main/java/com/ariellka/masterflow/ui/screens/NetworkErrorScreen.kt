package com.ariellka.masterflow.ui.screens

import com.ariellka.masterflow.navigation.AppLinks
import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.R

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.ariellka.masterflow.ui.theme.FlowSpace

private fun errorMessage(error: NetworkError?) = when (error) {
    NetworkError.LocalNetworkPermissionRequired -> R.string.local_network_required
    NetworkError.Unauthorized -> R.string.auth_error_message
    NetworkError.NotFound -> R.string.appointment_not_found_message
    is NetworkError.Conflict -> R.string.conflict_message
    is NetworkError.RateLimited -> R.string.rate_limit_message
    is NetworkError.Server -> R.string.server_error_message
    NetworkError.Timeout -> R.string.timeout_message
    NetworkError.Connection -> R.string.network_connection_message
    NetworkError.InvalidData -> R.string.invalid_data_message
    else -> R.string.error_message
}

private fun errorAction(error: NetworkError?) = when (error) {
    NetworkError.LocalNetworkPermissionRequired -> R.string.allow_local_network
    NetworkError.Unauthorized -> R.string.reauthorize
    is NetworkError.Conflict -> R.string.refresh
    else -> R.string.retry
}

@Composable
private fun networkErrorText(error: NetworkError?, retryAfterSeconds: Int): String =
    if (retryAfterSeconds > 0) stringResource(R.string.retry_after_seconds, retryAfterSeconds)
    else stringResource(errorMessage(error))

@Composable
fun NetworkErrorScreen(
    error: NetworkError?,
    retryAfterSeconds: Int,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
    onBackgroundSync: (() -> Unit)? = null
) {
    FlowStateScreen(AppLinks.ERROR, onBack, onRetry, modifier,
        showBackButton = showBackButton,
        titleResId = if (error == NetworkError.NotFound) R.string.appointment_not_found else R.string.error_title,
        messageText = networkErrorText(error, retryAfterSeconds),
        actionResId = errorAction(error), primaryEnabled = retryAfterSeconds == 0, onBackgroundSync = onBackgroundSync)
}

@Composable
fun NetworkErrorFooter(error: NetworkError, retryAfterSeconds: Int, onRetry: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FlowSpace.small)) {
        Text(networkErrorText(error, retryAfterSeconds), textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.error)
        Button(onClick = onRetry, enabled = retryAfterSeconds == 0) {
            Text(stringResource(errorAction(error)))
        }
    }
}
