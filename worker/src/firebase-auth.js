// Verifies Firebase ID tokens with WebCrypto (no Node APIs, works on Cloudflare Workers).
const JWKS_URL = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

let cachedKeys = null; // Map kid -> CryptoKey
let cachedUntil = 0;

function base64UrlToBytes(input) {
  const pad = "=".repeat((4 - (input.length % 4)) % 4);
  const binary = atob((input + pad).replace(/-/g, "+").replace(/_/g, "/"));
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

function decodeJson(part) {
  return JSON.parse(new TextDecoder().decode(base64UrlToBytes(part)));
}

async function loadKeys(fetchImpl, forceRefresh) {
  if (!forceRefresh && cachedKeys && Date.now() < cachedUntil) return cachedKeys;
  const response = await fetchImpl(JWKS_URL, { headers: { accept: "application/json" } });
  if (!response.ok) throw new Error("Unable to retrieve Firebase signing keys");
  const { keys } = await response.json();
  const map = new Map();
  for (const jwk of keys || []) {
    if (!jwk.kid || jwk.kty !== "RSA") continue;
    const key = await crypto.subtle.importKey(
      "jwk",
      { kty: jwk.kty, n: jwk.n, e: jwk.e, alg: "RS256", ext: true },
      { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
      false,
      ["verify"]
    );
    map.set(jwk.kid, key);
  }
  const cacheControl = response.headers.get("cache-control") || "";
  const maxAge = Number((cacheControl.match(/max-age=(\d+)/i) || [])[1] || 300);
  cachedKeys = map;
  cachedUntil = Date.now() + Math.max(60, Math.min(maxAge, 3600)) * 1000;
  return map;
}

export function resetKeyCache() {
  cachedKeys = null;
  cachedUntil = 0;
}

export async function verifyFirebaseIdToken(token, projectId, { fetchImpl = fetch, nowSeconds = Math.floor(Date.now() / 1000) } = {}) {
  if (!projectId) throw new Error("FIREBASE_PROJECT_ID is not configured");
  const parts = String(token || "").split(".");
  if (parts.length !== 3) throw new Error("Malformed token");
  const header = decodeJson(parts[0]);
  const payload = decodeJson(parts[1]);
  if (header.alg !== "RS256" || !header.kid) throw new Error("Invalid Firebase token header");

  let keys = await loadKeys(fetchImpl, false);
  if (!keys.has(header.kid)) keys = await loadKeys(fetchImpl, true);
  const key = keys.get(header.kid);
  if (!key) throw new Error("Unknown Firebase token signing key");

  const valid = await crypto.subtle.verify(
    "RSASSA-PKCS1-v1_5",
    key,
    base64UrlToBytes(parts[2]),
    new TextEncoder().encode(`${parts[0]}.${parts[1]}`)
  );
  if (!valid) throw new Error("Invalid Firebase token signature");

  if (payload.aud !== projectId) throw new Error("Wrong token audience");
  if (payload.iss !== `https://securetoken.google.com/${projectId}`) throw new Error("Wrong token issuer");
  if (!payload.sub || typeof payload.sub !== "string" || payload.sub.length > 128) throw new Error("Invalid Firebase user identifier");
  if (!Number.isInteger(payload.iat) || payload.iat > nowSeconds + 60) throw new Error("Invalid issued-at claim");
  if (!Number.isInteger(payload.exp) || payload.exp <= nowSeconds) throw new Error("Expired Firebase token");
  if (!Number.isInteger(payload.auth_time) || payload.auth_time > nowSeconds + 60) throw new Error("Invalid authentication time");
  return payload;
}
