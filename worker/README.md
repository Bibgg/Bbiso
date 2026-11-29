# Bbiso API on Cloudflare Workers

Free-tier Worker endpoint for Android signed media uploads.

| Route | What it does |
|---|---|
| `GET /health` | Status check and Cloudinary credential readiness |
| `POST /api/media/upload-signature` | Verifies Firebase ID token and returns a UID-scoped Cloudinary signed-upload ticket |

The Android app uploads media bytes directly to Cloudinary. Post/story metadata continues through Firebase Firestore. MongoDB routes in `backend/server.js` are separate legacy backend routes and are not the Android feed metadata path.

## Configuration

The Cloudinary cloud name is a non-secret Worker variable in `wrangler.toml`:

```toml
CLOUDINARY_CLOUD_NAME = "rgsshthg"
```

Set only these two values as Worker secrets; never commit them:

```bash
npx wrangler secret put CLOUDINARY_API_KEY
npx wrangler secret put CLOUDINARY_API_SECRET
npx wrangler deploy
```

Or in Cloudflare Dashboard: Workers & Pages > `bbiso-api` > Settings > Variables and Secrets:
- Variable: `CLOUDINARY_CLOUD_NAME`
- Secret: `CLOUDINARY_API_KEY`
- Secret: `CLOUDINARY_API_SECRET`

The Worker uses Firebase project `bbiso-99158`. Its Firebase ID-token verification uses Google's public signing keys and does not require a Firebase service-account private key.

## Tests and deployment

```bash
npm test
npx wrangler deploy --dry-run
```

The GitHub Actions deployment job requires repository secrets `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID`. Without those, CI runs tests and bundle validation but skips the automatic deploy step.

The Worker rate limiter is configured in `wrangler.toml` (30 upload tickets per user per minute).
