const json = (data, status = 200, extra = {}) =>
  new Response(JSON.stringify(data), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
      ...extra,
    },
  });

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const origin = request.headers.get("Origin");
    const allowedOrigin = env.ALLOWED_ORIGIN || "";

    const cors = {};
    if (origin && allowedOrigin && origin === allowedOrigin) {
      cors["access-control-allow-origin"] = allowedOrigin;
      cors["access-control-allow-methods"] = "GET, POST, OPTIONS";
      cors["access-control-allow-headers"] = "Content-Type, Authorization";
      cors["vary"] = "Origin";
    }

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: cors });
    }

    if (url.pathname === "/health" && request.method === "GET") {
      return json({ ok: true, service: "JARVIS Social Backend", status: "running" }, 200, cors);
    }

    if (url.pathname === "/api/social/status" && request.method === "GET") {
      return json({
        ok: true,
        instagram: { configured: Boolean(env.INSTAGRAM_APP_ID && env.INSTAGRAM_APP_SECRET), connected: false },
        youtube: { configured: Boolean(env.GOOGLE_CLIENT_ID && env.GOOGLE_CLIENT_SECRET), connected: false },
        note: "OAuth and account connection are not enabled until provider setup and secure token storage are configured."
      }, 200, cors);
    }

    if (url.pathname.startsWith("/oauth/")) {
      return json({
        ok: false,
        error: "OAUTH_NOT_CONFIGURED",
        message: "OAuth routes are intentionally disabled until provider credentials, redirect URLs, and secure token storage are configured."
      }, 503, cors);
    }

    return json({ ok: false, error: "NOT_FOUND" }, 404, cors);
  },
};
