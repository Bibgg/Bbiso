# Bbiso Web

Responsive web client for the existing Bbiso Cloudflare Worker API.

## Setup

1. Copy `.env.example` to `.env.local`.
2. In Firebase Console for project `bbiso-99158`, register a **Web app** and copy its Web App ID into `VITE_FIREBASE_APP_ID`. The existing Firebase API key, project ID, auth domain and Web OAuth client ID are prefilled as examples.
3. Add the deployed website hostname to Firebase Authentication → Settings → Authorized domains.
4. Run `npm install` and `npm run dev`.

## Media uploads

The client requests a short-lived upload signature from the Worker using the Firebase ID token, uploads directly to Cloudinary, then saves the post/story metadata through the authenticated Bbiso API. Files are not sent through the Worker.

## Deploy

Build with `npm run build`; output is `web/dist`. Cloudflare Pages must be connected to this repository with root directory `web`, build command `npm run build`, output directory `dist`, and the `VITE_*` variables above configured in the Pages project.

The frontend uses the existing Cloudflare Worker as its API. No MongoDB or Cloudinary secrets belong in browser variables.