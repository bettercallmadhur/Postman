export type NormalizedCallStatus =
  | "ringing"
  | "accepted"
  | "rejected"
  | "ended"
  | "missed";

export type CallTypeString = "VOICE" | "VIDEO";

export const ACTIVE_STATUS_VARIANTS = [
  "ringing",
  "accepted",
  "RINGING",
  "CONNECTED",
] as const;

export function normalizeCallStatus(raw: unknown): NormalizedCallStatus {
  const value = typeof raw === "string" ? raw.trim().toLowerCase() : "";
  switch (value) {
    case "ringing":
      return "ringing";
    case "accepted":
    case "connected":
      return "accepted";
    case "rejected":
    case "declined":
      return "rejected";
    case "missed":
      return "missed";
    case "ended":
    default:
      return "ended";
  }
}

export function isTerminalStatus(raw: unknown): boolean {
  const normalized = normalizeCallStatus(raw);
  return (
    normalized === "rejected" ||
    normalized === "ended" ||
    normalized === "missed"
  );
}

export function normalizeCallType(raw: unknown): CallTypeString {
  const value = typeof raw === "string" ? raw.trim().toUpperCase() : "";
  if (value !== "VOICE" && value !== "VIDEO") {
    throw new Error("Invalid callType. Expected VOICE or VIDEO.");
  }
  return value;
}

export function validateStartCallInput(input: {
  callerUid: string;
  receiverUid: unknown;
  conversationId: unknown;
  callType: unknown;
}): {
  callerUid: string;
  receiverUid: string;
  conversationId: string;
  callType: CallTypeString;
} {
  const receiverUid =
    typeof input.receiverUid === "string" ? input.receiverUid.trim() : "";
  const conversationId =
    typeof input.conversationId === "string" ? input.conversationId.trim() : "";

  if (!input.callerUid) {
    throw new Error("Authentication required.");
  }
  if (!receiverUid || receiverUid.length > 128) {
    throw new Error("Valid receiverUid is required.");
  }
  if (receiverUid === input.callerUid) {
    throw new Error("Cannot place a call to yourself.");
  }
  if (!conversationId || conversationId.length > 128) {
    throw new Error("Valid conversationId is required.");
  }

  const callType = normalizeCallType(input.callType);
  return {
    callerUid: input.callerUid,
    receiverUid,
    conversationId,
    callType,
  };
}

export function buildRoomName(callId: string): string {
  const safeId = callId.replace(/[^a-zA-Z0-9_-]/g, "");
  return `postman_call_${safeId}`;
}

export function isRingingExpired(
  expiresAtMillis: unknown,
  nowMs: number
): boolean {
  return (
    typeof expiresAtMillis === "number" &&
    Number.isFinite(expiresAtMillis) &&
    expiresAtMillis > 0 &&
    nowMs >= expiresAtMillis
  );
}

export function computeDurationSeconds(
  acceptedAtMs: number | null,
  endedAtMs: number
): number {
  if (acceptedAtMs == null || !Number.isFinite(acceptedAtMs)) {
    return 0;
  }
  const diffSec = Math.round((endedAtMs - acceptedAtMs) / 1000);
  return Math.max(0, Math.min(86400, diffSec));
}

export function extractBearerToken(headerValue: unknown): string | null {
  if (typeof headerValue !== "string") return null;
  const match = headerValue.match(/^Bearer\s+(.+)$/i);
  return match ? match[1].trim() : null;
}
