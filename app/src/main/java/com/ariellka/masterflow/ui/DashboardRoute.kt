package com.ariellka.masterflow.ui

import com.ariellka.masterflow.data.remote.NetworkClient
import com.ariellka.masterflow.NetworkError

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
    onExit: () -> Unit,
    onRequestNetworkAccess: (() -> Unit) -> Unit = { it() },
    serverAddress: String = com.ariellka.masterflow.data.remote.NetworkClient.BASE_URL,
    onServerAddressChanged: suspend (String) -> Unit = {}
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
        onAction = { action ->
            val requiresNetwork = action == DashboardAction.Refresh || action == DashboardAction.Retry ||
                action == DashboardAction.Reauthorize || action == DashboardAction.StartBackgroundSync ||
                action == DashboardAction.RetryDetail
            if (requiresNetwork && (uiState.error == NetworkError.LocalNetworkPermissionRequired ||
                        uiState.backgroundSync?.errorCode == "permission")) {
                onRequestNetworkAccess { viewModel.onAction(action) }
            } else viewModel.onAction(action)
        },
        onRequestNetworkAccess = onRequestNetworkAccess,
        serverAddress = serverAddress,
        onServerAddressChanged = onServerAddressChanged,
        initialThemeMode = initialThemeMode,
        onThemeChanged = onThemeChanged,
        onDarkThemeChanged = onDarkThemeChanged,
        onExit = onExit
    )
}
