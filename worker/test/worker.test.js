import { test, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { handleRequest } from "../src/index.js";
import { resetKeyCache } from "../src/firebase-auth.js";
import { createCloudinarySignature, createUploadTicket } from "../src/cloudinary.js";

const PROJECT = "bbiso-99158";
const env = {
  FIREBASE_PROJECT_ID: PROJECT,
  CLOUDINARY_CLOUD_NAME: "demo",
  CLOUDINARY_API_KEY: "123",
  CLOUDINARY_API_SECRET: "shh"
};

const b64url = (bytes) => Buffer.from(bytes).toString("base64url");
const { publicKey, privateKey } = await crypto.subtle.generateKey(
  { name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" },
  true,
  ["sign", "verify"]
);
const jwk = { ...(await crypto.subtle.exportKey("jwk", publicKey)), kid: "k1", alg: "RS256", use: "sig" };
const fetchImpl = async () => new Response(JSON.stringify({ keys: [jwk] }), { headers: { "cache-control": "max-age=600" } });

async function makeToken(overrides = {}, kid = "k1", key = privateKey) {
  const now = Math.floor(Date.now() / 1000);
  const header = b64url(JSON.stringify({ alg: "RS256", kid, typ: "JWT" }));
  const payload = b64url(JSON.stringify({
    aud: PROJECT, iss: `https://securetoken.google.com/${PROJECT}`, sub: "user_1",
    iat: now - 10, exp: now + 3600, auth_time: now - 10, ...overrides
  }));
  const sig = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(`${header}.${payload}`));
  return `${header}.${payload}.${b64url(sig)}`;
}

const post = (token, body) => new Request("https://api.test/api/media/upload-signature", {
  method: "POST",
  headers: { "content-type": "application/json", ...(token ? { authorization: `Bearer ${token}` } : {}) },
  body: typeof body === "string" ? body : JSON.stringify(body)
});

beforeEach(() => resetKeyCache());

test("health check reports Cloudinary configuration", async () => {
  const res = await handleRequest(new Request("https://api.test/health"), env);
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.equal(body.ok, true);
  assert.equal(body.cloudinary, true);
  assert.equal(body.database, "not_configured");
});

test("health check pings the shared MongoDB connection through its Durable Object", async () => {
  const binding = {
    idFromName: (name) => name,
    get: (id) => ({
      fetch: async (url, init) => {
        assert.equal(id, "bbiso-primary");
        assert.equal(new URL(url).pathname, "/ping");
        assert.equal(init.method, "POST");
        return new Response(JSON.stringify({ ok: true }), { status: 200 });
      }
    })
  };
  const res = await handleRequest(new Request("https://api.test/health"), {
    ...env,
    MONGODB_URI: "mongodb://test.invalid/bbiso",
    MONGODB_CONNECTION: binding
  });
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.equal(body.database, "connected");
  assert.equal(body.role, "primary");
});

test("health check reports MongoDB unavailable instead of claiming healthy", async () => {
  const binding = {
    idFromName: () => "bbiso-primary",
    get: () => ({ fetch: async () => new Response("unavailable", { status: 503 }) })
  };
  const res = await handleRequest(new Request("https://api.test/health"), {
    ...env,
    MONGODB_URI: "mongodb://test.invalid/bbiso",
    MONGODB_CONNECTION: binding
  });
  assert.equal(res.status, 503);
  const body = await res.json();
  assert.equal(body.ok, false);
  assert.equal(body.database, "disconnected");
});

test("valid Firebase token gets a UID-scoped upload ticket", async () => {
  const res = await handleRequest(post(await makeToken(), { mediaType: "image", purpose: "post" }), env, { fetchImpl });
  assert.equal(res.status, 200);
  const t = await res.json();
  assert.equal(t.folder, "bbiso/users/user_1/posts");
  assert.equal(t.resourceType, "image");
  assert.equal(t.maxBytes, 10 * 1024 * 1024);
  assert.match(t.signature, /^[0-9a-f]{40}$/);
  assert.equal("apiSecret" in t, false);
});

test("missing, tampered, expired or wrong-project tokens are rejected", async () => {
  const body = { mediaType: "image", purpose: "post" };
  assert.equal((await handleRequest(post(null, body), env, { fetchImpl })).status, 401);
  const good = await makeToken();
  const tampered = good.slice(0, -4) + (good.endsWith("AAAA") ? "BBBB" : "AAAA");
  assert.equal((await handleRequest(post(tampered, body), env, { fetchImpl })).status, 401);
  assert.equal((await handleRequest(post(await makeToken({ exp: 1000 }), body), env, { fetchImpl })).status, 401);
  assert.equal((await handleRequest(post(await makeToken({ aud: "other-project" }), body), env, { fetchImpl })).status, 401);
  assert.equal((await handleRequest(post(await makeToken({}, "unknown"), body), env, { fetchImpl })).status, 401);
});

test("invalid bodies are rejected", async () => {
  const token = await makeToken();
  assert.equal((await handleRequest(post(token, { mediaType: "pdf", purpose: "post" }), env, { fetchImpl })).status, 400);
  assert.equal((await handleRequest(post(token, { mediaType: "image", purpose: "post", extra: 1 }), env, { fetchImpl })).status, 400);
  assert.equal((await handleRequest(post(token, "{oops"), env, { fetchImpl })).status, 400);
});

test("returns 503 when Cloudinary is not configured", async () => {
  const res = await handleRequest(post(await makeToken(), { mediaType: "video", purpose: "story" }), { FIREBASE_PROJECT_ID: PROJECT }, { fetchImpl });
  assert.equal(res.status, 503);
});

test("signature matches the old Node backend algorithm", async () => {
  const params = { folder: "bbiso/users/u/posts", public_id: "abc", timestamp: 1700000000, allowed_formats: "jpg,png" };
  const canonical = "allowed_formats=jpg,png&folder=bbiso/users/u/posts&public_id=abc&timestamp=1700000000";
  const expected = createHash("sha1").update(canonical + "shh").digest("hex");
  assert.equal(await createCloudinarySignature(params, "shh"), expected);
});

test("avatar upload ticket uses the avatar folder", async () => {
  const t = await createUploadTicket({ uid: "u", mediaType: "image", purpose: "avatar", env, now: () => 1700000000000, uuid: () => "avatar-id" });
  assert.equal(t.folder, "bbiso/users/u/avatars");
  assert.equal(t.resourceType, "image");
  assert.equal(t.maxBytes, 10 * 1024 * 1024);
});

test("story tickets expire in 24 hours", async () => {
  const t = await createUploadTicket({ uid: "u", mediaType: "video", purpose: "story", env, now: () => 1700000000000, uuid: () => "id" });
  assert.equal(t.expiresAt, 1700000000 + 86400);
  assert.equal(t.folder, "bbiso/users/u/stories");
  assert.ok(t.accessControl.includes("anonymous"));
});

test("unknown routes return 404 and wrong methods 405", async () => {
  assert.equal((await handleRequest(new Request("https://api.test/nope"), env)).status, 404);
  assert.equal((await handleRequest(new Request("https://api.test/api/media/upload-signature"), env)).status, 405);
});
