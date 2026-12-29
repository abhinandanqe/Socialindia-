"use strict";

const crypto = require("crypto");

/**
 * Generates an official ZEGOCLOUD Token04 string using Node's built-in crypto.
 * Never hardcode ZEGO_SERVER_SECRET — pass it from environment variables only.
 *
 * Binary layout before base64:
 *   8 bytes int64 BE  expire timestamp (unix seconds)
 *   2 bytes uint16 BE iv length (16)
 *   16 bytes          random ASCII/byte IV
 *   2 bytes uint16 BE ciphertext length
 *   N bytes           AES-{128|192|256}-CBC ciphertext of JSON payload (PKCS7 padded)
 */
function generateToken04(appId, userId, serverSecret, effectiveTimeInSeconds = 3600, payload = "") {
  const numericAppId = Number(appId);
  if (!Number.isInteger(numericAppId) || numericAppId <= 0) {
    throw new Error("Invalid ZEGO appId");
  }
  if (!userId || typeof userId !== "string" || userId.length > 64) {
    throw new Error("Invalid ZEGO userId");
  }
  const secret = String(serverSecret || "").trim();
  const keyLen = Buffer.byteLength(secret, "utf8");
  if (![16, 24, 32].includes(keyLen)) {
    throw new Error("ZEGO_SERVER_SECRET must be 16, 24, or 32 bytes long");
  }
  const ttl = Number(effectiveTimeInSeconds);
  if (!Number.isFinite(ttl) || ttl <= 0 || ttl > 86400) {
    throw new Error("effectiveTimeInSeconds must be between 1 and 86400");
  }

  const createTime = Math.floor(Date.now() / 1000);
  const expire = createTime + Math.floor(ttl);
  const nonce = crypto.randomInt(-2147483648, 2147483647);

  const tokenInfo = {
    app_id: numericAppId,
    user_id: userId,
    nonce,
    ctime: createTime,
    expire,
    payload: typeof payload === "string" ? payload : JSON.stringify(payload || {}),
  };

  const plaintext = JSON.stringify(tokenInfo);
  const iv = crypto.randomBytes(16).toString("hex").slice(0, 16); // 16 ASCII bytes
  const algo = keyLen === 16 ? "aes-128-cbc" : keyLen === 24 ? "aes-192-cbc" : "aes-256-cbc";
  const cipher = crypto.createCipheriv(algo, Buffer.from(secret, "utf8"), Buffer.from(iv, "utf8"));
  const encrypted = Buffer.concat([cipher.update(plaintext, "utf8"), cipher.final()]);

  const b1 = Buffer.alloc(8);
  b1.writeBigInt64BE(BigInt(expire), 0);
  const b2 = Buffer.alloc(2);
  b2.writeUInt16BE(Buffer.byteLength(iv, "utf8"), 0);
  const b3 = Buffer.alloc(2);
  b3.writeUInt16BE(encrypted.length, 0);

  const packed = Buffer.concat([b1, b2, Buffer.from(iv, "utf8"), b3, encrypted]);
  return {
    token: "04" + packed.toString("base64"),
    appId: numericAppId,
    userId,
    expireAt: expire * 1000,
  };
}

/**
 * Builds ZEGOCLOUD room-level Token04 payload granting login + publish privileges.
 */
function buildRoomTokenPayload(roomId, { canPublish = false, canLogin = true } = {}) {
  const safeRoomId = String(roomId || "").trim();
  if (!safeRoomId) return "";
  return JSON.stringify({
    room_id: safeRoomId,
    privilege: {
      1: canLogin ? 1 : 0, // login room
      2: canPublish ? 1 : 0, // publish stream
    },
    stream_id_list: null,
  });
}

/**
 * Verifies a ZEGOCLOUD webhook callback signature:
 *   sha256(sort([secret, timestamp, nonce]).join("")) === signature
 */
function verifyZegoCallbackSignature({ signature, timestamp, nonce, callbackSecret }) {
  const secret = String(callbackSecret || "").trim();
  if (!secret || !signature || !timestamp || !nonce) return false;
  const raw = [secret, String(timestamp), String(nonce)].sort().join("");
  const expected = crypto.createHash("sha256").update(raw, "utf8").digest("hex");
  const actual = String(signature).trim().toLowerCase();
  if (expected.length !== actual.length) return false;
  return crypto.timingSafeEqual(Buffer.from(expected, "utf8"), Buffer.from(actual, "utf8"));
}

module.exports = {
  generateToken04,
  buildRoomTokenPayload,
  verifyZegoCallbackSignature,
};
