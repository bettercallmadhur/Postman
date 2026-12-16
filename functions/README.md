# Postman Firebase Cloud Functions (LiveKit Calling Backend)

Deployable Firebase Cloud Functions (v2 TypeScript) providing authenticated 1-to-1 call signaling, LiveKit room-scoped token generation, room cleanup, missed-call timeout handling, and high-priority FCM push notifications against Postman's named Firestore database (`ai-studio-android-postman-692b82c7-6479-480a-8e01-ade9854c3f60`).

## Required Secrets (Server-Side Only)

Never put `LIVEKIT_API_SECRET` or credentials into Android source files, `BuildConfig`, or Firestore.

Set secrets in Google Cloud Secret Manager via Firebase CLI before deploying:

```bash
cd functions
npm install
npm run build

firebase functions:secrets:set LIVEKIT_API_KEY
firebase functions:secrets:set LIVEKIT_API_SECRET
firebase functions:secrets:set LIVEKIT_URL
```

Optional ringing timeout override (default `45` seconds, range `15`–`120`):

```bash
CALL_RINGING_TIMEOUT_SECONDS=45
```

## Deploy

From the repository root (Firebase Blaze plan required on project `gen-lang-client-0730229064`):

```bash
firebase deploy --only functions
```
