// Cloudinary signed-upload tickets, same contract as backend/cloudinary-upload.js.
export const VIDEO_FORMATS = "mp4,mov,m4v,webm";
export const IMAGE_FORMATS = "jpg,jpeg,png,webp";
export const VIDEO_MAX_BYTES = 100 * 1024 * 1024;
export const IMAGE_MAX_BYTES = 10 * 1024 * 1024;

export async function createCloudinarySignature(parameters, apiSecret) {
  if (!apiSecret) throw new Error("CLOUDINARY_API_SECRET is not configured");
  const canonical = Object.keys(parameters)
    .filter((key) => parameters[key] !== undefined && parameters[key] !== null && parameters[key] !== "")
    .sort()
    .map((key) => `${key}=${parameters[key]}`)
    .join("&");
  const digest = await crypto.subtle.digest("SHA-1", new TextEncoder().encode(canonical + apiSecret));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

export async function createUploadTicket({ uid, mediaType, purpose, env, now = Date.now, uuid = () => crypto.randomUUID() }) {
  const { CLOUDINARY_CLOUD_NAME: cloudName, CLOUDINARY_API_KEY: apiKey, CLOUDINARY_API_SECRET: apiSecret } = env;
  if (!cloudName || !apiKey || !apiSecret) {
    const error = new Error("Cloudinary credentials are not configured");
    error.code = "CLOUDINARY_NOT_CONFIGURED";
    throw error;
  }
  if (!uid || typeof uid !== "string" || uid.length > 128) throw new Error("Invalid user identifier");
  if (!["video", "image"].includes(mediaType)) throw new Error("mediaType must be video or image");
  if (!["post", "story", "avatar"].includes(purpose)) throw new Error("purpose must be post, story or avatar");

  const nowMs = now();
  const timestamp = Math.floor(nowMs / 1000);
  const folder = `bbiso/users/${uid}/${purpose === "story" ? "stories" : purpose === "avatar" ? "avatars" : "posts"}`;
  const publicId = uuid();
  const allowedFormats = mediaType === "video" ? VIDEO_FORMATS : IMAGE_FORMATS;
  const resourceType = mediaType === "video" ? "video" : "image";
  const accessControl = purpose === "story"
    ? JSON.stringify([{ access_type: "anonymous", start: new Date(nowMs).toISOString(), end: new Date(nowMs + 24 * 60 * 60 * 1000).toISOString() }])
    : "";
  const parameters = { folder, public_id: publicId, timestamp, allowed_formats: allowedFormats };
  if (accessControl) parameters.access_control = accessControl;

  return {
    cloudName,
    apiKey,
    timestamp,
    signature: await createCloudinarySignature(parameters, apiSecret),
    folder,
    publicId,
    resourceType,
    allowedFormats,
    accessControl,
    expiresAt: purpose === "story" ? timestamp + 24 * 60 * 60 : null,
    maxBytes: mediaType === "video" ? VIDEO_MAX_BYTES : IMAGE_MAX_BYTES
  };
}
