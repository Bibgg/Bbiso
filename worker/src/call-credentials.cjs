const ROOM_ID_PATTERN = /^[A-Za-z0-9_-]{8,80}$/;

function validateCallTokenClaims(claims, requestedRoomId) {
  if (!claims || typeof claims !== "object") return { ok: false, error: "Call token claims are missing" };
  if (typeof requestedRoomId !== "string" || !ROOM_ID_PATTERN.test(requestedRoomId)) {
    return { ok: false, error: "Invalid call room id" };
  }
  if (claims.scope !== "call:signal") return { ok: false, error: "Call signaling scope required" };
  const userId = typeof claims.sub === "string" ? claims.sub : "";
  const participantId = typeof claims.participantId === "string" ? claims.participantId : "";
  const identity = typeof claims.identity === "string" ? claims.identity : "";
  const tokenUserId = typeof claims.userId === "string" ? claims.userId : "";
  if (!userId || !/^[a-f0-9]{24}$/i.test(userId) ||
      participantId !== userId || identity !== userId || tokenUserId !== userId) {
    return { ok: false, error: "Call participant credentials are incomplete or mismatched" };
  }
  if (claims.roomId !== requestedRoomId) return { ok: false, error: "Call token belongs to a different room" };
  return { ok: true, roomId: requestedRoomId, userId, participantId, identity };
}

module.exports = { ROOM_ID_PATTERN, validateCallTokenClaims };
