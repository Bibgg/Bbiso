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
    const userId = request.headers.get("x-bbiso-user-id") || "";
    if (!userId) return Response.json({ error: "Authentication required" }, { status: 401 });
    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    this.ctx.acceptWebSocket(server);
    server.serializeAttachment({ userId, joinedAt: Date.now() });
    server.send(JSON.stringify({ type: "connected", userId }));
    const activeInvite = await this.ctx.storage.get("activeInvite");
    if (activeInvite && activeInvite.expiresAt > Date.now() && activeInvite.userId !== userId) {
      server.send(JSON.stringify({ ...activeInvite.payload, type: "invite" }));
    }
    this.broadcast({ type: "participant-joined", userId }, server);
    return new Response(null, { status: 101, webSocket: client });
  }

  webSocketMessage(sender, raw) {
    let message;
    try { message = JSON.parse(raw); } catch { sender.send(JSON.stringify({ type: "error", message: "Invalid signaling payload" })); return; }
    const allowed = new Set(["join", "invite", "accept", "reject", "end", "offer", "answer", "ice", "participant-state", "reaction", "screen-share-state", "caption"]);
    if (!allowed.has(message.type)) return;
    if (JSON.stringify(message).length > 16000) return;
    const attachment = sender.deserializeAttachment() || {};
    if (message.type === "invite") {
      const payload = { type: "invite", kind: ["voice", "video", "group"].includes(message.kind) ? message.kind : "voice", userId: attachment.userId };
      this.ctx.storage.put("activeInvite", { payload, userId: attachment.userId, expiresAt: Date.now() + 60_000 });
      this.broadcast(payload, sender);
      return;
    }
    if (message.type === "end" || message.type === "reject") {
      this.broadcast({ ...message, userId: attachment.userId });
      if (message.type === "end") {
        this.broadcast({ type: "room-ended", userId: attachment.userId });
        this.ctx.storage.delete("activeInvite");
        for (const ws of this.ctx.getWebSockets()) { try { ws.close(1000, "call-ended"); } catch {} }
      }
      return;
    }
    this.broadcast({ ...message, userId: attachment.userId }, sender);
  }

  webSocketClose(socket, code, reason) {
    const attachment = socket.deserializeAttachment() || {};
    this.broadcast({ type: "participant-left", userId: attachment.userId });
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
