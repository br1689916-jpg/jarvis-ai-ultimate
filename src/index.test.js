import test from "node:test";
import assert from "node:assert/strict";
import worker from "./index.js";

function makeKv() {
  const values = new Map();
  return {
    values,
    async get(key) { return values.get(key) ?? null; },
    async put(key, value) { values.set(key, value); },
    async delete(key) { values.delete(key); }
  };
}

test("social OAuth state binding, YouTube upload session and analytics", async () => {
  const kv = makeKv();
  const env = { SOCIAL_TOKENS: kv, GOOGLE_CLIENT_ID: "google-client", GOOGLE_CLIENT_SECRET: "google-secret", INSTAGRAM_APP_ID: "ig-client", INSTAGRAM_APP_SECRET: "ig-secret" };
  const device = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
  const health = await worker.fetch(new Request("https://worker.test/health"), env);
  assert.equal(health.status, 200);
  assert.equal((await health.json()).status, "running");

  const start = await worker.fetch(new Request("https://worker.test/oauth/google/start?device_id=" + device), env);
  assert.equal(start.status, 302);
  const authUrl = new URL(start.headers.get("location"));
  assert.match(authUrl.searchParams.get("scope"), /youtube\.upload/);
  assert.match(authUrl.searchParams.get("scope"), /yt-analytics\.readonly/);
  assert.ok(authUrl.searchParams.get("state"));

  await kv.put("state:mismatch", JSON.stringify({ device_id: device, provider: "google" }));
  const mismatch = await worker.fetch(new Request("https://worker.test/oauth/instagram/callback?code=code&state=mismatch"), env);
  assert.equal(mismatch.status, 400);
  assert.equal(await kv.get("token:instagram:" + device), null);

  await kv.put("state:valid", JSON.stringify({ device_id: device, provider: "google" }));
  const originalFetch = globalThis.fetch;
  const calls = [];
  globalThis.fetch = async (input, init = {}) => {
    const url = String(input); calls.push({ url, init });
    if (url === "https://oauth2.googleapis.com/token") {
      return new Response(JSON.stringify({ access_token: "access-token", refresh_token: "refresh-token", expires_in: 3600 }), { status: 200, headers: { "content-type": "application/json" } });
    }
    if (url.startsWith("https://www.googleapis.com/upload/youtube/v3/videos")) {
      return new Response(null, { status: 200, headers: { location: "https://www.googleapis.com/upload/youtube/resumable/session-test" } });
    }
    if (url.startsWith("https://youtubeanalytics.googleapis.com/v2/reports")) {
      return new Response(JSON.stringify({ columnHeaders: [{ name: "views" }], rows: [[42]] }), { status: 200, headers: { "content-type": "application/json" } });
    }
    if (url.startsWith("https://graph.instagram.com/v27.0/ig-user-123/insights")) {
      return new Response(JSON.stringify({ data: [{ name: "reach", values: [{ value: 9 }] }] }), { status: 200, headers: { "content-type": "application/json" } });
    }
    throw new Error("Unexpected network request: " + url);
  };
  try {
    const callback = await worker.fetch(new Request("https://worker.test/oauth/google/callback?code=auth-code&state=valid"), env);
    assert.equal(callback.status, 200);
    assert.ok(await kv.get("token:google:" + device));

    const upload = await worker.fetch(new Request("https://worker.test/api/youtube/upload-session", {
      method: "POST", headers: { "content-type": "application/json" },
      body: JSON.stringify({ device_id: device, title: "Test video", description: "Description", content_type: "video/mp4", content_length: 1024, privacy_status: "private" })
    }), env);
    assert.equal(upload.status, 200);
    assert.equal((await upload.json()).upload_url, "https://www.googleapis.com/upload/youtube/resumable/session-test");

    const analytics = await worker.fetch(new Request("https://worker.test/api/youtube/analytics?device_id=" + device + "&days=28"), env);
    assert.equal(analytics.status, 200);
    assert.deepEqual((await analytics.json()).rows, [[42]]);
    assert.ok(calls.some(call => call.url.startsWith("https://www.googleapis.com/upload/youtube/v3/videos")));
    await kv.put("token:instagram:" + device, JSON.stringify({
      access_token: "instagram-token", user_id: "ig-user-123", expiry_date: Date.now() + 30 * 86400000
    }));
    const instagramInsights = await worker.fetch(new Request("https://worker.test/api/instagram/insights?device_id=" + device), env);
    assert.equal(instagramInsights.status, 200);
    assert.equal((await instagramInsights.json()).data[0].name, "reach");
  } finally {
    globalThis.fetch = originalFetch;
  }
});
