# Changelog

## 1.0.1
- Fix: `Can not find OpenCL library on this device`. Cause: catalog entries list `gpu,cpu` and the runtime tried GPU first; LiteRT-LM only fails at the first message. Inference now uses `Backend.CPU()` by default and never touches OpenCL.
- GPU is an opt-in experimental setting, only enabled when libOpenCL.so exists; a GPU failure falls back to CPU automatically and turns the setting off.
- Single-flight inference with a 10-minute timeout; Model Center and Test Model show Active Model, Execution Backend and Status.
- Models whose catalog entry lacks CPU are marked incompatible with a suggested alternative.

## 1.0.0
- Initial source release: AI quiz generation with on‑device LiteRT‑LM, quiz player, results, library, analytics, settings.
- Model Center with catalog, compatibility checks, resumable download manager, import, activation, test screen.
- TXT/JSON/PDF export and Sharesheet sharing.
- GitHub Actions workflow for unit tests and debug APK.
- Known: never compiled or run in the authoring environment; first CI run is the compile check.
