# Bbiso API — Cloudflare primary, Render backup

The Cloudflare Worker is the intended primary API. The existing Render Express API remains the backup. Both APIs must use the **same MongoDB Atlas cluster/database** and the **same JWT signing secret** so a session or write is not split between different data stores.

## What runs on Cloudflare

The Worker forwards application requests to a single Durable Object, which runs the existing Bbiso Express API inside Cloudflare's Node.js HTTP compatibility runtime. This ports the existing backend routes rather than replacing them with a partial API.

The existing API includes:
- Google/Firebase identity exchange: `POST /api/auth/google`
- User profiles, search, handle availability, follow graph and account deletion
- Posts, feed, likes, bookmarks and comments
- Stories and story views
- Chats and messages
- Forum discussions and replies
- Cloudinary upload-signature endpoint
- `GET /health`

The source of truth remains MongoDB Atlas database `bbiso`. Cloudinary continues to store media files. Firebase remains the Google identity provider only.

## Required Cloudflare secrets

Open **Workers & Pages → bbiso-api → Settings → Variables and Secrets** and add these as **Secrets**, never as plain text:

| Secret | Required value |
|---|---|
| `MONGODB_URI` | The same MongoDB Atlas connection URI used by Render's `MONGO_URI`, targeting database `bbiso` |
| `JWT_SECRET` | The same strong JWT signing secret used by Render; at least 32 characters |
| `CLOUDINARY_API_KEY` | Existing Cloudinary API key |
| `CLOUDINARY_API_SECRET` | Existing Cloudinary API secret |

Keep these non-secret variables configured:
- `FIREBASE_PROJECT_ID=bbiso-99158`
- `CLOUDINARY_CLOUD_NAME=rgsshthg`
- `CORS_ORIGIN=*`

Do not paste secrets into GitHub files, Android source, APKs, or chat. Do not generate a different JWT secret for each server. If the JWT secrets differ, a session created by one server may not authenticate on the other.

## MongoDB Atlas network access

Cloudflare Workers connect to MongoDB over the native MongoDB TCP/TLS driver. Cloudflare documents that Hyperdrive does not support MongoDB; the API uses the Durable Object to retain the MongoDB client. Atlas network access must allow Cloudflare Worker outbound connections. Use the narrowest Atlas network rule that supports Cloudflare's Worker egress; do not expose the database with a public unauthenticated user. Use a dedicated database user with only the permissions required for the `bbiso` database.

## Runtime architecture

- Worker entry: `src/cloudflare-entry.js`
- Durable Object API: `BbisoApi`
- Existing Express routes: `src/backend-app.cjs`
- Firebase verifier: `src/backend-firebase-auth.cjs`
- Cloudinary signer: `src/backend-cloudinary-upload.cjs`
- Durable Object binding: `BBISO_API`

The Durable Object connects to MongoDB with Mongoose and runs the API routes. Requests are not sent to Render from Cloudflare; Cloudflare is independently capable of serving the API when its secrets and database access are configured.

## Android failover

Android uses:
1. Cloudflare Worker as the primary API.
2. Render API as the backup.

It retries the backup only on clear connection-establishment failures, HTTP 503 (database unavailable), or 404 (route not present). It does not retry ambiguous write failures or ordinary 4xx validation/authentication errors, avoiding duplicate posts/messages and hiding real user errors.

For seamless token failover, keep the same `JWT_SECRET` on both services. For seamless data failover, keep the same MongoDB URI/database on both services.

## Build and validate

```bash
cd worker
npm install
npm test
npx wrangler deploy --dry-run
```

Deploy only after the four secrets above and Atlas network access have been configured. Never delete the Render service or its environment/database as part of this migration.
