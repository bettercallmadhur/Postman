"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.normalizeLiveKitClientUrl = normalizeLiveKitClientUrl;
exports.normalizeLiveKitHttpUrl = normalizeLiveKitHttpUrl;
exports.createScopedLiveKitToken = createScopedLiveKitToken;
exports.cleanupLiveKitRoom = cleanupLiveKitRoom;
const livekit_server_sdk_1 = require("livekit-server-sdk");
const config_1 = require("./config");
function normalizeLiveKitClientUrl(rawUrl) {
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
function normalizeLiveKitHttpUrl(rawUrl) {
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
async function createScopedLiveKitToken(params) {
    const ttl = params.ttlSeconds ?? config_1.LIVEKIT_TOKEN_TTL_SECONDS;
    const token = new livekit_server_sdk_1.AccessToken(params.apiKey, params.apiSecret, {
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
async function cleanupLiveKitRoom(params) {
    if (!params.url || !params.apiKey || !params.apiSecret || !params.roomName) {
        return;
    }
    const client = new livekit_server_sdk_1.RoomServiceClient(normalizeLiveKitHttpUrl(params.url), params.apiKey, params.apiSecret);
    for (const uid of params.participantUids) {
        if (!uid)
            continue;
        try {
            await client.removeParticipant(params.roomName, uid);
        }
        catch {
            // Participant may have already disconnected or room may not exist yet.
        }
    }
    try {
        await client.deleteRoom(params.roomName);
    }
    catch {
        // Non-fatal if room already closed/not created yet.
    }
}
//# sourceMappingURL=livekit.js.map