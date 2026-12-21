package com.ariellka.masterflow.ui.preview

import com.ariellka.masterflow.background.BackgroundSyncOperation
import com.ariellka.masterflow.background.SyncStatus
import com.ariellka.masterflow.navigation.AppLinks
import com.ariellka.masterflow.NetworkError
import com.ariellka.masterflow.ui.AppointmentEditorState
import com.ariellka.masterflow.ui.components.OfflineScreen
import com.ariellka.masterflow.ui.DashboardStatus
import com.ariellka.masterflow.ui.DashboardUiState
import com.ariellka.masterflow.ui.MasterFlowApp
import com.ariellka.masterflow.ui.screens.BackgroundSyncScreen
import com.ariellka.masterflow.ui.screens.FlowStateScreen
import com.ariellka.masterflow.ui.screens.NewAppointmentScreen

import com.ariellka.masterflow.feature.clients.ui.ClientsScreen
import com.ariellka.masterflow.feature.clients.ui.ClientsUiState
import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.ariellka.masterflow.ui.theme.MasterFlowTheme
import com.ariellka.masterflow.data.local.AppointmentSnapshot
import com.ariellka.masterflow.feature.clients.ui.NewClientDialog

@Preview(name = "Новая запись", group = "План", widthDp = 412, heightDp = 917)
@Composable
private fun NewAppointmentPreview() {
    MasterFlowTheme { Surface {
        NewAppointmentScreen(AppointmentEditorState(snapshot = AppointmentSnapshot(
            clients = previewDashboardState.clients, services = previewDashboardState.services)), {}, { _, _, _, _, _ -> },
            { _, _, _, _ -> }, {})
    } }
}

@Preview(name = "Новый клиент", group = "План", widthDp = 412, heightDp = 917)
@Composable
private fun NewClientPreview() {
    MasterFlowTheme { NewClientDialog(false, false, {}, { _, _, _, _ -> }) }
}

@Preview(name = "Фоновая синхронизация", group = "Состояния", widthDp = 412, heightDp = 917)
@Composable
private fun BackgroundSyncPreview() {
    MasterFlowTheme { Surface { BackgroundSyncScreen(previewDashboardState.copy(backgroundSync =
        BackgroundSyncOperation("11111111-2222-3333-4444-555555555555", SyncStatus.RUNNING,
            60, 1, 0, 0, null, false, null)), {}, {}) } }
}

@Preview(name = "Клиенты", group = "План", widthDp = 412, heightDp = 917)
@Composable
private fun ClientsPreview() {
    MasterFlowTheme { Surface { ClientsScreen(ClientsUiState(clients = previewDashboardState.clients,
        appointmentCounts = previewDashboardState.appointments.groupingBy { it.clientId }.eachCount(),
        lastSuccessfulSync = previewDashboardState.lastSuccessfulSync), {}) } }
}

@Preview(name = "Нет сети и кэша", group = "Состояния", widthDp = 412, heightDp = 917)
@Composable
private fun OfflinePreview() {
    MasterFlowTheme { Surface { OfflineScreen({}, {}) } }
}

@Preview(name = "Главная", group = "Главная", widthDp = 412, heightDp = 917)
@Preview(name = "Тёмная тема", group = "Главная", widthDp = 412, heightDp = 917, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DashboardPreview() {
    MasterFlowApp(null, 0, {}, previewDashboardState, {})
}

@Preview(name = "Расписание", group = "План", widthDp = 412, heightDp = 917)
@Composable
private fun SchedulePreview() {
    MasterFlowApp(AppLinks.SCHEDULE_LINK, 0, {}, previewDashboardState, {})
}

@Preview(name = "Нет результатов", group = "План", widthDp = 412, heightDp = 917)
@Composable
private fun EmptySearchPreview() {
    MasterFlowApp(AppLinks.SCHEDULE_LINK, 0, {}, previewDashboardState.copy(
        status = DashboardStatus.EMPTY_SEARCH,
        searchQuery = "Иван",
        scheduleAppointments = emptyList()
    ), {})
}

@Preview(name = "Запись клиента", group = "План", widthDp = 412, heightDp = 917)
@Composable
private fun AppointmentDetailPreview() {
    MasterFlowApp(AppLinks.appointmentLink(42), 0, {}, previewDashboardState, {})
}

@Preview(name = "Загрузка", group = "Состояния", widthDp = 412, heightDp = 917)
@Composable
private fun LoadingPreview() {
    MasterFlowApp(null, 0, {}, previewDashboardState.copy(status = DashboardStatus.LOADING), {})
}

@Preview(name = "Нет записей", group = "Состояния", widthDp = 412, heightDp = 917)
@Composable
private fun EmptyPreview() {
    MasterFlowApp(null, 0, {}, DashboardUiState(status = DashboardStatus.EMPTY), {})
}

@Preview(name = "Пустой раздел", group = "Состояния", widthDp = 412, heightDp = 917)
@Composable
private fun EmptyDestinationPreview() {
    MasterFlowTheme {
        Surface {
            FlowStateScreen(AppLinks.EMPTY, {}, {}, showPrimaryAction = false)
        }
    }
}

@Preview(name = "Ошибка ожидания", group = "Состояния", widthDp = 412, heightDp = 917)
@Composable
private fun ErrorPreview() {
    MasterFlowApp(null, 0, {}, DashboardUiState(status = DashboardStatus.ERROR, timedOut = true,
        error = NetworkError.Timeout), {})
}
