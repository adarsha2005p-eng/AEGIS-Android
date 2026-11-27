# Third-Party Notices

This repository contains original Android application code for **AEGIS**, along with references to third-party open-source software and external model weights. AEGIS does not claim ownership of any third-party software or model weights.

---

## 1. Original AEGIS Application Code

- **License:** MIT License ([LICENSE](LICENSE))
- **Copyright:** `Copyright (c) 2026 Adarsha Pradhan`

## 2. `llama.cpp` and `ggml`

- **Repository:** `https://github.com/ggml-org/llama.cpp.git` (pinned submodule commit `2a63caaa69fad6c2afddc47bae052cf2afb01529`, `b3800`)
- **License:** MIT License (`Copyright (c) 2023-2024 The ggml authors`)
- **Location:** `app/src/main/cpp/llama.cpp` ([`llama.cpp/LICENSE`](app/src/main/cpp/llama.cpp/LICENSE))

## 3. AndroidX, Jetpack, Kotlin & Testing Libraries

- **AndroidX / Jetpack** (`core-ktx`, `lifecycle-*`, `activity-compose`, `compose-*`, `material3`, `navigation-compose`, `room-*`, `datastore-preferences`, `work-runtime-ktx`, `androidx.test.*`, `espresso-core`): Apache License, Version 2.0.
- **Kotlin & `kotlinx.coroutines`**: Apache License, Version 2.0.
- **JUnit 4** (`junit:junit:4.13.2`): Eclipse Public License 1.0.

## 4. `Qwen2.5-0.5B-Instruct` Model Weights

- **Status:** **Not redistributed in this repository** (`*.gguf` binaries are excluded via `.gitignore`).
- **License:** Governed by the applicable upstream `Qwen2.5-0.5B-Instruct` model license from its upstream publisher.
