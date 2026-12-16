"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.LIVEKIT_URL = exports.LIVEKIT_API_SECRET = exports.LIVEKIT_API_KEY = exports.LIVEKIT_TOKEN_TTL_SECONDS = exports.DEFAULT_RINGING_TIMEOUT_SECONDS = exports.FUNCTIONS_REGION = exports.FIRESTORE_DATABASE_ID = void 0;
exports.getRingingTimeoutMs = getRingingTimeoutMs;
const params_1 = require("firebase-functions/params");
exports.FIRESTORE_DATABASE_ID = "ai-studio-android-postman-692b82c7-6479-480a-8e01-ade9854c3f60";
exports.FUNCTIONS_REGION = "us-central1";
exports.DEFAULT_RINGING_TIMEOUT_SECONDS = 45;
exports.LIVEKIT_TOKEN_TTL_SECONDS = 900; // 15 minutes
exports.LIVEKIT_API_KEY = (0, params_1.defineSecret)("LIVEKIT_API_KEY");
exports.LIVEKIT_API_SECRET = (0, params_1.defineSecret)("LIVEKIT_API_SECRET");
exports.LIVEKIT_URL = (0, params_1.defineSecret)("LIVEKIT_URL");
function getRingingTimeoutMs() {
    const raw = Number(process.env.CALL_RINGING_TIMEOUT_SECONDS);
    if (Number.isFinite(raw) && raw >= 15 && raw <= 120) {
        return Math.round(raw) * 1000;
    }
    return exports.DEFAULT_RINGING_TIMEOUT_SECONDS * 1000;
}
//# sourceMappingURL=config.js.map