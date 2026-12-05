"use strict";

const BASE_URL = "https://rtc.live.cloudflare.com/v1";

function createRealtimeSfuClient({ appId, bearerToken, fetchImpl = fetch }) {
  if (!appId || !bearerToken) {
    throw new Error("Cloudflare Realtime SFU credentials are not configured");
  }

  return async function request(method, path, body) {
    if (!/^\/(?:sessions|apps)\//.test(path) || path.includes("..")) {
      throw new Error("Invalid Realtime SFU API path");
    }
    const response = await fetchImpl(BASE_URL + "/apps/" + encodeURIComponent(appId) + path, {
      method,
      headers: {
        authorization: "Bearer " + bearerToken,
        "content-type": "application/json"
      },
      ...(body === undefined ? {} : { body: JSON.stringify(body) })
    });
    let payload = {};
    try { payload = await response.json(); } catch {}
    if (!response.ok || payload.success === false || (Array.isArray(payload.errors) && payload.errors.length)) {
      const detail = (payload.errors || []).map(item => item.message || item.errorDescription || "").filter(Boolean).join("; ");
      throw new Error("Cloudflare Realtime SFU request failed (" + response.status + ")" + (detail ? ": " + detail : ""));
    }
    return payload.result && typeof payload.result === "object" ? payload.result : payload;
  };
}

function validateSfuSessionDescription(value, expectedType) {
  return Boolean(value && typeof value === "object" &&
    value.type === expectedType &&
    typeof value.sdp === "string" &&
    value.sdp.length > 0 && value.sdp.length <= 120000);
}

function validateSfuTrackList(tracks, location) {
  if (!Array.isArray(tracks) || tracks.length < 1 || tracks.length > 2) return false;
  const allowedNames = new Set(["audio", "camera"]);
  const seen = new Set();
  return tracks.every(track => {
    if (!track || track.location !== location || !allowedNames.has(track.trackName)) return false;
    if (seen.has(track.trackName)) return false;
    seen.add(track.trackName);
    if (location === "local") return typeof track.mid === "string" && track.mid.length <= 8;
    return typeof track.sessionId === "string" && /^[A-Za-z0-9_-]{8,128}$/.test(track.sessionId);
  });
}

module.exports = {
  createRealtimeSfuClient,
  validateSfuSessionDescription,
  validateSfuTrackList
};
