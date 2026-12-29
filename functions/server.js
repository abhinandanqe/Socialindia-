/**
 * Social India — Free (₹0) Standalone Wallet & Gift HTTPS Server
 *
 * Reuses the exact tested `walletSecurity.js` handlers with Firebase Admin SDK,
 * so Super Gifts, Tips, Lucky Coin Boxes, Wallet Conversion, Withdrawals,
 * Referrals, Cosmetics, and Admin Wallet controls work WITHOUT requiring
 * Firebase Blaze / Cloud Functions billing.
 *
 * Deploy on Render.com (Free Tier), Railway, Fly.io, or any Node 20 host.
 * Required Environment Variable:
 *   FIREBASE_SERVICE_ACCOUNT_JSON  — full JSON contents of a Firebase Service Account key
 * Optional Environment Variable:
 *   PORT                           — HTTP port (Render sets this automatically; default 8080)
 *   ALLOWED_ORIGINS                — comma-separated CORS origins (default "*")
 */

"use strict";

const http = require("http");
const admin = require("firebase-admin");
const { createWalletSecurityHandlers } = require("./walletSecurity");

const PORT = Number(process.env.PORT || 8080);
const MAX_BODY_BYTES = 64 * 1024;
const ALLOWED_ORIGINS = (process.env.ALLOWED_ORIGINS || "*")
  .split(",")
  .map((s) => s.trim())
  .filter(Boolean);

function initFirebaseAdmin() {
  if (admin.apps.length > 0) return admin.app();

  const rawJson = (process.env.FIREBASE_SERVICE_ACCOUNT_JSON || "").trim();
  if (rawJson) {
    let parsed;
    try {
      parsed = JSON.parse(rawJson);
    } catch (e) {
      throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON is not valid JSON: " + e.message);
    }
    return admin.initializeApp({
      credential: admin.credential.cert(parsed),
      projectId: parsed.project_id || process.env.GOOGLE_CLOUD_PROJECT || "socialindia-2cdf0",
    });
  }

  // Fallback for hosts with GOOGLE_APPLICATION_CREDENTIALS file path
  return admin.initializeApp({
    credential: admin.credential.applicationDefault(),
    projectId: process.env.GOOGLE_CLOUD_PROJECT || "socialindia-2cdf0",
  });
}

const app = initFirebaseAdmin();
const db = admin.firestore(app);
const handlers = createWalletSecurityHandlers({ db });

const FUNCTION_MAP = {
  walletConvertCurrency: "convertCurrency",
  requestWithdrawal: "requestWithdrawal",
  adminProcessWithdrawal: "adminProcessWithdrawal",
  spinWheel: "spinWheel",
  adminSetSpinEnabled: "adminSetSpinEnabled",
  claimDailyCheckIn: "claimDailyCheckIn",
  sendGiftOrTip: "sendGiftOrTip",
  redeemReferralCode: "redeemReferralCode",
  claimReferralMilestone: "claimReferralMilestone",
  claimLeaderboardBonus: "claimLeaderboardBonus",
  purchaseCosmetic: "purchaseCosmetic",
  dropLuckyBox: "dropLuckyBox",
  claimLuckyBox: "claimLuckyBox",
  adminAdjustWallet: "adminAdjustWallet",
  adminToggleWalletLock: "adminToggleWalletLock",
  adminApproveDepositOrder: "adminApproveDepositOrder",
  adminRejectDepositOrder: "adminRejectDepositOrder",
  adminScanWrongBalances: "adminScanWrongBalances",
};

const {
  generateToken04,
  buildRoomTokenPayload,
  verifyZegoCallbackSignature,
} = require("./zegoToken");

const DEFAULT_ZEGO_APP_ID = Number(process.env.ZEGO_APP_ID || 145426235);

function mapErrorStatus(code) {
  switch (String(code || "").toLowerCase()) {
    case "unauthenticated":
      return 401;
    case "permission-denied":
      return 403;
    case "invalid-argument":
      return 400;
    case "not-found":
      return 404;
    case "already-exists":
      return 409;
    case "failed-precondition":
      return 412;
    case "resource-exhausted":
      return 429;
    default:
      return 500;
  }
}

function setCorsHeaders(req, res) {
  const origin = req.headers.origin || "*";
  if (ALLOWED_ORIGINS.includes("*")) {
    res.setHeader("Access-Control-Allow-Origin", "*");
  } else if (ALLOWED_ORIGINS.includes(origin)) {
    res.setHeader("Access-Control-Allow-Origin", origin);
    res.setHeader("Vary", "Origin");
  }
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type, Authorization");
}

function sendJson(res, statusCode, body) {
  const payload = JSON.stringify(body);
  res.writeHead(statusCode, {
    "Content-Type": "application/json; charset=utf-8",
    "Content-Length": Buffer.byteLength(payload),
    "X-Content-Type-Options": "nosniff",
  });
  res.end(payload);
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let total = 0;
    const chunks = [];
    req.on("data", (chunk) => {
      total += chunk.length;
      if (total > MAX_BODY_BYTES) {
        reject(Object.assign(new Error("Request body too large"), { code: "invalid-argument" }));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => {
      const raw = Buffer.concat(chunks).toString("utf8").trim();
      if (!raw) {
        resolve({});
        return;
      }
      try {
        const parsed = JSON.parse(raw);
        // Accept both raw payload {...} and Firebase-callable envelope { data: {...} }
        const data = parsed && typeof parsed === "object" && parsed.data && typeof parsed.data === "object"
          ? parsed.data
          : parsed;
        resolve(data && typeof data === "object" ? data : {});
      } catch (e) {
        reject(Object.assign(new Error("Invalid JSON body"), { code: "invalid-argument" }));
      }
    });
    req.on("error", reject);
  });
}

const server = http.createServer(async (req, res) => {
  setCorsHeaders(req, res);

  if (req.method === "OPTIONS") {
    res.writeHead(204);
    res.end();
    return;
  }

  const reqUrl = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);
  const path = reqUrl.pathname.replace(/\/+$/, "") || "/";

  if (req.method === "GET" && (path === "/" || path === "/health")) {
    sendJson(res, 200, {
      ok: true,
      service: "social-india-wallet-server",
      projectId: app.options.projectId || "socialindia-2cdf0",
      zegoTokenConfigured: Boolean((process.env.ZEGO_SERVER_SECRET || "").trim()),
      endpoints: [...Object.keys(FUNCTION_MAP), "zego/token", "zego/callback"],
    });
    return;
  }

  if (req.method !== "POST" || !path.startsWith("/api/")) {
    sendJson(res, 404, { error: { code: "not-found", message: "Endpoint not found" } });
    return;
  }

  const fnName = path.slice("/api/".length).trim();

  // ZEGOCLOUD Webhook Callback (signature-verified via ZEGO_CALLBACK_SECRET)
  if (fnName === "zego/callback") {
    try {
      const data = await readJsonBody(req);
      const cbSecret = (process.env.ZEGO_CALLBACK_SECRET || "").trim();
      if (!cbSecret) {
        sendJson(res, 503, { error: { code: "unavailable", message: "ZEGO_CALLBACK_SECRET not configured" } });
        return;
      }
      const ok = verifyZegoCallbackSignature({
        signature: data.signature || reqUrl.searchParams.get("signature"),
        timestamp: data.timestamp || reqUrl.searchParams.get("timestamp"),
        nonce: data.nonce || reqUrl.searchParams.get("nonce"),
        callbackSecret: cbSecret,
      });
      if (!ok) {
        sendJson(res, 401, { error: { code: "unauthenticated", message: "Invalid ZEGO callback signature" } });
        return;
      }
      console.log(`[zego-callback] event=${data.event || "unknown"} room=${data.room_id || ""}`);
      sendJson(res, 200, { code: 0, message: "ok" });
      return;
    } catch (err) {
      sendJson(res, mapErrorStatus(err?.code), { error: { code: "CALLBACK_ERROR", message: err?.message || "Invalid callback" } });
      return;
    }
  }

  // ZEGOCLOUD Short-Lived Token04 Endpoint (requires valid Firebase ID token)
  if (fnName === "zego/token") {
    try {
      const authHeader = String(req.headers.authorization || "");
      if (!authHeader.startsWith("Bearer ")) {
        sendJson(res, 401, { error: { code: "unauthenticated", message: "Missing Firebase ID token" } });
        return;
      }
      const idToken = authHeader.slice("Bearer ".length).trim();
      const decodedToken = await admin.auth(app).verifyIdToken(idToken);
      const serverSecret = (process.env.ZEGO_SERVER_SECRET || "").trim();
      if (!serverSecret) {
        sendJson(res, 503, {
          error: {
            code: "FAILED_PRECONDITION",
            message: "ZEGO_SERVER_SECRET is not configured on the server yet.",
          },
        });
        return;
      }
      const data = await readJsonBody(req);
      const requestedUserId = String(data.userId || "").trim();
      const expectedUserId = `social_${decodedToken.uid}`;
      const zegoUserId = requestedUserId && requestedUserId.includes(decodedToken.uid)
        ? requestedUserId.slice(0, 64)
        : expectedUserId.slice(0, 64);
      const roomId = String(data.roomId || "").trim();
      const canPublish = data.canPublish !== false;
      const ttl = Math.min(Math.max(Number(data.effectiveTimeSeconds || 3600), 60), 14400);
      const payload = roomId ? buildRoomTokenPayload(roomId, { canLogin: true, canPublish }) : "";
      const result = generateToken04(DEFAULT_ZEGO_APP_ID, zegoUserId, serverSecret, ttl, payload);
      sendJson(res, 200, { data: result });
      return;
    } catch (err) {
      const code = err?.code || "internal";
      console.warn(`[zego-token] failed (${code}): ${err?.message}`);
      sendJson(res, mapErrorStatus(code), {
        error: { code: String(code).toUpperCase().replace(/-/g, "_"), message: err?.message || "Token generation failed" },
      });
      return;
    }
  }

  const handlerKey = FUNCTION_MAP[fnName];
  if (!handlerKey || typeof handlers[handlerKey] !== "function") {
    sendJson(res, 404, { error: { code: "not-found", message: `Unknown function: ${fnName}` } });
    return;
  }

  try {
    const authHeader = String(req.headers.authorization || "");
    if (!authHeader.startsWith("Bearer ")) {
      sendJson(res, 401, {
        error: { code: "unauthenticated", message: "Missing Firebase ID token" },
      });
      return;
    }
    const idToken = authHeader.slice("Bearer ".length).trim();
    if (!idToken) {
      sendJson(res, 401, {
        error: { code: "unauthenticated", message: "Empty Firebase ID token" },
      });
      return;
    }

    const decodedToken = await admin.auth(app).verifyIdToken(idToken);
    const data = await readJsonBody(req);
    const context = {
      auth: {
        uid: decodedToken.uid,
        token: decodedToken,
      },
    };

    const result = await handlers[handlerKey](data, context);
    sendJson(res, 200, { data: result });
  } catch (err) {
    const code = err?.code || "internal";
    const status = mapErrorStatus(code);
    const message =
      err?.message || "Server error while processing wallet request";
    console.warn(`[wallet-server] ${fnName} failed (${code}): ${message}`);
    sendJson(res, status, {
      error: {
        code: String(code).toUpperCase().replace(/-/g, "_"),
        message,
      },
    });
  }
});

if (require.main === module) {
  server.listen(PORT, "0.0.0.0", () => {
    console.log(
      `[wallet-server] Listening on :${PORT} for project ${app.options.projectId || "socialindia-2cdf0"}`
    );
  });
}

module.exports = { server, FUNCTION_MAP };
