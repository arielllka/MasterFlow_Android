package com.ariellka.masterflow.feature.clients.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun ClientsRoute(onBack: () -> Unit, viewModel: ClientsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.refresh(force = false) }
    ClientsScreen(state, onBack, viewModel::updateQuery, { viewModel.refresh() })
}
