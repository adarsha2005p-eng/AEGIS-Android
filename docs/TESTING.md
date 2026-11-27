# AEGIS Testing & Validation

This document records verified test sessions separately without combining distinct builds or devices.

---

## 1. API 36 Migration Build, Unit Tests & Release Artifact Verification

- **Build Command:** `./gradlew clean testDebugUnitTest lintVitalRelease assembleRelease bundleRelease`
- **Unit Tests (`testDebugUnitTest`):** **56/56 PASS** (`0` failures, `0` errors, `0` skipped)
  - `OnboardingFlowTest`: 10/10
  - `EpisodicFactExtractorTest`: 8/8
  - `CompatibilityAuditTest`: 7/7
  - `PromptTemplateManagerTest`: 6/6
  - `ToolCallParserTest`: 5/5
  - `ContextBudgetManagerTest`: 4/4
  - `GgufParserTest`: 4/4
  - `ModelSwitchingTest`: 4/4
  - `MemoryScorerTest`: 3/3
  - `OutputProfileTest`: 3/3
  - `InferenceConfigTest`: 2/2
- **`lintVitalRelease`:** **PASS**
- **Signed Release APK (`app/build/outputs/apk/release/app-release.apk`):** **PASS** (`apksigner verify`: APK Signature Scheme v2 `true`, RSA 4096-bit)
- **Signed Release AAB (`app/build/outputs/bundle/release/app-release.aab`):** **PASS** (`bundletool validate` `1.17.2` exited `0`; `jarsigner -verify`: `jar verified.`)
- **SDK & Package (`aapt2` / `bundletool dump manifest`):** `com.pocketai.app`, `versionCode=1`, `versionName=1.0.0`, `minSdkVersion=26`, `targetSdkVersion=36`, `compileSdkVersion=36`
- **Native Libraries & 16 KB Alignment (`llvm-objdump -p`):** `arm64-v8a` only (`elf64-littleaarch64`); all 4 `.so` files (`libpocketai_llama.so`, `libc++_shared.so`, `libandroidx.graphics.path.so`, `libdatastore_shared_counter.so`) verified with `align 2**14` (16 KB) on every `LOAD` segment
- **Offline Manifest Check:** **PASS** — `android.permission.INTERNET` is absent from the merged release manifest

---

## 2. Physical-Device Regression (Redmi Note 10 Pro Max, Android 13 / API 33)

- **Device:** `M2101K6I` (Redmi Note 10 Pro Max, Android 13 / MIUI 14, ARM64) running the API 36-targeted release build (`com.pocketai.app`)
- **Upgrade & Data Preservation:** Installed without clearing data (`adb install -r`); cold start `1066 ms`; existing Room conversations and preferences survived
- **Model Restoration & Inference:** Restored `AEGIS Core · Ready` off the main thread; offline local inference succeeded with Wi-Fi and mobile data disabled (`svc wifi disable; svc data disable`)
- **Features Verified:** `SURFACE` / `ANALYTICAL` / `CRITICAL` output profiles, Memory save/delete, Battery/Haptic device tools, and Room persistence after restart
- **Stability:** **0 crashes** (`adb logcat -b crash -d`) and **0 ANRs** (`dumpsys dropbox --print data_app_anr`) during the regression session

---

## 3. Isolated Onboarding & SAF Import Session (Pre-API-36 Migration)

- **Scope:** Verified prior to the API 36 SDK migration using an isolated test package (`com.pocketai.app.onboardingtest`) on the Redmi Note 10 Pro Max
- **Results:** Real Android `DocumentsUI` SAF import of `qwen2.5-0.5b-instruct-q4_k_m.gguf` (`469M` private copy), GGUF validation, model load, first local inference, **Ready** → **Chat**, and onboarding restart skip (`1331 ms` cold start) **PASSED** with **0 crashes**

---

## 4. Pending & Untested Areas

- **SAF Retesting After API 36 Migration:** **PENDING** (an isolated API 36 SAF retest was also executed prior to the built-in asset refactor, and the current codebase defaults to built-in `assets/models/aegis-core.gguf` extraction rather than manual SAF import).
- **Android 16 (API 36) Device Runtime:** **NOT TESTED** — no physical Android 16 (API 36) device or emulator was connected during testing.
