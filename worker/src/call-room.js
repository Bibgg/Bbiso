import { DurableObject } from "cloudflare:workers";

/** One Durable Object per call room. WebSockets carry only signaling/control, never media. */
export class CallRoom extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.ctx = ctx;
    this.env = env;
  }

  async fetch(request) {
    if (request.headers.get("Upgrade") !== "websocket") {
      return Response.json({ error: "WebSocket upgrade required" }, { status: 426 });
    }
    const roomId = request.headers.get("x-bbiso-room-id") || "";
    const userId = request.headers.get("x-bbiso-user-id") || "";
    const participantId = request.headers.get("x-bbiso-participant-id") || "";
    const identity = request.headers.get("x-bbiso-identity") || "";
    if (!/^[A-Za-z0-9_-]{8,80}$/.test(roomId)) return Response.json({ error: "Invalid call room identity" }, { status: 401 });
    if (!userId || !participantId || !identity || userId !== participantId || userId !== identity) {
      return Response.json({ error: "Call participant credentials are incomplete or mismatched" }, { status: 403 });
    }
    const participant = { roomId, userId, participantId, identity };
    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    this.ctx.acceptWebSocket(server);
    server.serializeAttachment({ ...participant, joinedAt: Date.now() });
    server.send(JSON.stringify({ type: "connected", ...participant }));
    const activeInvite = await this.ctx.storage.get("activeInvite");
    if (activeInvite && activeInvite.expiresAt > Date.now() && activeInvite.userId !== userId) {
      server.send(JSON.stringify({ ...activeInvite.payload, type: "invite", roomId }));
    }
    this.broadcast({ type: "participant-joined", ...participant }, server);
    return new Response(null, { status: 101, webSocket: client });
  }

  webSocketMessage(sender, raw) {
    let message;
    try { message = JSON.parse(raw); } catch { sender.send(JSON.stringify({ type: "error", message: "Invalid signaling payload" })); return; }
    const allowed = new Set(["join", "invite", "accept", "reject", "end", "offer", "answer", "ice", "participant-state", "reaction", "screen-share-state", "caption"]);
    if (!allowed.has(message.type)) return;
    if (JSON.stringify(message).length > 16000) return;
    const attachment = sender.deserializeAttachment() || {};
    if (!attachment.roomId || !attachment.userId || attachment.userId !== attachment.participantId || attachment.userId !== attachment.identity) {
      try { sender.send(JSON.stringify({ type: "error", code: "INVALID_PARTICIPANT", message: "Call participant credentials are invalid" })); sender.close(1008, "invalid-participant"); } catch {}
      return;
    }
    if (message.roomId && message.roomId !== attachment.roomId) {
      try { sender.send(JSON.stringify({ type: "error", code: "ROOM_MISMATCH", message: "Signaling room does not match call credentials" })); sender.close(1008, "room-mismatch"); } catch {}
      return;
    }
    if (message.participantId && message.participantId !== attachment.participantId) {
      try { sender.send(JSON.stringify({ type: "error", code: "PARTICIPANT_MISMATCH", message: "Signaling participant does not match call credentials" })); sender.close(1008, "participant-mismatch"); } catch {}
      return;
    }
    if (message.type === "join") return;
    const actor = { roomId: attachment.roomId, userId: attachment.userId, participantId: attachment.participantId, identity: attachment.identity };
    if (message.type === "invite") {
      const payload = { type: "invite", kind: ["voice", "video", "group"].includes(message.kind) ? message.kind : "voice", ...actor };
      this.ctx.storage.put("activeInvite", { payload, userId: attachment.userId, expiresAt: Date.now() + 60_000 });
      this.broadcast(payload, sender);
      return;
    }
    if (message.type === "end" || message.type === "reject") {
      this.broadcast({ ...message, ...actor });
      if (message.type === "end") {
        this.broadcast({ type: "room-ended", ...actor });
        this.ctx.storage.delete("activeInvite");
        for (const ws of this.ctx.getWebSockets()) { try { ws.close(1000, "call-ended"); } catch {} }
      }
      return;
    }
    this.broadcast({ ...message, ...actor }, sender);
  }

  webSocketClose(socket, code, reason) {
    const attachment = socket.deserializeAttachment() || {};
    if (attachment.userId) this.broadcast({ type: "participant-left", roomId: attachment.roomId, userId: attachment.userId, participantId: attachment.participantId, identity: attachment.identity });
  }

  webSocketError(socket) {
    try { socket.close(1011, "signaling-error"); } catch {}
  }

  broadcast(payload, except = null) {
    const encoded = JSON.stringify(payload);
    for (const socket of this.ctx.getWebSockets()) {
      if (socket === except) continue;
      try { socket.send(encoded); } catch {}
    }
  }
}
