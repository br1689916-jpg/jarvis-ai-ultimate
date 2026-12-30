const BASE = "https://late-bonus-cae6jarvis-social-backend.br1689916.workers.dev";
const json = (data, status = 200, extra = {}) => new Response(JSON.stringify(data), {
  status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", "x-content-type-options": "nosniff", ...extra }
});
const page = (title, message, ok = true, status = 200) => new Response(`<!doctype html><html lang="en"><meta name="viewport" content="width=device-width"><title>${title}</title><body style="margin:0;background:#020810;color:#eaf8ff;font:16px system-ui;display:grid;min-height:100vh;place-items:center"><main style="max-width:520px;padding:28px;border:1px solid #12364b;border-radius:18px;background:#061522"><h2 style="color:#12d9ff">${title}</h2><p>${message}</p><p style="color:#91aec3">You can return to JARVIS AI now.</p></main></body></html>`, { status, headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } });
const validDevice = (id) => typeof id === "string" && /^[a-f0-9-]{16,64}$/i.test(id);
const redirectUri = (provider) => `${BASE}/oauth/${provider}/callback`;
const randomState = () => {
  const bytes = new Uint8Array(32); crypto.getRandomValues(bytes);
  return Array.from(bytes, b => b.toString(16).padStart(2, "0")).join("");
};
const tokenKey = (provider, device) => `token:${provider}:${device}`;
async function saveToken(env, provider, device, token) {
  await env.SOCIAL_TOKENS.put(tokenKey(provider, device), JSON.stringify(token));
}
async function readToken(env, provider, device) {
  const raw = await env.SOCIAL_TOKENS.get(tokenKey(provider, device));
  return raw ? JSON.parse(raw) : null;
}
async function exchangeGoogle(env, code) {
  const body = new URLSearchParams({ code, client_id: env.GOOGLE_CLIENT_ID, client_secret: env.GOOGLE_CLIENT_SECRET, redirect_uri: redirectUri("google"), grant_type: "authorization_code" });
  const r = await fetch("https://oauth2.googleapis.com/token", { method: "POST", headers: { "content-type": "application/x-www-form-urlencoded" }, body });
  const data = await r.json(); if (!r.ok || !data.access_token) throw new Error("Google token exchange failed");
  return { ...data, expiry_date: Date.now() + Number(data.expires_in || 3600) * 1000 };
}
async function exchangeInstagram(env, code) {
  const body = new URLSearchParams({ client_id: env.INSTAGRAM_APP_ID, client_secret: env.INSTAGRAM_APP_SECRET, grant_type: "authorization_code", redirect_uri: redirectUri("instagram"), code });
  const r = await fetch("https://api.instagram.com/oauth/access_token", { method: "POST", body });
  const data = await r.json(); if (!r.ok || !data.access_token) throw new Error("Instagram token exchange failed");
  const longBody = new URLSearchParams({ grant_type: "ig_exchange_token", client_secret: env.INSTAGRAM_APP_SECRET, access_token: data.access_token });
  const longR = await fetch("https://graph.instagram.com/access_token?" + longBody.toString());
  const longData = await longR.json();
  if (!longR.ok || !longData.access_token) throw new Error("Instagram long-lived token exchange failed");
  return { access_token: longData.access_token, token_type: longData.token_type || "bearer", expires_in: longData.expires_in, expiry_date: Date.now() + Number(longData.expires_in || 5184000) * 1000, user_id: data.user_id };
}
async function refreshGoogle(env, token) {
  if (!token.refresh_token) return token;
  const body = new URLSearchParams({ client_id: env.GOOGLE_CLIENT_ID, client_secret: env.GOOGLE_CLIENT_SECRET, refresh_token: token.refresh_token, grant_type: "refresh_token" });
  const r = await fetch("https://oauth2.googleapis.com/token", { method: "POST", headers: { "content-type": "application/x-www-form-urlencoded" }, body });
  const data = await r.json(); if (!r.ok || !data.access_token) throw new Error("Google token refresh failed");
  return { ...token, ...data, refresh_token: token.refresh_token, expiry_date: Date.now() + Number(data.expires_in || 3600) * 1000 };
}
async function refreshInstagram(token) {
  const url = new URL("https://graph.instagram.com/refresh_access_token");
  url.searchParams.set("grant_type", "ig_refresh_token");
  url.searchParams.set("access_token", token.access_token);
  const response = await fetch(url.toString());
  const data = await response.json();
  if (!response.ok || !data.access_token) throw new Error("Instagram token refresh failed");
  return { ...token, ...data, access_token: data.access_token, expiry_date: Date.now() + Number(data.expires_in || 5184000) * 1000 };
}
async function handleCallback(request, env, provider) {
  const url = new URL(request.url), code = url.searchParams.get("code"), state = url.searchParams.get("state");
  if (url.searchParams.has("error")) return page("JARVIS connection cancelled", "The provider did not authorize the connection.", false);
  if (!code || !state) return page("Connection failed", "The provider callback was missing required authorization details.", false);
  const saved = await env.SOCIAL_TOKENS.get(`state:${state}`);
  if (!saved) return page("Connection expired", "Please return to JARVIS and start the connection again.", false);
  await env.SOCIAL_TOKENS.delete(`state:${state}`);
  let savedState;
  try { savedState = JSON.parse(saved); } catch {
    await env.SOCIAL_TOKENS.delete(`state:${state}`);
    return page("Connection failed", "The authorization state was invalid.", false, 400);
  }
  await env.SOCIAL_TOKENS.delete(`state:${state}`);
  if (savedState.provider !== provider || !validDevice(savedState.device_id)) {
    return page("Connection failed", "The authorization response did not match the provider that started it.", false, 400);
  }
  const { device_id } = savedState;
  try {
    const token = provider === "google" ? await exchangeGoogle(env, code) : await exchangeInstagram(env, code);
    token.connected_at = new Date().toISOString();
    await saveToken(env, provider, device_id, token);
    return page(`${provider === "google" ? "YouTube" : "Instagram"} connected`, "Authorization succeeded. Your account token is stored on the JARVIS backend, not in the APK.");
  } catch (e) {
    return page("Connection failed", "Token exchange did not complete. Check provider credentials, redirect URI and requested permissions.", false);
  }
}
export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: { "access-control-allow-origin": "*", "access-control-allow-methods": "GET, POST, OPTIONS", "access-control-allow-headers": "Content-Type", "access-control-max-age": "86400" } });
    if (url.pathname === "/health" && request.method === "GET") return json({ ok: true, service: "JARVIS Social Backend", status: "running" });
    if (url.pathname === "/api/social/status" && request.method === "GET") {
      const device = url.searchParams.get("device_id");
      if (!validDevice(device)) return json({ ok: false, error: "INVALID_DEVICE_ID" }, 400);
      const [instagram, youtube] = await Promise.all([readToken(env, "instagram", device), readToken(env, "google", device)]);
      return json({ ok: true, instagram: { configured: Boolean(env.INSTAGRAM_APP_ID && env.INSTAGRAM_APP_SECRET), connected: Boolean(instagram), connectedAt: instagram?.connected_at || null }, youtube: { configured: Boolean(env.GOOGLE_CLIENT_ID && env.GOOGLE_CLIENT_SECRET), connected: Boolean(youtube), connectedAt: youtube?.connected_at || null } });
    }
    if (url.pathname === "/oauth/instagram/start" || url.pathname === "/oauth/google/start") {
      const provider = url.pathname.includes("instagram") ? "instagram" : "google";
      const device = url.searchParams.get("device_id");
      if (!validDevice(device)) return json({ ok: false, error: "INVALID_DEVICE_ID" }, 400);
      if (provider === "instagram" && !(env.INSTAGRAM_APP_ID && env.INSTAGRAM_APP_SECRET)) return json({ ok: false, error: "INSTAGRAM_NOT_CONFIGURED", message: "Configure Instagram app ID and secret in Cloudflare Worker secrets." }, 503);
      if (provider === "google" && !(env.GOOGLE_CLIENT_ID && env.GOOGLE_CLIENT_SECRET)) return json({ ok: false, error: "GOOGLE_NOT_CONFIGURED", message: "Configure Google OAuth client ID and secret in Cloudflare Worker secrets." }, 503);
      const state = randomState();
      await env.SOCIAL_TOKENS.put(`state:${state}`, JSON.stringify({ device_id: device, provider }), { expirationTtl: 600 });
      const callback = redirectUri(provider);
      const auth = provider === "instagram" ? new URL("https://www.instagram.com/oauth/authorize") : new URL("https://accounts.google.com/o/oauth2/v2/auth");
      auth.searchParams.set("client_id", provider === "instagram" ? env.INSTAGRAM_APP_ID : env.GOOGLE_CLIENT_ID);
      auth.searchParams.set("redirect_uri", callback);
      auth.searchParams.set("response_type", "code");
      auth.searchParams.set("state", state);
      if (provider === "instagram") auth.searchParams.set("scope", "instagram_business_basic,instagram_business_content_publish,instagram_business_manage_insights");
      else {
        auth.searchParams.set("scope", "https://www.googleapis.com/auth/youtube.readonly https://www.googleapis.com/auth/youtube.upload https://www.googleapis.com/auth/yt-analytics.readonly https://www.googleapis.com/auth/yt-analytics-monetary.readonly");
        auth.searchParams.set("access_type", "offline"); auth.searchParams.set("prompt", "consent");
        auth.searchParams.set("include_granted_scopes", "true");
      }
      return Response.redirect(auth.toString(), 302);
    }
    if (url.pathname === "/oauth/instagram/callback" && request.method === "GET") return handleCallback(request, env, "instagram");
    if (url.pathname === "/oauth/google/callback" && request.method === "GET") return handleCallback(request, env, "google");
    if (url.pathname === "/api/social/disconnect" && request.method === "POST") {
      let body; try { body = await request.json(); } catch { return json({ ok: false, error: "INVALID_JSON" }, 400); }
      if (!validDevice(body.device_id) || !["instagram", "google"].includes(body.provider)) return json({ ok: false, error: "INVALID_REQUEST" }, 400);
      await env.SOCIAL_TOKENS.delete(tokenKey(body.provider, body.device_id));
      return json({ ok: true, disconnected: body.provider });
    }
    if (url.pathname === "/api/instagram/insights" && request.method === "GET") {
      const device = url.searchParams.get("device_id");
      if (!validDevice(device)) return json({ ok: false, error: "INVALID_DEVICE_ID" }, 400);
      let token = await readToken(env, "instagram", device);
      if (!token) return json({ ok: false, error: "INSTAGRAM_NOT_CONNECTED" }, 401);
      try {
        if (token.expiry_date && token.expiry_date < Date.now() + 7 * 86400000) {
          token = await refreshInstagram(token);
          await saveToken(env, "instagram", device, token);
        }
        const version = /^v\\d+\\.\\d+$/.test(env.META_GRAPH_API_VERSION || "") ? env.META_GRAPH_API_VERSION : "v27.0";
        const accountId = token.user_id;
        if (!accountId) return json({ ok: false, error: "INSTAGRAM_ACCOUNT_ID_MISSING" }, 502);
        const query = new URLSearchParams({ metric: "views,reach,profile_views", period: "day", metric_type: "total_value" });
        const response = await fetch("https://graph.instagram.com/" + version + "/" + encodeURIComponent(accountId) + "/insights?" + query.toString(), {
          headers: { authorization: "Bearer " + token.access_token }
        });
        const data = await response.json();
        if (!response.ok) return json({ ok: false, error: "INSTAGRAM_INSIGHTS_API_ERROR", provider_status: response.status }, response.status);
        return json({ ok: true, data: data.data || [], paging: data.paging || null });
      } catch { return json({ ok: false, error: "INSTAGRAM_INSIGHTS_REQUEST_FAILED" }, 502); }
    }
    if (url.pathname === "/api/youtube/channel" && request.method === "GET") {
      const device = url.searchParams.get("device_id");
      if (!validDevice(device)) return json({ ok: false, error: "INVALID_DEVICE_ID" }, 400);
      let token = await readToken(env, "google", device);
      if (!token) return json({ ok: false, error: "YOUTUBE_NOT_CONNECTED" }, 401);
      try {
        if (token.expiry_date && token.expiry_date < Date.now() + 60000) { token = await refreshGoogle(env, token); await saveToken(env, "google", device, token); }
        const r = await fetch("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true", { headers: { authorization: `Bearer ${token.access_token}` } });
        const data = await r.json(); if (!r.ok) return json({ ok: false, error: "YOUTUBE_API_ERROR" }, r.status);
        const channel = data.items?.[0];
        return json({ ok: true, channel: channel ? { id: channel.id, title: channel.snippet?.title, thumbnail: channel.snippet?.thumbnails?.default?.url } : null });
      } catch { return json({ ok: false, error: "YOUTUBE_REQUEST_FAILED" }, 502); }
    }
    if (url.pathname === "/api/youtube/upload-session" && request.method === "POST") {
      let body;
      try { body = await request.json(); } catch { return json({ ok: false, error: "INVALID_JSON" }, 400); }
      const device = body.device_id;
      const title = typeof body.title === "string" ? body.title.trim() : "";
      const description = typeof body.description === "string" ? body.description : "";
      const contentType = typeof body.content_type === "string" ? body.content_type : "";
      const contentLength = Number(body.content_length);
      const privacyStatus = body.privacy_status || "private";
      if (!validDevice(device) || !title || title.length > 100 || description.length > 5000 ||
          !/^video\/[a-z0-9.+-]+$/i.test(contentType) || !Number.isSafeInteger(contentLength) ||
          contentLength < 1 || contentLength > 2 * 1024 * 1024 * 1024 ||
          !["private", "unlisted", "public"].includes(privacyStatus)) {
        return json({ ok: false, error: "INVALID_UPLOAD_DETAILS" }, 400);
      }
      let token = await readToken(env, "google", device);
      if (!token) return json({ ok: false, error: "YOUTUBE_NOT_CONNECTED" }, 401);
      try {
        if (token.expiry_date && token.expiry_date < Date.now() + 60000) { token = await refreshGoogle(env, token); await saveToken(env, "google", device, token); }
        const upload = await fetch("https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status", {
          method: "POST",
          headers: { authorization: "Bearer " + token.access_token, "content-type": "application/json; charset=UTF-8", "x-upload-content-type": contentType, "x-upload-content-length": String(contentLength) },
          body: JSON.stringify({ snippet: { title, description }, status: { privacyStatus } })
        });
        const location = upload.headers.get("location");
        if (!upload.ok || !location || !location.startsWith("https://")) return json({ ok: false, error: "YOUTUBE_UPLOAD_SESSION_FAILED" }, upload.status || 502);
        return json({ ok: true, upload_url: location, expires_in_seconds: 3600 });
      } catch { return json({ ok: false, error: "YOUTUBE_UPLOAD_SESSION_FAILED" }, 502); }
    }
    if (url.pathname === "/api/youtube/analytics" && request.method === "GET") {
      const device = url.searchParams.get("device_id");
      if (!validDevice(device)) return json({ ok: false, error: "INVALID_DEVICE_ID" }, 400);
      const days = Math.min(90, Math.max(7, Number(url.searchParams.get("days")) || 28));
      let token = await readToken(env, "google", device);
      if (!token) return json({ ok: false, error: "YOUTUBE_NOT_CONNECTED" }, 401);
      try {
        if (token.expiry_date && token.expiry_date < Date.now() + 60000) { token = await refreshGoogle(env, token); await saveToken(env, "google", device, token); }
        const end = new Date(); const start = new Date(end.getTime() - days * 86400000);
        const iso = value => value.toISOString().slice(0, 10);
        const query = new URLSearchParams({ ids: "channel==MINE", startDate: iso(start), endDate: iso(end), metrics: "views,estimatedMinutesWatched,averageViewDuration,subscribersGained,estimatedRevenue", dimensions: "day", sort: "day" });
        const response = await fetch("https://youtubeanalytics.googleapis.com/v2/reports?" + query.toString(), { headers: { authorization: "Bearer " + token.access_token } });
        const data = await response.json();
        if (!response.ok) return json({ ok: false, error: "YOUTUBE_ANALYTICS_API_ERROR", provider_status: response.status }, response.status);
        return json({ ok: true, column_headers: data.columnHeaders || [], rows: data.rows || [], days });
      } catch { return json({ ok: false, error: "YOUTUBE_ANALYTICS_REQUEST_FAILED" }, 502); }
    }
    return json({ ok: false, error: "NOT_FOUND" }, 404);
  }
};
