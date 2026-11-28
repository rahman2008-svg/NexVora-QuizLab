# Build guide

## Toolchain (taken from the upstream Gallery project)
JDK 21 · Gradle 9.2.1 (wrapper) · Android Gradle Plugin 9.0.1 · Kotlin 2.2.21 · KSP 2.3.6 · Android SDK platform 37.0.

## Local build
1. Install Android Studio (current stable) or the command‑line SDK; install `platforms;android-37.0`.
2. Create `local.properties` with `sdk.dir=/path/to/Android/sdk` (not committed).
3. `./gradlew testDebugUnitTest` – JVM unit tests (parser, generator, scoring, analytics, export, catalog, compatibility, and the download engine against a local HTTP server).
4. `./gradlew assembleDebug` – APK in `app/build/outputs/apk/debug/`.

## GitHub Actions
`.github/workflows/build-apk.yml` runs on push to `main`/`master` and on manual dispatch: JDK 21 → Gradle cache → install SDK platform 37 → unit tests → debug APK → upload artifact `NexVora-QuizLab-Debug-APK` → publish `NexVora-QuizLab-Debug.apk` as a GitHub Release asset (tag `debug-<run number>`).

No secrets are required. Release signing is intentionally not configured; supply your own keystore through repository secrets if you later want a signed release.

## Push (needs your credentials)
```
git remote add origin git@github.com:rahman2008-svg/NexVora-QuizLab.git   # already set if you used the prepared repo
git push -u origin main
```
Then open the Actions tab. If the first build fails, the log shows the exact compile error; this code has never been compiled.
