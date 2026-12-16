import express, { NextFunction, Request, Response } from "express";
import { extractBearerToken } from "./callHelpers";
import {
  CallApiError,
  handleAcceptCall,
  handleEndCall,
  handleGetLiveKitToken,
  handleMissedCallCheck,
  handleRejectCall,
  handleStartCall,
  sweepExpiredRingingCalls,
} from "./callService";
import {
  getFirestoreDatabaseId,
  getLiveKitConfig,
  getPort,
} from "./config";
import { adminAuth } from "./firebase";

interface AuthedRequest extends Request {
  uid?: string;
}

const app = express();
app.use(express.json({ limit: "64kb" }));

app.get("/health", (_req: Request, res: Response) => {
  const lk = getLiveKitConfig();
  res.json({
    ok: true,
    mode: "spark-standalone",
    firestoreDatabaseId: getFirestoreDatabaseId(),
    livekitConfigured: Boolean(lk.apiKey && lk.apiSecret && lk.url),
  });
});

async function requireFirebaseUser(
  req: AuthedRequest,
  res: Response,
  next: NextFunction
): Promise<void> {
  try {
    const token = extractBearerToken(req.headers.authorization);
    if (!token) {
      res.status(401).json({
        error: {
          code: "unauthenticated",
          message: "Missing Authorization: Bearer <Firebase ID token>.",
        },
      });
      return;
    }
    const decoded = await adminAuth.verifyIdToken(token);
    req.uid = decoded.uid;
    next();
  } catch (err) {
    res.status(401).json({
      error: {
        code: "unauthenticated",
        message: "Invalid or expired Firebase authentication token.",
      },
    });
  }
}

function wrapHandler(
  fn: (uid: string, body: Record<string, unknown>) => Promise<unknown>
) {
  return async (req: AuthedRequest, res: Response): Promise<void> => {
    try {
      const uid = req.uid;
      if (!uid) {
        throw new CallApiError(401, "unauthenticated", "Authentication required.");
      }
      const body =
        req.body && typeof req.body === "object"
          ? (req.body as Record<string, unknown>)
          : {};
      const data = await fn(uid, body);
      res.json({ result: data });
    } catch (err) {
      if (err instanceof CallApiError) {
        res.status(err.httpStatus).json({
          error: { code: err.code, message: err.message },
        });
        return;
      }
      console.error("Unhandled call API error:", err);
      res.status(500).json({
        error: {
          code: "internal",
          message: err instanceof Error ? err.message : "Internal server error",
        },
      });
    }
  };
}

app.post("/api/calls/startCall", requireFirebaseUser, wrapHandler(handleStartCall));
app.post("/api/calls/acceptCall", requireFirebaseUser, wrapHandler(handleAcceptCall));
app.post("/api/calls/rejectCall", requireFirebaseUser, wrapHandler(handleRejectCall));
app.post(
  "/api/calls/getLiveKitToken",
  requireFirebaseUser,
  wrapHandler(handleGetLiveKitToken)
);
app.post("/api/calls/endCall", requireFirebaseUser, wrapHandler(handleEndCall));
app.post(
  "/api/calls/handleMissedCall",
  requireFirebaseUser,
  wrapHandler(handleMissedCallCheck)
);

const port = getPort();
app.listen(port, () => {
  console.log(`Postman Spark calling server listening on port ${port}`);
});

const sweepTimer = setInterval(() => {
  sweepExpiredRingingCalls().catch((err) => {
    console.warn("Ringing call sweep warning:", err);
  });
}, 30_000);
sweepTimer.unref();
