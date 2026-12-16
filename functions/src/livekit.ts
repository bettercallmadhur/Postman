import { AccessToken, RoomServiceClient } from "livekit-server-sdk";
import { LIVEKIT_TOKEN_TTL_SECONDS } from "./config";

export interface CreateTokenParams {
  apiKey: string;
  apiSecret: string;
  identity: string;
  name: string;
  roomName: string;
  ttlSeconds?: number;
}

export interface CleanupRoomParams {
  url: string;
  apiKey: string;
  apiSecret: string;
  roomName: string;
  participantUids: string[];
}

export function normalizeLiveKitClientUrl(rawUrl: string): string {
  const trimmed = rawUrl.trim().replace(/\/+$/, "");
  if (!trimmed) {
    throw new Error("LIVEKIT_URL is empty.");
  }
  if (trimmed.startsWith("https://")) {
    return `wss://${trimmed.slice("https://".length)}`;
  }
  if (trimmed.startsWith("http://")) {
    return `ws://${trimmed.slice("http://".length)}`;
  }
  if (trimmed.startsWith("wss://") || trimmed.startsWith("ws://")) {
    return trimmed;
  }
  return `wss://${trimmed}`;
}

export function normalizeLiveKitHttpUrl(rawUrl: string): string {
  const trimmed = rawUrl.trim().replace(/\/+$/, "");
  if (!trimmed) {
    throw new Error("LIVEKIT_URL is empty.");
  }
  if (trimmed.startsWith("wss://")) {
    return `https://${trimmed.slice("wss://".length)}`;
  }
  if (trimmed.startsWith("ws://")) {
    return `http://${trimmed.slice("ws://".length)}`;
  }
  if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
    return trimmed;
  }
  return `https://${trimmed}`;
}

export async function createScopedLiveKitToken(
  params: CreateTokenParams
): Promise<string> {
  const ttl = params.ttlSeconds ?? LIVEKIT_TOKEN_TTL_SECONDS;
  const token = new AccessToken(params.apiKey, params.apiSecret, {
    identity: params.identity,
    name: params.name,
    ttl,
  });

  token.addGrant({
    roomJoin: true,
    room: params.roomName,
    canPublish: true,
    canSubscribe: true,
    canPublishData: true,
  });

  return token.toJwt();
}

export async function cleanupLiveKitRoom(
  params: CleanupRoomParams
): Promise<void> {
  if (!params.url || !params.apiKey || !params.apiSecret || !params.roomName) {
    return;
  }

  const client = new RoomServiceClient(
    normalizeLiveKitHttpUrl(params.url),
    params.apiKey,
    params.apiSecret
  );

  for (const uid of params.participantUids) {
    if (!uid) continue;
    try {
      await client.removeParticipant(params.roomName, uid);
    } catch {
      // Participant may have already disconnected or room may not exist yet.
    }
  }

  try {
    await client.deleteRoom(params.roomName);
  } catch {
    // Non-fatal if room already closed/not created yet.
  }
}
