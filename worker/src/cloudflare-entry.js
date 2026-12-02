import { DurableObject } from "cloudflare:workers";
import { handleAsNodeRequest } from "cloudflare:node";
import { createServer } from "node:http";
import backend from "./backend-app.cjs";
import jwt from "jsonwebtoken";
import { CallRoom } from "./call-room.js";
export { CallRoom };

const { app, configureEnv } = backend;

// The Node HTTP server is a routing target inside the Workers runtime, not an
// internet-facing port. Requests enter through the Worker and its Durable Object.
const server = createServer(app);
server.listen(8787);

export class BbisoApi extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    configureEnv(env);
  }

  async fetch(request) {
    configureEnv(this.env);
    if (!this.env.MONGODB_URI) {
      return Response.json({ error: "Cloudflare primary database secret MONGODB_URI is missing" }, { status: 503 });
    }
    if (!this.env.JWT_SECRET || this.env.JWT_SECRET.length < 32) {
      return Response.json({ error: "Cloudflare primary JWT_SECRET is missing or too short" }, { status: 503 });
    }
    return handleAsNodeRequest(8787, request);
  }
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/api/calls/ws") {
      if (request.headers.get("Upgrade") !== "websocket") return Response.json({ error: "WebSocket upgrade required" }, { status: 426 });
      const roomId = url.searchParams.get("roomId") || "";
      const token = url.searchParams.get("token") || "";
      if (!/^[A-Za-z0-9_-]{8,80}$/.test(roomId) || !token || !env.JWT_SECRET) return Response.json({ error: "Invalid call credentials" }, { status: 401 });
      let claims;
      try { claims = jwt.verify(token, env.JWT_SECRET, { issuer: "bbiso-api", audience: "bbiso-call" }); }
      catch { return Response.json({ error: "Invalid or expired call token" }, { status: 401 }); }
      if (
        claims.scope !== "call:signal" ||
        typeof claims.sub !== "string" ||
        !claims.sub ||
        typeof claims.chatId !== "string" ||
        !/^[a-f0-9]{24}$/i.test(claims.chatId) ||
        claims.roomId !== roomId ||
        roomId !== `bbiso_${claims.chatId.toLowerCase()}` ||
        !Array.isArray(claims.participantIds) ||
        !claims.participantIds.includes(claims.sub) ||
        claims.participantIds.length < 2
      ) {
        return Response.json({ error: "Call token is not authorized for this chat room" }, { status: 403 });
      }
      const stub = env.CALL_ROOMS.get(env.CALL_ROOMS.idFromName(roomId));
      const headers = new Headers(request.headers);
      headers.set("x-bbiso-user-id", claims.sub);
      headers.set("x-bbiso-chat-id", claims.chatId);
      headers.set("x-bbiso-participant-ids", JSON.stringify(claims.participantIds));
      headers.set("x-bbiso-call-kind", claims.kind || "voice");
      return stub.fetch(new Request(request, { headers }));
    }
    const stub = env.BBISO_API.getByName("bbiso-primary-api");
    return stub.fetch(request);
  }
};
