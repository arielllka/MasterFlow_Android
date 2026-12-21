package com.ariellka.masterflow.ui.preview

import com.ariellka.masterflow.Client
import com.ariellka.masterflow.model.Appointment
import com.ariellka.masterflow.model.services
import com.ariellka.masterflow.ui.DashboardStatus
import com.ariellka.masterflow.ui.DashboardUiState

import java.time.LocalDate
import java.time.LocalTime

private val previewAnna = Appointment(1, "Анна К.", "Услуга", LocalTime.of(14, 30), 60, 3, 1, 1)
private val previewMaria = Appointment(2, "Мария С.", "Услуга", LocalTime.of(15, 30), 60, 3, 2, 1)
private val previewOlga = Appointment(42, "Ольга М.", "Услуга", LocalTime.of(16, 30), 60, 3, 3, 1)

internal val previewDashboardState = DashboardUiState(
    status = DashboardStatus.CONTENT,
    date = LocalDate.of(2026, 11, 9),
    appointments = listOf(previewAnna, previewMaria, previewOlga),
    appointmentsById = listOf(previewAnna, previewMaria, previewOlga).associateBy { it.id },
    scheduleAppointments = listOf(previewAnna, previewMaria, previewOlga),
    services = services,
    clients = listOf(
        Client(1, "Анна К.", "+7 900 000-01-01", "anna@example.com", "Просит напоминать о визите за день."),
        Client(2, "Мария С.", "+7 900 000-02-02", "maria@example.com"),
        Client(3, "Ольга М.", "+7 900 000-03-03", "olga@example.com")
    ),
    appointmentCount = 3,
    totalRevenue = 9,
    nextAppointment = previewAnna
)
