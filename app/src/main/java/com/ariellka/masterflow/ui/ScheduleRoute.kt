package com.ariellka.masterflow.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ariellka.masterflow.R
import com.ariellka.masterflow.ui.screens.ScheduleScreen

@Composable
fun ScheduleRoute(uiState: DashboardUiState, onAction: (DashboardAction) -> Unit, onBack: () -> Unit,
    modifier: Modifier, listState: LazyListState, onRequestNetworkAccess: (() -> Unit) -> Unit,
    viewModel: ScheduleExportViewModel = hiltViewModel()) {
    val exportState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val title = stringResource(R.string.schedule_export_title)
    LaunchedEffect(exportState.uri) {
        exportState.uri?.let { value ->
            val uri = Uri.parse(value)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                context.startActivity(Intent.createChooser(intent, title))
                viewModel.handled(value)
            } catch (_: ActivityNotFoundException) {
                viewModel.handled(value, failed = true)
            } catch (_: SecurityException) {
                viewModel.handled(value, failed = true)
            }
        }
    }
    ScheduleScreen(uiState, onAction, onBack, modifier, listState, exportState,
        onExport = { onRequestNetworkAccess { viewModel.download() } }, onCancelExport = viewModel::cancel)
}