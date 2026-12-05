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
    const chatId = request.headers.get("x-bbiso-chat-id") || "";
    const rawParticipants = request.headers.get("x-bbiso-participant-ids") || "[]";
    const callKind = request.headers.get("x-bbiso-call-kind") || "voice";
    let participantIds;
    try { participantIds = JSON.parse(rawParticipants); } catch { participantIds = null; }
    if (!userId || !chatId || !Array.isArray(participantIds) ||
        !participantIds.includes(userId) || participantIds.length < 2 ||
        !["voice", "video", "group"].includes(callKind)) {
      return Response.json({ error: "Authenticated chat participant required" }, { status: 403 });
    }

    // Replace an old socket for the same account instead of creating duplicate call participants.
    for (const existing of this.ctx.getWebSockets()) {
      const attached = existing.deserializeAttachment() || {};
      if (attached.userId === userId) {
        try { existing.close(4001, "replaced-by-new-session"); } catch {}
      }
    }
    const connectedUsers = new Set(this.ctx.getWebSockets().map(ws => {
      const attached = ws.deserializeAttachment() || {};
      return attached.userId;
    }).filter(Boolean));
    connectedUsers.add(userId);
    if ([...connectedUsers].some(id => !participantIds.includes(id))) {
      return Response.json({ error: "Call room participant mismatch" }, { status: 403 });
    }

    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    this.ctx.acceptWebSocket(server);
    server.serializeAttachment({ userId, chatId, participantIds, callKind, joinedAt: Date.now() });
    server.send(JSON.stringify({ type: "connected", userId, chatId }));
    const activeInvite = await this.ctx.storage.get("activeInvite");
    if (activeInvite && activeInvite.expiresAt > Date.now() && activeInvite.userId !== userId) {
      server.send(JSON.stringify({ ...activeInvite.payload, type: "invite" }));
      const pendingOffer = await this.ctx.storage.get("pendingOffer");
      if (pendingOffer && pendingOffer.expiresAt > Date.now()) server.send(JSON.stringify(pendingOffer.payload));
      const pendingIce = (await this.ctx.storage.get("pendingIce")) || [];
      for (const ice of pendingIce) {
        if (ice.expiresAt > Date.now() && ice.userId !== userId) server.send(JSON.stringify(ice.payload));
      }
    }
    this.broadcast({ type: "participant-joined", userId }, server);
    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(sender, raw) {
    let message;
    try { message = JSON.parse(raw); } catch { sender.send(JSON.stringify({ type: "error", message: "Invalid signaling payload" })); return; }
    // "upgrade-to-group": a participant turned this 1-to-1 call into a group call and tells the
    // others which group chat to join (the group call itself runs on the SFU, not in this room).
    const allowed = new Set(["join", "invite", "accept", "reject", "end", "offer", "answer", "ice", "participant-state", "reaction", "screen-share-state", "caption", "upgrade-to-group"]);
    if (!allowed.has(message.type)) return;
    if (JSON.stringify(message).length > 16000) return;
    const attachment = sender.deserializeAttachment() || {};
    if (message.type === "upgrade-to-group") {
      const groupChatId = String(message.chatId || "");
      if (!/^[a-fA-F0-9]{24}$/.test(groupChatId)) return;
      this.broadcast({
        type: "upgrade-to-group",
        chatId: groupChatId,
        groupName: String(message.groupName || "").slice(0, 60),
        userId: attachment.userId
      }, sender);
      return;
    }
    if (message.type === "invite") {
      const payload = { type: "invite", kind: attachment.callKind || "voice", userId: attachment.userId, chatId: attachment.chatId };
      await this.ctx.storage.put("activeInvite", { payload, userId: attachment.userId, expiresAt: Date.now() + 60_000 });
      await this.ctx.storage.delete("pendingIce");
      this.broadcast(payload, sender);
      return;
    }
    if (message.type === "offer") {
      const payload = { type: "offer", sdp: String(message.sdp || ""), sdpType: "offer", userId: attachment.userId };
      await this.ctx.storage.put("pendingOffer", { payload, expiresAt: Date.now() + 60_000 });
      this.broadcast(payload, sender);
      return;
    }
    if (message.type === "ice") {
      const payload = { ...message, userId: attachment.userId };
      const existingIce = (await this.ctx.storage.get("pendingIce")) || [];
      existingIce.push({ payload, userId: attachment.userId, expiresAt: Date.now() + 60_000 });
      await this.ctx.storage.put("pendingIce", existingIce.slice(-30));
      this.broadcast(payload, sender);
      return;
    }
    if (message.type === "accept") {
      this.broadcast({ ...message, userId: attachment.userId, acceptedAt: Date.now() });
      return;
    }
    if (message.type === "end" || message.type === "reject") {
      this.broadcast({ ...message, userId: attachment.userId });
      if (message.type === "reject") {
        await this.ctx.storage.delete("activeInvite");
        await this.ctx.storage.delete("pendingOffer");
        await this.ctx.storage.delete("pendingIce");
      }
      if (message.type === "end") {
        this.broadcast({ type: "room-ended", userId: attachment.userId });
        this.ctx.storage.delete("activeInvite");
        this.ctx.storage.delete("pendingOffer");
        this.ctx.storage.delete("pendingIce");
        for (const ws of this.ctx.getWebSockets()) { try { ws.close(1000, "call-ended"); } catch {} }
      }
      return;
    }
    if (message.type === "answer") {
      await this.ctx.storage.delete("pendingOffer");
      await this.ctx.storage.delete("pendingIce");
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
