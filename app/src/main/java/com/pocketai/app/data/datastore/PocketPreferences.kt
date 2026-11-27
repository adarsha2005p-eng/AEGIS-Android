package com.pocketai.app.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pocketai.app.inference.ResponseLengthProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "pocketai_preferences")

data class UserPreferences(
    val selectedModelId: String,
    val inferenceThreads: Int,
    val contextLength: Int,
    val lowRamMode: Boolean,
    val batterySaverMode: Boolean,
    val confirmSensitiveTools: Boolean,
    val responseLengthProfile: ResponseLengthProfile = ResponseLengthProfile.BALANCED,
    val onboardingCompleted: Boolean? = null,
    val modelImported: Boolean = false
)

class PocketPreferences(private val context: Context) {

    companion object {
        val KEY_SELECTED_MODEL = stringPreferencesKey("selected_model_id")
        val KEY_INFERENCE_THREADS = intPreferencesKey("inference_threads")
        val KEY_CONTEXT_LENGTH = intPreferencesKey("context_length")
        val KEY_LOW_RAM_MODE = booleanPreferencesKey("low_ram_mode")
        val KEY_BATTERY_SAVER = booleanPreferencesKey("battery_saver")
        val KEY_CONFIRM_TOOLS = booleanPreferencesKey("confirm_sensitive_tools")
        val KEY_RESPONSE_PROFILE = stringPreferencesKey("response_length_profile")
        val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val KEY_MODEL_IMPORTED = booleanPreferencesKey("aegis_core_imported")
    }

    val userPreferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val profileName = prefs[KEY_RESPONSE_PROFILE] ?: ResponseLengthProfile.BALANCED.name
        val profile = runCatching { ResponseLengthProfile.valueOf(profileName) }
            .getOrDefault(ResponseLengthProfile.BALANCED)
        UserPreferences(
            selectedModelId = prefs[KEY_SELECTED_MODEL] ?: "qwen2.5_0.5b_q4_k_m",
            inferenceThreads = prefs[KEY_INFERENCE_THREADS] ?: 4,
            contextLength = prefs[KEY_CONTEXT_LENGTH] ?: 2048,
            lowRamMode = prefs[KEY_LOW_RAM_MODE] ?: true,
            batterySaverMode = prefs[KEY_BATTERY_SAVER] ?: false,
            confirmSensitiveTools = prefs[KEY_CONFIRM_TOOLS] ?: true,
            responseLengthProfile = profile,
            onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED],
            modelImported = prefs[KEY_MODEL_IMPORTED] ?: false
        )
    }

    suspend fun setSelectedModel(modelId: String) {
        context.dataStore.edit { it[KEY_SELECTED_MODEL] = modelId }
    }

    suspend fun setInferenceThreads(threads: Int) {
        context.dataStore.edit { it[KEY_INFERENCE_THREADS] = threads }
    }

    suspend fun setContextLength(length: Int) {
        context.dataStore.edit { it[KEY_CONTEXT_LENGTH] = length }
    }

    suspend fun setLowRamMode(enabled: Boolean) {
        context.dataStore.edit { it[KEY_LOW_RAM_MODE] = enabled }
    }

    suspend fun setBatterySaver(enabled: Boolean) {
        context.dataStore.edit { it[KEY_BATTERY_SAVER] = enabled }
    }

    suspend fun setConfirmSensitiveTools(enabled: Boolean) {
        context.dataStore.edit { it[KEY_CONFIRM_TOOLS] = enabled }
    }

    suspend fun setResponseLengthProfile(profile: ResponseLengthProfile) {
        context.dataStore.edit { it[KEY_RESPONSE_PROFILE] = profile.name }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[KEY_ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setModelImported(imported: Boolean) {
        context.dataStore.edit { it[KEY_MODEL_IMPORTED] = imported }
    }
}
