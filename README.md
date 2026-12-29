# JARVIS AI Ultimate — Android

Android AI assistant project. This is an Android app with user-authorized AI, voice, camera, search and device integrations; it is not an unrestricted autonomous system or a production release.

## Implemented in the integration branch

- Jetpack Compose dashboard, chat, settings, services, reminders, analytics, Lens and AI tools
- Configurable Gemini, OpenAI, Claude, Groq, OpenRouter, DeepSeek and custom OpenAI-compatible endpoints
- Provider-specific API keys, model IDs and endpoint settings
- Encrypted local preferences and conversation history (bounded history)
- User-approved personal memory notes, encrypted locally, with add/remove/clear support and prompt enrichment
- Personal-memory and chat-history JSON export through Android's share/save flow
- Hindi, Hinglish and English speech-language settings; actual recognition quality depends on the installed speech provider
- Opt-in wake-word foreground service, floating assistant and persistent listening notification
- Voice commands for supported navigation, notifications, quick settings, swipe and scroll actions
- Sensitive visible-button labels are blocked by a best-effort policy; this is not a complete security boundary
- Voice launch for built-in app aliases and matching installed launcher apps
- YouTube voice search opens search results; it does not bypass YouTube controls or guarantee automatic playback
- JARVIS Lens camera/gallery input, on-device Latin and Devanagari OCR, editable text, Translate, Search and Talk actions, and a bounded local Lens history
- Optional compressed photo upload to a selected vision-capable AI model
- WorkManager-backed reminders with notification permission handling and persisted scheduled work
- User-controlled local chat-history clearing
- Accessibility disclosure and privacy/permission summary in Settings
- Diagnostics and recovery guidance for encrypted local storage

## Important capability boundaries

Android and third-party services impose limits. Wake-word operation can be restricted by OEM battery management. Speech voice gender depends on installed Android TTS voices. Accessibility only acts on supported visible UI and must not be used on banking, payment, password or OTP screens. AI vision requires a model that accepts image input. Instagram publishing, insights and monetization require valid Meta app permissions, account eligibility, business setup and backend OAuth configuration; a UI screen alone does not mean those services are connected.

## Build

Requirements: JDK 17, Gradle 8.9, Android SDK Platform 35 and Build Tools 35.0.0.

```bash
gradle wrapper --gradle-version 8.9
./gradlew :app:assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions produces debug and optimized APK artifacts. A successful build proves compilation and packaging, not full runtime correctness on every device.

## Security and privacy limitations

- API keys are encrypted locally, but a key inside a mobile client is not fully protected on a compromised/rooted device. A backend proxy is recommended for public distribution.
- Custom API endpoints receive the API key. Only enter a server you trust. HTTPS and DNS checks are safeguards, not a complete guarantee against malicious servers or DNS rebinding.
- Accessibility can inspect visible screen content and perform supported UI actions. Known sensitive button labels are blocked, but this is not a complete security boundary.
- Microphone listening is opt-in and runs as a foreground service with a persistent notification.
- Prompts and optional photos are sent to the selected AI provider when you submit them. Provider-side retention is governed by that provider.
- Clearing local history cannot delete data already sent to an AI provider.
- Export currently covers chat history and personal memory; it is not a complete export of every app setting, Lens record or social-provider data.

## Remaining work and validation

- Physical-device end-to-end validation on the Redmi 14C 5G / Android 16, including camera, OCR, voice, overlay, permissions, reminders, reboot recovery and OEM battery restrictions
- Automated integration/UI tests beyond the current unit-test coverage
- Robust structured action proposals and explicit confirmation for all sensitive actions
- Complete export/delete coverage for all local data classes
- Reliable TTS voice selection across Android engines
- Full Instagram OAuth, publishing, insights and monetization integration after Meta business/app permissions and credentials are configured
- Production backend hardening, public privacy policy and release compliance review
- Production-signed release APK; the owner must configure and securely retain a private signing keystore

Do not treat a successful CI compile as proof of device-level functionality. Test API calls, vision-model compatibility, camera capture, permissions, wake word, overlay, notification stop, Accessibility, reminders and battery behavior on the target phone before relying on it.

## Candidate APK

The integration branch preserves the existing app modules and adds/retains the integrations listed above. Review the remaining work and test on a physical device before calling this a complete Tony Stark-style assistant.
