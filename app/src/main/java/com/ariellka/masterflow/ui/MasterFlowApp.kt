package com.ariellka.masterflow.ui

import com.ariellka.masterflow.AppDestination
import com.ariellka.masterflow.data.remote.NetworkClient
import com.ariellka.masterflow.navigation.AppLinks
import com.ariellka.masterflow.navigation.initialBackStack
import com.ariellka.masterflow.navigation.navigateTo
import com.ariellka.masterflow.navigation.openLink
import com.ariellka.masterflow.navigation.popDestination
import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.R
import com.ariellka.masterflow.ui.components.CacheStatus
import com.ariellka.masterflow.ui.components.FlowBottomBar
import com.ariellka.masterflow.ui.components.OfflineScreen
import com.ariellka.masterflow.ui.screens.AppointmentDetailScreen
import com.ariellka.masterflow.ui.screens.BackgroundSyncScreen
import com.ariellka.masterflow.ui.screens.FlowStateScreen
import com.ariellka.masterflow.ui.screens.MainScreen
import com.ariellka.masterflow.ui.screens.NetworkErrorScreen
import com.ariellka.masterflow.ui.screens.NewAppointmentRoute
import com.ariellka.masterflow.ui.screens.ScheduleScreen
import com.ariellka.masterflow.ui.screens.ServerSettingsDialog
import com.ariellka.masterflow.ui.screens.ServicesScreen

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import com.ariellka.masterflow.feature.clients.ui.ClientsRoute
import com.ariellka.masterflow.ui.theme.FlowSpace
import com.ariellka.masterflow.ui.theme.MasterFlowTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MasterFlowApp(
    initialLink: String?,
    linkVersion: Int,
    onShare: () -> Unit,
    uiState: DashboardUiState,
    onAction: (DashboardAction) -> Unit,
    initialThemeMode: String = "system",
    onThemeChanged: (String) -> Unit = {},
    onDarkThemeChanged: (Boolean) -> Unit = {},
    onExit: () -> Unit = {},
    onRequestNetworkAccess: (() -> Unit) -> Unit = { it() },
    serverAddress: String = com.ariellka.masterflow.data.remote.NetworkClient.BASE_URL,
    onServerAddressChanged: suspend (String) -> Unit = {}
) {
    val backStack = rememberNavBackStack(*initialBackStack(initialLink).toTypedArray())
    val destination = backStack.lastOrNull() as? AppDestination ?: AppDestination.Home
    var showMore by rememberSaveable { mutableStateOf(false) }
    var showServerSettings by rememberSaveable { mutableStateOf(false) }
    var themeMode by rememberSaveable(initialThemeMode) { mutableStateOf(initialThemeMode) }
    val darkTheme = if (themeMode == "system") isSystemInDarkTheme() else themeMode == "dark"
    val homeListState = rememberLazyListState()
    val scheduleListState = rememberLazyListState()
    val goHome = { backStack.navigateTo(AppDestination.Home); showMore = false }
    val goBack = {
        if (!backStack.popDestination()) onExit()
        showMore = false
    }

    SideEffect { onDarkThemeChanged(darkTheme) }
    LaunchedEffect(destination) {
        if (destination is AppDestination.Detail) onAction(DashboardAction.LoadDetail(destination.appointmentId))
    }
    LaunchedEffect(uiState.pendingNavigation?.id) {
        uiState.pendingNavigation?.let { event ->
            backStack.navigateTo(event.destination)
            showMore = false
            onAction(DashboardAction.NavigationHandled(event.id))
        }
    }
    LaunchedEffect(linkVersion) {
        if (linkVersion > 0) {
            backStack.openLink(initialLink)
            showMore = false
        }
    }

    MasterFlowTheme(darkTheme = darkTheme) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (destination == AppDestination.Home ||
                    destination == AppDestination.Schedule || destination == AppDestination.Clients || destination == AppDestination.Services) {
                    FlowBottomBar(
                        selectedDestination = destination,
                        onNavigate = { onAction(DashboardAction.OpenScreen(it)) },
                        onMore = { showMore = true }
                    )
                }
            }
        ) { padding ->
            val screenModifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
            NavDisplay(
                backStack = backStack,
                entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
                modifier = screenModifier,
                onBack = goBack,
                entryProvider = entryProvider {
                    entry<AppDestination.Home> {
                        when (uiState.status) {
                            DashboardStatus.LOADING -> FlowStateScreen(AppLinks.LOADING, onExit, {},
                                onBackgroundSync = { onAction(DashboardAction.OpenScreen(AppDestination.BackgroundSync)) })
                            DashboardStatus.OFFLINE -> OfflineScreen(onExit, { onAction(DashboardAction.Retry) },
                                onBackgroundSync = { onAction(DashboardAction.OpenScreen(AppDestination.BackgroundSync)) })
                            DashboardStatus.ERROR -> NetworkErrorScreen(
                                uiState.error, uiState.retryAfterSeconds, onExit,
                                { onAction(if (uiState.error == NetworkError.Unauthorized) DashboardAction.Reauthorize else DashboardAction.Retry) },
                                onBackgroundSync = { onAction(DashboardAction.OpenScreen(AppDestination.BackgroundSync)) }
                            )
                            DashboardStatus.EMPTY -> Column {
                                CacheStatus(uiState, onAction, Modifier.padding(FlowSpace.page))
                                FlowStateScreen(AppLinks.EMPTY, onExit,
                                    { onAction(DashboardAction.OpenScreen(AppDestination.NewAppointment)) }, Modifier.weight(1f))
                            }
                            DashboardStatus.CONTENT, DashboardStatus.EMPTY_SEARCH -> MainScreen(
                                uiState = uiState,
                                onAction = onAction,
                                modifier = Modifier.fillMaxSize().testTag("home-screen"),
                                onShare = onShare,
                                onToggleTheme = {
                                    themeMode = if (darkTheme) "light" else "dark"
                                    onThemeChanged(themeMode)
                                },
                                darkTheme = darkTheme,
                                listState = homeListState
                            )
                        }
                    }
                    entry<AppDestination.Schedule> {
                        ScheduleRoute(uiState, onAction, goBack,
                            Modifier.fillMaxSize().testTag("schedule-screen"), scheduleListState, onRequestNetworkAccess)
                    }
                    entry<AppDestination.BackgroundSync> {
                        BackgroundSyncScreen(uiState, onAction, goBack)
                    }
                    entry<AppDestination.Detail> { key ->
                        AppointmentDetailScreen(key.appointmentId, uiState, goBack,
                            { onAction(DashboardAction.RetryDetail) })
                    }
                    entry<AppDestination.Clients> {
                        ClientsRoute(onBack = goBack, onRequestNetworkAccess = onRequestNetworkAccess)
                    }
                    entry<AppDestination.Services> {
                        ServicesScreen(uiState, onAction, goBack)
                    }
                    entry<AppDestination.NewAppointment> {
                        NewAppointmentRoute(onBack = goBack, onRequestNetworkAccess = onRequestNetworkAccess, onSaved = {
                            onAction(DashboardAction.ClearFilters)
                            onAction(DashboardAction.Refresh)
                            backStack.popDestination()
                            backStack.navigateTo(AppDestination.Schedule)
                        })
                    }
                    entry<AppDestination.InvalidLink> {
                        FlowStateScreen(AppLinks.INVALID, goBack, goHome)
                    }
                }
            )
        }
        if (showMore) {
            ModalBottomSheet(onDismissRequest = { showMore = false }, containerColor = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxWidth().padding(FlowSpace.page),
                    verticalArrangement = Arrangement.spacedBy(FlowSpace.small)) {
                    Text(stringResource(R.string.more), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { showMore = false; showServerSettings = true }) {
                        Text(stringResource(R.string.server_settings))
                    }
                    TextButton(onClick = {
                        showMore = false
                        onAction(DashboardAction.OpenScreen(AppDestination.BackgroundSync))
                    }, modifier = Modifier.fillMaxWidth().testTag("open-background-sync")) {
                        Text(stringResource(R.string.background_sync))
                    }
                    TextButton(
                        onClick = { showMore = false; onAction(DashboardAction.Refresh) },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.secondary),
                        modifier = Modifier.fillMaxWidth().heightIn(min = FlowSpace.touch).testTag("refresh")
                    ) { Text(stringResource(R.string.refresh)) }
                    TextButton(onClick = { showMore = false; onShare() }, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.secondary)) {
                        Icon(painterResource(R.drawable.ic_share), null)
                        Text(stringResource(R.string.share_app), Modifier.padding(start = FlowSpace.small))
                    }
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                }
            }
        }
        if (showServerSettings) ServerSettingsDialog(serverAddress, onServerAddressChanged, { showServerSettings = false })
    }
}
