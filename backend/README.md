# Bbiso Backend

The Render-hosted Express API is the application's only data backend. MongoDB Atlas stores profiles, posts, stories, likes, bookmarks, comments, follows, chats, messages and forum records. Firebase is used only for Google Authentication identity verification.

## Environment
- `MONGO_URI`: MongoDB Atlas connection string for database `bbiso`.
- `JWT_SECRET`: random secret of at least 32 characters for Bbiso API sessions.
- `FIREBASE_PROJECT_ID`: Firebase project ID used only to verify Google/Firebase ID tokens.
- `CORS_ORIGIN`: optional comma-separated allowed origins.
- `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET`: Cloudinary credentials. The API secret must remain in Render/Cloudflare secrets and never ship in the Android APK.

## Run
```bash
npm install
npm start
npm test
```

Health check: `GET /health`.

## Authentication
- `POST /api/auth/google`: verifies the Firebase ID token for the Google-signed-in user, creates/links the MongoDB user, and returns a Bbiso API JWT.
- All application data endpoints use the Bbiso API JWT.
- No Firestore, Firebase Storage, email/password authentication, or Firebase database is used by the app.

## MongoDB API
- Profiles: `GET /api/users/me`, `GET /api/users/:uid`, `PATCH /api/users/me`, `PATCH /api/users/me/handle`, `DELETE /api/users/me`.
- Discovery and social graph: `GET /api/users/search`, `GET /api/users/handle-availability`, `POST/DELETE /api/users/:uid/follow`, `GET /api/users/:uid/follow-status`, `GET /api/users/:uid/follow-counts`.
- Feed: `GET/POST /api/posts`, `POST/DELETE /api/posts/:id/like`, `POST/DELETE /api/posts/:id/bookmark`, `GET/POST /api/posts/:id/comments`.
- Stories: `GET/POST /api/stories`, `POST /api/stories/:id/views`. Stories expire after 24 hours.
- Chats: `GET/POST /api/chats`, `GET/POST /api/chats/:id/messages`.
- Forum: `GET/POST /api/forum`, `POST /api/forum/:id/replies`.

## Media pipeline
`POST /api/media/upload-signature` verifies the Firebase ID token (Google Auth identity only) and returns a UID-scoped Cloudinary upload ticket. Android uploads the media bytes directly to Cloudinary. The app then saves the media URL and metadata to MongoDB through Render. Cloudflare Worker provides the primary upload-signature endpoint; Render is the fallback. Supported purposes are `post`, `story`, and `avatar`.

The Cloudinary API secret must never be present in Android source, APK, or Git.
