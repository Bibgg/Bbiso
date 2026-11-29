// Bbiso API on Cloudflare Workers.
// Legacy minimal Worker entry retained for tests; production uses cloudflare-entry.js.
import { verifyFirebaseIdToken } from "./firebase-auth.js";
import { createUploadTicket } from "./cloudinary.js";
import { MongoDBConnection } from "./mongodb-connection.js";

export { MongoDBConnection };

const SECURITY_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "x-content-type-options": "nosniff",
  "referrer-policy": "no-referrer",
  "cache-control": "no-store"
};

function corsHeaders(request, env) {
  const allowed = (env.CORS_ORIGIN || "*").split(",").map((s) => s.trim());
  const origin = request.headers.get("origin");
  const value = allowed.includes("*") ? "*" : (origin && allowed.includes(origin) ? origin : allowed[0]);
  return {
    "access-control-allow-origin": value,
    "access-control-allow-methods": "GET, POST, OPTIONS",
    "access-control-allow-headers": "authorization, content-type",
    "access-control-max-age": "86400",
    vary: "origin"
  };
}

function json(request, env, status, body) {
  return new Response(JSON.stringify(body), { status, headers: { ...SECURITY_HEADERS, ...corsHeaders(request, env) } });
}

async function readJson(request, maxBytes = 1024 * 1024) {
  const length = Number(request.headers.get("content-length") || 0);
  if (length > maxBytes) return { error: 413 };
  const text = await request.text();
  if (text.length > maxBytes) return { error: 413 };
  try {
    return { body: text ? JSON.parse(text) : {} };
  } catch {
    return { error: 400 };
  }
}

async function handleUploadSignature(request, env, deps) {
  const header = request.headers.get("authorization") || "";
  const token = header.startsWith("Bearer ") ? header.slice(7) : "";
  if (!token) return json(request, env, 401, { error: "Firebase authentication required" });

  let user;
  try {
    user = await verifyFirebaseIdToken(token, env.FIREBASE_PROJECT_ID, deps);
  } catch {
    return json(request, env, 401, { error: "Invalid or expired Firebase ID token" });
  }

  if (env.UPLOAD_LIMITER) {
    const { success } = await env.UPLOAD_LIMITER.limit({ key: user.sub });
    if (!success) return json(request, env, 429, { error: "Too many uploads. Please try again later." });
  }

  const parsed = await readJson(request);
  if (parsed.error === 413) return json(request, env, 413, { error: "Request body is too large" });
  if (parsed.error) return json(request, env, 400, { error: "Malformed JSON request body" });
  const body = parsed.body;
  const keys = body && typeof body === "object" ? Object.keys(body) : [];
  const validShape = keys.length === 2 && keys.includes("mediaType") && keys.includes("purpose");
  if (!validShape || !["video", "image"].includes(body.mediaType) || !["post", "story", "avatar"].includes(body.purpose)) {
    return json(request, env, 400, { error: "Choose a valid media type and upload purpose" });
  }

  try {
    const ticket = await createUploadTicket({ uid: user.sub, mediaType: body.mediaType, purpose: body.purpose, env });
    return json(request, env, 200, ticket);
  } catch (error) {
    if (error.code === "CLOUDINARY_NOT_CONFIGURED") return json(request, env, 503, { error: "Media uploads are temporarily unavailable" });
    console.error("Cloudinary signing failed:", error.message);
    return json(request, env, 500, { error: "Could not prepare media upload" });
  }
}

export async function handleRequest(request, env, deps = {}) {
  const url = new URL(request.url);
  if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: corsHeaders(request, env) });

  if (url.pathname === "/" || url.pathname === "/health") {
    if (request.method !== "GET") return json(request, env, 405, { error: "Method not allowed" });
    let database = "not_configured";
    if (env.MONGODB_CONNECTION && env.MONGODB_URI) {
      try {
        const id = env.MONGODB_CONNECTION.idFromName("bbiso-primary");
        const stub = env.MONGODB_CONNECTION.get(id);
        const ping = await stub.fetch("https://mongodb.internal/ping", { method: "POST" });
        database = ping.ok ? "connected" : "disconnected";
      } catch {
        database = "disconnected";
      }
    }
    const cloudinary = Boolean(env.CLOUDINARY_CLOUD_NAME && env.CLOUDINARY_API_KEY && env.CLOUDINARY_API_SECRET);
    const status = database === "disconnected" ? 503 : 200;
    return json(request, env, status, {
      ok: status === 200,
      service: "bbiso-api",
      runtime: "cloudflare-workers",
      role: "primary",
      database,
      cloudinary
    });
  }

  if (url.pathname === "/api/media/upload-signature") {
    if (request.method !== "POST") return json(request, env, 405, { error: "Method not allowed" });
    return handleUploadSignature(request, env, deps);
  }

  return json(request, env, 404, { error: "Not found" });
}

export default {
  async fetch(request, env) {
    try {
      return await handleRequest(request, env);
    } catch (error) {
      console.error("API error:", error && error.message);
      return json(request, env, 500, { error: "Internal server error" });
    }
  }
};
