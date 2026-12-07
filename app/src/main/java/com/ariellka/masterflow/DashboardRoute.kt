package com.ariellka.masterflow

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun DashboardRoute(
    viewModel: DashboardViewModel,
    initialLink: String?,
    linkVersion: Int,
    onShare: () -> Unit,
    initialThemeMode: String,
    onThemeChanged: (String) -> Unit,
    onDarkThemeChanged: (Boolean) -> Unit,
    onExit: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.loadOnce()
            while (isActive) {
                delay(15_000)
                viewModel.refreshIfStale()
            }
        }
    }
    MasterFlowApp(
        initialLink = initialLink,
        linkVersion = linkVersion,
        onShare = onShare,
        uiState = uiState,
        onAction = viewModel::onAction,
        initialThemeMode = initialThemeMode,
        onThemeChanged = onThemeChanged,
        onDarkThemeChanged = onDarkThemeChanged,
        onExit = onExit
    )
}
