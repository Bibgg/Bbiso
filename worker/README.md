# Bbiso API — Cloudflare only

Cloudflare Workers is the only active backend for Bbiso. Android application data and API requests are sent only to:

`https://bbiso-api.bibekgc07.workers.dev`

There is no secondary API endpoint in the Android request path. MongoDB Atlas database `bbiso` is the single source of truth. Cloudinary stores uploaded media. Firebase remains the Google identity provider.

## API capabilities hosted on Cloudflare

The Worker runs the existing Express API inside a Durable Object using Cloudflare's Node.js HTTP compatibility layer. The full route set includes:

- Google/Firebase identity exchange: `POST /api/auth/google`
- User profiles, search, handle availability, follow graph and account deletion
- Posts, feed, likes, bookmarks and comments
- Stories and story views
- Chats and messages
- Forum discussions and replies
- Cloudinary upload-signature endpoint
- `GET /health`

The API uses Mongoose 9 and the MongoDB Node.js driver compatibility supported by Cloudflare Workers. A Durable Object keeps the MongoDB connection warm between requests. Hyperdrive is not used because it does not support MongoDB.

## Required Cloudflare Worker secrets

Open **Workers & Pages → bbiso-api → Settings → Variables and Secrets** and add these as **Secrets**:

| Secret | Required value |
|---|---|
| `MONGODB_URI` | MongoDB Atlas connection URI for database `bbiso` |
| `JWT_SECRET` | Strong random secret, at least 32 characters |
| `CLOUDINARY_API_KEY` | Existing Cloudinary API key |
| `CLOUDINARY_API_SECRET` | Existing Cloudinary API secret |

Keep these non-secret variables configured:

- `FIREBASE_PROJECT_ID=bbiso-99158`
- `CLOUDINARY_CLOUD_NAME=rgsshthg`
- `CORS_ORIGIN=*`

Never commit secrets to GitHub, Android source, APKs, or chat. Firebase Google sign-in and its existing SHA fingerprints are separate and must not be changed for this migration.

## MongoDB Atlas network access

Cloudflare Workers connects to Atlas using MongoDB's native TCP/TLS protocol from Cloudflare Worker egress. Cloudflare documents that these outbound IPs are not part of its published fixed IP ranges. Atlas must allow the Worker connection.

Before enabling a broad Atlas network rule such as `0.0.0.0/0`, confirm that choice explicitly. If it is used, protect access with a dedicated database user scoped only to read/write the `bbiso` database and a strong, unique password. Do not expose database credentials in application code.

## Runtime architecture

- Worker entry: `src/cloudflare-entry.js`
- Durable Object API: `BbisoApi`
- Express application and routes: `src/backend-app.cjs`
- Firebase ID token verifier: `src/backend-firebase-auth.cjs`
- Cloudinary signature generator: `src/backend-cloudinary-upload.cjs`
- Durable Object binding: `BBISO_API`

The Worker checks that `MONGODB_URI` and `JWT_SECRET` are configured before forwarding requests. Database failures return HTTP 503. Cloudinary secrets are required for upload-ticket creation.

## Android routing

Both the app's general API client and the Cloudinary upload-signature client use the Cloudflare Worker URL only. Media bytes are uploaded directly from the phone to Cloudinary using a short-lived signed ticket. After upload, the app saves the post metadata through the Cloudflare API into MongoDB Atlas.

If Cloudflare or Atlas is unavailable, the app reports the API error; it does not send the request to another backend. This avoids splitting user data across services.

## Validate and deploy

```bash
cd worker
npm install
npm test
npx wrangler@4 deploy --dry-run
```

Deploy only after all four Worker secrets are configured and Atlas network access is ready. After deployment, verify `GET /health` reports `ok: true`, `database: connected`, then test Google login, profile read/write, a small video upload, post creation, feed retrieval and playback.
