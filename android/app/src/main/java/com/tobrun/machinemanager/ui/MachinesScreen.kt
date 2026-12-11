package com.tobrun.machinemanager.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.tobrun.machinemanager.data.Machine
import com.tobrun.machinemanager.data.MachineState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MachinesScreen(viewModel: MachinesViewModel, onOpenSettings: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbar = remember { SnackbarHostState() }
    var confirmShutdown by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.poll() }
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.messageShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Machines") },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = viewModel::pullToRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            if (state.loading && state.machines.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    state.error?.let { error ->
                        item { ErrorBanner(error) }
                    }
                    items(state.machines, key = { it.id }) { machine ->
                        MachineCard(
                            machine = machine,
                            busy = machine.id in state.busy,
                            onWake = { viewModel.wake(machine.id) },
                            onShutdown = { confirmShutdown = machine.id },
                        )
                    }
                }
            }
        }
    }

    val target = state.machines.find { it.id == confirmShutdown }
    if (target != null) {
        AlertDialog(
            onDismissRequest = { confirmShutdown = null },
            title = { Text("Shut down ${target.name}?") },
            text = { Text("Anything running on it will be stopped.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.shutdown(target.id)
                    confirmShutdown = null
                }) { Text("Shut down") }
            },
            dismissButton = {
                TextButton(onClick = { confirmShutdown = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            message,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun MachineCard(
    machine: Machine,
    busy: Boolean,
    onWake: () -> Unit,
    onShutdown: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(machine.name, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(4.dp))
                StatusChip(machine.state)
            }
            when {
                busy || machine.state.isTransitional -> CircularProgressIndicator(Modifier.size(32.dp))
                machine.state == MachineState.OFFLINE -> Button(onClick = onWake) { Text("Wake") }
                machine.state == MachineState.ONLINE -> Button(
                    onClick = onShutdown,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Shut down") }
            }
        }
    }
}

@Composable
private fun StatusChip(state: MachineState) {
    val (label, color) = when (state) {
        MachineState.ONLINE -> "Online" to Color(0xFF2E7D32)
        MachineState.OFFLINE -> "Offline" to Color(0xFF757575)
        MachineState.BOOTING -> "Booting…" to Color(0xFFF9A825)
        MachineState.SHUTTING_DOWN -> "Shutting down…" to Color(0xFFF9A825)
        MachineState.UNKNOWN -> "Unknown" to Color(0xFF757575)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(color = color, shape = CircleShape, modifier = Modifier.size(10.dp)) {}
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
