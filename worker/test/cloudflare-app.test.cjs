const test = require("node:test");
const assert = require("node:assert/strict");
const { app, configureEnv, createCallRoomId } = require("../src/backend-app.cjs");
const { createUploadTicket } = require("../src/backend-cloudinary-upload.cjs");

test("Cloudflare Express port includes all existing Bbiso API route groups", () => {
  const paths = app._router.stack
    .filter((layer) => layer.route)
    .map((layer) => layer.route.path);
  for (const expected of [
    "/health",
    "/api/auth/google",
    "/api/calls/token",
    "/api/calls/sfu/session",
    "/api/calls/sfu/participants",
    "/api/calls/sfu/publish",
    "/api/calls/sfu/subscribe",
    "/api/calls/sfu/renegotiate",
    "/api/calls/sfu/leave",
    "/api/calls/sfu/end",
    "/api/users/me",
    "/api/users/search",
    "/api/users/:uid",
    "/api/users/:uid/follow-counts",
    "/api/users/:uid/followers",
    "/api/users/:uid/following",
    "/api/users/:uid/views",
    "/api/posts",
    "/api/posts/:id/like",
    "/api/posts/:id/share",
    "/api/posts/:id/views",
    "/api/posts/:id/bookmark",
    "/api/posts/:id/comments",
    "/api/stories",
    "/api/stories/:id/views",
    "/api/chats",
    "/api/chats/:id/messages",
    "/api/forum",
    "/api/forum/:id/replies",
    "/api/media/upload-signature",
    "/api/media"
  ]) {
    assert.ok(paths.includes(expected), "missing route " + expected);
  }
});

test("call room IDs are deterministic, namespaced, and valid for signaling", () => {
  const chatId = "0123456789abcdef01234567";
  const roomId = createCallRoomId(chatId);
  assert.equal(roomId, "bbiso_0123456789abcdef01234567");
  assert.match(roomId, /^[A-Za-z0-9_-]{8,80}$/);
  assert.equal(createCallRoomId(chatId.toUpperCase()), roomId);
  assert.throws(() => createCallRoomId("short"));
});

test("Cloudflare bindings are mapped to the existing Express environment contract", () => {
  const config = configureEnv({
    MONGODB_URI: "mongodb://example.invalid/bbiso",
    JWT_SECRET: "test-secret-with-at-least-32-characters",
    FIREBASE_PROJECT_ID: "bbiso-99158",
    CLOUDINARY_CLOUD_NAME: "rgsshthg",
    CLOUDINARY_API_KEY: "test-key",
    CLOUDINARY_API_SECRET: "test-secret",
    REALTIME_SFU_APP_ID: "test-app-id",
    REALTIME_SFU_BEARER_TOKEN: "test-sfu-token",
    CORS_ORIGIN: "*"
  });
  assert.equal(config.MONGO_URI, "mongodb://example.invalid/bbiso");
  assert.equal(config.JWT_SECRET, "test-secret-with-at-least-32-characters");
  assert.equal(config.FIREBASE_PROJECT_ID, "bbiso-99158");
  assert.equal(config.CLOUDINARY_CLOUD_NAME, "rgsshthg");
  assert.equal(config.REALTIME_SFU_APP_ID, "test-app-id");
  assert.equal(config.REALTIME_SFU_BEARER_TOKEN, "test-sfu-token");
});

test("chat image uploads receive a user-scoped Cloudinary signature ticket", () => {
  const ticket = createUploadTicket({
    uid: "firebase-user-123",
    mediaType: "image",
    purpose: "chat",
    env: {
      CLOUDINARY_CLOUD_NAME: "bbiso-test",
      CLOUDINARY_API_KEY: "test-key",
      CLOUDINARY_API_SECRET: "test-secret"
    },
    now: () => 1_800_000_000_000,
    uuid: () => "chat-photo-id"
  });
  assert.equal(ticket.folder, "bbiso/users/firebase-user-123/chat");
  assert.equal(ticket.publicId, "chat-photo-id");
  assert.equal(ticket.resourceType, "image");
  assert.equal(ticket.maxBytes, 10 * 1024 * 1024);
  assert.match(ticket.signature, /^[a-f0-9]{40}$/);
});
