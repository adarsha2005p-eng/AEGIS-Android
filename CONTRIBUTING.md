# Contributing to AEGIS

Thank you for your interest in contributing to **AEGIS**!

## Development Prerequisites

- Android Studio (Ladybug or newer) or command-line Gradle (`./gradlew`)
- Android SDK 36 (`platforms;android-36`, `build-tools;36.0.0`)
- Android NDK `27.3.13750724` and CMake `3.22.1`
- Physical ARM64 Android device (API 26+) for native `llama.cpp` inference testing

## Getting Started

1. Clone the repository and initialize `llama.cpp` native sources if applicable.
2. Place the `Qwen2.5-0.5B-Instruct` (`Q4_K_M`) GGUF file at `app/src/main/assets/models/aegis-core.gguf` for local builds (model binaries are excluded from Git).
3. Run unit tests before opening a pull request:
   ```bash
   ./gradlew testDebugUnitTest
   ```

## Security & Privacy Rules

- Never commit `.jks`, `.keystore`, `local.properties`, user-level `gradle.properties`, or signing passwords.
- Never commit `.gguf` model weights, `.apk`/`.aab` binaries, or device `.db`/`.log` dumps.
- Never introduce `android.permission.INTERNET` or external network calls—AEGIS is strictly offline-first.
