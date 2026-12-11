package com.tobrun.machinemanager.data

import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

interface MachineRepository {
    suspend fun machines(): List<Machine>
    suspend fun wake(id: String): Machine
    suspend fun shutdown(id: String): Machine

    /** Checks the agent is reachable and the token is accepted. */
    suspend fun testConnection(settings: AgentSettings)
}

class AgentRepository(
    private val settings: suspend () -> AgentSettings,
    private val baseClient: OkHttpClient = defaultClient(),
) : MachineRepository {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private var cached: Pair<AgentSettings, AgentApi>? = null

    override suspend fun machines() = call { it.machines() }
    override suspend fun wake(id: String) = call { it.wake(id) }
    override suspend fun shutdown(id: String) = call { it.shutdown(id) }

    override suspend fun testConnection(settings: AgentSettings) {
        val api = build(settings)
        translate { api.health() }
        translate { api.machines() }
    }

    private suspend fun <T> call(block: suspend (AgentApi) -> T): T {
        val current = settings()
        if (!current.isConfigured) throw AgentException("Set the agent URL and token in settings")
        val api = synchronized(this) {
            cached?.takeIf { it.first == current }?.second
                ?: build(current).also { cached = current to it }
        }
        return translate { block(api) }
    }

    private fun build(settings: AgentSettings): AgentApi {
        val url = parseBaseUrl(settings.baseUrl)
            ?: throw AgentException("Invalid agent URL: ${settings.baseUrl}")
        val client = baseClient.newBuilder()
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("Authorization", "Bearer ${settings.token.trim()}")
                        .build()
                )
            }
            .build()
        return Retrofit.Builder()
            .baseUrl(url)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(AgentApi::class.java)
    }

    private suspend fun <T> translate(block: suspend () -> T): T = try {
        block()
    } catch (e: HttpException) {
        val detail = e.response()?.errorBody()?.string()?.let {
            runCatching { json.decodeFromString<ErrorBody>(it).detail }.getOrNull()
        }
        val message = when (e.code()) {
            401 -> "The agent rejected the token"
            else -> detail ?: "Agent error (HTTP ${e.code()})"
        }
        throw AgentException(message, e)
    } catch (e: IOException) {
        throw AgentException("Agent unreachable — is Tailscale connected?", e)
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            // Shutdown waits on SSH, which the agent caps at 15s.
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        /** Accepts "https://nas.tailnet.ts.net" with or without a trailing slash. */
        fun parseBaseUrl(raw: String): HttpUrl? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val withSlash = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
            return withSlash.toHttpUrlOrNull()
        }
    }
}
