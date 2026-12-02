const test = require("node:test");
const assert = require("node:assert/strict");
const { validateCallTokenClaims } = require("../src/call-credentials.cjs");

const roomId = "room_12345678";
const userId = "0123456789abcdef01234567";
const valid = {
  sub: userId,
  userId,
  participantId: userId,
  identity: userId,
  roomId,
  scope: "call:signal"
};

test("accepts a complete participant identity bound to its room", () => {
  assert.deepEqual(validateCallTokenClaims(valid, roomId), {
    ok: true, roomId, userId, participantId: userId, identity: userId
  });
});

test("rejects missing participant identity fields", () => {
  const { participantId, ...incomplete } = valid;
  assert.equal(validateCallTokenClaims(incomplete, roomId).ok, false);
});

test("rejects user, participant and identity mismatches", () => {
  assert.equal(validateCallTokenClaims({ ...valid, identity: "fedcba9876543210fedcba98" }, roomId).ok, false);
  assert.equal(validateCallTokenClaims({ ...valid, participantId: "fedcba9876543210fedcba98" }, roomId).ok, false);
  assert.equal(validateCallTokenClaims({ ...valid, userId: "fedcba9876543210fedcba98" }, roomId).ok, false);
});

test("rejects tokens issued for a different room", () => {
  assert.equal(validateCallTokenClaims(valid, "another_room_123").ok, false);
});

test("rejects malformed room ids and wrong signaling scope", () => {
  assert.equal(validateCallTokenClaims(valid, "bad").ok, false);
  assert.equal(validateCallTokenClaims({ ...valid, scope: "profile" }, roomId).ok, false);
});
