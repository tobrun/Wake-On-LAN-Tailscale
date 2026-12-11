package com.tobrun.machinemanager.ui

import com.tobrun.machinemanager.data.AgentException
import com.tobrun.machinemanager.data.AgentSettings
import com.tobrun.machinemanager.data.Machine
import com.tobrun.machinemanager.data.MachineRepository
import com.tobrun.machinemanager.data.MachineState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeRepository : MachineRepository {
    var machines = listOf(
        Machine("server", "Server", MachineState.ONLINE),
        Machine("ws", "Workstation", MachineState.OFFLINE),
    )
    var failWith: String? = null
    var listCalls = 0
    val actions = mutableListOf<String>()

    override suspend fun machines(): List<Machine> {
        listCalls++
        failWith?.let { throw AgentException(it) }
        return machines
    }

    override suspend fun wake(id: String) = act("wake:$id", id, MachineState.BOOTING)

    override suspend fun shutdown(id: String) = act("shutdown:$id", id, MachineState.SHUTTING_DOWN)

    override suspend fun testConnection(settings: AgentSettings) = Unit

    private fun act(action: String, id: String, state: MachineState): Machine {
        failWith?.let { throw AgentException(it) }
        actions += action
        machines = machines.map { if (it.id == id) it.copy(state = state) else it }
        return machines.first { it.id == id }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MachinesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeRepository()
    private lateinit var viewModel: MachinesViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = MachinesViewModel(repository)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `refresh loads machines and clears error`() = runTest(dispatcher) {
        repository.failWith = "Agent unreachable"
        viewModel.refresh()
        assertEquals("Agent unreachable", viewModel.state.value.error)
        assertEquals(false, viewModel.state.value.loading)

        repository.failWith = null
        viewModel.refresh()
        assertNull(viewModel.state.value.error)
        assertEquals(repository.machines, viewModel.state.value.machines)
    }

    @Test
    fun `wake updates machine in place`() = runTest(dispatcher) {
        viewModel.refresh()
        viewModel.wake("ws")
        advanceUntilIdle()

        assertEquals(listOf("wake:ws"), repository.actions)
        assertEquals(MachineState.BOOTING, viewModel.state.value.machines[1].state)
        assertTrue(viewModel.state.value.busy.isEmpty())
    }

    @Test
    fun `failed action becomes a one-off message`() = runTest(dispatcher) {
        viewModel.refresh()
        repository.failWith = "shutdown failed: denied"
        viewModel.shutdown("server")
        advanceUntilIdle()

        assertEquals("shutdown failed: denied", viewModel.state.value.message)
        assertEquals(MachineState.ONLINE, viewModel.state.value.machines[0].state)
        viewModel.messageShown()
        assertNull(viewModel.state.value.message)
    }

    @Test
    fun `polls faster while a machine is transitioning`() = runTest(dispatcher) {
        val job = launch { viewModel.poll() }
        runCurrent()
        assertEquals(1, repository.listCalls)

        advanceTimeBy(MachinesViewModel.FAST_POLL_MS + 1)
        assertEquals("idle machines poll slowly", 1, repository.listCalls)
        advanceTimeBy(MachinesViewModel.POLL_MS)
        assertEquals(2, repository.listCalls)

        // Now at t=7001; the next poll is due at t=10000 and sees a transitional state.
        repository.machines = repository.machines.map { it.copy(state = MachineState.BOOTING) }
        advanceTimeBy(3_000)
        assertEquals(3, repository.listCalls)
        advanceTimeBy(MachinesViewModel.FAST_POLL_MS)
        assertEquals("transitional machines poll fast", 4, repository.listCalls)

        job.cancel()
    }
}
