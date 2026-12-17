# JARVIS AI Ultimate — Android

Android MVP for a personal AI assistant. It is not a fully autonomous assistant or a production release.

## Implemented in this branch
- Jetpack Compose dashboard, chat, settings and AI tools
- Configurable Gemini, OpenAI, Claude, Groq, OpenRouter, DeepSeek and custom OpenAI-compatible endpoints
- Provider-specific API keys, model IDs and endpoint settings
- Encrypted local preferences and encrypted conversation history (up to 60 messages, bounded message size)
- Gemini API key sent in the `x-goog-api-key` header
- Hindi, Hinglish and English speech-language setting (Hinglish uses Hindi recognition)
- Opt-in background wake-word service, floating assistant, foreground notification Stop action and reactive service status
- Floating panel Stop button now stops the service instead of restarting the detector
- Voice commands for Back/Home/Recents, notifications, quick settings, swipe and scroll
- Automatic taps on common sensitive labels (delete/send/pay/call/allow, etc.) are blocked
- Voice launch for built-in app aliases and matching installed launcher apps
- YouTube voice search opens search results; it does not bypass YouTube controls or guarantee automatic playback
- JARVIS Lens: full-resolution camera capture and gallery image selection
- On-device Latin and Devanagari OCR with editable recognized text
- Optional compressed photo upload to the selected AI provider for image understanding; the chosen model must support vision
- User-controlled local chat-history clearing
- Accessibility disclosure and privacy/permission summary in Settings
- Recovery guidance if encrypted local storage cannot be opened

## JARVIS Lens
Open the **Lens** tab and capture a photo or choose one from Gallery. OCR runs on-device. You can review/edit recognized text and send it to JARVIS. You can also explicitly choose **Ask JARVIS to understand the photo**; the photo is compressed before it is sent to the configured provider. Photo vision works only if the selected provider/model supports image input.

## Build
Requirements: JDK 17, Gradle 8.9, Android SDK Platform 35 and Build Tools 35.0.0.

```bash
gradle wrapper --gradle-version 8.9
./gradlew :app:assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions uploads an artifact named `JARVIS-AI-debug-APK`. A successful build means compilation and packaging succeeded; it does not prove the APK has been tested on a physical phone.

## Security and privacy limitations
- API keys are encrypted locally, but a key inside a mobile client is not fully protected on a compromised/rooted device. A backend proxy is recommended for public distribution.
- Custom API endpoints receive the API key. Only enter a server you trust. HTTPS and DNS address checks are safeguards, not a complete guarantee against malicious servers or DNS rebinding.
- Accessibility can inspect visible screen content and perform supported UI actions. Known sensitive button labels are blocked, but this is not a complete security boundary. Do not enable it on banking, payment, password or OTP screens.
- Microphone listening is opt-in and runs as a foreground service with a persistent notification. Android/OEM battery management can still stop or restrict it.
- Prompts and optional photos are sent to the selected AI provider when you submit them. Provider-side retention is governed by that provider.
- Clearing chat history removes local JARVIS history only; it cannot delete data already sent to an AI provider.
- A complete public privacy policy and data export feature are not included yet.

## Not yet complete / must be tested
- Persistent personal memory, reminders and scheduled notifications
- Scan history and full data export/delete controls
- Guaranteed male TTS voice selection; actual voice depends on Android's installed TTS engine
- Robust structured action proposals and user confirmation for all sensitive actions
- Automated unit/integration tests and physical Redmi 14C 5G testing
- Battery/performance testing under real OEM background restrictions
- Signed release APK; the owner must configure and securely retain a private signing keystore
- Production backend, public privacy policy and release compliance review

Do not treat a successful CI compile as proof of device-level functionality. Test API calls, vision-model compatibility, camera capture, permissions, wake word, overlay, notification stop, Accessibility and battery behavior on the target phone before relying on it.


## Candidate APK build

This branch is an integration candidate, not a claim that every feature branch is complete. The Hey JARVIS floating overlay is intentionally created only after wake-word detection; the background listening notification remains visible while the microphone service is active. Validate all features on a physical device before release.
