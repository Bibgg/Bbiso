const express = require("express");
const mongoose = require("mongoose");
const jwt = require("jsonwebtoken");
const helmet = require("helmet");
const cors = require("cors");
const { randomBytes } = require("crypto");
const { z } = require("zod");
const { requireFirebaseAuth } = require("./backend-firebase-auth.cjs");
const { createUploadTicket } = require("./backend-cloudinary-upload.cjs");
const { createRealtimeSfuClient, validateSfuSessionDescription, validateSfuTrackList } = require("./realtime-sfu.cjs");

let runtimeEnv = { CORS_ORIGIN: "*" };
let mongoConnectPromise = null;
let fcmAccessTokenCache = null;
mongoose.connection.on("disconnected", () => {
  mongoConnectPromise = null;
});
async function ensureMongoConnection() {
  if (!runtimeEnv.MONGO_URI) throw new Error("MONGO_URI is not configured");
  if (mongoose.connection.readyState === 1) return;
  if (!mongoConnectPromise) {
    mongoConnectPromise = mongoose.connect(runtimeEnv.MONGO_URI, {
      serverSelectionTimeoutMS: 8000,
      maxPoolSize: 5,
      minPoolSize: 0,
      maxIdleTimeMS: 60000
    }).catch((error) => {
      mongoConnectPromise = null;
      throw error;
    });
  }
  await mongoConnectPromise;
  if (mongoose.connection.readyState !== 1) {
    mongoConnectPromise = null;
    throw new Error("MongoDB connection did not become ready");
  }
}
const app = express();
const firebaseAuth = (req, res, next) => requireFirebaseAuth(runtimeEnv.FIREBASE_PROJECT_ID)(req, res, next);
app.disable("x-powered-by");
// Cloudflare terminates TLS and forwards requests through the Worker HTTP bridge.
app.set("trust proxy", 1);
app.use(helmet());
app.use((req, res, next) => cors({ origin: runtimeEnv.CORS_ORIGIN ? runtimeEnv.CORS_ORIGIN.split(",") : true })(req, res, next));
app.use(express.json({ limit: "1mb" }));
app.use(async (_req, res, next) => {
  try {
    await ensureMongoConnection();
    return next();
  } catch (error) {
    console.error(JSON.stringify({
      event: "mongodb_connection_failed",
      name: error?.name || "Error",
      code: error?.code || null,
      codeName: error?.codeName || null,
      message: error?.message || "connection failed"
    }));
    return res.status(503).json({ error: "Database temporarily unavailable" });
  }
});

function cloudflareRateLimit(bindingName, getKey, message) {
  return async (req, res, next) => {
    const limiter = runtimeEnv[bindingName];
    if (!limiter) return res.status(503).json({ error: "Rate limiting is temporarily unavailable" });
    try {
      const key = String(getKey(req) || "unknown").slice(0, 256);
      const result = await limiter.limit({ key });
      if (!result.success) return res.status(429).json({ error: message });
      return next();
    } catch (error) {
      console.error("Cloudflare rate limiter unavailable:", error?.message || "unknown error");
      return res.status(503).json({ error: "Rate limiting is temporarily unavailable" });
    }
  };
}

app.use("/api/auth", cloudflareRateLimit(
  "AUTH_LIMITER",
  req => req.headers["cf-connecting-ip"] || req.ip,
  "Too many authentication attempts. Please try again later."
));

const userSchema = new mongoose.Schema({
  name: { type: String, required: true, trim: true, maxlength: 60 },
  email: { type: String, required: true, unique: true, lowercase: true, trim: true },
  firebaseUid: { type: String, unique: true, sparse: true, index: true },
  handle: { type: String, required: true, unique: true, lowercase: true, trim: true },
  avatarUrl: { type: String, default: "" },
  bio: { type: String, default: "", maxlength: 500 },
  dob: { type: String, default: "", maxlength: 32 },
  phoneNumber: { type: String, default: "", maxlength: 32 },
  privateAccount: { type: Boolean, default: false },
  fcmTokens: [{ token: { type: String, required: true }, platform: { type: String, default: "android" }, updatedAt: { type: Date, default: Date.now } }],
  createdAt: { type: Date, default: Date.now },
  updatedAt: { type: Date, default: Date.now }
});
const User = mongoose.model("User", userSchema);

const replySchema = new mongoose.Schema({
  authorId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true },
  authorName: { type: String, required: true },
  body: { type: String, required: true, maxlength: 5000 },
  createdAt: { type: Date, default: Date.now }
}, { _id: true });
const forumSchema = new mongoose.Schema({
  authorId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true, index: true },
  authorName: { type: String, required: true },
  community: { type: String, required: true, enum: ["Technology","Education","Entertainment","General"] },
  title: { type: String, required: true, trim: true, maxlength: 180 },
  body: { type: String, required: true, trim: true, maxlength: 10000 },
  tags: [{ type: String, trim: true, maxlength: 30 }],
  replies: [replySchema],
  createdAt: { type: Date, default: Date.now, index: true }
});
const ForumPost = mongoose.model("ForumPost", forumSchema);

const mediaPostSchema = new mongoose.Schema({
  authorId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true, index: true },
  kind: { type: String, enum: ["tube","snap"], required: true },
  caption: { type: String, maxlength: 2000, default: "" },
  mediaUrl: { type: String, required: true },
  mimeType: { type: String, default: "" },
  createdAt: { type: Date, default: Date.now, index: true }
});
const MediaPost = mongoose.model("MediaPost", mediaPostSchema);
const postSchema = new mongoose.Schema({
  authorId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true, index: true },
  authorUid: { type: String, required: true, index: true },
  authorName: { type: String, required: true, maxlength: 60 },
  authorHandle: { type: String, required: true, maxlength: 32 },
  authorAvatarUrl: { type: String, default: "" },
  mediaUrl: { type: String, default: "" },
  mediaType: { type: String, enum: ["video","photo","none"], default: "none" },
  thumbnailUrl: { type: String, default: "" },
  cloudinaryPublicId: { type: String, default: "" },
  mediaBytes: { type: Number, default: 0, min: 0 },
  durationSeconds: { type: Number, default: null, min: 0 },
  tags: [{ type: String, maxlength: 30 }],
  caption: { type: String, default: "", maxlength: 2000 },
  title: { type: String, default: "", maxlength: 180 },
  format: { type: String, enum: ["TUBE","SNAP","CHATTER","FORUM"], default: "SNAP", index: true },
  likesCount: { type: Number, default: 0, min: 0 },
  commentsCount: { type: Number, default: 0, min: 0 },
  sharesCount: { type: Number, default: 0, min: 0 },
  viewsCount: { type: Number, default: 0, min: 0 },
  createdAt: { type: Date, default: Date.now, index: true }
});
const Post = mongoose.model("Post", postSchema);

const storySchema = new mongoose.Schema({
  authorId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true, index: true },
  authorUid: { type: String, required: true, index: true },
  authorName: { type: String, required: true, maxlength: 60 },
  authorHandle: { type: String, required: true, maxlength: 32 },
  authorAvatarUrl: { type: String, default: "" },
  mediaUrl: { type: String, required: true },
  mediaType: { type: String, enum: ["video","photo"], required: true },
  thumbnailUrl: { type: String, default: "" },
  cloudinaryPublicId: { type: String, default: "" },
  caption: { type: String, default: "", maxlength: 500 },
  durationSeconds: { type: Number, default: null, min: 0 },
  createdAt: { type: Date, default: Date.now, index: true },
  expiresAt: { type: Date, required: true, index: true }
});
const Story = mongoose.model("Story", storySchema);
const followSchema = new mongoose.Schema({
  followerId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true },
  followingId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true },
  createdAt: { type: Date, default: Date.now }
});
followSchema.index({ followerId: 1, followingId: 1 }, { unique: true });
const Follow = mongoose.model("Follow", followSchema);

const interactionSchema = new mongoose.Schema({
  userId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true },
  postId: { type: mongoose.Schema.Types.ObjectId, ref: "Post", required: true },
  createdAt: { type: Date, default: Date.now }
});
interactionSchema.index({ userId: 1, postId: 1 }, { unique: true });
const Like = mongoose.model("Like", interactionSchema);
const Bookmark = mongoose.model("Bookmark", interactionSchema);

const commentSchema = new mongoose.Schema({
  postId: { type: mongoose.Schema.Types.ObjectId, ref: "Post", required: true, index: true },
  authorId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true },
  authorUid: { type: String, required: true },
  authorName: { type: String, required: true },
  authorHandle: { type: String, required: true },
  authorAvatarUrl: { type: String, default: "" },
  parentId: { type: mongoose.Schema.Types.ObjectId, default: null },
  body: { type: String, required: true, maxlength: 3000 },
  createdAt: { type: Date, default: Date.now, index: true }
});
const Comment = mongoose.model("Comment", commentSchema);

const storyViewSchema = new mongoose.Schema({
  storyId: { type: mongoose.Schema.Types.ObjectId, ref: "Story", required: true },
  userId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true },
  createdAt: { type: Date, default: Date.now }
});
storyViewSchema.index({ storyId: 1, userId: 1 }, { unique: true });
const StoryView = mongoose.model("StoryView", storyViewSchema);

const postViewSchema = new mongoose.Schema({
  postId: { type: mongoose.Schema.Types.ObjectId, ref: "Post", required: true },
  userId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true },
  createdAt: { type: Date, default: Date.now }
});
postViewSchema.index({ postId: 1, userId: 1 }, { unique: true });
const PostView = mongoose.model("PostView", postViewSchema);

const profileViewSchema = new mongoose.Schema({
  profileId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true },
  viewerId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true },
  createdAt: { type: Date, default: Date.now }
});
profileViewSchema.index({ profileId: 1, viewerId: 1 }, { unique: true });
const ProfileView = mongoose.model("ProfileView", profileViewSchema);

const chatSchema = new mongoose.Schema({
  participants: [{ type: mongoose.Schema.Types.ObjectId, ref: "User", required: true }],
  participantUids: [{ type: String, required: true }],
  chatType: { type: String, enum: ["direct", "group"], default: "direct", index: true },
  groupName: { type: String, default: "", trim: true, maxlength: 60 },
  groupVisibility: { type: String, enum: ["public", "private"], default: "private" },
  createdBy: { type: mongoose.Schema.Types.ObjectId, ref: "User", default: null },
  inviteCode: { type: String, default: "", index: true, sparse: true },
  lastMessage: { type: String, default: "" },
  updatedAt: { type: Date, default: Date.now, index: true }
});
const Chat = mongoose.model("Chat", chatSchema);
const callParticipantSchema = new mongoose.Schema({
  userId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true },
  name: { type: String, default: "", maxlength: 60 },
  avatarUrl: { type: String, default: "", maxlength: 2048 },
  sessionId: { type: String, default: "", maxlength: 128 },
  publishedTracks: [{ trackName: { type: String, enum: ["audio", "camera"] }, mid: { type: String, maxlength: 8 } }],
  joinedAt: { type: Date, default: Date.now },
  leftAt: { type: Date, default: null }
}, { _id: false });
const callRoomStateSchema = new mongoose.Schema({
  chatId: { type: mongoose.Schema.Types.ObjectId, ref: "Chat", required: true, index: true },
  roomId: { type: String, required: true, maxlength: 80 },
  kind: { type: String, enum: ["voice", "video", "group"], required: true },
  status: { type: String, enum: ["active", "ended"], default: "active", index: true },
  hostId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true },
  participants: [callParticipantSchema],
  createdAt: { type: Date, default: Date.now },
  updatedAt: { type: Date, default: Date.now },
  endedAt: { type: Date, default: null }
});
callRoomStateSchema.index({ chatId: 1, status: 1 });
const CallRoomState = mongoose.models.CallRoomState || mongoose.model("CallRoomState", callRoomStateSchema);

const messageSchema = new mongoose.Schema({
  chatId: { type: mongoose.Schema.Types.ObjectId, ref: "Chat", required: true, index: true },
  senderId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true },
  senderUid: { type: String, required: true },
  text: { type: String, default: "", maxlength: 5000 },
  mediaUrl: { type: String, default: "", maxlength: 2048 },
  createdAt: { type: Date, default: Date.now, index: true }
});
const Message = mongoose.model("Message", messageSchema);
const notificationSchema = new mongoose.Schema({
  recipientId: { type: mongoose.Schema.Types.ObjectId, ref: "User", required: true, index: true },
  actorId: { type: mongoose.Schema.Types.ObjectId, ref: "User", default: null },
  actorName: { type: String, default: "", maxlength: 60 },
  actorAvatarUrl: { type: String, default: "", maxlength: 2048 },
  type: { type: String, enum: ["follow", "like", "comment", "message", "forum_reply"], required: true },
  text: { type: String, required: true, maxlength: 240 },
  entityId: { type: String, default: "", maxlength: 128 },
  readAt: { type: Date, default: null },
  createdAt: { type: Date, default: Date.now, index: true }
});
notificationSchema.index({ recipientId: 1, createdAt: -1 });
const Notification = mongoose.model("Notification", notificationSchema);

async function createNotification({ recipientId, actor, type, text, entityId = "" }) {
  if (!recipientId || (actor && String(recipientId) === String(actor._id))) return;
  await Notification.create({
    recipientId, actorId: actor?._id || null, actorName: actor?.name || "",
    actorAvatarUrl: actor?.avatarUrl || "", type, text, entityId
  });
}


async function findUserByUid(uid) {
  if (!uid) return null;
  return User.findOne({ $or: [{ firebaseUid: uid }, ...(mongoose.isValidObjectId(uid) ? [{ _id: uid }] : [])] });
}



function signToken(user) {
  return jwt.sign({ sub: user._id.toString(), email: user.email }, runtimeEnv.JWT_SECRET, { expiresIn: "7d", issuer: "bbiso-api", audience: "bbiso-android" });
}
async function requireAuth(req, res, next) {
  try {
    const header = req.headers.authorization || "";
    const token = header.startsWith("Bearer ") ? header.slice(7) : "";
    if (!token) return res.status(401).json({ error: "Authentication required" });
    const payload = jwt.verify(token, runtimeEnv.JWT_SECRET, { issuer: "bbiso-api", audience: "bbiso-android" });
    const user = await User.findById(payload.sub);
    if (!user) return res.status(401).json({ error: "Account not found" });
    req.user = user;
    next();
  } catch { return res.status(401).json({ error: "Invalid or expired token" }); }
}
app.get("/health", (_req, res) => res.json({ ok: true, service: "bbiso-api", database: mongoose.connection.readyState === 1 ? "connected" : "disconnected" }));

// Google-only login bridge: Firebase proves the Google identity; this API issues
// the Bbiso JWT used for MongoDB-backed application endpoints.
app.post("/api/auth/google", firebaseAuth, async (req, res, next) => {
  try {
    const { uid, email, name, picture, emailVerified } = req.firebaseUser;
    if (!email || !emailVerified) {
      return res.status(403).json({ error: "A verified Google email is required" });
    }

    let user = await User.findOne({ $or: [{ firebaseUid: uid }, { email: email.toLowerCase() }] });
    if (user) {
      // Link a previously-created account only when the verified Firebase token
      // presents the same email address.
      user.firebaseUid = uid;
      if (!user.name && name) user.name = name.slice(0, 60);
      if (!user.avatarUrl && picture) user.avatarUrl = picture;
      user.updatedAt = new Date();
      await user.save();
    } else {
      const displayName = String(name || email.split("@")[0] || "Bbiso User").trim().slice(0, 60) || "Bbiso User";
      const base = displayName.toLowerCase().replace(/[^a-z0-9]/g, "").slice(0, 18) || "member";
      let handle = base;
      let suffix = 1;
      while (await User.exists({ handle })) handle = base + (++suffix);
      user = await User.create({
        firebaseUid: uid,
        name: displayName,
        email: email.toLowerCase(),
        handle,
        avatarUrl: typeof picture === "string" && picture.startsWith("https://") ? picture : ""
      });
    }

    return res.json({
      token: signToken(user),
      user: { id: user.id, uid, name: user.name, email: user.email, handle: user.handle, avatarUrl: user.avatarUrl, bio: user.bio, dob: user.dob, phoneNumber: user.phoneNumber, privateAccount: user.privateAccount }
    });
  } catch (e) { next(e); }
});


async function getFirebaseMessagingAccessToken() {
  if (!runtimeEnv.FIREBASE_SERVICE_ACCOUNT_JSON) return null;
  if (fcmAccessTokenCache && fcmAccessTokenCache.expiresAt > Date.now() + 60_000) return fcmAccessTokenCache.token;
  const account = JSON.parse(runtimeEnv.FIREBASE_SERVICE_ACCOUNT_JSON);
  if (!account.client_email || !account.private_key || !account.project_id) throw new Error("Firebase service account JSON is incomplete");
  if (runtimeEnv.FIREBASE_PROJECT_ID && account.project_id !== runtimeEnv.FIREBASE_PROJECT_ID) throw new Error("Firebase service account belongs to a different Firebase project");
  const now = Math.floor(Date.now() / 1000);
  const encode = value => Buffer.from(value).toString("base64url");
  const unsigned = encode(JSON.stringify({ alg: "RS256", typ: "JWT" })) + "." + encode({
    iss: account.client_email, scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token", iat: now, exp: now + 3600
  } instanceof Object ? JSON.stringify({
    iss: account.client_email, scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token", iat: now, exp: now + 3600
  }) : "");
  const pem = account.private_key.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const key = await globalThis.crypto.subtle.importKey("pkcs8", Uint8Array.from(Buffer.from(pem, "base64")), { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const signature = await globalThis.crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned));
  const response = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST", headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: unsigned + "." + Buffer.from(signature).toString("base64url") })
  });
  const payload = await response.json();
  if (!response.ok || !payload.access_token) throw new Error("Firebase OAuth token request failed: " + (payload.error_description || payload.error || response.status));
  fcmAccessTokenCache = { token: payload.access_token, expiresAt: Date.now() + Number(payload.expires_in || 3600) * 1000 };
  return fcmAccessTokenCache.token;
}

async function sendFirebaseIncomingCall(token, data) {
  const accessToken = await getFirebaseMessagingAccessToken();
  if (!accessToken) return false;
  const account = JSON.parse(runtimeEnv.FIREBASE_SERVICE_ACCOUNT_JSON);
  const response = await fetch("https://fcm.googleapis.com/v1/projects/" + encodeURIComponent(account.project_id) + "/messages:send", {
    method: "POST", headers: { authorization: "Bearer " + accessToken, "content-type": "application/json" },
    body: JSON.stringify({ message: { token, data: Object.fromEntries(Object.entries(data).map(([key, value]) => [key, String(value ?? "")])), android: { priority: "HIGH", ttl: "60s" } } })
  });
  if (response.status === 404 || response.status === 400) return false;
  if (!response.ok) throw new Error("Firebase Cloud Messaging send failed: " + response.status + " " + (await response.text()).slice(0, 300));
  return true;
}

app.post("/api/devices/fcm-token", requireAuth, async (req, res, next) => {
  try {
    const parsed = z.object({ token: z.string().trim().min(20).max(4096), platform: z.enum(["android"]).default("android") }).strict().safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "A valid FCM token is required" });
    await User.updateOne({ _id: req.user._id }, { $pull: { fcmTokens: { token: parsed.data.token } } });
    await User.updateOne({ _id: req.user._id }, { $push: { fcmTokens: { $each: [{ token: parsed.data.token, platform: parsed.data.platform, updatedAt: new Date() }], $slice: -5 } } });
    return res.json({ registered: true });
  } catch (error) { return next(error); }
});

app.post("/api/calls/notify", requireAuth, async (req, res, next) => {
  try {
    const parsed = z.object({ chatId: z.string().regex(/^[a-f0-9]{24}$/i), kind: z.enum(["voice", "video", "group"]), callerName: z.string().max(60).optional().default("") }).strict().safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "A valid chat and call type are required" });
    const chat = await Chat.findOne({ _id: parsed.data.chatId, participants: req.user._id }).select("participants").lean();
    if (!chat) return res.status(404).json({ error: "Chat not found or you are not a participant" });
    const recipients = (chat.participants || []).filter(id => String(id) !== String(req.user._id));
    const users = await User.find({ _id: { $in: recipients } }).select("name fcmTokens").lean();
    let sent = 0;
    for (const user of users) for (const device of user.fcmTokens || []) {
      try {
        if (await sendFirebaseIncomingCall(device.token, { type: "incoming_call", chatId: String(chat._id), kind: parsed.data.kind, callerName: req.user.name || parsed.data.callerName || "Bbiso user", callerAvatarUrl: req.user.avatarUrl || "" })) sent++;
      } catch (error) { console.error("Incoming-call push delivery failed:", error.message); }
    }
    return res.json({ sent, configured: Boolean(runtimeEnv.FIREBASE_SERVICE_ACCOUNT_JSON) });
  } catch (error) { return next(error); }
});

// Short-lived call token bound to a real MongoDB chat and its actual participants.
app.post("/api/calls/token", requireAuth, async (req, res, next) => {
  try {
    const schema = z.object({
      chatId: z.string().regex(/^[a-f0-9]{24}$/i),
      kind: z.enum(["voice", "video", "group"]).default("voice")
    }).strict();
    const parsed = schema.safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "A valid chatId and call kind are required" });

    const chat = await Chat.findOne({
      _id: parsed.data.chatId,
      participants: req.user._id
    }).select("_id participants").lean();
    if (!chat) return res.status(404).json({ error: "Chat not found or you are not a participant" });

    const participantIds = (chat.participants || []).map(id => String(id));
    const userId = String(req.user._id);
    if (!participantIds.includes(userId) || participantIds.length < 2) {
      return res.status(403).json({ error: "This chat is not eligible for calling" });
    }

    const chatId = String(chat._id).toLowerCase();
    const roomId = createCallRoomId(chatId);
    const token = jwt.sign({
      sub: userId,
      scope: "call:signal",
      roomId,
      chatId,
      participantIds,
      kind: parsed.data.kind
    }, runtimeEnv.JWT_SECRET, {
      expiresIn: "10m",
      issuer: "bbiso-api",
      audience: "bbiso-call"
    });
    return res.json({
      token,
      userId,
      roomId,
      chatId,
      participantIds,
      kind: parsed.data.kind,
      expiresInSeconds: 600
    });
  } catch (error) {
    return next(error);
  }
});


function getRealtimeSfuClient() {
  return createRealtimeSfuClient({
    appId: runtimeEnv.REALTIME_SFU_APP_ID,
    bearerToken: runtimeEnv.REALTIME_SFU_BEARER_TOKEN
  });
}
function activeCallParticipant(room, userId) {
  return room?.participants?.find(item => String(item.userId) === String(userId) && !item.leftAt) || null;
}
function publicCallParticipants(room) {
  return (room?.participants || []).filter(item => !item.leftAt).map(item => ({
    userId: String(item.userId),
    name: item.name || "Bbiso member",
    avatarUrl: item.avatarUrl || "",
    sessionId: item.sessionId || "",
    isHost: String(item.userId) === String(room.hostId),
    publishedTracks: (item.publishedTracks || []).map(track => ({
      trackName: track.trackName,
      mid: track.mid
    }))
  }));
}

// A call session is created only after checking the authenticated member against
// the persisted chat. The SFU App Secret never leaves this Worker.
app.post("/api/calls/sfu/session", requireAuth, async (req, res, next) => {
  try {
    const parsed = z.object({
      chatId: z.string().regex(/^[a-f0-9]{24}$/i),
      kind: z.enum(["voice", "video", "group"]).default("group")
    }).strict().safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "A valid chatId and call kind are required" });
    if (!runtimeEnv.REALTIME_SFU_APP_ID || !runtimeEnv.REALTIME_SFU_BEARER_TOKEN) {
      return res.status(503).json({ error: "Group calling media service is not configured" });
    }
    const chat = await Chat.findOne({ _id: parsed.data.chatId, participants: req.user._id })
      .select("_id participants chatType groupName").lean();
    if (!chat) return res.status(404).json({ error: "Chat not found or you are not a participant" });
    if ((chat.participants || []).length < 2 || (chat.participants || []).length > 8) {
      return res.status(409).json({ error: "This chat must have between 2 and 8 members to call" });
    }

    let room = await CallRoomState.findOne({ chatId: chat._id, status: "active" });
    if (!room) {
      room = await CallRoomState.create({
        chatId: chat._id,
        roomId: createCallRoomId(String(chat._id)),
        kind: parsed.data.kind,
        hostId: req.user._id,
        participants: []
      });
    }
    const sfu = getRealtimeSfuClient();
    const created = await sfu("POST", "/sessions/new");
    const sessionId = String(created.sessionId || "");
    if (!/^[A-Za-z0-9_-]{8,128}$/.test(sessionId)) {
      return res.status(502).json({ error: "Media service returned an invalid session" });
    }

    const existingIndex = room.participants.findIndex(item => String(item.userId) === String(req.user._id));
    const participant = {
      userId: req.user._id,
      name: req.user.name || "",
      avatarUrl: req.user.avatarUrl || "",
      sessionId,
      publishedTracks: [],
      joinedAt: new Date(),
      leftAt: null
    };
    if (existingIndex >= 0) room.participants[existingIndex] = participant;
    else room.participants.push(participant);
    room.kind = parsed.data.kind;
    room.updatedAt = new Date();
    await room.save();

    return res.status(201).json({
      roomId: room.roomId,
      chatId: String(room.chatId),
      sessionId,
      userId: String(req.user._id),
      hostId: String(room.hostId),
      kind: room.kind,
      participants: publicCallParticipants(room),
      iceServers: [{ urls: "stun:stun.cloudflare.com:3478" }]
    });
  } catch (error) { return next(error); }
});

app.get("/api/calls/sfu/participants", requireAuth, async (req, res, next) => {
  try {
    const chatId = String(req.query.chatId || "");
    if (!/^[a-f0-9]{24}$/i.test(chatId)) return res.status(400).json({ error: "A valid chatId is required" });
    const chat = await Chat.findOne({ _id: chatId, participants: req.user._id }).select("_id").lean();
    if (!chat) return res.status(404).json({ error: "Chat not found or you are not a participant" });
    const room = await CallRoomState.findOne({ chatId: chat._id, status: "active" }).lean();
    if (!room) return res.status(404).json({ error: "There is no active call in this chat" });
    return res.json({
      roomId: room.roomId,
      kind: room.kind,
      hostId: String(room.hostId),
      participants: publicCallParticipants(room)
    });
  } catch (error) { return next(error); }
});

app.post("/api/calls/sfu/publish", requireAuth, async (req, res, next) => {
  try {
    const parsed = z.object({
      chatId: z.string().regex(/^[a-f0-9]{24}$/i),
      sessionId: z.string().regex(/^[A-Za-z0-9_-]{8,128}$/),
      sessionDescription: z.any(),
      tracks: z.array(z.object({
        location: z.literal("local"),
        mid: z.string().min(1).max(8),
        trackName: z.enum(["audio", "camera"])
      }).strict()).min(1).max(2)
    }).strict().safeParse(req.body || {});
    if (!parsed.success || !validateSfuSessionDescription(parsed.data?.sessionDescription, "offer") ||
        !validateSfuTrackList(parsed.data?.tracks, "local")) {
      return res.status(400).json({ error: "A valid SDP offer and audio/camera track list are required" });
    }
    const room = await CallRoomState.findOne({ chatId: parsed.data.chatId, status: "active" });
    const participant = activeCallParticipant(room, req.user._id);
    if (!participant || participant.sessionId !== parsed.data.sessionId) {
      return res.status(403).json({ error: "This SFU session does not belong to an active room participant" });
    }
    const result = await getRealtimeSfuClient()("POST",
      "/sessions/" + encodeURIComponent(parsed.data.sessionId) + "/tracks/new",
      { sessionDescription: parsed.data.sessionDescription, tracks: parsed.data.tracks });
    const trackResults = Array.isArray(result.tracks) ? result.tracks : [];
    const successfulTrackNames = new Set(trackResults
      .filter(track => !track.errorCode && !track.errorDescription)
      .map(track => String(track.trackName || ""))
      .filter(Boolean));
    const acceptedTracks = parsed.data.tracks.filter(track => successfulTrackNames.has(track.trackName));
    if (!acceptedTracks.length) return res.status(502).json({ error: "Cloudflare could not publish any requested media tracks", tracks: trackResults });
    participant.publishedTracks = acceptedTracks.map(track => ({ trackName: track.trackName, mid: track.mid }));
    room.updatedAt = new Date();
    await room.save();
    return res.json({
      sessionDescription: result.sessionDescription || null,
      tracks: trackResults,
      partial: acceptedTracks.length < parsed.data.tracks.length,
      requiresImmediateRenegotiation: Boolean(result.requiresImmediateRenegotiation)
    });
  } catch (error) { return next(error); }
});

app.post("/api/calls/sfu/subscribe", requireAuth, async (req, res, next) => {
  try {
    const parsed = z.object({
      chatId: z.string().regex(/^[a-f0-9]{24}$/i),
      sessionId: z.string().regex(/^[A-Za-z0-9_-]{8,128}$/),
      publications: z.array(z.object({
        sessionId: z.string().regex(/^[A-Za-z0-9_-]{8,128}$/),
        trackName: z.enum(["audio", "camera"])
      }).strict()).min(1).max(14)
    }).strict().safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "A valid session and publication list are required" });
    const room = await CallRoomState.findOne({ chatId: parsed.data.chatId, status: "active" });
    const subscriber = activeCallParticipant(room, req.user._id);
    if (!subscriber || subscriber.sessionId !== parsed.data.sessionId) {
      return res.status(403).json({ error: "This SFU session does not belong to an active room participant" });
    }
    const allowed = new Set((room.participants || [])
      .filter(item => !item.leftAt && String(item.userId) !== String(req.user._id))
      .flatMap(item => (item.publishedTracks || []).map(track => item.sessionId + ":" + track.trackName)));
    const tracks = parsed.data.publications.map(item => ({
      location: "remote",
      sessionId: item.sessionId,
      trackName: item.trackName
    }));
    if (tracks.some(track => !allowed.has(track.sessionId + ":" + track.trackName))) {
      return res.status(403).json({ error: "One or more requested publications are not available in this call" });
    }
    const result = await getRealtimeSfuClient()("POST",
      "/sessions/" + encodeURIComponent(parsed.data.sessionId) + "/tracks/new",
      { tracks });
    return res.json({
      sessionDescription: result.sessionDescription || null,
      tracks: result.tracks || [],
      requiresImmediateRenegotiation: Boolean(result.requiresImmediateRenegotiation)
    });
  } catch (error) { return next(error); }
});

app.put("/api/calls/sfu/renegotiate", requireAuth, async (req, res, next) => {
  try {
    const parsed = z.object({
      chatId: z.string().regex(/^[a-f0-9]{24}$/i),
      sessionId: z.string().regex(/^[A-Za-z0-9_-]{8,128}$/),
      sessionDescription: z.any()
    }).strict().safeParse(req.body || {});
    if (!parsed.success || !validateSfuSessionDescription(parsed.data?.sessionDescription, "answer")) {
      return res.status(400).json({ error: "A valid SDP answer is required" });
    }
    const room = await CallRoomState.findOne({ chatId: parsed.data.chatId, status: "active" });
    const participant = activeCallParticipant(room, req.user._id);
    if (!participant || participant.sessionId !== parsed.data.sessionId) {
      return res.status(403).json({ error: "This SFU session does not belong to an active room participant" });
    }
    const result = await getRealtimeSfuClient()("PUT",
      "/sessions/" + encodeURIComponent(parsed.data.sessionId) + "/renegotiate",
      { sessionDescription: parsed.data.sessionDescription });
    return res.json({ accepted: true, ...result });
  } catch (error) { return next(error); }
});

app.post("/api/calls/sfu/leave", requireAuth, async (req, res, next) => {
  try {
    const parsed = z.object({ chatId: z.string().regex(/^[a-f0-9]{24}$/i) }).strict().safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "A valid chatId is required" });
    const room = await CallRoomState.findOne({ chatId: parsed.data.chatId, status: "active" });
    const participant = activeCallParticipant(room, req.user._id);
    if (!participant) return res.status(404).json({ error: "You are not in an active call" });
    participant.leftAt = new Date();
    if (String(room.hostId) === String(req.user._id)) {
      const nextHost = room.participants.find(item => !item.leftAt && String(item.userId) !== String(req.user._id));
      if (nextHost) room.hostId = nextHost.userId;
    }
    if (!room.participants.some(item => !item.leftAt)) {
      room.status = "ended";
      room.endedAt = new Date();
    }
    room.updatedAt = new Date();
    await room.save();
    return res.json({ left: true, participants: publicCallParticipants(room) });
  } catch (error) { return next(error); }
});

app.post("/api/calls/sfu/end", requireAuth, async (req, res, next) => {
  try {
    const parsed = z.object({ chatId: z.string().regex(/^[a-f0-9]{24}$/i) }).strict().safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "A valid chatId is required" });
    const room = await CallRoomState.findOne({ chatId: parsed.data.chatId, status: "active" });
    if (!room) return res.status(404).json({ error: "There is no active call in this chat" });
    if (String(room.hostId) !== String(req.user._id)) return res.status(403).json({ error: "Only the call host can end the call for everyone" });
    room.status = "ended";
    room.endedAt = new Date();
    room.updatedAt = new Date();
    room.participants.forEach(item => { if (!item.leftAt) item.leftAt = new Date(); });
    await room.save();
    return res.json({ ended: true });
  } catch (error) { return next(error); }
});

app.get("/api/users/handle-availability", requireAuth, async (req, res, next) => {
  try {
    const handle = String(req.query.handle || "").trim().toLowerCase().replace(/^@/, "");
    if (!/^[a-z0-9_]{3,24}$/.test(handle)) return res.status(400).json({ available: false, error: "Username must be 3-24 letters, numbers or underscores" });
    const owner = await User.findOne({ handle }).select("_id");
    return res.json({ handle, available: !owner || owner.id === req.user.id });
  } catch (e) { next(e); }
});
app.get("/api/users/search", requireAuth, async (req, res, next) => {
  try {
    const q = String(req.query.q || "").trim().toLowerCase().replace(/^@/, "").replace(/[^a-z0-9_]/g, "").slice(0, 24);
    if (q.length < 1) return res.json({ items: [] });
    const limit = Math.max(1, Math.min(30, Number(req.query.limit) || 20));
    const handleFilter = req.query.exact === "true" ? { handle: q } : { handle: new RegExp("^" + q) };
    const users = await User.find(handleFilter)
      .select("name email handle avatarUrl bio privateAccount firebaseUid").limit(limit).lean();
    return res.json({ items: users.filter(u => String(u._id) !== String(req.user._id)).map(u => ({ id: u._id.toString(), uid: u.firebaseUid || u._id.toString(), name: u.name, email: u.email, username: u.handle, avatarUrl: u.avatarUrl, bio: u.bio, privateAccount: u.privateAccount })) });
  } catch (e) { next(e); }
});
app.get("/api/users/me", requireAuth, (req, res) => res.json({ user: {
  id: req.user.id, uid: req.user.firebaseUid || "", name: req.user.name, email: req.user.email,
  handle: req.user.handle, avatarUrl: req.user.avatarUrl, bio: req.user.bio, dob: req.user.dob,
  phoneNumber: req.user.phoneNumber, privateAccount: req.user.privateAccount
} }));
app.patch("/api/users/me", requireAuth, async (req, res, next) => {
  try {
    const schema = z.object({
      name: z.string().trim().min(2).max(60).optional(),
      bio: z.string().trim().max(500).optional(),
      avatarUrl: z.string().url().max(2048).refine(v => v.startsWith("https://")).or(z.literal("")).optional(),
      dob: z.string().max(32).optional(),
      phoneNumber: z.string().max(32).optional(),
      privateAccount: z.boolean().optional(),
      handle: z.string().trim().regex(/^[a-z0-9_]{3,24}$/).optional()
    }).strict();
    const parsed = schema.safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "Invalid profile update" });
    if (parsed.data.handle) {
      const taken = await User.findOne({ handle: parsed.data.handle, _id: { $ne: req.user._id } }).select("_id");
      if (taken) return res.status(409).json({ error: "Username is already taken" });
    }
    Object.assign(req.user, parsed.data, { updatedAt: new Date() });
    await req.user.save();
    return res.json({ user: {
      id: req.user.id, uid: req.user.firebaseUid || "", name: req.user.name, email: req.user.email,
      handle: req.user.handle, avatarUrl: req.user.avatarUrl, bio: req.user.bio, dob: req.user.dob,
      phoneNumber: req.user.phoneNumber, privateAccount: req.user.privateAccount
    } });
  } catch (e) { next(e); }
});


async function publicProfile(user) {
  if (!user) return null;
  const profileViewsCount = await ProfileView.countDocuments({ profileId: user._id });
  return { id: user._id.toString(), uid: user.firebaseUid || user._id.toString(), name: user.name, email: user.email, username: user.handle, handle: user.handle, avatarUrl: user.avatarUrl, bio: user.bio, dob: user.dob, phoneNumber: user.phoneNumber, privateAccount: user.privateAccount, profileViewsCount };
}
app.get("/api/users/:uid", requireAuth, async (req, res, next) => {
  try {
    const user = await findUserByUid(req.params.uid);
    if (!user) return res.status(404).json({ error: "User not found" });
    return res.json({ user: await publicProfile(user) });
  } catch (e) { next(e); }
});
app.patch("/api/users/me/handle", requireAuth, async (req, res, next) => {
  try {
    const handle = String(req.body.handle || "").trim().toLowerCase().replace(/^@/, "");
    if (!/^[a-z0-9_]{3,24}$/.test(handle)) return res.status(400).json({ error: "Username must be 3-24 letters, numbers or underscores" });
    const exists = await User.findOne({ handle, _id: { $ne: req.user._id } }).select("_id");
    if (exists) return res.status(409).json({ error: "Username is already taken" });
    req.user.handle = handle;
    req.user.updatedAt = new Date();
    await req.user.save();
    return res.json({ handle });
  } catch (e) { next(e); }
});
app.get("/api/users/:uid/follow-counts", requireAuth, async (req, res, next) => {
  try {
    const target = await findUserByUid(req.params.uid);
    if (!target) return res.status(404).json({ error: "User not found" });
    const [followers, following] = await Promise.all([
      Follow.countDocuments({ followingId: target._id }),
      Follow.countDocuments({ followerId: target._id })
    ]);
    return res.json({ followers, following });
  } catch (e) { next(e); }
});
async function sendFollowList(req, res, next, relation) {
  try {
    const target = await findUserByUid(req.params.uid);
    if (!target) return res.status(404).json({ error: "User not found" });
    const limit = Math.max(1, Math.min(100, Number(req.query.limit) || 50));
    const query = relation === "followers"
      ? { followingId: target._id }
      : { followerId: target._id };
    const records = await Follow.find(query)
      .sort({ createdAt: -1 })
      .limit(limit)
      .populate(relation === "followers" ? "followerId" : "followingId", "name handle avatarUrl bio privateAccount firebaseUid")
      .lean();
    const people = records.map(record => relation === "followers" ? record.followerId : record.followingId).filter(Boolean);
    const followed = people.length
      ? await Follow.find({ followerId: req.user._id, followingId: { $in: people.map(person => person._id) } }).select("followingId").lean()
      : [];
    const followedIds = new Set(followed.map(item => item.followingId.toString()));
    return res.json({ items: people.map(person => ({
      uid: person.firebaseUid || person._id.toString(),
      name: person.name,
      username: person.handle,
      avatarUrl: person.avatarUrl || "",
      bio: person.bio || "",
      privateAccount: Boolean(person.privateAccount),
      isFollowing: followedIds.has(person._id.toString())
    })) });
  } catch (e) { next(e); }
}
app.get("/api/users/:uid/followers", requireAuth, (req, res, next) => sendFollowList(req, res, next, "followers"));
app.get("/api/users/:uid/following", requireAuth, (req, res, next) => sendFollowList(req, res, next, "following"));
app.post("/api/users/:uid/views", requireAuth, async (req, res, next) => {
  try {
    const target = await findUserByUid(req.params.uid);
    if (!target) return res.status(404).json({ error: "User not found" });
    if (target.id !== req.user.id) {
      await ProfileView.updateOne(
        { profileId: target._id, viewerId: req.user._id },
        { $setOnInsert: { profileId: target._id, viewerId: req.user._id } },
        { upsert: true }
      );
    }
    const profileViewsCount = await ProfileView.countDocuments({ profileId: target._id });
    return res.json({ profileViewsCount });
  } catch (e) { next(e); }
});
app.get("/api/users/:uid/follow-status", requireAuth, async (req, res, next) => {
  try {
    const target = await findUserByUid(req.params.uid);
    if (!target) return res.status(404).json({ error: "User not found" });
    const following = target.id !== req.user.id && !!(await Follow.exists({ followerId: req.user._id, followingId: target._id }));
    return res.json({ following });
  } catch (e) { next(e); }
});
app.post("/api/users/:uid/follow", requireAuth, async (req, res, next) => {
  try {
    const target = await findUserByUid(req.params.uid);
    if (!target) return res.status(404).json({ error: "User not found" });
    if (target.id === req.user.id) return res.status(400).json({ error: "You cannot follow yourself" });
    await Follow.updateOne({ followerId: req.user._id, followingId: target._id }, { $setOnInsert: { followerId: req.user._id, followingId: target._id } }, { upsert: true });
    await createNotification({ recipientId: target._id, actor: req.user, type: "follow", text: "started following you", entityId: target.id });
    return res.json({ following: true });
  } catch (e) { next(e); }
});
app.delete("/api/users/:uid/follow", requireAuth, async (req, res, next) => {
  try {
    const target = await findUserByUid(req.params.uid);
    if (!target) return res.status(404).json({ error: "User not found" });
    await Follow.deleteOne({ followerId: req.user._id, followingId: target._id });
    return res.json({ following: false });
  } catch (e) { next(e); }
});
app.get("/api/users/me/interactions", requireAuth, async (req, res, next) => {
  try {
    const [likes, bookmarks] = await Promise.all([
      Like.find({ userId: req.user._id }).select("postId").lean(),
      Bookmark.find({ userId: req.user._id }).select("postId").lean()
    ]);
    return res.json({ likedPostIds: likes.map(x => x.postId.toString()), bookmarkedPostIds: bookmarks.map(x => x.postId.toString()) });
  } catch (e) { next(e); }
});


app.delete("/api/users/me", requireAuth, async (req, res, next) => {
  try {
    const uid = req.user.firebaseUid || req.user.id;
    const ownedChats = await Chat.find({ participants: req.user._id }).select("_id").lean();
    const chatIds = ownedChats.map(chat => chat._id);
    await Promise.all([
      Post.deleteMany({ authorId: req.user._id }),
      Story.deleteMany({ authorId: req.user._id }),
      MediaPost.deleteMany({ authorId: req.user._id }),
      ForumPost.deleteMany({ authorId: req.user._id }),
      Follow.deleteMany({ $or: [{ followerId: req.user._id }, { followingId: req.user._id }] }),
      Like.deleteMany({ userId: req.user._id }),
      Bookmark.deleteMany({ userId: req.user._id }),
      Comment.deleteMany({ authorId: req.user._id }),
      StoryView.deleteMany({ userId: req.user._id }),
      Message.deleteMany({ chatId: { $in: chatIds } }),
      Notification.deleteMany({ $or: [{ recipientId: req.user._id }, { actorId: req.user._id }] }),
      Chat.deleteMany({ participants: req.user._id })
    ]);
    await User.deleteOne({ _id: req.user._id });
    return res.json({ deleted: true, uid });
  } catch (e) { next(e); }
});
// Derive social counts from the source collections so stale denormalized
// counters cannot hide likes/comments/views that were successfully saved.
async function withAccuratePostCounts(items) {
  if (!items.length) return items;
  const ids = items.map(item => item._id);
  const countByPost = async (Model) => {
    const rows = await Model.aggregate([
      { $match: { postId: { $in: ids } } },
      { $group: { _id: "$postId", count: { $sum: 1 } } }
    ]);
    return new Map(rows.map(row => [row._id.toString(), row.count]));
  };
  const [likes, comments, views] = await Promise.all([
    countByPost(Like), countByPost(Comment), countByPost(PostView)
  ]);
  return items.map(post => {
    const id = post._id.toString();
    return {
      ...post,
      likesCount: likes.get(id) ?? 0,
      commentsCount: comments.get(id) ?? 0,
      viewsCount: views.get(id) ?? 0
    };
  });
}

function escapeHtml(value) {
  return String(value ?? "").replace(/[&<>\"']/g, char => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '\"': "&quot;", "'": "&#39;"
  })[char]);
}
// Lightweight responsive Bbiso web feed served by the same Cloudflare Worker and MongoDB API.
app.get("/", async (_req, res, next) => {
  try {
    const posts = await Post.find({ mediaType: "video", mediaUrl: { $ne: "" } }).sort({ createdAt: -1 }).limit(30).lean();
    const cards = posts.map(post => {
      const id = encodeURIComponent(post._id.toString());
      const title = escapeHtml(post.title || "Bbiso video");
      const caption = escapeHtml(post.caption || "");
      const author = escapeHtml(post.authorName || "Bbiso creator");
      const poster = escapeHtml(post.thumbnailUrl || "");
      const href = "/video/" + id;
      return '<a class="card" href="' + href + '">' + (poster ? '<img src="' + poster + '" alt="">' : '<div class="thumb">▶</div>') + '<div class="info"><h2>' + title + '</h2><p>' + caption + '</p><small>By ' + author + '</small></div></a>';
    }).join("");
    const html = '<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Bbiso · Videos</title><meta name="description" content="Watch and share videos on Bbiso."><style>*{box-sizing:border-box}body{margin:0;background:#080b13;color:#f7f8ff;font:16px system-ui,sans-serif}.wrap{max-width:1100px;margin:auto;padding:24px}.brand{font-size:28px;font-weight:900;color:#7cecff}.sub{color:#a8b1c5;margin:6px 0 24px}.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(240px,1fr));gap:18px}.card{overflow:hidden;border:1px solid #293247;border-radius:16px;background:#111827;color:inherit;text-decoration:none}.card img,.thumb{width:100%;aspect-ratio:16/9;object-fit:cover;background:#05070b}.thumb{display:grid;place-items:center;color:#7cecff;font-size:38px}.info{padding:12px}.info h2{font-size:17px;margin:0 0 8px}.info p{color:#a8b1c5;margin:0 0 8px;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}.info small{color:#7cecff}.empty{color:#a8b1c5;padding:24px;border:1px dashed #39445a;border-radius:16px}</style></head><body><main class="wrap"><div class="brand">Bbiso</div><p class="sub">Videos, creators and stories — all in one place.</p>' + (cards ? '<section class="grid">' + cards + '</section>' : '<div class="empty">No public videos yet. Videos shared on Bbiso will appear here.</div>') + '</main></body></html>';
    res.setHeader("Content-Type", "text/html; charset=utf-8");
    res.setHeader("Content-Security-Policy", "default-src 'self' https: data:; img-src https: data:; style-src 'unsafe-inline' https:;");
    return res.status(200).send(html);
  } catch (error) { next(error); }
});
// Shareable video landing page: shared messages contain a Bbiso URL, not a Cloudinary URL.
app.get("/video/:id", async (req, res, next) => {
  try {
    if (!mongoose.isValidObjectId(req.params.id)) return res.status(404).send("Video not found");
    const post = await Post.findById(req.params.id).lean();
    if (!post || post.mediaType !== "video" || !post.mediaUrl) return res.status(404).send("Video not found");
    const shareUrl = "https://bbiso-api.bibekgc07.workers.dev/video/" + encodeURIComponent(post._id.toString());
    const title = escapeHtml(post.title || "Watch this video on Bbiso");
    const description = escapeHtml(post.caption || "Watch and share videos on Bbiso.");
    const videoUrl = escapeHtml(post.mediaUrl);
    const poster = escapeHtml(post.thumbnailUrl || "");
    const author = escapeHtml(post.authorName || "Bbiso creator");
    res.setHeader("Content-Type", "text/html; charset=utf-8");
    res.setHeader("X-Robots-Tag", "index, follow");
    res.setHeader("Content-Security-Policy", "default-src 'self' https: data: blob:; media-src https:; img-src https: data:; style-src 'unsafe-inline' https:; script-src 'unsafe-inline' https:;");
    const html = [
      '<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">',
      '<title>' + title + ' · Bbiso</title><meta name="description" content="' + description + '">',
      '<link rel="canonical" href="' + shareUrl + '"><meta property="og:type" content="video.other"><meta property="og:site_name" content="Bbiso">',
      '<meta property="og:title" content="' + title + '"><meta property="og:description" content="' + description + '"><meta property="og:url" content="' + shareUrl + '">',
      '<meta property="og:video" content="' + videoUrl + '"><meta property="og:video:secure_url" content="' + videoUrl + '"><meta property="og:video:type" content="video/mp4">',
      '<meta property="og:image" content="' + (poster || videoUrl) + '"><meta name="twitter:card" content="player"><meta name="twitter:title" content="' + title + '">',
      '<meta name="twitter:description" content="' + description + '"><meta name="twitter:player" content="' + shareUrl + '">',
      '<style>*{box-sizing:border-box}body{margin:0;background:#080b13;color:#f7f8ff;font:16px system-ui,sans-serif}.wrap{max-width:900px;margin:auto;padding:24px}.brand{font-size:24px;font-weight:800;color:#7cecff}.video{width:100%;max-height:75vh;background:#000;border-radius:18px;display:block}.meta{padding:16px 2px}.muted{color:#a8b1c5}.actions{display:flex;gap:12px;flex-wrap:wrap;margin-top:16px}a,button{border:0;border-radius:12px;padding:12px 18px;background:#8b5cf6;color:white;text-decoration:none;font-weight:700;cursor:pointer}.secondary{background:#20283a}</style></head>',
      '<body><main class="wrap"><div class="brand">Bbiso</div><section class="meta"><h1>' + title + '</h1><p class="muted">By ' + author + '</p><p>' + description + '</p></section>',
      '<video class="video" controls playsinline preload="metadata"' + (poster ? ' poster="' + poster + '"' : '') + '><source src="' + videoUrl + '" type="video/mp4">Your browser does not support video playback.</video>',
      '<div class="actions"><a href="' + shareUrl + '">Open on Bbiso</a><button class="secondary" onclick="if(navigator.share){navigator.share({title:document.title,url:location.href})}else{navigator.clipboard.writeText(location.href).then(()=>alert(\'Link copied\'))}">Share video</button></div>',
      '<p class="muted">Watch videos and discover creators on Bbiso.</p></main></body></html>'
    ].join("");
    return res.status(200).send(html);
  } catch (error) { next(error); }
});
app.get("/api/posts", async (req, res, next) => {
  try {
    const filter = {};
    if (["TUBE","SNAP","CHATTER","FORUM"].includes(String(req.query.format || "").toUpperCase())) filter.format = String(req.query.format).toUpperCase();
    if (req.query.uid) filter.authorUid = String(req.query.uid).slice(0, 128);
    const items = await Post.find(filter).sort({ createdAt: -1 }).limit(60).lean();
    const counted = await withAccuratePostCounts(items);
    return res.json({ items: counted.map(p => ({ ...p, id: p._id.toString(), postId: p._id.toString(), uid: p.authorUid })) });
  } catch (e) { next(e); }
});
app.post("/api/posts", requireAuth, async (req, res, next) => {
  try {
    const schema = z.object({
      mediaUrl: z.string().url().max(2048).refine(v => v.startsWith("https://")).optional().default(""),
      mediaType: z.enum(["video","photo","none"]).default("none"),
      thumbnailUrl: z.string().max(2048).optional().default(""),
      cloudinaryPublicId: z.string().max(240).optional().default(""),
      mediaBytes: z.number().int().nonnegative().optional().default(0),
      durationSeconds: z.number().nonnegative().nullable().optional(),
      caption: z.string().max(2000).optional().default(""),
      title: z.string().max(180).optional().default(""),
      format: z.enum(["TUBE","SNAP","CHATTER","FORUM"]).default("SNAP"),
      tags: z.array(z.string().trim().min(1).max(30)).max(10).default([])
    }).strict();
    const parsed = schema.safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "Invalid post data" });
    if (parsed.data.mediaType !== "none" && !parsed.data.mediaUrl) return res.status(400).json({ error: "Media URL is required" });
    const item = await Post.create({
      ...parsed.data, authorId: req.user._id, authorUid: req.user.firebaseUid || req.user.id,
      authorName: req.user.name, authorHandle: req.user.handle, authorAvatarUrl: req.user.avatarUrl
    });
    return res.status(201).json({ item: { ...item.toObject(), id: item.id, postId: item.id, uid: item.authorUid } });
  } catch (e) { next(e); }
});

app.post("/api/posts/:id/like", requireAuth, async (req, res, next) => {
  try {
    const post = await Post.findById(req.params.id);
    if (!post) return res.status(404).json({ error: "Post not found" });
    const result = await Like.updateOne({ userId: req.user._id, postId: post._id }, { $setOnInsert: { userId: req.user._id, postId: post._id } }, { upsert: true });
    const likesCount = await Like.countDocuments({ postId: post._id });
    await Post.updateOne({ _id: post._id }, { $set: { likesCount } });
    await createNotification({ recipientId: post.authorId, actor: req.user, type: "like", text: "liked your post", entityId: post.id });
    return res.json({ liked: true, likesCount });
  } catch (e) { next(e); }
});
app.delete("/api/posts/:id/like", requireAuth, async (req, res, next) => {
  try {
    const removed = await Like.findOneAndDelete({ userId: req.user._id, postId: req.params.id });
    const likesCount = await Like.countDocuments({ postId: req.params.id });
    await Post.updateOne({ _id: req.params.id }, { $set: { likesCount } });
    return res.json({ liked: false, likesCount });
  } catch (e) { next(e); }
});
app.post("/api/posts/:id/bookmark", requireAuth, async (req, res, next) => {
  try {
    if (!(await Post.exists({ _id: req.params.id }))) return res.status(404).json({ error: "Post not found" });
    await Bookmark.updateOne({ userId: req.user._id, postId: req.params.id }, { $setOnInsert: { userId: req.user._id, postId: req.params.id } }, { upsert: true });
    return res.json({ bookmarked: true });
  } catch (e) { next(e); }
});
app.delete("/api/posts/:id/bookmark", requireAuth, async (req, res, next) => {
  try {
    await Bookmark.deleteOne({ userId: req.user._id, postId: req.params.id });
    return res.json({ bookmarked: false });
  } catch (e) { next(e); }
});
app.get("/api/posts/:id/comments", async (req, res, next) => {
  try {
    const items = await Comment.find({ postId: req.params.id }).sort({ createdAt: 1 }).limit(200).lean();
    return res.json({ items: items.map(c => ({ ...c, id: c._id.toString() })) });
  } catch (e) { next(e); }
});
app.post("/api/posts/:id/comments", requireAuth, async (req, res, next) => {
  try {
    const body = String(req.body.body || "").trim();
    if (body.length < 1 || body.length > 3000) return res.status(400).json({ error: "Comment must be 1-3000 characters" });
    const post = await Post.findById(req.params.id);
    if (!post) return res.status(404).json({ error: "Post not found" });
    const comment = await Comment.create({ postId: post._id, authorId: req.user._id, authorUid: req.user.firebaseUid || req.user.id, authorName: req.user.name, authorHandle: req.user.handle, authorAvatarUrl: req.user.avatarUrl, parentId: req.body.parentId || null, body });
    const commentsCount = await Comment.countDocuments({ postId: post._id });
    await Post.updateOne({ _id: post._id }, { $set: { commentsCount } });
    await createNotification({ recipientId: post.authorId, actor: req.user, type: "comment", text: "commented on your post", entityId: post.id });
    return res.status(201).json({ item: { ...comment.toObject(), id: comment.id }, commentsCount });
  } catch (e) { next(e); }
});
app.post("/api/posts/:id/share", requireAuth, async (req, res, next) => {
  try {
    const post = await Post.findByIdAndUpdate(req.params.id, { $inc: { sharesCount: 1 } }, { new: true }).select("sharesCount").lean();
    if (!post) return res.status(404).json({ error: "Post not found" });
    return res.json({ sharesCount: post.sharesCount });
  } catch (e) { next(e); }
});
app.post("/api/posts/:id/views", requireAuth, async (req, res, next) => {
  try {
    const post = await Post.findById(req.params.id).select("_id").lean();
    if (!post) return res.status(404).json({ error: "Post not found" });
    let inserted = false;
    try {
      const result = await PostView.updateOne(
        { postId: post._id, userId: req.user._id },
        { $setOnInsert: { postId: post._id, userId: req.user._id } },
        { upsert: true }
      );
      inserted = result.upsertedCount === 1;
    } catch (error) {
      if (error?.code !== 11000) throw error; // concurrent duplicate: already counted
    }
    const viewsCount = await PostView.countDocuments({ postId: post._id });
    await Post.updateOne({ _id: post._id }, { $set: { viewsCount } });
    return res.json({ viewed: true, viewsCount });
  } catch (e) { next(e); }
});
app.post("/api/stories/:id/views", requireAuth, async (req, res, next) => {
  try {
    const story = await Story.findOne({ _id: req.params.id, expiresAt: { $gt: new Date() } });
    if (!story) return res.status(404).json({ error: "Story not found or expired" });
    await StoryView.updateOne({ storyId: story._id, userId: req.user._id }, { $setOnInsert: { storyId: story._id, userId: req.user._id } }, { upsert: true });
    return res.json({ viewed: true });
  } catch (e) { next(e); }
});
// Group chats support discoverable public rooms and invite-only private rooms.
app.post("/api/groups", requireAuth, async (req, res, next) => {
  try {
    const parsed = z.object({
      name: z.string().trim().min(2).max(60),
      visibility: z.enum(["public", "private"]),
      memberUids: z.array(z.string().min(1).max(128)).min(1).max(7)
    }).strict().safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "A group name, visibility and at least 1 invited member are required" });
    const uniqueUids = [...new Set(parsed.data.memberUids)].filter(uid => uid !== (req.user.firebaseUid || req.user.id));
    if (uniqueUids.length !== parsed.data.memberUids.length) return res.status(400).json({ error: "Duplicate or self member IDs are not allowed" });
    const objectIdUids = uniqueUids.filter(uid => mongoose.isValidObjectId(uid));
    const invited = uniqueUids.length ? await User.find({
      $or: [{ firebaseUid: { $in: uniqueUids } }, ...(objectIdUids.length ? [{ _id: { $in: objectIdUids } }] : [])]
    }).select("_id firebaseUid").lean() : [];
    const resolved = new Map();
    for (const user of invited) {
      if (user.firebaseUid) resolved.set(user.firebaseUid, user);
      resolved.set(String(user._id), user);
    }
    const missing = uniqueUids.filter(uid => !resolved.has(uid));
    if (missing.length) return res.status(404).json({ error: "One or more invited members were not found", missing });
    const members = [req.user, ...uniqueUids.map(uid => resolved.get(uid))];
    const inviteCode = parsed.data.visibility === "private" ? randomBytes(12).toString("base64url") : "";
    const group = await Chat.create({
      chatType: "group",
      groupName: parsed.data.name,
      groupVisibility: parsed.data.visibility,
      createdBy: req.user._id,
      inviteCode,
      participants: members.map(user => user._id),
      participantUids: members.map(user => user.firebaseUid || String(user._id))
    });
    return res.status(201).json({ item: {
      id: String(group._id), chatId: String(group._id), name: group.groupName,
      visibility: group.groupVisibility, participantCount: group.participants.length,
      inviteCode: group.groupVisibility === "private" ? group.inviteCode : ""
    } });
  } catch (error) { return next(error); }
});

app.post("/api/chats/:id/convert-to-group", requireAuth, async (req, res, next) => {
  try {
    if (!mongoose.isValidObjectId(req.params.id)) return res.status(400).json({ error: "Invalid chat ID" });
    const parsed = z.object({
      name: z.string().trim().min(2).max(60),
      visibility: z.enum(["public", "private"]),
      memberUids: z.array(z.string().min(1).max(128)).min(1).max(6)
    }).strict().safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "A group name, visibility and at least one new member are required" });
    const chat = await Chat.findOne({ _id: req.params.id, participants: req.user._id });
    if (!chat) return res.status(404).json({ error: "Chat not found or you are not a participant" });
    if (chat.chatType === "group") return res.status(409).json({ error: "This conversation is already a group" });
    const invitees = [];
    for (const uid of [...new Set(parsed.data.memberUids)]) {
      if (uid === (req.user.firebaseUid || req.user.id)) continue;
      const user = await findUserByUid(uid);
      if (!user) return res.status(404).json({ error: "One or more invited members were not found" });
      if (!chat.participants.some(id => String(id) === String(user._id))) invitees.push(user);
    }
    const members = [...chat.participants.map(id => String(id)), ...invitees.map(user => String(user._id))];
    if (members.length > 8) return res.status(409).json({ error: "Group calls support up to 8 members" });
    chat.chatType = "group";
    chat.groupName = parsed.data.name;
    chat.groupVisibility = parsed.data.visibility;
    chat.createdBy = req.user._id;
    chat.inviteCode = parsed.data.visibility === "private" ? randomBytes(12).toString("base64url") : "";
    for (const user of invitees) {
      chat.participants.push(user._id);
      chat.participantUids.push(user.firebaseUid || String(user._id));
    }
    chat.updatedAt = new Date();
    await chat.save();
    return res.status(200).json({ item: {
      id: String(chat._id), chatId: String(chat._id), name: chat.groupName,
      visibility: chat.groupVisibility, participantCount: chat.participants.length,
      inviteCode: chat.groupVisibility === "private" ? chat.inviteCode : ""
    } });
  } catch (error) { return next(error); }
});

app.post("/api/groups/:id/members", requireAuth, async (req, res, next) => {
  try {
    if (!mongoose.isValidObjectId(req.params.id)) return res.status(400).json({ error: "Invalid group ID" });
    const parsed = z.object({ memberUids: z.array(z.string().min(1).max(128)).min(1).max(7) }).strict().safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "Select at least one member to add" });
    const group = await Chat.findOne({ _id: req.params.id, chatType: "group", participants: req.user._id });
    if (!group) return res.status(404).json({ error: "Group not found or you are not a member" });
    const invitees = [];
    for (const uid of [...new Set(parsed.data.memberUids)]) {
      const user = await findUserByUid(uid);
      if (!user) return res.status(404).json({ error: "One or more invited members were not found" });
      if (!group.participants.some(id => String(id) === String(user._id))) invitees.push(user);
    }
    if (group.participants.length + invitees.length > 8) return res.status(409).json({ error: "A group can have up to 8 members" });
    for (const user of invitees) {
      group.participants.push(user._id);
      group.participantUids.push(user.firebaseUid || String(user._id));
    }
    group.updatedAt = new Date();
    await group.save();
    return res.json({ item: { id: String(group._id), chatId: String(group._id), name: group.groupName, visibility: group.groupVisibility, participantCount: group.participants.length } });
  } catch (error) { return next(error); }
});

app.get("/api/groups/public", requireAuth, async (req, res, next) => {
  try {
    const search = String(req.query.q || "").trim().slice(0, 60);
    const filter = { chatType: "group", groupVisibility: "public", participants: { $ne: req.user._id } };
    if (search) filter.groupName = { $regex: search.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"), $options: "i" };
    const groups = await Chat.find(filter).select("groupName groupVisibility participants updatedAt").sort({ updatedAt: -1 }).limit(40).lean();
    return res.json({ items: groups.map(group => ({
      id: String(group._id), chatId: String(group._id), name: group.groupName,
      visibility: "public", participantCount: group.participants.length
    })) });
  } catch (error) { return next(error); }
});

app.post("/api/groups/:id/join", requireAuth, async (req, res, next) => {
  try {
    if (!mongoose.isValidObjectId(req.params.id)) return res.status(400).json({ error: "Invalid group ID" });
    const group = await Chat.findOne({ _id: req.params.id, chatType: "group", groupVisibility: "public" });
    if (!group) return res.status(404).json({ error: "Public group not found" });
    if (!group.participants.some(id => String(id) === String(req.user._id))) {
      if (group.participants.length >= 8) return res.status(409).json({ error: "This group has reached the 8-member limit" });
      group.participants.push(req.user._id);
      group.participantUids.push(req.user.firebaseUid || req.user.id);
      group.updatedAt = new Date();
      await group.save();
    }
    return res.json({ item: { id: String(group._id), chatId: String(group._id), name: group.groupName, visibility: "public", participantCount: group.participants.length } });
  } catch (error) { return next(error); }
});

app.post("/api/groups/join-by-invite", requireAuth, async (req, res, next) => {
  try {
    const parsed = z.object({ inviteCode: z.string().min(12).max(64) }).strict().safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "A valid private group invite code is required" });
    const group = await Chat.findOne({ chatType: "group", groupVisibility: "private", inviteCode: parsed.data.inviteCode });
    if (!group) return res.status(404).json({ error: "Private group invite is invalid or expired" });
    if (!group.participants.some(id => String(id) === String(req.user._id))) {
      if (group.participants.length >= 8) return res.status(409).json({ error: "This group has reached the 8-member limit" });
      group.participants.push(req.user._id);
      group.participantUids.push(req.user.firebaseUid || req.user.id);
      group.updatedAt = new Date();
      await group.save();
    }
    return res.json({ item: { id: String(group._id), chatId: String(group._id), name: group.groupName, visibility: "private", participantCount: group.participants.length } });
  } catch (error) { return next(error); }
});

app.get("/api/chats", requireAuth, async (req, res, next) => {
  try {
    const items = await Chat.find({ participants: req.user._id }).populate("participants", "name handle avatarUrl firebaseUid").sort({ updatedAt: -1 }).limit(100).lean();
    return res.json({ items: items.map(c => {
      const other = (c.participants || []).find(person => String(person._id) !== String(req.user._id));
      return {
        ...c,
        participants: c.participantUids,
        chatType: c.chatType || (c.participants?.length > 2 ? "group" : "direct"),
        groupName: c.groupName || "",
        groupVisibility: c.groupVisibility || "private",
        participantCount: c.participants?.length || 0,
        otherUser: other ? { id: String(other._id), uid: other.firebaseUid || String(other._id), name: other.name, handle: other.handle, avatarUrl: other.avatarUrl } : null,
        id: c._id.toString(), chatId: c._id.toString()
      };
    }) });
  } catch (e) { next(e); }
});
app.post("/api/chats", requireAuth, async (req, res, next) => {
  try {
    const other = await findUserByUid(String(req.body.userUid || ""));
    if (!other) return res.status(404).json({ error: "User not found" });
    if (other.id === req.user.id) return res.status(400).json({ error: "Cannot start a chat with yourself" });
    let chat = await Chat.findOne({ chatType: { $ne: "group" }, participants: { $all: [req.user._id, other._id], $size: 2 } });
    if (!chat) chat = await Chat.create({ chatType: "direct", participants: [req.user._id, other._id], participantUids: [req.user.firebaseUid || req.user.id, other.firebaseUid || other.id] });
    return res.json({ item: { id: chat.id, chatId: chat.id, participants: chat.participantUids, lastMessage: chat.lastMessage, updatedAt: chat.updatedAt } });
  } catch (e) { next(e); }
});
app.get("/api/chats/:id/messages", requireAuth, async (req, res, next) => {
  try {
    const chat = await Chat.findOne({ _id: req.params.id, participants: req.user._id });
    if (!chat) return res.status(404).json({ error: "Chat not found" });
    const items = await Message.find({ chatId: chat._id }).sort({ createdAt: 1 }).limit(500).lean();
    return res.json({ items: items.map(m => ({ ...m, id: m._id.toString(), messageId: m._id.toString(), chatId: m.chatId.toString() })) });
  } catch (e) { next(e); }
});
app.post("/api/chats/:id/messages", requireAuth, async (req, res, next) => {
  try {
    const chat = await Chat.findOne({ _id: req.params.id, participants: req.user._id });
    if (!chat) return res.status(404).json({ error: "Chat not found" });
    const body = String(req.body.text || "").trim();
    const mediaUrl = String(req.body.mediaUrl || "");
    if ((!body && !mediaUrl) || body.length > 5000 || mediaUrl.length > 2048 || (mediaUrl && !mediaUrl.startsWith("https://"))) return res.status(400).json({ error: "Invalid message" });
    const message = await Message.create({ chatId: chat._id, senderId: req.user._id, senderUid: req.user.firebaseUid || req.user.id, text: body, mediaUrl });
    chat.lastMessage = body || "Attachment";
    chat.updatedAt = new Date();
    await chat.save();
    const recipients = chat.participants.filter(id => String(id) !== String(req.user._id));
    await Promise.all(recipients.map(recipientId => createNotification({
      recipientId, actor: req.user, type: "message",
      text: chat.chatType === "group" ? `sent a message in ${chat.groupName || "your group"}` : "sent you a message",
      entityId: chat.id
    })));
    return res.status(201).json({ item: { ...message.toObject(), id: message.id, messageId: message.id, chatId: chat.id } });
  } catch (e) { next(e); }
});

app.get("/api/notifications", requireAuth, async (req, res, next) => {
  try {
    const items = await Notification.find({ recipientId: req.user._id }).sort({ createdAt: -1 }).limit(100).lean();
    const unreadCount = await Notification.countDocuments({ recipientId: req.user._id, readAt: null });
    return res.json({ items: items.map(item => ({ ...item, id: item._id.toString() })), unreadCount });
  } catch (e) { next(e); }
});
app.patch("/api/notifications/:id/read", requireAuth, async (req, res, next) => {
  try {
    const item = await Notification.findOneAndUpdate(
      { _id: req.params.id, recipientId: req.user._id },
      { $set: { readAt: new Date() } }, { new: true }
    ).lean();
    if (!item) return res.status(404).json({ error: "Notification not found" });
    return res.json({ item: { ...item, id: item._id.toString() } });
  } catch (e) { next(e); }
});
app.patch("/api/notifications/read-all", requireAuth, async (req, res, next) => {
  try {
    const result = await Notification.updateMany({ recipientId: req.user._id, readAt: null }, { $set: { readAt: new Date() } });
    return res.json({ updated: result.modifiedCount || 0 });
  } catch (e) { next(e); }
});

app.get("/api/stories", async (_req, res, next) => {
  try {
    const items = await Story.find({ expiresAt: { $gt: new Date() } }).sort({ createdAt: -1 }).limit(100).lean();
    return res.json({ items: items.map(s => ({ ...s, id: s._id.toString(), storyId: s._id.toString(), uid: s.authorUid })) });
  } catch (e) { next(e); }
});
app.post("/api/stories", requireAuth, async (req, res, next) => {
  try {
    const schema = z.object({
      mediaUrl: z.string().url().max(2048).refine(v => v.startsWith("https://")),
      mediaType: z.enum(["video","photo"]),
      thumbnailUrl: z.string().max(2048).optional().default(""),
      cloudinaryPublicId: z.string().max(240).optional().default(""),
      caption: z.string().max(500).optional().default(""),
      durationSeconds: z.number().nonnegative().nullable().optional(),
      expiresAt: z.number().int().positive()
    }).strict();
    const parsed = schema.safeParse(req.body || {});
    if (!parsed.success) return res.status(400).json({ error: "Invalid story data" });
    const expiresAt = new Date(parsed.data.expiresAt * 1000);
    if (expiresAt <= new Date() || expiresAt > new Date(Date.now() + 25 * 60 * 60 * 1000)) return res.status(400).json({ error: "Story expiry must be within the next 25 hours" });
    const item = await Story.create({
      ...parsed.data, expiresAt, authorId: req.user._id, authorUid: req.user.firebaseUid || req.user.id,
      authorName: req.user.name, authorHandle: req.user.handle, authorAvatarUrl: req.user.avatarUrl
    });
    return res.status(201).json({ item: { ...item.toObject(), id: item.id, storyId: item.id, uid: item.authorUid } });
  } catch (e) { next(e); }
});

app.get("/api/forum", async (req, res, next) => {
  try {
    const page = Math.max(1, Math.min(10000, Number(req.query.page) || 1));
    const limit = Math.max(1, Math.min(50, Number(req.query.limit) || 20));
    const filter = req.query.community ? { community: String(req.query.community) } : {};
    const [items, total] = await Promise.all([
      ForumPost.find(filter).sort({ createdAt: -1 }).skip((page - 1) * limit).limit(limit).lean(),
      ForumPost.countDocuments(filter)
    ]);
    res.json({ items: items.map(p => ({ ...p, id: p._id.toString(), replyCount: p.replies.length })), page, limit, total });
  } catch (e) { next(e); }
});
app.post("/api/forum", requireAuth, async (req, res, next) => {
  try {
    const schema = z.object({
      community: z.enum(["Technology","Education","Entertainment","General"]),
      title: z.string().trim().min(5).max(180),
      body: z.string().trim().min(10).max(10000),
      tags: z.array(z.string().trim().min(1).max(30)).max(10).default([])
    });
    const parsed = schema.safeParse(req.body);
    if (!parsed.success) return res.status(400).json({ error: "Check community, title, description and tags" });
    const post = await ForumPost.create({ ...parsed.data, authorId: req.user._id, authorName: req.user.name });
    res.status(201).json({ item: post });
  } catch (e) { next(e); }
});
app.post("/api/forum/:id/replies", requireAuth, async (req, res, next) => {
  try {
    const body = String(req.body.body || "").trim();
    if (body.length < 2 || body.length > 5000) return res.status(400).json({ error: "Reply must be 2-5000 characters" });
    const post = await ForumPost.findOneAndUpdate(
      { _id: req.params.id, $expr: { $lt: [{ $size: { $ifNull: ["$replies", []] } }, 100] } },
      { $push: { replies: { authorId: req.user._id, authorName: req.user.name, body } } },
      { new: true, runValidators: true }
    );
    if (!post) {
      const exists = await ForumPost.exists({ _id: req.params.id });
      return res.status(exists ? 409 : 404).json({ error: exists ? "This discussion has reached its 100-reply limit" : "Forum post not found" });
    }
    await createNotification({ recipientId: post.authorId, actor: req.user, type: "forum_reply", text: "replied to your discussion", entityId: post.id });
    res.status(201).json({ item: post });
  } catch (e) { next(e); }
});
// Firebase ID tokens are verified against Google's published signing certificates.
app.post("/api/media/upload-signature", firebaseAuth, cloudflareRateLimit(
  "UPLOAD_LIMITER",
  req => req.firebaseUser.uid,
  "Too many uploads. Please try again later."
), (req, res) => {
  const schema = z.object({ mediaType: z.enum(["video", "image"]), purpose: z.enum(["post", "story", "avatar", "chat"]) }).strict();
  const parsed = schema.safeParse(req.body);
  if (!parsed.success) return res.status(400).json({ error: "Choose a valid media type and upload purpose" });
  try {
    const ticket = createUploadTicket({ uid: req.firebaseUser.uid, mediaType: parsed.data.mediaType, purpose: parsed.data.purpose, env: runtimeEnv });
    return res.json(ticket);
  } catch (error) {
    if (error.code === "CLOUDINARY_NOT_CONFIGURED") return res.status(503).json({ error: "Media uploads are temporarily unavailable" });
    console.error("Cloudinary signing failed:", error.message);
    return res.status(500).json({ error: "Could not prepare media upload" });
  }
});

app.get("/api/media", async (req, res, next) => {
  try {
    const kind = ["tube","snap"].includes(String(req.query.kind)) ? String(req.query.kind) : null;
    const filter = kind ? { kind } : {};
    const items = await MediaPost.find(filter).sort({ createdAt: -1 }).limit(50).lean();
    res.json({ items });
  } catch (e) { next(e); }
});
app.post("/api/media", requireAuth, async (req, res, next) => {
  try {
    const schema = z.object({
      kind: z.enum(["tube","snap"]),
      caption: z.string().trim().max(2000).optional().default(""),
      mediaUrl: z.string().url().max(2048).refine(value => new URL(value).protocol === "https:", "Media URL must use HTTPS"),
      mimeType: z.string().max(120).optional().default("")
    });
    const parsed = schema.safeParse(req.body);
    if (!parsed.success) return res.status(400).json({ error: "Valid kind and media URL are required" });
    const item = await MediaPost.create({ ...parsed.data, authorId: req.user._id });
    res.status(201).json({ item });
  } catch (e) { next(e); }
});

app.use((err, _req, res, _next) => {
  if (err && err.type === "entity.too.large") return res.status(413).json({ error: "Request body is too large" });
  if (err instanceof SyntaxError && err.status === 400 && "body" in err) return res.status(400).json({ error: "Malformed JSON request body" });
  if (err && err.code === 11000) return res.status(409).json({ error: "An account with these details already exists" });
  console.error("API error:", err.message);
  res.status(500).json({ error: "Internal server error" });
});

function createCallRoomId(chatId) {
  const normalizedChatId = String(chatId || "").trim().toLowerCase();
  if (!/^[a-f0-9]{24}$/.test(normalizedChatId)) throw new Error("A valid MongoDB chat ID is required to create a call room");
  const roomId = `bbiso_${normalizedChatId}`;
  if (!/^[A-Za-z0-9_-]{8,80}$/.test(roomId)) throw new Error("Generated call room ID is invalid");
  return roomId;
}

function configureEnv(env) {
  runtimeEnv = {
    MONGO_URI: env.MONGODB_URI || "",
    JWT_SECRET: env.JWT_SECRET || "",
    FIREBASE_PROJECT_ID: env.FIREBASE_PROJECT_ID || "",
    FIREBASE_SERVICE_ACCOUNT_JSON: env.FIREBASE_SERVICE_ACCOUNT_JSON || "",
    CLOUDINARY_CLOUD_NAME: env.CLOUDINARY_CLOUD_NAME || "",
    CLOUDINARY_API_KEY: env.CLOUDINARY_API_KEY || "",
    CLOUDINARY_API_SECRET: env.CLOUDINARY_API_SECRET || "",
    REALTIME_SFU_APP_ID: env.REALTIME_SFU_APP_ID || "",
    REALTIME_SFU_BEARER_TOKEN: env.REALTIME_SFU_BEARER_TOKEN || "",
    CORS_ORIGIN: env.CORS_ORIGIN || "*",
    AUTH_LIMITER: env.AUTH_LIMITER,
    UPLOAD_LIMITER: env.UPLOAD_LIMITER
  };
  return runtimeEnv;
}

module.exports = { app, configureEnv, createCallRoomId };
