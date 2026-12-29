"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("crypto");
const {
  generateToken04,
  buildRoomTokenPayload,
  verifyZegoCallbackSignature,
} = require("./zegoToken");

const TEST_SECRET_32 = "0123456789abcdef0123456789abcdef";

test("generateToken04 returns valid 04-prefixed decryptable token", () => {
  const payload = buildRoomTokenPayload("room_alpha", { canLogin: true, canPublish: true });
  const out = generateToken04(145426235, "social_u123", TEST_SECRET_32, 3600, payload);

  assert.equal(out.appId, 145426235);
  assert.equal(out.userId, "social_u123");
  assert.ok(out.token.startsWith("04"));

  const raw = Buffer.from(out.token.slice(2), "base64");
  const expire = Number(raw.readBigInt64BE(0));
  const ivLen = raw.readUInt16BE(8);
  const iv = raw.subarray(10, 10 + ivLen);
  const ctLen = raw.readUInt16BE(10 + ivLen);
  const ct = raw.subarray(12 + ivLen, 12 + ivLen + ctLen);

  assert.equal(ivLen, 16);
  const decipher = crypto.createDecipheriv("aes-256-cbc", Buffer.from(TEST_SECRET_32, "utf8"), iv);
  const decrypted = Buffer.concat([decipher.update(ct), decipher.final()]).toString("utf8");
  const parsed = JSON.parse(decrypted);

  assert.equal(parsed.app_id, 145426235);
  assert.equal(parsed.user_id, "social_u123");
  assert.equal(parsed.expire, expire);
  const inner = JSON.parse(parsed.payload);
  assert.equal(inner.room_id, "room_alpha");
  assert.equal(inner.privilege["1"], 1);
  assert.equal(inner.privilege["2"], 1);
});

test("generateToken04 rejects bad secrets and invalid inputs", () => {
  assert.throws(() => generateToken04(0, "u1", TEST_SECRET_32));
  assert.throws(() => generateToken04(145426235, "", TEST_SECRET_32));
  assert.throws(() => generateToken04(145426235, "u1", "too-short"));
  assert.throws(() => generateToken04(145426235, "u1", TEST_SECRET_32, 999999));
});

test("buildRoomTokenPayload restricts publish for viewers", () => {
  const viewerPayload = JSON.parse(buildRoomTokenPayload("live_99", { canLogin: true, canPublish: false }));
  assert.equal(viewerPayload.room_id, "live_99");
  assert.equal(viewerPayload.privilege["1"], 1);
  assert.equal(viewerPayload.privilege["2"], 0);
});

test("verifyZegoCallbackSignature validates SHA-256 sorted signature safely", () => {
  const secret = "test_cb_secret_32_chars_padding!";
  const ts = "1735452000";
  const nonce = "987654";
  const sig = crypto.createHash("sha256").update([secret, ts, nonce].sort().join("")).digest("hex");

  assert.equal(verifyZegoCallbackSignature({ signature: sig, timestamp: ts, nonce, callbackSecret: secret }), true);
  assert.equal(verifyZegoCallbackSignature({ signature: "deadbeef", timestamp: ts, nonce, callbackSecret: secret }), false);
  assert.equal(verifyZegoCallbackSignature({ signature: sig, timestamp: ts, nonce, callbackSecret: "" }), false);
});
