package com.tobrun.machinemanager.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsStore(private val context: Context) {
    private val baseUrlKey = stringPreferencesKey("base_url")
    private val tokenKey = stringPreferencesKey("token")

    val settings: Flow<AgentSettings> = context.dataStore.data.map {
        AgentSettings(baseUrl = it[baseUrlKey].orEmpty(), token = it[tokenKey].orEmpty())
    }

    suspend fun current(): AgentSettings = settings.first()

    suspend fun save(settings: AgentSettings) {
        context.dataStore.edit {
            it[baseUrlKey] = settings.baseUrl.trim()
            it[tokenKey] = settings.token.trim()
        }
    }
}
