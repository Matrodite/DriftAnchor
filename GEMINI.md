# Project Rules for AI Agents
- Native Android Kotlin app (minSdk 26, targetSdk 35).
- Builds run ONLY in GitHub Actions in the cloud.
- NEVER run gradle, ./gradlew, sdkmanager, adb, or try to compile/test Android locally.
- Keep UI simple using programmatic Views and existing `UiColors` in `Prefs.kt`.