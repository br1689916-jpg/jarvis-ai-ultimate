# JARVIS AI Ultimate — Android

Android source MVP for a personal AI assistant. This branch adds a JARVIS Lens OCR workflow and hardens core provider/history/storage paths. It is not yet a fully autonomous assistant or a production release.

## Current capabilities in this branch
- Compose dashboard, chat, settings and AI tools
- Configurable Gemini, OpenAI-compatible providers, Claude, Groq, OpenRouter, DeepSeek and custom endpoint
- Conversation context sent to supported text chat endpoints
- Gemini API key sent in the `x-goog-api-key` header, not the URL
- Encrypted preferences fail closed if Android Keystore encryption cannot be initialized
- Encrypted local conversation history (last 100 messages)
- Hindi/English camera OCR with ML Kit Latin and Devanagari recognizers
- User can review/edit OCR text before choosing to send it to the configured AI provider
- Existing opt-in floating assistant, foreground listening notification and accessibility actions remain user-enabled Android features

## JARVIS Lens
Open the **Lens** tab, tap **Open Camera & Scan**, capture a page, then review/edit the recognized text and tap **Ask JARVIS**. OCR runs locally on the device. The recognized text is sent to the configured AI provider only after the user taps Ask JARVIS. This first Lens version reads printed text; it does not yet identify arbitrary objects or interpret a photo without OCR.

## Build
Requirements: JDK 17, Gradle 8.9, Android SDK Platform 35 and Build Tools 35.0.0.

```bash
gradle wrapper --gradle-version 8.9
./gradlew :app:assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`.

The GitHub Actions workflow builds the debug APK on pull requests, pushes to main/master and manual dispatch. Download the artifact named `JARVIS-AI-debug-APK` from the workflow run.

## API and privacy notes
- Each provider requires its own valid key, enabled account and quota.
- Model IDs can change; update Model ID in Settings.
- API keys are stored using AndroidX encrypted preferences. If secure storage initialization fails, JARVIS will not silently write keys to plain preferences.
- A key stored in a mobile client is not fully protected against a compromised device. For public distribution, move provider requests to a backend.
- Camera OCR is local. Text is sent to the AI provider only when the user chooses Ask JARVIS.
- Always-on listening, overlay and Accessibility actions depend on Android permissions, foreground-service rules, OEM battery settings and explicit user opt-in. They are not guaranteed on every device.
- Accessibility actions are limited to supported navigation, scrolling and visible UI controls. JARVIS does not get unrestricted control of Android.

## Not yet complete / must be tested
- Full object/image understanding in Lens (vision API upload)
- Robust camera preview/gallery import and scan history management
- Persistent memory summaries, reminders and notifications
- User-selectable Hindi/English/Hinglish speech recognition and TTS voice
- Action confirmation and command validation for sensitive operations
- Automated unit/integration tests and real Redmi 14C 5G device tests
- Signed release APK; a private signing keystore must be configured by the owner
- Privacy policy, data export/deletion controls and production backend

Do not treat a successful CI compile as proof of device-level functionality. Test permissions, camera OCR, API providers, background mode and accessibility actions on the target phone.
