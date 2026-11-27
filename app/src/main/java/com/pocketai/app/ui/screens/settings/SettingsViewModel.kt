package com.pocketai.app.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pocketai.app.data.datastore.PocketPreferences
import com.pocketai.app.data.datastore.UserPreferences
import com.pocketai.app.device.DeviceCapabilityManager
import com.pocketai.app.device.DeviceMetrics
import com.pocketai.app.inference.ResponseLengthProfile
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val preferences: PocketPreferences,
    private val deviceCapabilityManager: DeviceCapabilityManager
) : ViewModel() {

    val userPreferences: StateFlow<UserPreferences> = preferences.userPreferencesFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            UserPreferences(
                selectedModelId = "smollm2_1.7b_q4_k_m",
                inferenceThreads = 2,
                contextLength = 2048,
                lowRamMode = true,
                batterySaverMode = false,
                confirmSensitiveTools = true
            )
        )

    val metrics: StateFlow<DeviceMetrics> = deviceCapabilityManager.metrics

    fun setLowRamMode(enabled: Boolean) {
        viewModelScope.launch { preferences.setLowRamMode(enabled) }
    }

    fun setBatterySaver(enabled: Boolean) {
        viewModelScope.launch { preferences.setBatterySaver(enabled) }
    }

    fun setInferenceThreads(threads: Int) {
        viewModelScope.launch { preferences.setInferenceThreads(threads) }
    }

    fun setContextLength(length: Int) {
        viewModelScope.launch { preferences.setContextLength(length) }
    }

    fun setConfirmSensitiveTools(enabled: Boolean) {
        viewModelScope.launch { preferences.setConfirmSensitiveTools(enabled) }
    }

    fun setResponseLengthProfile(profile: ResponseLengthProfile) {
        viewModelScope.launch { preferences.setResponseLengthProfile(profile) }
    }

    companion object {
        fun provideFactory(
            preferences: PocketPreferences,
            deviceCapabilityManager: DeviceCapabilityManager
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SettingsViewModel(preferences, deviceCapabilityManager) as T
            }
        }
    }
}
