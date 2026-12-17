import {
  auth,
  db,
  rtdb,
  FUNCTIONS_US_CENTRAL,
  collection,
  doc,
  getDoc,
  getDocs,
  setDoc,
  addDoc,
  updateDoc,
  deleteDoc,
  onSnapshot,
  query,
  where,
  limit,
  increment,
  serverTimestamp,
  rtdbRef,
  rtdbGet,
  rtdbSet,
  rtdbOnValue
} from "./firebase-config.js";
import { getUserProfile, toMillis, uploadMediaBlob } from "./api.js";
import { resolveImageUrl } from "./media.js";

export const REPOST_EMOJIS = ["🔥", "😍", "😂", "👏", "❤️", "😮", "🎉", "💯"];

export async function callCloudFn(fnName, data = {}) {
  const user = auth.currentUser;
  if (!user) throw new Error("Please log in to continue.");
  const token = await user.getIdToken(false);
  const resp = await fetch(`${FUNCTIONS_US_CENTRAL}/${fnName}`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${token}`
    },
    body: JSON.stringify({ data })
  });
  const text = await resp.text();
  let json = {};
  try { json = JSON.parse(text); } catch {}
  if (!resp.ok) {
    throw new Error(json?.error?.message || `Action unavailable (${resp.status})`);
  }
  return json.result ?? json.data ?? json;
}

/**
 * Primary Web Upload Tier matching Android's ServerDriveUploadClient:
 * 1) Calls server Cloud Function `mintDriveUploadSession` (picks active Admin Google Drive from 100-account pool, no secrets in browser)
 * 2) Streams file directly via CORS PUT to Google Drive session URI
 * 3) Calls `finalizeDriveUploadPermission` to make file publicly readable
 * 4) Falls back to Firebase Storage if Cloud Function / Drive CORS blocks browser upload
 */
export async function uploadMediaSecureDriveOrStorage(fileBlob, folderPath = "posts/web", isVideo = false, onProgress = () => {}) {
  try {
    onProgress(8);
    const mimeType = fileBlob.type || (isVideo ? "video/mp4" : "image/jpeg");
    const ext = isVideo ? "mp4" : "jpg";
    const fileName = `si_web_${Date.now()}.${ext}`;
    const sess = await callCloudFn("mintDriveUploadSession", {
      fileName,
      mimeType,
      fileSizeBytes: Number(fileBlob.size || 0),
      origin: window.location.origin
    });
    if (sess?.sessionUri) {
      onProgress(22);
      const putResp = await fetch(sess.sessionUri, {
        method: "PUT",
        headers: { "Content-Type": mimeType },
        body: fileBlob
      });
      if (putResp.ok) {
        const meta = await putResp.json().catch(() => ({}));
        const fileId = meta.id;
        if (fileId) {
          onProgress(88);
          const fin = await callCloudFn("finalizeDriveUploadPermission", {
            fileId,
            isVideo,
            accountId: sess.accountId || ""
          }).catch(() => null);
          onProgress(100);
          return fin?.canonicalUrl || `https://drive.usercontent.google.com/download?id=${fileId}&export=download&confirm=t`;
        }
      }
    }
  } catch {}
  return uploadMediaBlob(fileBlob, folderPath, isVideo, onProgress);
}

// =========================================================================
// STORY INDEX & STORY SEEN (Real-Time Cross-Device Sync via RTDB + Firestore)
// =========================================================================
export function subscribeStoryIndexAndSeen(currentUid, onIndexMap, onSeenMap) {
  const idxRef = rtdbRef(rtdb, "storyIndex");
  const unsubIdx = rtdbOnValue(
    idxRef,
    (snap) => {
      const m = new Map();
      const val = snap.val() || {};
      for (const [ownerId, info] of Object.entries(val)) {
        if (info && typeof info === "object") {
          m.set(ownerId, {
            latestStoryAt: Number(info.latestStoryAt || 0),
            activeCount: Number(info.activeCount || 0),
            closeFriendsOnly: Boolean(info.closeFriendsOnly)
          });
        }
      }
      onIndexMap(m);
    },
    () => {}
  );

  let unsubSeen = () => {};
  if (currentUid) {
    const seenRef = rtdbRef(rtdb, `storySeen/${currentUid}`);
    unsubSeen = rtdbOnValue(
      seenRef,
      (snap) => {
        const m = new Map();
        const val = snap.val() || {};
        for (const [ownerId, ts] of Object.entries(val)) {
          m.set(ownerId, Number(ts || 0));
        }
        onSeenMap(m);
      },
      () => {}
    );
  }
  return () => {
    unsubIdx();
    unsubSeen();
  };
}

export async function markOwnerStorySeen(viewerUid, ownerUid, latestStoryAt = Date.now()) {
  if (!viewerUid || !ownerUid) return;
  try {
    await rtdbSet(rtdbRef(rtdb, `storySeen/${viewerUid}/${ownerUid}`), Number(latestStoryAt || Date.now()));
  } catch {}
}

// =========================================================================
// NOTES (60-char 24h Notes above Avatars on Profile & Inbox)
// =========================================================================
export function subscribeActiveNotes(callback) {
  return onSnapshot(
    query(collection(db, "notes"), limit(50)),
    (snap) => {
      const now = Date.now();
      const cutoff = now - 24 * 60 * 60 * 1000;
      const list = snap.docs
        .map((d) => ({ id: d.id, ...d.data(), createdAtMs: toMillis(d.data().createdAt) || Number(d.data().timestamp || 0) }))
        .filter((n) => n.text && (!n.createdAtMs || n.createdAtMs > cutoff));
      callback(list);
    },
    () => callback([])
  );
}

export async function saveUserNote(uid, { text, musicTrack = "", musicTrackArtist = "", audience = "mutuals" }) {
  if (!uid) throw new Error("Sign in to share a note.");
  const me = await getUserProfile(uid);
  const clean = String(text || "").trim().slice(0, 60);
  if (!clean) throw new Error("Note cannot be empty.");
  await setDoc(doc(db, "notes", uid), {
    userId: uid,
    username: me?.username || "user",
    avatarUrl: me?.avatarUrl || "",
    text: clean,
    musicTrack,
    musicTrackArtist,
    audience,
    timestamp: Date.now(),
    createdAt: serverTimestamp()
  });
}

export async function deleteUserNote(uid) {
  if (!uid) return;
  await deleteDoc(doc(db, "notes", uid)).catch(() => {});
}

// =========================================================================
// STRICT DB-DRIVEN REPOST FLOW
// =========================================================================
export async function getSavedRepostRecord(contentId, uid) {
  if (!contentId || !uid) return { isReposted: false, note: "" };
  try {
    const snap = await getDoc(doc(db, "users", uid, "reposts", contentId));
    if (!snap.exists()) return { isReposted: false, note: "" };
    const d = snap.data() || {};
    return { isReposted: true, note: String(d.note || d.thoughtNote || "") };
  } catch {
    return { isReposted: false, note: "" };
  }
}

export async function toggleStrictDbRepost({ contentId, ownerUid, contentType = "post", uid }) {
  if (!uid) throw new Error("Sign in first to repost.");
  const saved = await getSavedRepostRecord(contentId, uid);
  const ref = doc(db, "users", uid, "reposts", contentId);
  const postRef = doc(db, "posts", contentId);
  if (saved.isReposted) {
    await deleteDoc(ref);
    await updateDoc(postRef, { repostsCount: increment(-1) }).catch(() => {});
    return { action: "REMOVED", note: "" };
  }
  const randomEmoji = REPOST_EMOJIS[Math.floor(Math.random() * REPOST_EMOJIS.length)];
  const me = await getUserProfile(uid);
  await setDoc(ref, {
    contentId,
    ownerUid,
    contentType,
    note: randomEmoji,
    thoughtNote: randomEmoji,
    userId: uid,
    username: me?.username || "User",
    userAvatar: me?.avatarUrl || "",
    createdAt: Date.now(),
    timestamp: serverTimestamp()
  });
  await updateDoc(postRef, { repostsCount: increment(1) }).catch(() => {});
  return { action: "CREATED", note: randomEmoji };
}

export async function updateRepostNote(contentId, uid, note) {
  if (!uid || !contentId) return;
  await updateDoc(doc(db, "users", uid, "reposts", contentId), {
    note: String(note || "").slice(0, 80),
    thoughtNote: String(note || "").slice(0, 80)
  }).catch(() => {});
}

export async function fetchUserRepostIds(uid) {
  if (!uid) return new Map();
  try {
    const snap = await getDocs(query(collection(db, "users", uid, "reposts"), limit(80)));
    const m = new Map();
    snap.docs.forEach((d) => {
      const data = d.data() || {};
      m.set(d.id, String(data.note || data.thoughtNote || "🔥"));
    });
    return m;
  } catch {
    return new Map();
  }
}

// =========================================================================
// COINS, GIFTS, SPIN, LUCKY BOXES, CONVERSION & MONETIZATION
// =========================================================================
export async function sendSuperGiftWeb({ creatorId, coins, giftId, giftName, emoji, contentId, contentType = "POST" }) {
  return callCloudFn("sendGiftOrTip", {
    creatorId,
    coins,
    giftId,
    giftName,
    emoji,
    contentId,
    contentType,
    transactionId: `GIFT_WEB_${auth.currentUser?.uid || "u"}_${Date.now()}`
  });
}

export async function spinWheelWeb() {
  return callCloudFn("spinWheel", {});
}

export function subscribeSpinConfig(callback) {
  return onSnapshot(
    doc(db, "app_config", "pro_suite"),
    (snap) => {
      if (!snap.exists()) return callback(true);
      callback(snap.data()?.isSpinEnabled !== false);
    },
    () => callback(true)
  );
}

export function subscribeActiveLuckyBoxes(callback) {
  return onSnapshot(
    query(collection(db, "lucky_coin_boxes"), limit(20)),
    (snap) => {
      const list = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .filter((b) => Number(b.remainingCoins || 0) > 0 && b.status !== "FINISHED");
      callback(list);
    },
    () => callback([])
  );
}

export async function dropLuckyBoxWeb({ totalCoins, maxClaimants = 10, title = "Lucky Coin Drop 🎁" }) {
  return callCloudFn("dropLuckyBox", { totalCoins, maxClaimants, title });
}

export async function grabLuckyBoxWeb(boxId) {
  return callCloudFn("claimLuckyBox", { boxId });
}

export async function convertCoinsToInrWeb(coinsAmount) {
  return callCloudFn("walletConvertCurrency", {
    mode: "COINS_TO_INR",
    coinsAmount,
    amount: coinsAmount
  });
}

export async function convertInrToCoinsWeb(inrAmount) {
  return callCloudFn("walletConvertCurrency", {
    mode: "INR_TO_COINS",
    inrAmount,
    amount: inrAmount
  });
}

export async function saveBankOrUpiWeb(uid, { upiId, bankName, accountHolder, accountNumber, ifscCode }) {
  if (!uid) throw new Error("Sign in required.");
  await setDoc(doc(db, "users", uid), {
    creatorUpiId: String(upiId || "").trim(),
    bankName: String(bankName || "").trim(),
    bankAccountHolder: String(accountHolder || "").trim(),
    bankAccountNumber: String(accountNumber || "").trim(),
    bankIfscCode: String(ifscCode || "").trim().toUpperCase()
  }, { merge: true });
}

export async function applyMonetizationWeb(uid) {
  if (!uid) throw new Error("Sign in required.");
  await setDoc(doc(db, "users", uid), {
    monetizationRequested: true,
    monetizationStatus: "PENDING"
  }, { merge: true });
  await setDoc(doc(db, "monetization_requests", uid), {
    userId: uid,
    status: "PENDING",
    requestedAt: serverTimestamp()
  }, { merge: true }).catch(() => {});
}

export async function submitExclusiveOrderWeb({ contentId, creatorId, amountRupees, utrNumber }) {
  if (!auth.currentUser) throw new Error("Sign in required.");
  const uid = auth.currentUser.uid;
  const orderId = `EXC_WEB_${uid}_${contentId}_${Date.now()}`;
  await setDoc(doc(db, "exclusive_orders", orderId), {
    orderId,
    userId: uid,
    buyerId: uid,
    creatorId,
    contentId,
    amountRupees: Number(amountRupees || 19),
    utrNumber: String(utrNumber || "").trim(),
    status: "PENDING_ADMIN_APPROVAL",
    productType: "EXCLUSIVE_POST",
    createdAt: serverTimestamp()
  });
  return orderId;
}

// =========================================================================
// CHAT UPGRADES: TYPING, DELETE MESSAGE, VOICE NOTE, SPOILER, CALL HISTORY
// =========================================================================
export function subscribeTypingIndicator(chatPairId, peerUid, callback) {
  if (!chatPairId || !peerUid) return () => {};
  return rtdbOnValue(
    rtdbRef(rtdb, `typing/${chatPairId}/${peerUid}`),
    (snap) => callback(Boolean(snap.val())),
    () => callback(false)
  );
}

export async function setTypingIndicator(chatPairId, myUid, isTyping) {
  if (!chatPairId || !myUid) return;
  try {
    await rtdbSet(rtdbRef(rtdb, `typing/${chatPairId}/${myUid}`), isTyping ? Date.now() : false);
  } catch {}
}

export async function deleteChatMessageForMe(msgId, uid) {
  if (!msgId || !uid) return;
  try {
    const ref = doc(db, "chats", msgId);
    const snap = await getDoc(ref);
    const d = snap.data() || {};
    const prev = Array.isArray(d.deletedFor) ? d.deletedFor : [];
    await updateDoc(ref, { deletedFor: Array.from(new Set([...prev, uid])) });
  } catch {}
}

export async function sendRichChatMessage({ senderId, receiverId, message = "", mediaUrl = "", mediaType = "text", isSpoiler = false, sharedReelId = "", sharedPostId = "" }) {
  if (!senderId || !receiverId) throw new Error("Sign in to send messages.");
  const me = await getUserProfile(senderId);
  await addDoc(collection(db, "chats"), {
    senderId,
    receiverId,
    senderUsername: me?.username || "User",
    message: String(message || "").trim(),
    mediaUrl,
    mediaType,
    isSpoiler: Boolean(isSpoiler),
    sharedReelId: sharedReelId || "",
    sharedPostId: sharedPostId || "",
    status: "sent",
    timestamp: serverTimestamp()
  });
}

export function subscribeCallHistory(uid, callback) {
  if (!uid) return () => {};
  return rtdbOnValue(
    rtdbRef(rtdb, `call_history/${uid}`),
    (snap) => {
      const val = snap.val() || {};
      const rows = Object.entries(val).map(([id, v]) => ({ id, ...v })).sort((a, b) => Number(b.startedAt || 0) - Number(a.startedAt || 0));
      callback(rows);
    },
    () => callback([])
  );
}

export async function logCallRecord({ callerUid, calleeUid, callType = "voice", result = "completed", durationSec = 0 }) {
  if (!callerUid || !calleeUid) return;
  const caller = await getUserProfile(callerUid);
  const callee = await getUserProfile(calleeUid);
  const now = Date.now();
  const id = `call_${now}`;
  await rtdbSet(rtdbRef(rtdb, `call_history/${callerUid}/${id}`), {
    peerId: calleeUid,
    peerUsername: callee?.username || "User",
    peerAvatar: callee?.avatarUrl || "",
    direction: "outgoing",
    callType,
    result,
    durationSec,
    startedAt: now
  }).catch(() => {});
  await rtdbSet(rtdbRef(rtdb, `call_history/${calleeUid}/${id}`), {
    peerId: callerUid,
    peerUsername: caller?.username || "User",
    peerAvatar: caller?.avatarUrl || "",
    direction: "incoming",
    callType,
    result,
    durationSec,
    startedAt: now
  }).catch(() => {});
}

// =========================================================================
// STORE, LEADERBOARD, BRAND COLLABS, BROADCAST CHANNELS & ADMIN PANEL
// =========================================================================
export async function fetchStoreProducts() {
  try {
    const snap = await getDocs(query(collection(db, "products"), limit(40)));
    return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
  } catch {
    return [];
  }
}

export async function fetchLeaderboardCreators() {
  try {
    const snap = await getDocs(query(collection(db, "users"), limit(50)));
    return snap.docs
      .map((d) => ({ id: d.id, ...d.data(), followerCount: Number(d.data().followerCount || d.data().followersCount || 0) }))
      .filter((u) => !u.isBanned && !u.isDeactivated)
      .sort((a, b) => (b.followerCount + Number(b.coins || 0)) - (a.followerCount + Number(a.coins || 0)))
      .slice(0, 25);
  } catch {
    return [];
  }
}

export async function fetchAdminPendingWithdrawals() {
  const snap = await getDocs(query(collection(db, "withdrawals"), limit(50)));
  return snap.docs.map((d) => ({ id: d.id, ...d.data() })).sort((a, b) => Number(b.timestamp || 0) - Number(a.timestamp || 0));
}

export async function fetchAdminDrivePool() {
  const snap = await getDocs(query(collection(db, "admin_drive_accounts"), limit(100)));
  return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
}
