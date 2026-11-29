# Bbiso API on Cloudflare Workers

Cloudflare Worker is the intended primary API. Render remains the backup and must not be deleted. Both services are designed to use the same MongoDB Atlas database so a failover does not split app data.

## Current Worker routes

| Route | Current behavior |
|---|---|
| `GET /health` | Reports Worker, Cloudinary configuration and shared MongoDB connection status |
| `POST /api/media/upload-signature` | Verifies Firebase ID token and returns a UID-scoped Cloudinary signed-upload ticket |

**Important:** this branch adds the shared MongoDB connection foundation and health check. It does not yet port all profile/feed/story/chat/forum endpoints from the Render Express API. The Android data API must not be switched to Cloudflare until those routes are ported and tested. The existing Android upload flow already tries Cloudflare first and uses Render as its upload-ticket fallback.

## Shared MongoDB setup

The Worker uses the official MongoDB Node.js driver inside a Durable Object so its MongoDB connection can be reused. It must point to the exact same Atlas cluster and `bbiso` database used by Render.

In Cloudflare Dashboard:

1. Open Workers & Pages → `bbiso-api` → Settings → Variables and Secrets.
2. Add `MONGODB_URI` as a **Secret** (not a plain-text variable).
3. Use the same MongoDB Atlas connection string configured as Render's `MONGO_URI`. Do not paste the URI into GitHub, source files, or chat.
4. Ensure the Atlas Network Access list allows Cloudflare Workers egress as described in Cloudflare's MongoDB connection guide.

The Worker uses Durable Object binding `MONGODB_CONNECTION` and class `MongoDBConnection`. `GET /health` pings the `bbiso` database and returns HTTP 503 if the configured database cannot be reached. If the secret has not yet been added, the response reports `database: "not_configured"`.

## Cloudinary and Firebase

The Cloudinary cloud name is a non-secret Worker variable:

```toml
CLOUDINARY_CLOUD_NAME = "rgsshthg"
```

Keep these as Worker secrets only:

- `CLOUDINARY_API_KEY`
- `CLOUDINARY_API_SECRET`

Firebase ID-token verification uses the Firebase project's public signing keys and does not require a service-account private key. The project ID is `bbiso-99158`.

## Test and deploy

```bash
npm install
npm test
npx wrangler deploy --dry-run
npx wrangler deploy
```

The GitHub Actions deployment job requires repository secrets `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID`. Without them, CI can validate the Worker but will skip deployment.

Never put MongoDB or Cloudinary secrets in the Android APK or Git repository.
