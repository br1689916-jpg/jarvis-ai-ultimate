# JARVIS AI Ultimate - Android source project

This is a source-code MVP, not a finished commercial-grade assistant. It includes a Compose dashboard/chat screen, encrypted local preference storage where supported, Gemini/OpenAI/Claude/Groq/OpenRouter/DeepSeek/custom-compatible API adapters, API connection test, speech recognition intent, and Android text-to-speech.

## Requirements
- JDK 17
- Gradle 8.9
- Android SDK Platform 35 and Build Tools 35.x
- Android device or emulator, Android 8.0+

## Build
From this project directory:
```bash
gradle wrapper --gradle-version 8.9
./gradlew :app:assembleDebug
```
APK output:
`app/build/outputs/apk/debug/app-debug.apk`

On Termux, Android SDK command-line tools and AAPT2 may not run natively on every phone/CPU. ADB is not required to compile an APK. If local build fails due to SDK/ARM limitations, push this project to GitHub and run the included GitHub Actions workflow; it installs JDK 17, Gradle 8.9, Android SDK Platform 35 and Build Tools 35.0.0 on a cloud runner, then uploads the debug APK as an Actions artifact.

## API notes
- Every provider needs its own valid API key and an enabled account/billing/quota.
- Gemini uses Google Generative Language API.
- Claude uses Anthropic Messages API.
- OpenAI, Groq, OpenRouter, DeepSeek and custom use OpenAI-compatible Chat Completions.
- Custom endpoint should be the base URL (or full `/chat/completions` URL).
- Provider model IDs can change; update Model ID in settings.
- API keys are stored on device using AndroidX Security crypto when available. The fallback preference store is not encrypted; do not use that fallback on a rooted/compromised phone.
- For a publicly distributed app, move provider requests behind your own backend. A key embedded in a client app cannot be fully protected.

## Not yet implemented
Always-on wake word, accessibility automation/taps/swipes, full app launcher, camera/image understanding/OCR, coding workspace, persistent chat database/memory, reminders/notifications, and production-grade privacy controls.
