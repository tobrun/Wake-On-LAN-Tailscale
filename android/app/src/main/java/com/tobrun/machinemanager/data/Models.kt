package com.tobrun.machinemanager.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class MachineState {
    @SerialName("online") ONLINE,
    @SerialName("offline") OFFLINE,
    @SerialName("booting") BOOTING,
    @SerialName("shutting_down") SHUTTING_DOWN,
    UNKNOWN;

    val isTransitional: Boolean get() = this == BOOTING || this == SHUTTING_DOWN
}

@Serializable
data class Machine(
    val id: String,
    val name: String,
    // Unknown values from a newer agent fall back to UNKNOWN instead of failing.
    val state: MachineState = MachineState.UNKNOWN,
    @SerialName("last_change") val lastChange: Double? = null,
)

@Serializable
internal data class ErrorBody(val detail: String? = null)

data class AgentSettings(val baseUrl: String, val token: String) {
    val isConfigured: Boolean get() = baseUrl.isNotBlank() && token.isNotBlank()
}

class AgentException(message: String, cause: Throwable? = null) : Exception(message, cause)
