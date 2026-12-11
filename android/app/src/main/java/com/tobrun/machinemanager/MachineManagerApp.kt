package com.tobrun.machinemanager

import android.app.Application
import com.tobrun.machinemanager.data.AgentRepository
import com.tobrun.machinemanager.data.MachineRepository
import com.tobrun.machinemanager.data.SettingsStore

class MachineManagerApp : Application() {
    val settingsStore by lazy { SettingsStore(this) }
    val repository: MachineRepository by lazy { AgentRepository(settingsStore::current) }
}
