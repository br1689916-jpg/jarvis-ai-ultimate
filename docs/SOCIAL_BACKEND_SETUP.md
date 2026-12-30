# JARVIS Social Worker — deployment and account setup

## Implemented in this branch
- Google OAuth callback with provider-bound, expiring random state.
- YouTube channel lookup and resumable video upload session creation.
- YouTube Analytics API reporting for views, watch time, subscribers gained and estimated revenue (if the channel/account is eligible and Google grants the scope).
- Instagram Login OAuth callback, long-lived token refresh, and professional-account insights endpoint for views, reach and profile views.
- Node tests for OAuth state binding, upload-session creation, and YouTube/Instagram insights API paths.
- `social-backend.yml` runs tests and deploys the Worker only when Cloudflare GitHub Actions secrets are configured.

These endpoints are implemented in source. They are not live until the Worker deployment workflow succeeds. A successful Android APK build does not deploy Cloudflare.

## Required GitHub Actions secrets
- `CLOUDFLARE_API_TOKEN`: token with permission to deploy Workers for the target account.
- `CLOUDFLARE_ACCOUNT_ID`: Cloudflare account ID containing the existing Worker/KV namespace.

Do not put OAuth client secrets in GitHub source files or Android resources.

## Required Cloudflare Worker secrets
- `GOOGLE_CLIENT_ID`
- `GOOGLE_CLIENT_SECRET`
- `INSTAGRAM_APP_ID`
- `INSTAGRAM_APP_SECRET`
- Optional `META_GRAPH_API_VERSION` (defaults to `v27.0` in the current source; keep it on a supported Meta version).

The existing `SOCIAL_TOKENS` KV binding and namespace in `wrangler.toml` must remain attached to the Worker.

## OAuth redirect URLs
- Google: `https://late-bonus-cae6jarvis-social-backend.br1689916.workers.dev/oauth/google/callback`
- Instagram: `https://late-bonus-cae6jarvis-social-backend.br1689916.workers.dev/oauth/instagram/callback`

Add the exact URLs to the matching provider app. Google Cloud must enable YouTube Data API v3 and YouTube Analytics API. The OAuth consent configuration must request YouTube read, upload, analytics read-only and monetary analytics read-only scopes. Google verification/testing-user requirements can limit real users.

Meta must enable Instagram Login for a Professional account and allow the requested `instagram_business_basic`, `instagram_business_content_publish`, and `instagram_business_manage_insights` permissions. Meta App Review/Advanced Access may be required. Reconnect the account after new permissions are enabled.

## App workflows
- Connect Apps starts official Instagram and Google authorization.
- Creator Hub can query the linked YouTube channel and create a direct YouTube upload. Upload visibility is deliberately set to **private**; the user can change it later in YouTube Studio.
- Creator Hub can request YouTube analytics and Instagram professional-account insights.
- Existing Android share-sheet publishing handoff remains available.

Instagram media publishing is not implemented in this increment: Instagram requires media to be hosted at a publicly accessible URL and the app still needs a secure media-hosting workflow plus container processing/publishing UI. Do not label Instagram posting as complete.

Estimated YouTube revenue is an Analytics metric, not a payout/monetization guarantee. YouTube/Meta API scopes, quota, account eligibility, app review and policy restrictions still apply.

## Important security and release note
The current device identifier is a random per-install capability used by the existing Worker contract. It is not a substitute for a full user-authentication system. Keep it private, do not expose it in logs/screenshots, and do not publish an unrestricted backend. Before production multi-user rollout, replace device-only authorization with authenticated user sessions and per-user token ownership.

## Verify after deployment
1. Check `/health`.
2. Connect both providers from Connect Apps and verify status.
3. In Creator Hub, confirm the YouTube channel title, upload a small private test video, and read analytics.
4. Confirm Instagram insights for an eligible Professional account.
5. Test disconnect/reconnect, expired tokens, denied permissions, and app reinstall/data migration.
6. Run the Android workflow and manually test on the Redmi 14C 5G / Android 16. CI alone is not a phone-level test.
