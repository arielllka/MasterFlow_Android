package com.ariellka.masterflow

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ariellka.masterflow.feature.clients.R as ClientsR
import com.ariellka.masterflow.feature.clients.ui.ClientsScreen
import com.ariellka.masterflow.feature.clients.ui.ClientsUiState
import com.ariellka.masterflow.feature.clients.ui.NewClientDialog
import com.ariellka.masterflow.ui.theme.MasterFlowTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClientCreationScreenTest {
    @get:Rule val compose = createComposeRule()
    private fun label(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
    private fun field(id: Int) = compose.onNode(hasText(label(id)) and hasSetTextAction())

    @Test fun addClientOpensFormAndSaveShowsClientInDirectory() {
        var saved: List<String>? = null
        compose.setContent {
            var showForm by remember { mutableStateOf(false) }
            var clients by remember { mutableStateOf(emptyList<Client>()) }
            MasterFlowTheme {
                ClientsScreen(ClientsUiState(clients = clients, lastSuccessfulSync = 1L), onBack = {},
                    onAddClient = { showForm = true })
                if (showForm) NewClientDialog(false, false, onDismiss = { showForm = false },
                    onSave = { name, phone, email, notes ->
                        saved = listOf(name, phone, email, notes)
                        clients = clients + Client(42, name, phone, email, notes)
                        showForm = false
                    })
            }
        }
        compose.onNodeWithText(label(ClientsR.string.clients_add)).performClick()
        field(ClientsR.string.clients_name_label).performTextInput(" Анна ")
        field(ClientsR.string.clients_phone_label).performTextInput("+79001234567")
        field(ClientsR.string.clients_email_label).performTextInput("anna@example.com")
        field(ClientsR.string.clients_notes_label).performScrollTo().performTextInput("Первый визит")
        compose.onNodeWithText(label(ClientsR.string.clients_save))
            .assertHasClickAction().assertIsEnabled()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()

        compose.onNodeWithTag("client-42").assertIsDisplayed()
        compose.onNodeWithText("Анна").assertIsDisplayed()
        compose.onNodeWithText(label(ClientsR.string.clients_save)).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf("Анна", "+79001234567", "anna@example.com", "Первый визит"), saved)
        }
    }

    @Test fun blankNameShowsValidationErrorAndDoesNotSave() {
        var saves = 0
        compose.setContent {
            MasterFlowTheme {
                NewClientDialog(false, false, onDismiss = {}, onSave = { _, _, _, _ -> saves++ })
            }
        }
        field(ClientsR.string.clients_name_label).performTextInput("   ")
        compose.onNodeWithText(label(ClientsR.string.clients_save)).assertHasClickAction().performClick()

        field(ClientsR.string.clients_name_label).assertExists()
        compose.onNodeWithText(label(ClientsR.string.clients_check_fields)).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, saves) }
    }
}
