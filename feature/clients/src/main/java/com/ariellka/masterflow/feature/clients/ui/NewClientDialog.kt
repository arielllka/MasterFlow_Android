package com.ariellka.masterflow.feature.clients.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ariellka.masterflow.feature.clients.R

@Composable
fun NewClientDialog(saving: Boolean, failed: Boolean, onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val nameValid = name.isNotBlank()
    val phoneValid = phone.isBlank() || phone.count { it.isDigit() } in 7..15
    val emailValid = email.isBlank() || email.trim().matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
    AlertDialog(onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.clients_add)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it.take(100) }, label = { Text(stringResource(R.string.clients_name_label)) },
                    enabled = !saving, singleLine = true, isError = submitted && !nameValid, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phone, { phone = it.take(30) }, label = { Text(stringResource(R.string.clients_phone_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), enabled = !saving,
                    singleLine = true, isError = submitted && !phoneValid, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(email, { email = it.take(254) }, label = { Text(stringResource(R.string.clients_email_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), enabled = !saving,
                    singleLine = true, isError = submitted && !emailValid, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it.take(2000) }, label = { Text(stringResource(R.string.clients_notes_label)) },
                    enabled = !saving, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                if (submitted && !(nameValid && phoneValid && emailValid)) Text(stringResource(R.string.clients_check_fields),
                    color = MaterialTheme.colorScheme.error)
                if (failed) Text(stringResource(R.string.clients_save_error), color = MaterialTheme.colorScheme.error)
                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = !saving, onClick = {
                submitted = true
                if (nameValid && phoneValid && emailValid) onSave(name.trim(), phone.trim(), email.trim(), notes.trim())
            }) { Text(stringResource(R.string.clients_save)) }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.clients_cancel)) } })
}
