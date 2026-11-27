# AEGIS Architecture

## 1. Application Architecture

AEGIS follows a single-activity, unidirectional **MVVM** architecture in Jetpack Compose, initialized through manual dependency injection in [`PocketAIApplication`](../app/src/main/java/com/pocketai/app/PocketAIApplication.kt).

```mermaid
flowchart TD
    UI["Compose UI Screens\n(Chat, Models, Memory, Settings, Onboarding)"]
    VM["ViewModels\n(ChatViewModel, ModelsViewModel, MemoryViewModel, SettingsViewModel, OnboardingViewModel)"]
    ORCH["AgentOrchestrator\n(PromptTemplateManager, ContextBudgetManager, ToolCallParser)"]
    TOOLS["ToolRegistry\n(Battery, Storage, Time, Haptic, Volume, Network, Brightness, Timer)"]
    REPO["Repositories & Prefs\n(ChatRepository, MemoryRepository, ModelRepository, PocketPreferences)"]
    DB["Persistence\n(Room: pocketai_offline.db | DataStore Preferences)"]
    ENG["LlamaCppEngine\n(GgufParser + DeviceCapabilityManager)"]
    JNI["LlamaNativeBridge\n(libpocketai_llama.so / pocketai_llama_jni.cpp)"]
    LLAMA["llama.cpp / ggml\n(ARM64 CPU Inference)"]

    UI --> VM
    VM --> ORCH
    VM --> REPO
    VM --> ENG
    ORCH --> TOOLS
    ORCH --> REPO
    ORCH --> ENG
    REPO --> DB
    ENG --> JNI
    JNI --> LLAMA
```

---

## 2. Layer Responsibilities

### UI & ViewModel Layer
- [`MainActivity`](../app/src/main/java/com/pocketai/app/MainActivity.kt) enables edge-to-edge rendering (`enableEdgeToEdge()`) and hosts [`PocketAIShell`](../app/src/main/java/com/pocketai/app/ui/PocketAIShell.kt).
- `PocketAIShell` observes `PocketPreferences.userPreferencesFlow` and gates between [`OnboardingScreen`](../app/src/main/java/com/pocketai/app/ui/screens/onboarding/OnboardingScreen.kt) and the main 4-tab `Scaffold` (`Chat`, `Models`, `Memory`, `Settings`).
- Each screen receives a `ViewModel` constructed via `ViewModelProvider.Factory` wired to singletons from `PocketAIApplication`.

### Room & DataStore Persistence
- **Room ([`PocketDatabase`](../app/src/main/java/com/pocketai/app/data/database/PocketDatabase.kt), `pocketai_offline.db`, version `1`):**
  - `ChatMessageEntity` via `ChatDao` / `ChatRepository`: stores user, assistant, and tool messages.
  - `MemoryFactEntity` via `MemoryDao` / `MemoryRepository`: stores persistent episodic facts (`MemoryScorer`, `EpisodicFactExtractor`).
- **DataStore ([`PocketPreferences`](../app/src/main/java/com/pocketai/app/data/datastore/PocketPreferences.kt)):**
  - Persists `selectedModelId`, `responseLengthProfile` (`FAST` / `SURFACE`, `BALANCED` / `ANALYTICAL`, `DETAILED` / `CRITICAL`), `contextLength`, `inferenceThreads`, `onboardingCompleted`, and `modelImported`.

---

## 3. Kotlin → JNI → `llama.cpp` Inference Flow

1. **Pre-Flight Checks ([`LlamaCppEngine`](../app/src/main/java/com/pocketai/app/inference/LlamaCppEngine.kt)):**
   - Parses GGUF header metadata via `GgufParser.parseHeader(file)` without loading weights.
   - Computes estimated memory (`modelSize + KV_CACHE_BYTES_PER_TOKEN * context + 350 MB` OS headroom) against `DeviceCapabilityManager.refreshMetrics().availableRamMb`.
2. **Native Initialization ([`LlamaNativeBridge`](../app/src/main/java/com/pocketai/app/inference/LlamaNativeBridge.kt)):**
   - Loads `libpocketai_llama.so` (compiled with CMake `3.22.1`, NDK `27.3.13750724`, `arm64-v8a`, 16 KB `LOAD` alignment).
   - Calls `initModelWithConfig(...)` with `useMmap = true` and CPU thread counts.
3. **Streaming Generation & Cancellation:**
   - `LlamaNativeBridge` streams token pieces back to Kotlin through `NativeInferenceCallback.onToken(token, tokenId)`.
   - Returning `false` or invoking `nativeStopInference` flips an atomic cancellation flag in C++ for immediate **Stop** response.

---

## 4. Model Preparation & Validation Flow

- [`ModelRepository`](../app/src/main/java/com/pocketai/app/data/repository/ModelRepository.kt) manages `AEGIS Core` inside `files/models/`:
  1. Checks `files/models/aegis-core.gguf` and legacy `files/models/qwen2.5-0.5b-instruct-q4_k_m.gguf` via `isValidCoreFile(...)` (file size >= `100,000,000` bytes and valid `GgufParser.parseHeader(...)`).
  2. Reuses an existing valid installation (atomically renaming legacy installs to `aegis-core.gguf` without duplicating data).
  3. If missing or corrupted, validates >= `550 MB` free storage (`StatFs`), extracts `assets/models/aegis-core.gguf` to `aegis-core.gguf.tmp`, validates the GGUF header and byte count, and atomically replaces the target file.

---

## 5. Onboarding State Flow

[`OnboardingViewModel`](../app/src/main/java/com/pocketai/app/ui/screens/onboarding/OnboardingViewModel.kt) manages three `SetupStep` states (`WELCOME` → `PREPARING` → `READY`):
1. `WELCOME`: Presents AEGIS overview and **Continue** action.
2. `PREPARING`: Runs 5 sequential `PreparationStage` steps on `Dispatchers.IO` (`PREPARING_ASSETS`, `INSTALLING_CORE`, `VERIFYING_COMPATIBILITY`, `INITIALIZING_INTELLIGENCE`, `FIRST_RESPONSE_TEST`), surfacing retry recovery on any failure.
3. `READY`: Marks `onboardingCompleted = true` in DataStore when the user taps **Start Chatting**.
4. `shouldShowOnboarding(...)` skips onboarding for upgraded users who already have a valid installed core (`onboardingCompleted == null && isCoreModelInstalled`).

---

## 6. Offline Device-Tool Flow

[`ToolRegistry`](../app/src/main/java/com/pocketai/app/tools/ToolRegistry.kt) registers 8 local tools:
- `DeviceBatteryTool` (`get_battery_status`)
- `DeviceStorageTool` (`get_storage_status`)
- `SystemTimeTool` (`get_system_time`)
- `VibrationTool` (`trigger_haptic`)
- `DeviceVolumeTool` (`adjust_volume`)
- `NetworkStatusTool` (`get_network_status`)
- `ScreenBrightnessTool` (`get_screen_brightness`)
- `DeviceTimerTool` (`set_timer`)

`AgentOrchestrator` routes direct hardware commands and validates parameters (`validateParameters`) before executing any tool.
