const test = require("node:test");
const assert = require("node:assert/strict");
const { app, configureEnv } = require("../src/backend-app.cjs");

test("Cloudflare Express port includes all existing Bbiso API route groups", () => {
  const paths = app._router.stack
    .filter((layer) => layer.route)
    .map((layer) => layer.route.path);
  for (const expected of [
    "/health",
    "/api/auth/google",
    "/api/calls/token",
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

test("Cloudflare bindings are mapped to the existing Express environment contract", () => {
  const config = configureEnv({
    MONGODB_URI: "mongodb://example.invalid/bbiso",
    JWT_SECRET: "test-secret-with-at-least-32-characters",
    FIREBASE_PROJECT_ID: "bbiso-99158",
    CLOUDINARY_CLOUD_NAME: "rgsshthg",
    CLOUDINARY_API_KEY: "test-key",
    CLOUDINARY_API_SECRET: "test-secret",
    CORS_ORIGIN: "*"
  });
  assert.equal(config.MONGO_URI, "mongodb://example.invalid/bbiso");
  assert.equal(config.JWT_SECRET, "test-secret-with-at-least-32-characters");
  assert.equal(config.FIREBASE_PROJECT_ID, "bbiso-99158");
  assert.equal(config.CLOUDINARY_CLOUD_NAME, "rgsshthg");
});
