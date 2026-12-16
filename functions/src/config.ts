import { defineSecret } from "firebase-functions/params";

export const FIRESTORE_DATABASE_ID =
  "ai-studio-android-postman-692b82c7-6479-480a-8e01-ade9854c3f60";

export const FUNCTIONS_REGION = "us-central1";

export const DEFAULT_RINGING_TIMEOUT_SECONDS = 45;
export const LIVEKIT_TOKEN_TTL_SECONDS = 900; // 15 minutes

export const LIVEKIT_API_KEY = defineSecret("LIVEKIT_API_KEY");
export const LIVEKIT_API_SECRET = defineSecret("LIVEKIT_API_SECRET");
export const LIVEKIT_URL = defineSecret("LIVEKIT_URL");

export function getRingingTimeoutMs(): number {
  const raw = Number(process.env.CALL_RINGING_TIMEOUT_SECONDS);
  if (Number.isFinite(raw) && raw >= 15 && raw <= 120) {
    return Math.round(raw) * 1000;
  }
  return DEFAULT_RINGING_TIMEOUT_SECONDS * 1000;
}
