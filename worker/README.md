# Bbiso API on Cloudflare Workers

Free-tier replacement for the Render server (`backend/`). It serves the endpoints the Android app uses:

| Route | What it does |
|---|---|
| `GET /health` | Status check (also shows whether Cloudinary secrets are set) |
| `POST /api/media/upload-signature` | Verifies the Firebase ID token and returns a UID-scoped Cloudinary signed-upload ticket |

The MongoDB routes in `backend/server.js` (`/api/auth/*`, `/api/forum`, `/api/media`) are not used by the app (it uses Firebase Auth and Firestore), so they are not ported.

## Setup

```bash
cd worker
npx wrangler secret put CLOUDINARY_CLOUD_NAME
npx wrangler secret put CLOUDINARY_API_KEY
npx wrangler secret put CLOUDINARY_API_SECRET
npx wrangler deploy
```

Or set them in the Cloudflare dashboard: Workers & Pages > bbiso-api > Settings > Variables and Secrets.

Pushes to `main` that touch `worker/` deploy automatically when the repo has the `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID` secrets.

## Tests

```bash
npm test
```

Free plan limits: 100,000 requests per day and 10 ms CPU per request. Token checks use WebCrypto and take well under 1 ms.
