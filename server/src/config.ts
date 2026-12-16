export const DEFAULT_FIRESTORE_DATABASE_ID =
  "ai-studio-android-postman-692b82c7-6479-480a-8e01-ade9854c3f60";

export const DEFAULT_RINGING_TIMEOUT_SECONDS = 45;
export const LIVEKIT_TOKEN_TTL_SECONDS = 900; // 15 minutes

export function getPort(): number {
  const parsed = Number(process.env.PORT);
  return Number.isFinite(parsed) && parsed > 0 ? Math.round(parsed) : 8080;
}

export function getFirestoreDatabaseId(): string {
  const custom = process.env.FIRESTORE_DATABASE_ID?.trim();
  return custom || DEFAULT_FIRESTORE_DATABASE_ID;
}

export function getRingingTimeoutMs(): number {
  const raw = Number(process.env.CALL_RINGING_TIMEOUT_SECONDS);
  if (Number.isFinite(raw) && raw >= 15 && raw <= 120) {
    return Math.round(raw) * 1000;
  }
  return DEFAULT_RINGING_TIMEOUT_SECONDS * 1000;
}

export function getLiveKitConfig(): {
  apiKey: string;
  apiSecret: string;
  url: string;
} {
  return {
    apiKey: (process.env.LIVEKIT_API_KEY ?? "").trim(),
    apiSecret: (process.env.LIVEKIT_API_SECRET ?? "").trim(),
    url: (process.env.LIVEKIT_URL ?? "").trim(),
  };
}
