"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.messaging = exports.db = void 0;
const app_1 = require("firebase-admin/app");
const firestore_1 = require("firebase-admin/firestore");
const messaging_1 = require("firebase-admin/messaging");
const config_1 = require("./config");
if ((0, app_1.getApps)().length === 0) {
    (0, app_1.initializeApp)();
}
/**
 * Targets Postman's named Firestore database rather than `(default)`.
 */
exports.db = (0, firestore_1.getFirestore)(config_1.FIRESTORE_DATABASE_ID);
exports.messaging = (0, messaging_1.getMessaging)();
//# sourceMappingURL=firebase.js.map