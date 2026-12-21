package com.ariellka.masterflow.ui.screens

import com.ariellka.masterflow.R

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ServerSettingsDialog(address: String, onSave: suspend (String) -> Unit, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableStateOf(address) }
    var saving by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.server_settings)) },
        text = {
            Column {
                Text(stringResource(R.string.server_settings_hint))
                OutlinedTextField(value, { value = it; invalid = false; failed = false },
                    label = { Text(stringResource(R.string.server_address)) }, modifier = Modifier.fillMaxWidth(),
                    enabled = !saving, singleLine = true, isError = invalid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                if (invalid) Text(stringResource(R.string.server_invalid_address), color = MaterialTheme.colorScheme.error)
                if (failed) Text(stringResource(R.string.server_save_error), color = MaterialTheme.colorScheme.error)
                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = !saving, onClick = {
                saving = true
                failed = false
                scope.launch {
                    try {
                        onSave(value)
                        onDismiss()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: IllegalArgumentException) {
                        invalid = true
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        saving = false
                    }
                }
            }) { Text(stringResource(R.string.server_save)) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.server_cancel)) }
        })
}
