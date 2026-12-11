package com.tobrun.machinemanager.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tobrun.machinemanager.data.AgentException
import com.tobrun.machinemanager.data.AgentSettings
import com.tobrun.machinemanager.data.MachineRepository
import com.tobrun.machinemanager.data.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val baseUrl: String = "",
    val token: String = "",
    val loaded: Boolean = false,
    val testing: Boolean = false,
    val testResult: String? = null,
    val testOk: Boolean = false,
)

class SettingsViewModel(
    private val store: SettingsStore,
    private val repository: MachineRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val current = store.current()
            _state.update { it.copy(baseUrl = current.baseUrl, token = current.token, loaded = true) }
        }
    }

    fun onBaseUrlChange(value: String) = _state.update { it.copy(baseUrl = value, testResult = null) }

    fun onTokenChange(value: String) = _state.update { it.copy(token = value, testResult = null) }

    fun testConnection() {
        val settings = current()
        viewModelScope.launch {
            _state.update { it.copy(testing = true, testResult = null) }
            val result = try {
                repository.testConnection(settings)
                "Connected" to true
            } catch (e: AgentException) {
                (e.message ?: "Failed") to false
            }
            _state.update { it.copy(testing = false, testResult = result.first, testOk = result.second) }
        }
    }

    fun save(onSaved: () -> Unit) {
        val settings = current()
        viewModelScope.launch {
            store.save(settings)
            onSaved()
        }
    }

    private fun current() = _state.value.let { AgentSettings(it.baseUrl, it.token) }
}
