# JARVIS Social Integrations — Firebase backend

This work is isolated on `feature/instagram-youtube-integration`. The default
`main` branch is not modified.

## Architecture

- Firebase Authentication identifies the JARVIS user.
- Cloud Functions for Firebase (2nd gen, Node.js 20, asia-south1) will own
  Instagram and YouTube OAuth callbacks and API calls.
- Cloud Firestore stores per-user connection metadata and encrypted/token
  references. OAuth tokens must remain server-side and must never be returned
  to Android.
- Cloud Storage holds user-owned temporary media uploads.
- Google Secret Manager stores Meta and Google OAuth client secrets.

## Initial scaffold

- `healthCheck`: public liveness endpoint; returns no account information.
- `socialIntegrationStatus`: requires a Firebase ID token and returns only
  Instagram/YouTube connected flags.
- Firestore defaults to deny all client access. Social connection records are
  server-only.
- Storage permits authenticated users to upload image/video files to their own
  temporary upload path, with a 100 MiB per-file cap. Review quotas and billing
  before production use.

## Not implemented yet

OAuth authorization/callbacks, account linking, publishing, scheduling,
analytics, token refresh/revocation, media processing, and Android UI wiring
are intentionally not claimed as complete. They require provider app setup,
approved redirect URLs, configured secrets, and end-to-end tests.

## Required setup from the project owner

1. Create/select a Firebase project and enable Authentication, Firestore,
   Storage, and billing as required for Cloud Functions deployment.
2. Register Android app package `com.jarvisai.assistant` in Firebase.
3. Enable Google sign-in (or another selected sign-in method) in Firebase Auth.
4. Create Meta and Google developer apps; configure official OAuth redirect
   URLs after the backend endpoint URLs are deployed.
5. Add provider credentials to Google Secret Manager/Firebase Functions
   secrets. Never commit secrets or paste them into chat.
6. Supply the Firebase project ID (not a password, API secret, or token) so
   deployment configuration and Android Firebase app registration can be
   completed.

## Deploy from a trusted development environment

Install Firebase CLI, authenticate, select the project, then deploy:

```sh
firebase login
firebase use --add
firebase deploy --only functions,firestore:rules,storage
```

Run the Functions emulator and tests before production deployment. Review
Firebase pricing, quotas, data-region requirements, privacy policy, and
provider API/app-review requirements before enabling account publishing.
