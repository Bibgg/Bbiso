const test = require("node:test");
const assert = require("node:assert/strict");
const {
  createRealtimeSfuClient,
  validateSfuSessionDescription,
  validateSfuTrackList
} = require("../src/realtime-sfu.cjs");

test("Realtime SFU client keeps credentials server-side and unwraps API result", async () => {
  let captured;
  const request = createRealtimeSfuClient({
    appId: "test-app",
    bearerToken: "test-secret",
    fetchImpl: async (url, options) => {
      captured = { url, options };
      return new Response(JSON.stringify({ success: true, result: { sessionId: "session_12345678" } }), { status: 200 });
    }
  });
  const result = await request("POST", "/sessions/new", {});
  assert.equal(result.sessionId, "session_12345678");
  assert.equal(captured.url, "https://rtc.live.cloudflare.com/v1/apps/test-app/sessions/new");
  assert.equal(captured.options.headers.authorization, "Bearer test-secret");
  assert.equal(captured.options.method, "POST");
});

test("Realtime SFU client rejects missing credentials and unsafe paths", async () => {
  assert.throws(() => createRealtimeSfuClient({ appId: "", bearerToken: "" }), /credentials/);
  const request = createRealtimeSfuClient({ appId: "app", bearerToken: "secret", fetchImpl: async () => new Response("{}", { status: 200 }) });
  await assert.rejects(() => request("GET", "/sessions/../secrets"), /Invalid Realtime SFU API path/);
});

test("Realtime SFU client surfaces provider failures without leaking credentials", async () => {
  const request = createRealtimeSfuClient({
    appId: "app",
    bearerToken: "never-print-this",
    fetchImpl: async () => new Response(JSON.stringify({ errors: [{ message: "invalid session" }] }), { status: 400 })
  });
  await assert.rejects(() => request("POST", "/sessions/new", {}), /invalid session/);
});

test("SFU SDP and publication validation accepts only bounded supported values", () => {
  assert.equal(validateSfuSessionDescription({ type: "offer", sdp: "v=0" }, "offer"), true);
  assert.equal(validateSfuSessionDescription({ type: "answer", sdp: "v=0" }, "offer"), false);
  assert.equal(validateSfuSessionDescription({ type: "offer", sdp: "" }, "offer"), false);
  assert.equal(validateSfuTrackList([{ location: "local", mid: "0", trackName: "audio" }, { location: "local", mid: "1", trackName: "camera" }], "local"), true);
  assert.equal(validateSfuTrackList([{ location: "local", mid: "0", trackName: "audio" }, { location: "local", mid: "1", trackName: "audio" }], "local"), false);
  assert.equal(validateSfuTrackList([{ location: "remote", sessionId: "publisher_123456", trackName: "camera" }], "remote"), true);
  assert.equal(validateSfuTrackList([{ location: "remote", sessionId: "publisher_123456", trackName: "screen" }], "remote"), false);
});
