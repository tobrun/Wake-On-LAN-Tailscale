package com.tobrun.machinemanager.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class AgentRepositoryTest {
    private val server = MockWebServer()
    private lateinit var repository: AgentRepository

    @Before
    fun setUp() {
        server.start()
        val settings = AgentSettings(server.url("/").toString().removeSuffix("/"), "secret")
        repository = AgentRepository({ settings })
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `parses machine list and sends token`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """[{"id":"server","name":"Server","state":"shutting_down","last_change":1.5},
                   {"id":"ws","name":"WS","state":"hibernating","last_change":null,"extra":1}]"""
            )
        )

        val machines = repository.machines()

        assertEquals(
            listOf(
                Machine("server", "Server", MachineState.SHUTTING_DOWN, 1.5),
                Machine("ws", "WS", MachineState.UNKNOWN, null),
            ),
            machines,
        )
        val request = server.takeRequest()
        assertEquals("/api/machines", request.path)
        assertEquals("Bearer secret", request.getHeader("Authorization"))
    }

    @Test
    fun `wake posts to machine endpoint`() = runTest {
        server.enqueue(MockResponse().setBody("""{"id":"ws","name":"WS","state":"booting","last_change":2.0}"""))

        assertEquals(MachineState.BOOTING, repository.wake("ws").state)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/machines/ws/wake", request.path)
    }

    @Test
    fun `surfaces agent error detail`() = runTest {
        server.enqueue(MockResponse().setResponseCode(502).setBody("""{"detail":"shutdown failed: denied"}"""))
        assertFailsWith("shutdown failed: denied") { repository.shutdown("server") }
    }

    @Test
    fun `explains rejected token`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"detail":"invalid token"}"""))
        assertFailsWith("The agent rejected the token") { repository.machines() }
    }

    @Test
    fun `explains unreachable agent`() = runTest {
        server.shutdown()
        assertFailsWith("Agent unreachable — is Tailscale connected?") { repository.machines() }
    }

    @Test
    fun `requires configuration`() = runTest {
        val unconfigured = AgentRepository({ AgentSettings("", "") })
        assertFailsWith("Set the agent URL and token in settings") { unconfigured.machines() }
    }

    @Test
    fun `normalises base url`() {
        assertEquals("https://nas.ts.net/", AgentRepository.parseBaseUrl(" https://nas.ts.net ").toString())
        assertEquals("https://nas.ts.net/", AgentRepository.parseBaseUrl("https://nas.ts.net/").toString())
        assertNull(AgentRepository.parseBaseUrl("nas.ts.net"))
    }

    private suspend fun assertFailsWith(message: String, block: suspend () -> Unit) {
        try {
            block()
            fail("expected AgentException")
        } catch (e: AgentException) {
            assertEquals(message, e.message)
        }
    }
}
