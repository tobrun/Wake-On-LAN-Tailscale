package com.tobrun.machinemanager

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tobrun.machinemanager.data.AgentSettings
import com.tobrun.machinemanager.ui.MachinesScreen
import com.tobrun.machinemanager.ui.MachinesViewModel
import com.tobrun.machinemanager.ui.SettingsScreen
import com.tobrun.machinemanager.ui.SettingsViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as MachineManagerApp
        setContent {
            AppTheme {
                val settings by app.settingsStore.settings.collectAsState(initial = null)
                val loaded = settings ?: return@AppTheme
                App(app, loaded)
            }
        }
    }
}

@Composable
private fun App(app: MachineManagerApp, settings: AgentSettings) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val machinesViewModel: MachinesViewModel = viewModel(
        factory = viewModelFactory { initializer { MachinesViewModel(app.repository) } },
    )

    if (showSettings || !settings.isConfigured) {
        val settingsViewModel: SettingsViewModel = viewModel(
            factory = viewModelFactory { initializer { SettingsViewModel(app.settingsStore, app.repository) } },
        )
        val back = if (settings.isConfigured) ({ showSettings = false }) else null
        if (back != null) BackHandler(onBack = back)
        SettingsScreen(settingsViewModel, onBack = back, onSaved = { showSettings = false })
    } else {
        MachinesScreen(machinesViewModel, onOpenSettings = { showSettings = true })
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}
