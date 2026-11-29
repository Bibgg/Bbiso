import { MongoClient } from "mongodb";

const JSON_HEADERS = { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" };

/**
 * A single Durable Object owns the MongoDB client so the connection can be
 * reused across Worker requests. Only the parent Worker can reach this object;
 * it exposes a deliberately tiny ping endpoint, never arbitrary DB commands.
 */
export class MongoDBConnection {
  constructor(ctx, env) {
    this.ctx = ctx;
    this.env = env;
    this.clientPromise = null;
  }

  async getClient() {
    if (!this.env.MONGODB_URI) throw new Error("MONGODB_URI is not configured");
    if (!this.clientPromise) {
      this.clientPromise = new MongoClient(this.env.MONGODB_URI, {
        serverSelectionTimeoutMS: 5000,
        connectTimeoutMS: 5000,
        maxPoolSize: 5,
        minPoolSize: 0,
        maxIdleTimeMS: 60000
      }).connect().catch((error) => {
        this.clientPromise = null;
        throw error;
      });
    }
    return this.clientPromise;
  }

  async fetch(request) {
    const url = new URL(request.url);
    if (request.method !== "POST" || url.pathname !== "/ping") {
      return new Response(JSON.stringify({ error: "Not found" }), { status: 404, headers: JSON_HEADERS });
    }

    try {
      const client = await this.getClient();
      await client.db("bbiso").command({ ping: 1 });
      return new Response(JSON.stringify({ ok: true, database: "connected" }), { status: 200, headers: JSON_HEADERS });
    } catch (error) {
      console.error("MongoDB health check failed:", error?.message || "unknown error");
      return new Response(JSON.stringify({ ok: false, database: "disconnected" }), { status: 503, headers: JSON_HEADERS });
    }
  }
}
