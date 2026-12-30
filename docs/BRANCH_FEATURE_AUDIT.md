# JARVIS branch feature audit

Audit target: ultimate/all-mobile-features  
Audit date: 2026-12-30

The 24 non-target branches were compared against the target branch. Core Android files overlap heavily, so this audit does not blindly merge branch snapshots over newer code. Feature-equivalent implementations are retained in the target branch; where a branch has a distinct implementation, its behavior is reviewed before porting.

## Branch disposition

| Branch | Feature area | Target-branch disposition |
|---|---|---|
| ads/build312-artifact1-banner | Banner ads and build workflow | Banner component and current workflow are present; old workflow/artifact changes are superseded. |
| ads/build312-free-banner | Banner ads | Banner component is present; old build configuration is superseded. |
| feature/build313-chat-copy-tts-attachments | Chat copy, TTS, attachments | Current chat includes copy/speech and richer inline attachment extraction. |
| feature/build314-attachment-expansion | Photo/video/file attachments | Current attachment reader handles images, sampled video frames, up to six PDF pages, text, and Office Open XML text extraction; this supersedes the branch's single-frame/first-page helper. |
| feature/build342-wake-popup-voice-control | Wake word and voice control | Current wake service includes retry handling and Android accessibility voice controls. |
| feature/instagram-youtube-integration | Social OAuth | Current Connect Apps and Worker retain Google/YouTube and Instagram OAuth. YouTube channel access is read-only; Instagram publishing/insights APIs are not fully implemented merely by connecting an account. |
| feature/jarvis-complete-dashboard-login | Dashboard and password gate | Current dashboard and PBKDF2 password gate are retained, including legacy PIN/SHA-256 migration. |
| feature/jarvis-creator-hub | Creator Hub | Creator Hub video sharing is present. Facebook publishing UI from that branch is intentionally not copied because the product requirement excludes Facebook. |
| feature/jarvis-lens-and-core-fixes | Lens/core fixes | Behind the target branch; no unique commits to port. |
| feature/jarvis-lens-translate-search-talk | Lens translate/search/talk | Current Lens combines Lens Tools and photo/vision analysis; Hindi/English OCR, translate, search, talk and history are in the existing tools screen. |
| feature/jarvis-voice-tools-ocr-reminders | Voice shortcuts, OCR, reminders | Current OCR and WorkManager reminders are retained. Expanded English/Hindi/Hinglish reminder parsing is integrated through the persistent WorkManager reminder manager. |
| feature/mobile-jarvis-expansion-audit | Mobile feature audit docs | Documentation-only branch and behind the target branch. |
| feature/voice-ocr-reminders | Voice OCR/reminders | Superseded by current OCR and persistent WorkManager reminder implementation. |
| fix/all-old-features-plus-lens-tools | Preserve old features and Lens tools | Current implementation has newer AI/provider, security, attachment, and Lens code; branch snapshots are not overlaid on newer core files. |
| fix/build322-admob-banner | AdMob banner | Banner component and current build configuration are present. |
| fix/hey-jarvis-popup-only-after-wake | Wake popup timing | Target branch now defaults to showing the overlay only after wake detection; users can opt into a pre-wake panel in Settings. |
| fix/jarvis-audit-hardening | AI/accessibility hardening | Target branch retains stricter HTTPS endpoint validation, provider handling, and safer accessibility typing/scroll behavior. |
| fix/jarvis-audit-hardening-20261204 | Security/reliability | Superseded by newer target-branch AI, storage, and accessibility code. |
| fix/lens-answers-bike-image-search | Lens answers and image search | Current Lens and image-search activity are present; no blind overwrite of the newer implementations. |
| fix/real-bike-image-search | Real image search | Current image-search implementation is present; branch snapshots are superseded. |
| fix/security-reliability-92 | Security/reliability | Current security and accessibility implementation is newer; voice reminder parsing is being ported into the current persistent reminder flow. |
| integration/all-branches-feature-audit | Integration baseline | Behind the target branch; no unique commits to port. |
| integration/build306-all14-preserve | Older all-branches integration | Target branch is newer; old workflow/wake service snapshots are not overlaid. |
| main | Older baseline | Target branch contains later app features and fixes; no blind reset to this baseline. |

## Current work added during this audit

- Link Agent and Website Browser hand off supported Android app/deep links to the OS resolver; HTTPS pages remain in the in-app browser. Unsafe schemes are blocked and intent:// web fallbacks are accepted only when they are HTTPS.
- Link Agent can explicitly open a pasted app/deep link using an installed Android handler.
- A voice command can open a website and prefill a requested task in Link Agent; the task waits for page-analysis consent and explicit approval of each proposed action batch.
- Link Agent can analyze a user-approved visible page snapshot and propose up to five reviewed actions per step: fill ordinary non-login fields, click safe HTTPS links/non-submit buttons, choose existing dropdown options, toggle ordinary checkboxes/radio options, and scroll to visible elements. It never reads current form-field values into the AI snapshot and rechecks login, submit, payment, purchase, deletion, publishing, sending, and other consequential-action blocks at execution time.
- Voice shortcuts can open common installed Android apps, control media volume, and invoke supported Android lock-screen, screenshot, power-menu, and split-screen actions through Accessibility.
- The selectable AI provider list is limited to Gemini, Groq, and OpenRouter; older provider engines remain in code for backward compatibility but are no longer selectable.
- Voice reminders accept additional English, Hindi and Hinglish time phrases and route through the existing WorkManager-based reminder scheduler.
- Wake overlay now defaults to appearing only after Hey JARVIS; the previous always-visible mode remains user-selectable.

## Known integration boundaries

- Arbitrary services do not share one universal account-connect API. OAuth, permissions, provider app review, and service-specific APIs are required.
- The current social backend supports Google/YouTube OAuth and Instagram OAuth status. YouTube channel access is read-only; a connected status is not proof that uploads, insights, monetization, or every Instagram operation is available. Firebase Functions/Firestore/Storage scaffolding from the social branch is also retained, but its OAuth callbacks, publishing, analytics, scheduling, and token lifecycle are not implemented until Firebase/provider setup and end-to-end tests are completed.
- Website automation remains user-approved and blocks passwords, OTPs, payments, publishing, sending and deletion actions.
- Android system restrictions and each installed app's policies remain in force; no feature bypasses them.


## GitHub compare metadata — 24 historical branches

Compared each historical branch head against `ultimate/all-mobile-features` using GitHub's commit-compare endpoint on 2026-12-30. "Ahead" means commits unique to that historical branch; "behind" means commits present in the target branch but not in that branch. These are graph/diff statistics, not proof that every changed line was semantically equivalent.

| Historical branch | Ahead | Behind | Changed files | Additions | Deletions | Result |
|---|---:|---:|---:|---:|---:|---|
| ads/build312-artifact1-banner | 10 | 157 | 7 | 78 | 3 | Diverged; banner/workflow reviewed |
| ads/build312-free-banner | 13 | 157 | 6 | 46 | 6 | Diverged; banner/workflow reviewed |
| feature/build313-chat-copy-tts-attachments | 30 | 157 | 9 | 543 | 21 | Diverged; chat/attachment/browser behavior retained |
| feature/build314-attachment-expansion | 33 | 157 | 9 | 579 | 21 | Diverged; richer attachment extraction retained |
| feature/build342-wake-popup-voice-control | 41 | 157 | 12 | 662 | 24 | Diverged; wake/accessibility behavior retained |
| feature/instagram-youtube-integration | 79 | 293 | 28 | 2728 | 171 | Diverged; OAuth/creator/social code reviewed; API limits documented |
| feature/jarvis-complete-dashboard-login | 10 | 293 | 15 | 887 | 137 | Diverged; dashboard/login behavior retained |
| feature/jarvis-creator-hub | 5 | 293 | 16 | 1015 | 138 | Diverged; creator hub retained; Facebook intentionally excluded |
| feature/jarvis-lens-and-core-fixes | 0 | 211 | 0 | 0 | 0 | Behind; no unique commits |
| feature/jarvis-lens-translate-search-talk | 4 | 293 | 16 | 1084 | 139 | Diverged; Lens translate/search/talk retained |
| feature/jarvis-voice-tools-ocr-reminders | 20 | 293 | 11 | 445 | 98 | Diverged; voice/OCR/reminders reviewed |
| feature/mobile-jarvis-expansion-audit | 0 | 118 | 0 | 0 | 0 | Behind; no unique commits |
| feature/voice-ocr-reminders | 14 | 293 | 7 | 256 | 95 | Diverged; equivalent voice/OCR/reminder behavior retained |
| fix/all-old-features-plus-lens-tools | 40 | 293 | 17 | 1796 | 150 | Diverged; older core snapshots not overlaid |
| fix/build322-admob-banner | 14 | 157 | 7 | 97 | 3 | Diverged; current banner retained |
| fix/hey-jarvis-popup-only-after-wake | 3 | 293 | 15 | 889 | 140 | Diverged; wake-only overlay behavior retained |
| fix/jarvis-audit-hardening | 2 | 270 | 2 | 28 | 8 | Diverged; security/accessibility changes reviewed |
| fix/jarvis-audit-hardening-20261204 | 32 | 293 | 12 | 699 | 128 | Diverged; newer hardening supersedes branch snapshots |
| fix/lens-answers-bike-image-search | 38 | 293 | 16 | 1601 | 148 | Diverged; Lens/image search behavior retained |
| fix/real-bike-image-search | 35 | 293 | 16 | 1586 | 147 | Diverged; image search behavior retained |
| fix/security-reliability-92 | 14 | 293 | 7 | 256 | 95 | Diverged; security/reliability behavior reviewed |
| integration/all-branches-feature-audit | 0 | 117 | 0 | 0 | 0 | Behind; no unique commits |
| integration/build306-all14-preserve | 2 | 157 | 2 | 3 | 3 | Diverged; older wake/workflow snapshot superseded |
| main | 2 | 293 | 15 | 887 | 137 | Diverged; target contains later feature set |

### Preservation decision

- No historical branch was force-merged or copied wholesale. The compare results show substantial divergence and overlapping edits to `MainActivity.kt`, `AiEngine.kt`, `SecureStore.kt`, `AndroidManifest.xml`, and build/workflow files; blindly overlaying these would risk deleting later behavior.
- Branch-specific feature areas were checked against the current feature inventory and retained by equivalent or newer implementation where identified above.
- This audit still does not substitute for executing every historical branch's tests or a physical-device regression pass. The target branch is the release candidate; remaining device checks are listed in the capability matrix.
