package com.ariellka.masterflow.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.R
import com.ariellka.masterflow.ui.ScheduleExportState
import com.ariellka.masterflow.ui.theme.FlowCorners
import com.ariellka.masterflow.ui.theme.FlowSpace
import kotlinx.coroutines.delay

@Composable
fun ScheduleExportAction(state: ScheduleExportState, onExport: () -> Unit, onCancel: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.retryAt) {
        now = System.currentTimeMillis()
        while (now < (state.retryAt ?: 0)) { delay(1_000); now = System.currentTimeMillis() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(FlowSpace.tiny)) {
        OutlinedButton(onClick = onExport, enabled = !state.downloading && now >= (state.retryAt ?: 0),
            modifier = Modifier.fillMaxWidth(), shape = FlowCorners.button) {
            Text(stringResource(if (state.downloading) R.string.schedule_export_downloading else R.string.schedule_export))
        }
        if (state.downloading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = onCancel) { Text(stringResource(R.string.schedule_export_cancel)) }
        }
        if (state.fileError) Text(stringResource(R.string.schedule_export_file_error), color = MaterialTheme.colorScheme.error)
        state.error?.let { error ->
            Text(stringResource(when (error) {
                NetworkError.LocalNetworkPermissionRequired -> R.string.schedule_export_permission
                NetworkError.InvalidData -> R.string.schedule_export_invalid
                NetworkError.NotFound -> R.string.schedule_export_not_found
                is NetworkError.RateLimited -> R.string.schedule_export_rate_limited
                else -> R.string.schedule_export_network_error
            }), color = MaterialTheme.colorScheme.error)
        }
    }
}