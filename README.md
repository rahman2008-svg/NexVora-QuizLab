# NexVora QuizLab

**Create. Practice. Master.**

NexVora QuizLab is a native Android app that writes quizzes with an AI model running **entirely on your phone**. Type a topic, pick a type, difficulty, size and language (Bangla or English), and the on-device model produces questions with explanations. Practice them, review your results and track your progress. No account, no cloud AI, no Firebase or Supabase.

Developed by Prince AR Abdur Rahman · Published by NexVora Lab's Ofc · © 2026 NexVora Lab's Ofc. All Rights Reserved.

> **Status:** source complete; **not yet built or run.** This project was written in an environment with no Android SDK, no Kotlin compiler and no network, so neither the compile step nor the instrumented behaviour has been verified. The first CI run (see [BUILD_GUIDE.md](BUILD_GUIDE.md)) is the real build check. See "Verification status" below.

## Features
- **AI Quiz Generator** – topic, subject, MCQ / Short / True‑False / Mixed, Easy/Medium/Hard, 1–30 questions, Bangla/English, custom instructions. Regenerate, Save, Start Practice, Export.
- **Quiz Player** – one question at a time, previous/next, question navigator, timer, submit confirmation, progress autosave and "continue unfinished".
- **Results** – score, percentage, correct/incorrect/skipped, time, per‑question review with explanations, retry.
- **Library** – search, filter (difficulty / unfinished), rename, delete, continue, export.
- **Analytics** – completion history, accuracy, subject performance, weekly activity, progress trend.
- **Model Center** – recommended / all / downloaded models, device compatibility checks, download manager (progress, speed, ETA, pause/resume/cancel/retry, persistence), details, activate/switch/delete/re‑download, storage usage, local import, model test screen.
- **Export** – TXT, JSON, PDF; share via Android Sharesheet or save with the system file picker.
- **Offline** – after a model is on the device, everything works without internet.

## Technology
Kotlin · Jetpack Compose (Material 3) · MVVM with StateFlow · Room · DataStore · Coroutines · **LiteRT‑LM** (`com.google.ai.edge.litertlm:litertlm-android:0.18.1`, same artifact as Google AI Edge Gallery) · hand‑written resumable HTTP downloader · foreground service for downloads.

SDK levels are copied from the upstream Gallery project: `minSdk 31`, `targetSdk/compileSdk 37`, AGP 9.0.1, Kotlin 2.2.21, Gradle 9.2.1, JDK 21.

## Requirements
Android 12 (API 31)+, 64‑bit ARM device, enough free storage for the model (0.5–5 GB) and RAM as documented per model.

## Models
Only **LiteRT‑LM `.litertlm`** files load. GGUF, GGML and plain TFLite are different formats and are rejected (never renamed). See [MODEL_GUIDE.md](MODEL_GUIDE.md).

## Build
See [BUILD_GUIDE.md](BUILD_GUIDE.md). Short version: `./gradlew testDebugUnitTest assembleDebug`, or let GitHub Actions do it.

## APK download
After the workflow has run successfully on `main`, the debug APK is attached to a release and this pattern works:

`https://github.com/rahman2008-svg/NexVora-QuizLab/releases/latest/download/NexVora-QuizLab-Debug.apk`

This URL has **not** been verified: nothing has been published yet. It is a debug‑signed build, not a signed production release.

## Verification status
| Item | Status |
|---|---|
| Source written | Yes |
| Gradle build / APK | **Not run** (no SDK/compiler available) |
| Unit tests | Written, **not executed** |
| Download engine against real Hugging Face | **Not tested** (no network) |
| On‑device inference | **Not tested** |
| GitHub push / release | **Not done** |

## License
Apache License 2.0 (inherited from Google AI Edge Gallery). See [LICENSE](LICENSE) and [LICENSE_NOTICES.md](LICENSE_NOTICES.md).
