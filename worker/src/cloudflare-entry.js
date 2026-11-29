import { DurableObject } from "cloudflare:workers";
import { handleAsNodeRequest } from "cloudflare:node";
import { createServer } from "node:http";
import backend from "./backend-app.cjs";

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
    const stub = env.BBISO_API.getByName("bbiso-primary-api");
    return stub.fetch(request);
  }
};
