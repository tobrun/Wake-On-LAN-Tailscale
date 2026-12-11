package com.tobrun.machinemanager.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tobrun.machinemanager.data.AgentException
import com.tobrun.machinemanager.data.Machine
import com.tobrun.machinemanager.data.MachineRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MachinesUiState(
    val machines: List<Machine> = emptyList(),
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    /** Why the last refresh failed; shown as a banner until a refresh succeeds. */
    val error: String? = null,
    /** Machine ids with a wake/shutdown request in flight. */
    val busy: Set<String> = emptySet(),
    /** One-off feedback for a failed action; shown as a snackbar. */
    val message: String? = null,
)

class MachinesViewModel(private val repository: MachineRepository) : ViewModel() {

    private val _state = MutableStateFlow(MachinesUiState())
    val state: StateFlow<MachinesUiState> = _state.asStateFlow()

    /** Refreshes until cancelled; the screen runs this only while it is visible. */
    suspend fun poll() {
        while (true) {
            refresh()
            val fast = _state.value.machines.any { it.state.isTransitional }
            delay(if (fast) FAST_POLL_MS else POLL_MS)
        }
    }

    fun pullToRefresh() {
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            refresh()
            _state.update { it.copy(refreshing = false) }
        }
    }

    suspend fun refresh() {
        try {
            val machines = repository.machines()
            _state.update { it.copy(machines = machines, loading = false, error = null) }
        } catch (e: AgentException) {
            _state.update { it.copy(loading = false, error = e.message) }
        }
    }

    fun wake(id: String) = act(id) { repository.wake(id) }

    fun shutdown(id: String) = act(id) { repository.shutdown(id) }

    fun messageShown() = _state.update { it.copy(message = null) }

    private fun act(id: String, block: suspend () -> Machine) {
        if (id in _state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = it.busy + id) }
            try {
                val updated = block()
                _state.update { s ->
                    s.copy(machines = s.machines.map { if (it.id == updated.id) updated else it })
                }
            } catch (e: AgentException) {
                _state.update { it.copy(message = e.message) }
            } finally {
                _state.update { it.copy(busy = it.busy - id) }
            }
        }
    }

    companion object {
        const val POLL_MS = 5_000L
        const val FAST_POLL_MS = 2_000L
    }
}
