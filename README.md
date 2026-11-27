# AEGIS

**A private, offline-first AI assistant for Android powered by local llama.cpp inference.**

---

## 1. Project Overview

AEGIS (`com.pocketai.app`) is a native Android application that executes large language model (LLM) inference completely on-device using `llama.cpp` over JNI. Designed around strict privacy and offline-first operation, AEGIS declares **zero `INTERNET` permission** in its Android manifest—all conversations, long-term memory facts, model weights, and token generation remain locally on the device.

## 2. Key Features

- **100% Offline Inference:** Streaming token generation via `llama.cpp` (`libpocketai_llama.so`) compiled natively for `arm64-v8a` with 16 KB ELF page-size alignment.
- **Single Fixed AI Engine (`AEGIS Core`):** Deterministic, streamlined single-model experience without confusing multi-model catalogues.
- **Three Output Profiles:** Switch directly in Chat between **SURFACE** (`96` max tokens), **ANALYTICAL** (`160` max tokens), and **CRITICAL** (`256` max tokens), with natural EOS stopping and DataStore persistence.
- **Local Persistence & Memory:** Room database (`pocketai_offline.db`) for conversation history (`ChatMessageEntity`) and episodic memory (`MemoryFactEntity`), plus Jetpack DataStore (`PocketPreferences`) for user settings.
- **Offline Device Tools:** `ToolRegistry` provides local hardware diagnostics and actions (Battery, Storage, System Time, Haptic Vibration, Volume, Network Status, Screen Brightness, and Timer) with parameter validation and safety confirmation.
- **Guided First-Time Setup:** Multi-step onboarding (`OnboardingScreen`) with device compatibility checks (`DeviceCapabilityManager`), automatic built-in asset preparation (`aegis-core.gguf`), first-response verification, and recovery.

## 3. Screenshots

| Chat (Ready) | Chat (Offline Inference) | Welcome | Compatibility Check |
|---|---|---|---|
| ![Chat Ready](docs/assets/screenshots/chat_ready.png) | ![Chat Inference](docs/assets/screenshots/chat_inference.png) | ![Welcome](docs/assets/screenshots/onboarding_welcome.png) | ![Compatibility](docs/assets/screenshots/onboarding_compatibility.png) |

| Model Preparation | Models / Memory / Settings |
|---|---|
| ![Model Prep](docs/assets/screenshots/onboarding_model_prep.png) | *Placeholder: add clean screenshots of the Models, Memory, and Settings screens.* |

## 4. Technology Stack

- **Language & UI:** Kotlin `2.0.21`, Jetpack Compose (BOM `2024.11.00`), Material 3, Navigation Compose
- **Architecture:** MVVM with manual dependency injection via `PocketAIApplication` and `ViewModelProvider.Factory`
- **Persistence:** Room `2.6.1` (KSP), Jetpack DataStore Preferences `1.1.1`
- **Background & Async:** Kotlin Coroutines `1.9.0`, WorkManager `2.10.0`
- **Native Inference:** C++17, CMake `3.22.1`, Android NDK `27.3.13750724`, `llama.cpp` (`ggml` + `llama`)
- **Build & Target SDK:** AGP `8.9.1`, Gradle `8.11.1`, `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`

## 5. Architecture Overview

AEGIS follows a layered MVVM architecture rooted in `PocketAIApplication`:

- **UI Layer (`ui/screens/`):** Compose screens (`ChatScreen`, `ModelsScreen`, `MemoryScreen`, `SettingsScreen`, `OnboardingScreen`) observing `StateFlow` state from ViewModels.
- **Orchestration & Tools (`orchestrator/`, `tools/`):** `AgentOrchestrator` coordinates prompt construction (`PromptTemplateManager`, `ContextBudgetManager`), offline hardware tool routing (`ToolRegistry`, `ToolCallParser`), memory retrieval, and inference execution.
- **Inference Layer (`inference/`):** `LlamaCppEngine` implements `InferenceEngine`, parses GGUF headers (`GgufParser`), checks RAM safety buffers, and bridges to C++ via `LlamaNativeBridge` and `pocketai_llama_jni.cpp`.
- **Data & Device Layer (`data/`, `device/`):** `ChatRepository`, `MemoryRepository`, `ModelRepository`, `PocketPreferences`, and `DeviceCapabilityManager`.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for full details and the system diagram.

## 6. Local AI Inference

When a user sends a prompt:
1. `AgentOrchestrator` persists the user message in Room and checks for direct offline tool matches.
2. `LlamaCppEngine` validates `GgufParser` metadata and verifies that available RAM exceeds estimated model + KV cache + a 350 MB OS safety buffer.
3. `LlamaNativeBridge` invokes `libpocketai_llama.so` (`use_mmap` enabled by default) and streams generated tokens back via `NativeInferenceCallback.onToken(...)`.
4. Natural EOS stop sequences (`<|im_end|>`, `<|endoftext|>`, `</s>`) or the user **Stop** button halt generation immediately via an atomic cancellation flag.

## 7. Model Information

- **Display Name:** `AEGIS Core`
- **Underlying Model:** `Qwen2.5-0.5B-Instruct` (`Q4_K_M` quantization)
- **Model Binary Handling:**
  - The current repository includes `app/src/main/java/com/pocketai/app/data/repository/ModelRepository.kt` configured for built-in `assets/models/aegis-core.gguf` extraction (as well as legacy `qwen2.5-0.5b-instruct-q4_k_m.gguf` reuse on upgrade).
  - **Important for GitHub clones:** Raw `.gguf` model weights are excluded from Git via `.gitignore` (not redistributed in this repository). To build a self-contained APK, place the `Qwen2.5-0.5B-Instruct Q4_K_M` GGUF file at `app/src/main/assets/models/aegis-core.gguf` before building.

## 8. Offline-First & Privacy Design

- **Zero Internet Permission:** `AndroidManifest.xml` requests only `VIBRATE` (for the Haptic tool); `aapt2` and `bundletool` manifest dumps confirm `android.permission.INTERNET` is absent.
- **On-Device Storage Only:** All Room databases (`pocketai_offline.db`), DataStore preferences, and GGUF weights reside in app-private internal storage.

## 9. Device Compatibility

- **Minimum Android Version:** Android 8.0 (`minSdk = 26`)
- **CPU Architecture:** 64-bit `arm64-v8a` (runtime detection of `NEON`, `FP16`, `DOTPROD`, `I8MM`, `SVE` via `DeviceCapabilityManager`)
- **Memory & Storage:** ~680 MB estimated model RAM footprint + 350 MB OS headroom; >= 550 MB free internal storage required for installation.

## 10. Installation Instructions

AEGIS is not currently published on Google Play. Install from a locally built debug or signed release APK:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

## 11. GGUF Model Setup (For Local Builds)

1. Obtain the `Qwen2.5-0.5B-Instruct` (`Q4_K_M`) GGUF file from its official upstream distribution.
2. Place it at:
   ```text
   app/src/main/assets/models/aegis-core.gguf
   ```
3. `app/build.gradle.kts` sets `androidResources { noCompress += "gguf" }` so Gradle packages the model uncompressed for fast asset extraction on first launch.

## 12. Build Instructions

1. Ensure Android SDK 36 (`platforms;android-36`, `build-tools;36.0.0`), NDK `27.3.13750724`, and CMake `3.22.1` are installed.
2. Run unit tests and build the debug APK:
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
3. To build a signed release APK/AAB, configure `AEGIS_KEYSTORE_FILE`, `AEGIS_KEYSTORE_PASSWORD`, `AEGIS_KEY_ALIAS`, and `AEGIS_KEY_PASSWORD` in your user-level `gradle.properties` or environment variables, then run:
   ```bash
   ./gradlew clean lintVitalRelease assembleRelease bundleRelease
   ```

## 13. Testing & Validation Results

- **Unit Tests:** `56/56` passed in the API 36 migration build (`testDebugUnitTest`).
- **Release Build & Manifest:** `lintVitalRelease`, signed `app-release.apk`, signed `app-release.aab` (`bundletool validate`), `targetSdk = 36`, `arm64-v8a` with 16 KB `LOAD` alignment, and zero `INTERNET` permission verified.
- **Physical Device Regression:** Tested on a **Redmi Note 10 Pro Max (`M2101K6I`) running Android 13 (API 33)** while targeting API 36 (offline inference, output profiles, Room persistence, 0 crashes, 0 ANRs).

See [docs/TESTING.md](docs/TESTING.md) for session-by-session details.

## 14. Project Structure

```text
PocketAI/
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── cpp/                  # JNI bridge + llama.cpp submodule/source
│       │   └── java/com/pocketai/app/
│       │       ├── data/             # Room DB, DAOs, Entities, DataStore, Repositories
│       │       ├── device/           # DeviceCapabilityManager & CPU/RAM metrics
│       │       ├── inference/        # LlamaCppEngine, GgufParser, LlamaNativeBridge
│       │       ├── orchestrator/     # AgentOrchestrator, PromptTemplateManager, ContextBudget
│       │       ├── tools/            # Offline ToolRegistry (Battery, Storage, Haptic, etc.)
│       │       └── ui/               # Compose theme, components, navigation, screens
│       ├── test/                     # JVM unit tests (56 tests)
│       └── androidTest/              # Instrumentation UI tests
├── docs/
│   ├── ARCHITECTURE.md
│   ├── TESTING.md
│   └── assets/screenshots/
├── gradle/
├── CONTRIBUTING.md
├── LICENSE
└── README.md
```

## 15. Limitations & Known Untested Areas

- **Android 16 Device Runtime:** Not yet tested on a physical Android 16 (API 36) device or emulator (verified on Android 13 hardware while targeting API 36).
- **Post-API-36 SAF Import:** Manual SAF import was verified prior to the API 36 migration; retesting the SAF flow specifically under API 36 is pending (and the current codebase defaults to built-in `aegis-core.gguf` extraction).
- **Architecture Support:** Release builds target `arm64-v8a` only.

## 16. Roadmap

- Automated verification on a physical Android 16 (API 36) device / emulator.
- Expand instrumentation test coverage for Memory and Settings screens.
- Optional Play Asset Delivery (PAD) integration for Play Store distribution.

## 17. License

AEGIS application code is licensed under the [MIT License](LICENSE). Third-party dependencies—including `llama.cpp` / `ggml`, AndroidX / Jetpack libraries, and upstream model weights—remain under their respective licenses as detailed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## 18. Author & Contact

- **Author:** Adarsha Pradhan
- **GitHub:** https://github.com/adarsha2005p-eng
