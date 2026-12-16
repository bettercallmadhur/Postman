"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.expireRingingCalls = exports.handleMissedCall = exports.endCall = exports.getLiveKitToken = exports.rejectCall = exports.acceptCall = exports.startCall = void 0;
const v2_1 = require("firebase-functions/v2");
const config_1 = require("./config");
(0, v2_1.setGlobalOptions)({
    region: config_1.FUNCTIONS_REGION,
    maxInstances: 20,
});
var calls_1 = require("./calls");
Object.defineProperty(exports, "startCall", { enumerable: true, get: function () { return calls_1.startCall; } });
Object.defineProperty(exports, "acceptCall", { enumerable: true, get: function () { return calls_1.acceptCall; } });
Object.defineProperty(exports, "rejectCall", { enumerable: true, get: function () { return calls_1.rejectCall; } });
Object.defineProperty(exports, "getLiveKitToken", { enumerable: true, get: function () { return calls_1.getLiveKitToken; } });
Object.defineProperty(exports, "endCall", { enumerable: true, get: function () { return calls_1.endCall; } });
Object.defineProperty(exports, "handleMissedCall", { enumerable: true, get: function () { return calls_1.handleMissedCall; } });
Object.defineProperty(exports, "expireRingingCalls", { enumerable: true, get: function () { return calls_1.expireRingingCalls; } });
//# sourceMappingURL=index.js.map