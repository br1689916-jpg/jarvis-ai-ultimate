# Mobile JARVIS capability matrix and preservation gate

This checklist defines mobile-compatible capabilities inspired by the fictional Tony Stark assistant. It does not claim that the fictional system can be reproduced on a phone.

## Preservation rules
1. Do not delete or replace existing screens, services, integrations, assets, workflows, user data formats, or user data as a shortcut.
2. Compare historical branch trees and behavior before merging. Resolve conflicts by preserving both behaviors, never by choosing one side wholesale.
3. Prefer additive changes. Any required migration must be backward-compatible and tested against existing encrypted preferences/history, reminders, and social tokens.
4. Every feature needs automated coverage or a recorded manual device test. A successful Gradle build alone does not prove runtime correctness.
5. Sensitive actions require explicit user confirmation. Never bypass Android permission prompts, secure screens, OTP, payment, or platform policy restrictions.

## Current implementation observed in integration branch
| Capability | Existing implementation | Gap / validation needed |
|---|---|---|
| AI chat/providers | Gemini, Groq, OpenRouter, OpenAI-compatible, Claude and DeepSeek paths | Exercise real provider responses, vision and error paths on device |
| Voice/wake word | Opt-in foreground wake-word service, speech recognition, TTS settings | Test battery restrictions, lock screen, interruptions, language recognition and recovery |
| Android actions | Accessibility service supports selected navigation, quick settings, scroll/swipe and visible UI taps | Expand only safe allow-listed actions; test OEM differences |
| Lens/OCR | Camera/gallery OCR, Latin + Devanagari, translate/search/talk, bounded history | Test blur, low light, mixed-language text, lifecycle recovery |
| Link Connect | HTTP(S) browser flow and user-approved safe Link Agent fill/click batches | Browser compatibility tests; keep sensitive actions blocked |
| Attachments | Image/video-frame contact sheets, PDF preview, text and Office extraction | Large/malformed file tests, pagination, audio transcription, memory pressure |
| Reminders | WorkManager-backed reminders | Reboot, force-stop, timezone/DST and Android 16 restrictions |
| Device dashboard | Battery/network, Android version, memory, permissions, voice controls, diagnostics | Refresh live values; service health and permission recovery |
| Privacy/login | Encrypted local preferences/history and login gate | Audit export/delete coverage and migration compatibility |
| Image studio | Gemini image generation/edit path | Verify current model/API behavior and failure recovery |
| Creator/social | YouTube/Instagram OAuth flow, direct private YouTube upload, YouTube Analytics, Instagram professional-account insights, app launch and share-sheet handoff | Cloudflare Worker deployment and provider approval still required; Instagram direct media publishing needs public media hosting and a publish workflow; revenue metrics are not payout guarantees |
| Video editing | No complete in-app timeline/edit/export workflow verified | Trim, crop, captions, audio, effects, render/export remain to be implemented |
| Smart home/IoT | Optional Home Assistant HTTPS REST bridge; allow-listed light/switch/fan/cover/scene/script actions with preview + explicit confirmation | Requires user-configured server/token; live server test pending; Matter commissioning not implemented |
| Calendar/comms | App/service shortcuts and Android handoffs | Full workflows require scoped Android APIs or official OAuth integrations |

## Mobile-compatible feature backlog
### P0 — Reliability and safety
- [ ] Regression tests for voice, Lens, Link Agent, reminders, login, chat history, providers and dashboard.
- [ ] Runtime permission state machine and clear recovery prompts.
- [ ] Crash-safe diagnostics that redact API keys, tokens, message contents and personal data.
- [ ] Battery-optimization/OEM restriction guidance and wake-word recovery.
- [ ] Reminder persistence, timezone/DST and reboot tests.
- [ ] Provider health checks, bounded retries, cancellation and useful errors.
- [ ] Backward-compatibility tests for encrypted preferences and history.

### P1 — Stark-inspired phone control
- [x] User-approved routines/macros using safe allow-listed Android intents and accessibility actions (device validation pending).
- [ ] Refreshable battery, charging, network, storage and supported thermal status.
- [ ] Contextual assistant overlay with visible mic state and stop/pause controls.
- [x] Optional notification summaries after explicit notification-listener opt-in (device validation pending).
- [x] Calendar read through Android Calendar Provider; existing calendar-create handoff remains (permission/device validation pending).
- [ ] Maps/navigation, timer/alarm, app launch and share-sheet actions.
- [ ] Offline fallback for core device status and safe commands.

### P2 — Vision and creator tools
- [ ] Multi-page PDF/Office extraction with limits, progress and cancellation.
- [ ] Non-destructive image edit history and export.
- [ ] Video editor: trim, crop, rotate, speed, captions, audio, simple effects and export with device-capability checks.
- [ ] Audio transcription/summarization through an explicitly selected provider.
- [ ] Official YouTube/Instagram API workflows only where permissions and provider policies allow.

### P3 — Connected environment
- [x] Optional Home Assistant HTTPS integration using a user-configured token and confirmation-gated allow-listed actions (live server validation pending).
- [ ] Matter-compatible control only through supported Android commissioning/API flows.
- [ ] Per-integration status, revoke/disconnect and data-deletion controls.
- [ ] Do not claim universal account linking; each third-party service needs a supported API/OAuth flow.

## Definition of done
- Additive change or documented backward-compatible migration.
- Tests cover success, failure, cancellation and permission-denied cases.
- Manual validation recorded on Redmi 14C 5G / Android 16.
- Privacy review covers provider data and device actions.
- Existing regression suite passes.
- CI creates debug and optimized APKs; production signing is separately verified.
- Release notes distinguish implemented, provider-configured, permission-dependent and not-yet-implemented behavior.

## Target-device validation
Device: Redmi 14C 5G, Android 16 / HyperOS 3 (reported target).
- [ ] Install/update without losing local data.
- [ ] Login and encrypted history.
- [ ] Hindi/English/Hinglish voice and wake-word lifecycle.
- [ ] Lens camera/gallery OCR, translate, search and talk.
- [ ] Link Connect with safe user-confirmed actions.
- [ ] Reminders across reboot and timezone changes.
- [ ] Accessibility commands and protected-setting handoff.
- [ ] Image generation/edit and attachment limits.
- [ ] YouTube and Instagram connection status/revoke.
- [ ] Battery/network dashboard and privacy permissions.
