# Bbiso Backend — Cloudflare runtime

The production Bbiso API runs on Cloudflare Workers. Android application data is routed only to the Cloudflare Worker at `https://bbiso-api.bibekgc07.workers.dev`.

This `backend/` directory contains the original Express backend source retained as a reference for the Cloudflare port. It is not an active Android API endpoint and is not required at runtime by the app.

## Production architecture

- API runtime: Cloudflare Worker + Durable Object
- API routes: `worker/src/backend-app.cjs`
- MongoDB driver layer: Mongoose 9 in the Cloudflare Durable Object
- Database: MongoDB Atlas database `bbiso`
- Media bytes: Cloudinary direct upload from Android
- Upload signing: Cloudflare API endpoint `POST /api/media/upload-signature`
- Identity provider: Firebase Google Authentication

## Cloudflare Worker secrets

Configure these in Workers & Pages → `bbiso-api` → Settings → Variables and Secrets:

- `MONGODB_URI`: Atlas connection URI targeting `bbiso`
- `JWT_SECRET`: strong random secret, minimum 32 characters
- `CLOUDINARY_API_KEY`
- `CLOUDINARY_API_SECRET`

Keep `FIREBASE_PROJECT_ID=bbiso-99158`, `CLOUDINARY_CLOUD_NAME=rgsshthg`, and `CORS_ORIGIN=*` as Worker variables.

Never put secrets in source code, GitHub commits, Android builds, or chat. Atlas network access must permit Cloudflare Worker outbound TCP/TLS connections. Cloudflare Worker egress is not covered by its published fixed IP ranges; do not add a broad Atlas allowlist without explicit approval.

## API route groups

The Cloudflare API serves Google identity exchange, profiles, discovery, follows, posts/feed, likes, bookmarks, comments, stories, chats/messages, forum discussions/replies, upload signatures, and health status.

## Validate

```bash
cd worker
npm install
npm test
npx wrangler@4 deploy --dry-run
```

A successful build is not a production connectivity test. Verify `GET /health` returns `database: connected`, then test login, media upload, post creation, feed retrieval and playback against the deployed Worker.
