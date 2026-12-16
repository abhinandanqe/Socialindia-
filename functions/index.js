const functions = require("firebase-functions");
const admin = require("firebase-admin");
const crypto = require("crypto");
admin.initializeApp();

const {
  createWalletSecurityHandlers,
  ADMIN_ALLOWLIST_EMAIL,
} = require("./walletSecurity");

const APPROVAL_WINDOW_MS = 48 * 60 * 60 * 1000;

async function verifyRazorpayPaymentViaApi(paymentId, orderId, expectedAmountInr) {
  const keyId = process.env.RAZORPAY_KEY_ID || "";
  const keySecret = process.env.RAZORPAY_KEY_SECRET || "";
  if (!keyId || !keySecret || !paymentId) {
    return { verified: false, reason: "Razorpay server credentials not configured" };
  }
  const authHeader = "Basic " + Buffer.from(`${keyId}:${keySecret}`).toString("base64");
  const resp = await fetch(`https://api.razorpay.com/v1/payments/${encodeURIComponent(paymentId)}`, {
    method: "GET",
    headers: { Authorization: authHeader },
  });
  if (!resp.ok) {
    return { verified: false, reason: `Razorpay payment lookup failed (${resp.status})` };
  }
  const payment = await resp.json();
  const statusOk = payment.status === "captured" || payment.status === "authorized";
  const amountPaiseOk = (Number(payment.amount) || 0) >= Math.round(expectedAmountInr * 100);
  const orderOk = !orderId || !payment.order_id || payment.order_id === orderId;
  return {
    verified: statusOk && amountPaiseOk && orderOk,
    amountInr: (Number(payment.amount) || 0) / 100,
    method: payment.method || "UPI_RAZORPAY",
    reason: statusOk ? "OK" : `Unexpected payment status: ${payment.status}`,
  };
}

async function isAdminCaller(db, auth) {
  if (!auth || !auth.uid) return false;
  if (auth.token && auth.token.admin === true) {
    return true;
  }
  if (
    auth.token &&
    auth.token.email_verified === true &&
    String(auth.token.email || "").trim().toLowerCase() === ADMIN_ALLOWLIST_EMAIL
  ) {
    return true;
  }
  const callerDoc = await db.collection("users").doc(auth.uid).get();
  return (
    callerDoc.exists &&
    (callerDoc.data().isAdmin === true || callerDoc.data().role === "admin")
  );
}

function mapToHttpsError(err) {
  if (err instanceof functions.https.HttpsError) return err;
  const code = err && typeof err.code === "string" ? err.code : "internal";
  const validCodes = new Set([
    "invalid-argument",
    "failed-precondition",
    "unauthenticated",
    "permission-denied",
    "not-found",
    "already-exists",
    "internal",
  ]);
  return new functions.https.HttpsError(
    validCodes.has(code) ? code : "internal",
    err && err.message ? err.message : "Server error"
  );
}

function wrapSecureCallable(handlerName) {
  return functions.https.onCall(async (data, context) => {
    const db = admin.firestore();
    const handlers = createWalletSecurityHandlers({ db });
    try {
      return await handlers[handlerName](data || {}, context);
    } catch (err) {
      throw mapToHttpsError(err);
    }
  });
}

async function getAuthoritativeContentMeta(db, contentId, requestedType = "POST") {
  const upperType = String(requestedType || "POST").toUpperCase();
  const primaryCol = upperType === "STORY" ? "stories" : "posts";
  const secondaryCol = primaryCol === "stories" ? "posts" : "stories";

  let docSnap = await db.collection(primaryCol).doc(contentId).get();
  let resolvedType = upperType === "STORY" ? "STORY" : "POST";
  if (!docSnap.exists) {
    docSnap = await db.collection(secondaryCol).doc(contentId).get();
    if (docSnap.exists) {
      resolvedType = secondaryCol === "stories" ? "STORY" : "POST";
    }
  }
  if (!docSnap.exists) {
    throw new functions.https.HttpsError("not-found", "Exclusive content not found");
  }
  const data = docSnap.data() || {};
  const mediaType = String(data.mediaType || "").toUpperCase();
  if (resolvedType === "POST" && (mediaType === "REEL" || mediaType === "VIDEO")) {
    resolvedType = "REEL";
  }
  const isPaid =
    data.isExclusive === true ||
    data.isExclusiveContent === true ||
    data.isPaidPost === true ||
    data.isExclusiveStory === true;
  const priceInr = Number(
    data.postUnlockPrice ?? data.exclusivePrice ?? data.unlockPrice ?? 0
  );
  if (!isPaid || !Number.isFinite(priceInr) || priceInr < 10) {
    throw new functions.https.HttpsError(
      "failed-precondition",
      "Content is not configured for paid unlock"
    );
  }
  const creatorId = String(data.userId || data.creatorId || "").trim();
  if (!creatorId) {
    throw new functions.https.HttpsError("failed-precondition", "Creator missing on content");
  }
  return {
    contentId,
    contentType: resolvedType,
    creatorId,
    priceInr,
    title: String(data.caption || data.description || data.teaserCaption || ""),
    teaserCaption: String(data.teaserCaption || data.textOverlay || data.caption || ""),
    blurredThumbnailUrl: String(data.blurredThumbnailUrl || data.thumbnailUrl || ""),
  };
}

/**
 * Grants immediate & permanent buyer unlock while placing creator net payout
 * into Admin Pending (`adminPayoutStatus = "pending"`, Creator `pendingBalance`).
 */
async function grantImmediateExclusivePurchase({
  buyerId,
  creatorId,
  contentId,
  contentType = "POST",
  amountInr,
  paymentId,
  paymentMethod = "UPI_RAZORPAY",
  paymentMode = "LIVE",
  title = "",
  teaserCaption = "",
  blurredThumbnailUrl = "",
  creatorUsername = "",
  creatorAvatar = "",
  debitBuyerWallet = false,
}) {
  const db = admin.firestore();
  const deterministicId = `${buyerId}_${contentId}`;
  const settingsSnap = await db.collection("admin_settings").doc("monetization_settings").get();
  const commissionPct = Math.min(
    50,
    Math.max(0, settingsSnap.exists ? (settingsSnap.data().exclusiveCommissionPct ?? 15) : 15)
  );
  const commissionAmount = (amountInr * commissionPct) / 100;
  const creatorNetAmount = Math.max(0, amountInr - commissionAmount);
  const now = Date.now();
  const expiresAt = now + APPROVAL_WINDOW_MS;

  let outcome = {
    unlocked: true,
    status: "approved",
    adminPayoutStatus: "pending",
    purchaseId: deterministicId,
    amountInr,
    creatorNetAmount,
  };

  await db.runTransaction(async (txn) => {
    const entRef = db.collection("content_entitlements").doc(deterministicId);
    const pRef = db.collection("exclusive_purchases").doc(deterministicId);
    const entSnap = await txn.get(entRef);
    const pSnap = await txn.get(pRef);

    if (
      entSnap.exists &&
      entSnap.data().active === true &&
      pSnap.exists &&
      (pSnap.data().status === "approved" || pSnap.data().status === "COMPLETED")
    ) {
      outcome = {
        unlocked: true,
        alreadyOwned: true,
        status: pSnap.data().status,
        adminPayoutStatus: pSnap.data().adminPayoutStatus || "pending",
        purchaseId: deterministicId,
        amountInr,
      };
      return;
    }

    const buyerRef = db.collection("users").doc(buyerId);
    const buyerWalletRef = db.collection("wallets").doc(buyerId);
    const creatorRef = db.collection("users").doc(creatorId);
    const creatorWalletRef = db.collection("wallets").doc(creatorId);

    const buyerSnap = await txn.get(buyerRef);
    const buyerWalletSnap = await txn.get(buyerWalletRef);
    const creatorSnap = await txn.get(creatorRef);
    const creatorWalletSnap = await txn.get(creatorWalletRef);

    if (debitBuyerWallet) {
      const userBal = buyerSnap.exists ? Number(buyerSnap.data().walletBalance || 0) : 0;
      const walletBal = buyerWalletSnap.exists
        ? Number(buyerWalletSnap.data().availableBalance || 0)
        : userBal;
      const currentBuyerBal = Math.max(userBal, walletBal);
      if (currentBuyerBal < amountInr) {
        throw new functions.https.HttpsError(
          "failed-precondition",
          `Insufficient wallet balance: ₹${currentBuyerBal.toFixed(2)} available, ₹${amountInr.toFixed(2)} required`
        );
      }
      const nextBuyerBal = Math.max(0, currentBuyerBal - amountInr);
      if (buyerSnap.exists) {
        txn.update(buyerRef, { walletBalance: nextBuyerBal });
      }
      txn.set(
        buyerWalletRef,
        {
          userId: buyerId,
          availableBalance: nextBuyerBal,
          pendingBalance: buyerWalletSnap.exists ? Number(buyerWalletSnap.data().pendingBalance || 0) : 0,
          currency: "INR",
          updatedAt: now,
        },
        { merge: true }
      );
    }

    const buyerName =
      (buyerSnap.exists && (buyerSnap.data().username || buyerSnap.data().displayName)) || "A fan";
    const buyerAvatar =
      (buyerSnap.exists && (buyerSnap.data().avatarUrl || buyerSnap.data().profilePicUrl)) || "";
    const resolvedCreatorName =
      creatorUsername ||
      (creatorSnap.exists && (creatorSnap.data().username || creatorSnap.data().displayName)) ||
      "Creator";
    const resolvedCreatorAvatar =
      creatorAvatar || (creatorSnap.exists && (creatorSnap.data().avatarUrl || creatorSnap.data().profilePicUrl)) || "";

    txn.set(
      entRef,
      {
        entitlementId: deterministicId,
        userId: buyerId,
        creatorId,
        contentId,
        contentType: contentType.toUpperCase(),
        entitlementType: "EXCLUSIVE_UNLOCK",
        active: true, // Buyer unlocks immediately upon exact payment verification
        amountPaid: amountInr,
        validUntil: -1,
        orderId: paymentId,
        grantedAt: now,
      },
      { merge: true }
    );

    txn.set(
      pRef,
      {
        id: deterministicId,
        buyerId,
        buyerUsername: buyerName,
        buyerAvatar,
        creatorId,
        creatorUsername: resolvedCreatorName,
        creatorAvatar: resolvedCreatorAvatar,
        contentId,
        contentType: contentType.toUpperCase(),
        title,
        teaserCaption,
        blurredThumbnailUrl,
        amount: amountInr,
        platformCommissionPct: commissionPct,
        platformCommissionAmount: commissionAmount,
        creatorNetAmount,
        status: "approved", // Immediate buyer unlock
        adminPayoutStatus: "pending", // Held in Admin Pending until Admin Approve / Reject
        paymentVerified: true,
        paymentMethod,
        paymentMode,
        transactionRef: paymentId,
        timestamp: now,
        approvedAt: now,
        expiresAt,
      },
      { merge: true }
    );

    if (creatorSnap.exists) {
      txn.update(creatorRef, {
        pendingBalance: admin.firestore.FieldValue.increment(creatorNetAmount),
      });
    }

    if (creatorWalletSnap.exists) {
      txn.update(creatorWalletRef, {
        pendingBalance: admin.firestore.FieldValue.increment(creatorNetAmount),
        updatedAt: now,
      });
    } else {
      const curAvailable = creatorSnap.exists ? Number(creatorSnap.data().walletBalance || 0) : 0;
      const curCoins = creatorSnap.exists ? Number(creatorSnap.data().coins || 0) : 0;
      txn.set(creatorWalletRef, {
        userId: creatorId,
        availableBalance: curAvailable,
        pendingBalance: creatorNetAmount,
        coinsBalance: curCoins,
        currency: "INR",
        updatedAt: now,
      });
    }

    const buyerTxnDocId = `EX_BUY_${paymentId}_${now}`;
    txn.set(db.collection("wallet_transactions").doc(buyerTxnDocId), {
      id: buyerTxnDocId,
      userId: buyerId,
      counterpartyId: creatorId,
      contentId,
      purchaseId: deterministicId,
      type: "EXCLUSIVE_PAYMENT",
      direction: "DEBIT",
      amount: amountInr,
      grossAmount: amountInr,
      status: "approved",
      adminPayoutStatus: "pending",
      description: `Unlocked @${resolvedCreatorName}'s ${contentType.toLowerCase()} (₹${Math.round(amountInr)})`,
      timestamp: now,
    });

    const creatorTxnDocId = `EX_PEND_${paymentId}_${now}`;
    txn.set(db.collection("wallet_transactions").doc(creatorTxnDocId), {
      id: creatorTxnDocId,
      userId: creatorId,
      counterpartyId: buyerId,
      contentId,
      purchaseId: deterministicId,
      type: "EXCLUSIVE_PENDING",
      direction: "CREDIT_PENDING",
      amount: creatorNetAmount,
      grossAmount: amountInr,
      status: "pending",
      adminPayoutStatus: "pending",
      description: `Pending Admin approval for @${buyerName}'s unlock (₹${Math.round(amountInr)})`,
      timestamp: now,
    });

    const creatorNotifRef = db.collection("users").doc(creatorId).collection("notifications").doc();
    const creatorMsg = `@${buyerName} paid ₹${Math.round(amountInr)} to unlock your content. Net ₹${creatorNetAmount.toFixed(0)} is Pending Admin review.`;
    txn.set(creatorNotifRef, {
      id: creatorNotifRef.id,
      recipientUid: creatorId,
      type: "exclusive_pending_admin",
      title: "New Exclusive Unlock (Admin Pending)",
      message: creatorMsg,
      text: creatorMsg,
      actorUid: buyerId,
      actorId: buyerId,
      actorUsername: buyerName,
      senderId: buyerId,
      targetId: contentId,
      targetType: contentType.toLowerCase(),
      postId: contentId,
      contentType: contentType.toUpperCase(),
      deepLink: "wallet",
      createdAt: now,
      timestamp: now,
      read: false,
      isRead: false,
    });

    const buyerNotifRef = db.collection("users").doc(buyerId).collection("notifications").doc();
    const buyerMsg = `Unlocked @${resolvedCreatorName}'s exclusive ${contentType.toLowerCase()} for ₹${Math.round(amountInr)}.`;
    txn.set(buyerNotifRef, {
      id: buyerNotifRef.id,
      recipientUid: buyerId,
      type: "exclusive_unlocked",
      title: "Exclusive Content Unlocked!",
      message: buyerMsg,
      text: buyerMsg,
      actorUid: creatorId,
      actorId: creatorId,
      actorUsername: resolvedCreatorName,
      senderId: creatorId,
      targetId: contentId,
      targetType: contentType.toLowerCase(),
      postId: contentId,
      contentType: contentType.toUpperCase(),
      deepLink: contentType === "REEL" ? `reel/${contentId}` : `post_detail/${contentId}`,
      createdAt: now,
      timestamp: now,
      read: false,
      isRead: false,
    });
  });

  return outcome;
}

// Legacy alias kept for webhook compatibility
async function createPendingExclusivePurchase(args) {
  return await grantImmediateExclusivePurchase(args);
}

async function settleExclusiveApproval({ purchaseId, actorUid, isAdmin = false }) {
  const db = admin.firestore();
  const pRef = db.collection("exclusive_purchases").doc(purchaseId);
  const entRef = db.collection("content_entitlements").doc(purchaseId);
  const now = Date.now();
  let result = { approved: false, reason: "Unknown" };

  await db.runTransaction(async (txn) => {
    const pSnap = await txn.get(pRef);
    if (!pSnap.exists) {
      result = { approved: false, reason: "Purchase request not found" };
      return;
    }
    const pData = pSnap.data();
    if (pData.creatorId !== actorUid && !isAdmin) {
      throw new functions.https.HttpsError("permission-denied", "Only the creator can approve this request");
    }
    if (pData.status === "approved" || pData.status === "COMPLETED") {
      result = { approved: true, alreadyApproved: true, purchaseId };
      return;
    }
    if (pData.status !== "pending_approval" && pData.status !== "PENDING") {
      result = { approved: false, reason: `Cannot approve request in status: ${pData.status}` };
      return;
    }

    const buyerId = pData.buyerId;
    const creatorId = pData.creatorId;
    const contentId = pData.contentId;
    const contentType = String(pData.contentType || "POST").toUpperCase();
    const grossAmount = Number(pData.amount || 0);
    const commissionPct = Number(pData.platformCommissionPct || 15);
    const commissionAmount = Number(pData.platformCommissionAmount || (grossAmount * commissionPct) / 100);
    const creatorNetAmount = Number(pData.creatorNetAmount || Math.max(0, grossAmount - commissionAmount));
    const creatorUsername = pData.creatorUsername || "Creator";
    const buyerUsername = pData.buyerUsername || "Fan";
    const txnRef = pData.transactionRef || purchaseId;

    const creatorRef = db.collection("users").doc(creatorId);
    const creatorWalletRef = db.collection("wallets").doc(creatorId);
    const creatorSnap = await txn.get(creatorRef);
    const creatorWalletSnap = await txn.get(creatorWalletRef);

    const contentCollection = contentType === "STORY" ? "stories" : "posts";
    const contentRef = db.collection(contentCollection).doc(contentId);
    const contentSnap = await txn.get(contentRef);

    txn.update(pRef, {
      status: "approved",
      approvedAt: now,
      approvedBy: actorUid,
    });

    txn.set(
      entRef,
      {
        entitlementId: purchaseId,
        userId: buyerId,
        creatorId,
        contentId,
        contentType,
        entitlementType: "EXCLUSIVE_UNLOCK",
        active: true,
        amountPaid: grossAmount,
        validUntil: -1,
        orderId: txnRef,
        grantedAt: now,
      },
      { merge: true }
    );

    if (creatorSnap.exists) {
      const curPending = Number(creatorSnap.data().pendingBalance || 0);
      const nextPending = Math.max(0, curPending - creatorNetAmount);
      txn.update(creatorRef, {
        pendingBalance: nextPending,
        walletBalance: admin.firestore.FieldValue.increment(creatorNetAmount),
        earnings: admin.firestore.FieldValue.increment(creatorNetAmount),
      });
    }

    if (creatorWalletSnap.exists) {
      const curWalletPending = Number(creatorWalletSnap.data().pendingBalance || 0);
      txn.update(creatorWalletRef, {
        pendingBalance: Math.max(0, curWalletPending - creatorNetAmount),
        availableBalance: admin.firestore.FieldValue.increment(creatorNetAmount),
        updatedAt: now,
      });
    } else {
      const baseAvail = creatorSnap.exists ? Number(creatorSnap.data().walletBalance || 0) : 0;
      const baseCoins = creatorSnap.exists ? Number(creatorSnap.data().coins || 0) : 0;
      txn.set(creatorWalletRef, {
        userId: creatorId,
        availableBalance: baseAvail + creatorNetAmount,
        pendingBalance: 0,
        coinsBalance: baseCoins,
        currency: "INR",
        updatedAt: now,
      });
    }

    if (contentSnap.exists) {
      txn.update(contentRef, {
        unlockCount: admin.firestore.FieldValue.increment(1),
        exclusiveRevenue: admin.firestore.FieldValue.increment(creatorNetAmount),
      });
    }

    txn.set(db.collection("creator_earnings_ledger").doc(`LEDGER_${txnRef}`), {
      ledgerId: `LEDGER_${txnRef}`,
      creatorId,
      buyerId,
      orderId: txnRef,
      contentId,
      sourceType: "EXCLUSIVE_UNLOCK",
      grossAmount,
      platformFee: commissionAmount,
      platformCommissionPct: commissionPct,
      netAmount: creatorNetAmount,
      status: "CREDITED",
      createdAt: now,
    });

    txn.set(db.collection("earning_transactions").doc(`ETX_${txnRef}`), {
      transactionId: `ETX_${txnRef}`,
      creatorUid: creatorId,
      senderUid: buyerId,
      sourceType: "PAID_POST",
      sourceId: contentId,
      grossAmount,
      platformFee: commissionAmount,
      creatorAmount: creatorNetAmount,
      currency: "INR",
      status: "AVAILABLE",
      createdAt: now,
      availableAt: now,
      description: `Exclusive approved for @${buyerUsername} (₹${Math.round(grossAmount)})`,
    });

    const wTxnId = `EX_APPR_${purchaseId}_${now}`;
    txn.set(db.collection("wallet_transactions").doc(wTxnId), {
      id: wTxnId,
      userId: creatorId,
      counterpartyId: buyerId,
      contentId,
      purchaseId,
      type: "EXCLUSIVE_APPROVED",
      direction: "CREDIT_AVAILABLE",
      amount: creatorNetAmount,
      grossAmount,
      status: "approved",
      description: `Approved unlock by @${buyerUsername}`,
      timestamp: now,
    });

    const buyerNotifRef = db.collection("users").doc(buyerId).collection("notifications").doc();
    const approvedMsg = `@${creatorUsername} approved your request! Tap to view your unlocked ${contentType.toLowerCase()}.`;
    txn.set(buyerNotifRef, {
      id: buyerNotifRef.id,
      recipientUid: buyerId,
      type: "exclusive_approved",
      title: "Exclusive Access Approved!",
      message: approvedMsg,
      text: approvedMsg,
      actorUid: creatorId,
      actorId: creatorId,
      actorUsername: creatorUsername,
      senderId: creatorId,
      targetId: contentId,
      targetType: contentType.toLowerCase(),
      postId: contentId,
      contentType,
      deepLink: contentType === "REEL" ? `reel/${contentId}` : `post_detail/${contentId}`,
      createdAt: now,
      timestamp: now,
      read: false,
      isRead: false,
    });

    result = { approved: true, purchaseId, creatorNetAmount };
  });

  return result;
}

async function settleExclusiveRefund({
  purchaseId,
  newStatus = "rejected",
  reason = "Creator declined request",
  actorUid = null,
  isAdmin = false,
  isSystem = false,
}) {
  const db = admin.firestore();
  const pRef = db.collection("exclusive_purchases").doc(purchaseId);
  const entRef = db.collection("content_entitlements").doc(purchaseId);
  const now = Date.now();
  let result = { refunded: false, reason: "Unknown" };

  await db.runTransaction(async (txn) => {
    const pSnap = await txn.get(pRef);
    if (!pSnap.exists) {
      result = { refunded: false, reason: "Purchase request not found" };
      return;
    }
    const pData = pSnap.data();
    if (!isSystem && !isAdmin && pData.creatorId !== actorUid) {
      throw new functions.https.HttpsError("permission-denied", "Not authorized to reject this request");
    }
    if (pData.status === "rejected" || pData.status === "refunded" || pData.status === "REFUNDED") {
      result = { refunded: true, alreadyRefunded: true, purchaseId };
      return;
    }
    if (pData.status !== "pending_approval" && pData.status !== "PENDING" && !isAdmin) {
      result = { refunded: false, reason: `Cannot refund purchase in status: ${pData.status}` };
      return;
    }

    const buyerId = pData.buyerId;
    const creatorId = pData.creatorId;
    const contentId = pData.contentId;
    const contentType = String(pData.contentType || "POST").toUpperCase();
    const amount = Number(pData.amount || 0);
    const creatorNetAmount = Number(pData.creatorNetAmount || 0);
    const creatorUsername = pData.creatorUsername || "Creator";
    const buyerUsername = pData.buyerUsername || "Fan";

    const buyerRef = db.collection("users").doc(buyerId);
    const buyerWalletRef = db.collection("wallets").doc(buyerId);
    const creatorRef = creatorId ? db.collection("users").doc(creatorId) : null;
    const creatorWalletRef = creatorId ? db.collection("wallets").doc(creatorId) : null;

    const buyerSnap = await txn.get(buyerRef);
    const buyerWalletSnap = await txn.get(buyerWalletRef);
    const creatorSnap = creatorRef ? await txn.get(creatorRef) : null;
    const creatorWalletSnap = creatorWalletRef ? await txn.get(creatorWalletRef) : null;

    if (buyerSnap.exists && amount > 0) {
      txn.update(buyerRef, {
        walletBalance: admin.firestore.FieldValue.increment(amount),
      });
    }
    if (buyerWalletSnap.exists && amount > 0) {
      txn.update(buyerWalletRef, {
        availableBalance: admin.firestore.FieldValue.increment(amount),
        updatedAt: now,
      });
    } else if (amount > 0) {
      const baseAvail = buyerSnap.exists ? Number(buyerSnap.data().walletBalance || 0) : 0;
      const baseCoins = buyerSnap.exists ? Number(buyerSnap.data().coins || 0) : 0;
      txn.set(buyerWalletRef, {
        userId: buyerId,
        availableBalance: baseAvail + amount,
        pendingBalance: buyerSnap.exists ? Number(buyerSnap.data().pendingBalance || 0) : 0,
        coinsBalance: baseCoins,
        currency: "INR",
        updatedAt: now,
      });
    }

    if (creatorSnap && creatorSnap.exists && creatorNetAmount > 0) {
      if (pData.status === "pending_approval" || pData.status === "PENDING") {
        const curPend = Number(creatorSnap.data().pendingBalance || 0);
        txn.update(creatorRef, {
          pendingBalance: Math.max(0, curPend - creatorNetAmount),
        });
      } else {
        const curAvail = Number(creatorSnap.data().walletBalance || 0);
        txn.update(creatorRef, {
          walletBalance: Math.max(0, curAvail - creatorNetAmount),
        });
      }
    }

    if (creatorWalletSnap && creatorWalletSnap.exists && creatorNetAmount > 0) {
      if (pData.status === "pending_approval" || pData.status === "PENDING") {
        const curPend = Number(creatorWalletSnap.data().pendingBalance || 0);
        txn.update(creatorWalletRef, {
          pendingBalance: Math.max(0, curPend - creatorNetAmount),
          updatedAt: now,
        });
      } else {
        const curAvail = Number(creatorWalletSnap.data().availableBalance || 0);
        txn.update(creatorWalletRef, {
          availableBalance: Math.max(0, curAvail - creatorNetAmount),
          updatedAt: now,
        });
      }
    }

    txn.update(pRef, {
      status: newStatus,
      refundReason: reason,
      refundedAt: now,
    });

    txn.set(entRef, { active: false }, { merge: true });

    const refundTxnId = `EX_REF_${purchaseId}_${now}`;
    txn.set(db.collection("wallet_transactions").doc(refundTxnId), {
      id: refundTxnId,
      userId: buyerId,
      counterpartyId: creatorId,
      contentId,
      purchaseId,
      type: "EXCLUSIVE_REFUND",
      direction: "CREDIT_AVAILABLE",
      amount,
      status: newStatus,
      description: `Refunded ₹${Math.round(amount)} (${reason})`,
      timestamp: now,
    });

    const buyerNotifRef = db.collection("users").doc(buyerId).collection("notifications").doc();
    const buyerRefundMsg = `₹${Math.round(amount)} has been refunded to your wallet (${reason}).`;
    txn.set(buyerNotifRef, {
      id: buyerNotifRef.id,
      recipientUid: buyerId,
      type: newStatus === "refunded" ? "exclusive_refunded" : "exclusive_rejected",
      title: newStatus === "refunded" ? "Exclusive Request Expired — Refunded" : "Exclusive Request Declined — Refunded",
      message: buyerRefundMsg,
      text: buyerRefundMsg,
      actorUid: creatorId,
      actorId: creatorId,
      actorUsername: creatorUsername,
      senderId: creatorId,
      targetId: contentId,
      targetType: contentType.toLowerCase(),
      postId: contentId,
      contentType,
      deepLink: "wallet",
      createdAt: now,
      timestamp: now,
      read: false,
      isRead: false,
    });

    if (creatorId) {
      const creatorNotifRef = db.collection("users").doc(creatorId).collection("notifications").doc();
      const creatorRefundMsg = `@${buyerUsername}'s ₹${Math.round(amount)} request was refunded (${reason}).`;
      txn.set(creatorNotifRef, {
        id: creatorNotifRef.id,
        recipientUid: creatorId,
        type: "exclusive_refunded",
        title: newStatus === "refunded" ? "Exclusive Request Auto-Refunded (48h)" : "Exclusive Request Rejected",
        message: creatorRefundMsg,
        text: creatorRefundMsg,
        actorUid: buyerId,
        actorId: buyerId,
        actorUsername: buyerUsername,
        senderId: buyerId,
        targetId: contentId,
        targetType: contentType.toLowerCase(),
        postId: contentId,
        contentType,
        deepLink: "exclusive_requests",
        createdAt: now,
        timestamp: now,
        read: false,
        isRead: false,
      });
    }

    result = { refunded: true, purchaseId, status: newStatus, amount };
  });

  return result;
}

/**
 * Resolves all active device FCM tokens for a user (supports multi-device under users/{uid}/fcmTokens + legacy fcmToken),
 * checks blockedUsers & self-notification rules, and dispatches data-only FCM v1 multicast pushes.
 */
async function sendInstagramDataPush({
  receiverId,
  actorId = "",
  eventId = "",
  type = "general",
  actorUsername = "Someone",
  actorDisplayName = "",
  actorPhoto = "",
  targetId = "",
  targetType = "",
  text = "",
  mediaUrl = "",
  deepLink = "",
  highPriority = false,
}) {
  const db = admin.firestore();
  if (!receiverId || (actorId && actorId === receiverId)) {
    return null;
  }

  // Respect blocked users
  if (actorId) {
    try {
      const blockedSnap = await db.collection("users").doc(receiverId).collection("blockedUsers").doc(actorId).get();
      if (blockedSnap.exists) return null;
    } catch (_) {}
  }

  const userDocRef = db.collection("users").doc(receiverId);
  const userDocSnap = await userDocRef.get();
  if (!userDocSnap.exists) return null;

  const tokensSet = new Set();
  const legacyToken = userDocSnap.data().fcmToken;
  if (legacyToken && typeof legacyToken === "string" && legacyToken.trim()) {
    tokensSet.add(legacyToken.trim());
  }

  try {
    const tokenDocs = await userDocRef.collection("fcmTokens").get();
    tokenDocs.forEach((doc) => {
      const tok = doc.data()?.token;
      if (tok && typeof tok === "string" && tok.trim()) tokensSet.add(tok.trim());
    });
  } catch (_) {}

  const tokens = Array.from(tokensSet);
  if (tokens.length === 0) return null;

  const dataPayload = {
    eventId: String(eventId || `${type}_${actorId}_${targetId}_${Date.now()}`),
    recipientUid: String(receiverId),
    type: String(type),
    notificationType: String(type),
    actorUid: String(actorId || ""),
    senderId: String(actorId || ""),
    actorUsername: String(actorUsername || "Someone"),
    actorDisplayName: String(actorDisplayName || actorUsername || "Someone"),
    actorPhoto: String(actorPhoto || ""),
    targetId: String(targetId || ""),
    postId: String(targetId || ""),
    targetType: String(targetType || ""),
    text: String(text || ""),
    message: String(text || ""),
    mediaUrl: String(mediaUrl || ""),
    thumbnailUrl: String(mediaUrl || ""),
    deepLink: String(deepLink || ""),
    createdAtMs: String(Date.now()),
  };

  try {
    const response = await admin.messaging().sendEachForMulticast({
      tokens,
      data: dataPayload,
      android: {
        priority: highPriority ? "high" : "normal",
        ttl: 3600 * 1000,
      },
    });
    // Prune invalid / unregistered tokens automatically
    const badTokens = [];
    response.responses.forEach((resp, idx) => {
      if (!resp.success && resp.error && (
        resp.error.code === "messaging/registration-token-not-registered" ||
        resp.error.code === "messaging/invalid-registration-token"
      )) {
        badTokens.push(tokens[idx]);
      }
    });
    if (badTokens.length > 0) {
      const tokenSnap = await userDocRef.collection("fcmTokens").get();
      const batch = db.batch();
      tokenSnap.forEach((d) => {
        if (badTokens.includes(d.data()?.token)) batch.delete(d.ref);
      });
      if (badTokens.includes(legacyToken)) {
        batch.update(userDocRef, { fcmToken: "" });
      }
      await batch.commit();
    }
    return response;
  } catch (error) {
    console.error("Error sending multicast data push:", error);
    return null;
  }
}

// 1. Trigger on new Notification document (fallback + general system alerts)
exports.sendNotificationOnNewEvent = functions.firestore
  .document("users/{userId}/notifications/{notificationId}")
  .onCreate(async (snap, context) => {
    const n = snap.data() || {};
    const receiverId = context.params.userId;
    const actorId = n.actorUid || n.actorId || n.senderId || "";
    const type = String(n.type || "general").toLowerCase();
    return sendInstagramDataPush({
      receiverId,
      actorId,
      eventId: context.params.notificationId,
      type,
      actorUsername: n.actorUsername || n.senderName || "Someone",
      actorDisplayName: n.actorDisplayName || n.actorUsername || "Someone",
      actorPhoto: n.actorPhoto || n.actorAvatar || n.senderProfilePic || "",
      targetId: n.targetId || n.postId || n.storyId || "",
      targetType: n.targetType || "",
      text: n.text || n.message || n.content || "",
      mediaUrl: n.mediaUrl || n.postThumbnail || n.mediaThumbnail || "",
      deepLink: n.deepLink || "",
      highPriority: type.includes("message") || type.includes("chat") || type.includes("call"),
    });
  });

// 2. Native Trigger: Post / Reel Like
exports.onPostLikePush = functions.firestore
  .document("posts/{postId}/likes/{likeId}")
  .onCreate(async (snap, context) => {
    const db = admin.firestore();
    const postId = context.params.postId;
    const likeData = snap.data() || {};
    const actorId = likeData.userId || context.params.likeId;
    const postSnap = await db.collection("posts").doc(postId).get();
    if (!postSnap.exists) return null;
    const post = postSnap.data() || {};
    const receiverId = post.userId || "";
    if (!receiverId || receiverId === actorId) return null;
    const actorSnap = await db.collection("users").doc(actorId).get();
    const actor = actorSnap.data() || {};
    const isVideo = String(post.mediaType || "").toLowerCase() === "video";
    return sendInstagramDataPush({
      receiverId,
      actorId,
      eventId: `like_${postId}_${actorId}`,
      type: "like",
      actorUsername: actor.username || "Someone",
      actorDisplayName: actor.displayName || actor.username || "Someone",
      actorPhoto: actor.avatarUrl || actor.profilePicUrl || "",
      targetId: postId,
      targetType: isVideo ? "REEL" : "POST",
      text: "",
      mediaUrl: post.thumbnailUrl || (isVideo ? "" : (post.postUrl || "")),
      deepLink: isVideo ? `reel/${postId}` : `post_detail/${postId}`,
      highPriority: false,
    });
  });

// 3. Native Trigger: Story Like
exports.onStoryLikePush = functions.firestore
  .document("stories/{storyId}/likes/{likeId}")
  .onCreate(async (snap, context) => {
    const db = admin.firestore();
    const storyId = context.params.storyId;
    const likeData = snap.data() || {};
    const actorId = likeData.userId || context.params.likeId;
    const storySnap = await db.collection("stories").doc(storyId).get();
    if (!storySnap.exists) return null;
    const story = storySnap.data() || {};
    const receiverId = story.userId || "";
    if (!receiverId || receiverId === actorId) return null;
    const actorSnap = await db.collection("users").doc(actorId).get();
    const actor = actorSnap.data() || {};
    return sendInstagramDataPush({
      receiverId,
      actorId,
      eventId: `story_like_${storyId}_${actorId}`,
      type: "story_like",
      actorUsername: actor.username || "Someone",
      actorDisplayName: actor.displayName || actor.username || "Someone",
      actorPhoto: actor.avatarUrl || actor.profilePicUrl || "",
      targetId: storyId,
      targetType: "STORY",
      mediaUrl: story.blurredThumbnailUrl || "",
      deepLink: "home",
      highPriority: false,
    });
  });

// 4. Native Trigger: Post / Reel Comment
exports.onPostCommentPush = functions.firestore
  .document("posts/{postId}/comments/{commentId}")
  .onCreate(async (snap, context) => {
    const db = admin.firestore();
    const postId = context.params.postId;
    const c = snap.data() || {};
    const actorId = c.userId || "";
    const postSnap = await db.collection("posts").doc(postId).get();
    if (!postSnap.exists) return null;
    const post = postSnap.data() || {};
    const receiverId = post.userId || "";
    if (!receiverId || receiverId === actorId) return null;
    const actorSnap = await db.collection("users").doc(actorId).get();
    const actor = actorSnap.data() || {};
    const isVideo = String(post.mediaType || "").toLowerCase() === "video";
    return sendInstagramDataPush({
      receiverId,
      actorId,
      eventId: `comment_${context.params.commentId}`,
      type: "comment",
      actorUsername: c.username || actor.username || "Someone",
      actorDisplayName: actor.displayName || c.username || "Someone",
      actorPhoto: c.avatarUrl || actor.avatarUrl || "",
      targetId: postId,
      targetType: isVideo ? "REEL" : "POST",
      text: c.text || "",
      mediaUrl: post.thumbnailUrl || (isVideo ? "" : (post.postUrl || "")),
      deepLink: `post_detail/${postId}`,
      highPriority: false,
    });
  });

// 5. Native Trigger: New Follower
exports.onFollowCreatedPush = functions.firestore
  .document("follows/{followId}")
  .onCreate(async (snap, context) => {
    const db = admin.firestore();
    const f = snap.data() || {};
    const actorId = f.followerId || "";
    const receiverId = f.followingId || "";
    if (!receiverId || !actorId || receiverId === actorId) return null;
    const actorSnap = await db.collection("users").doc(actorId).get();
    const actor = actorSnap.data() || {};
    return sendInstagramDataPush({
      receiverId,
      actorId,
      eventId: `follow_${actorId}_${receiverId}`,
      type: "follow",
      actorUsername: actor.username || "Someone",
      actorDisplayName: actor.displayName || actor.username || "Someone",
      actorPhoto: actor.avatarUrl || actor.profilePicUrl || "",
      targetId: actorId,
      targetType: "PROFILE",
      deepLink: `profile/${actorId}`,
      highPriority: false,
    });
  });

// 6. Native High-Priority Trigger: Direct Chat Message
exports.onChatMessagePush = functions.firestore
  .document("chats/{messageId}")
  .onCreate(async (snap, context) => {
    const db = admin.firestore();
    const m = snap.data() || {};
    const actorId = m.senderId || "";
    const receiverId = m.receiverId || "";
    if (!receiverId || !actorId || receiverId === actorId) return null;
    const actorSnap = await db.collection("users").doc(actorId).get();
    const actor = actorSnap.data() || {};
    const mediaType = String(m.mediaType || "text").toLowerCase();
    const previewBody = mediaType === "image"
      ? "sent you a photo 📸"
      : mediaType === "video"
        ? "sent you a video 🎥"
        : mediaType === "voice"
          ? "sent a voice message 🎙️"
          : (m.message || "sent you a message");
    return sendInstagramDataPush({
      receiverId,
      actorId,
      eventId: `chat_${context.params.messageId}`,
      type: "message",
      actorUsername: m.senderUsername || actor.username || "Someone",
      actorDisplayName: actor.displayName || m.senderUsername || "Someone",
      actorPhoto: actor.avatarUrl || actor.profilePicUrl || "",
      targetId: actorId,
      targetType: "CHAT",
      text: previewBody,
      mediaUrl: mediaType === "image" ? (m.thumbnailUrl || m.mediaUrl || "") : "",
      deepLink: `inbox_chat/${actorId}`,
      highPriority: true,
    });
  });

/**
 * Server-side Razorpay / UPI Webhook for Exclusive Content Purchases.
 * Verifies HMAC-SHA256 signature using process.env.RAZORPAY_WEBHOOK_SECRET,
 * creates a `pending_approval` purchase with 48h expiry, credits Creator Pending Balance,
 * and notifies both Creator & Buyer.
 */
exports.verifyExclusivePaymentWebhook = functions.https.onRequest(async (req, res) => {
  if (req.method !== "POST") {
    return res.status(405).json({ error: "Method not allowed" });
  }
  const webhookSecret = process.env.RAZORPAY_WEBHOOK_SECRET;
  if (!webhookSecret) {
    console.error("RAZORPAY_WEBHOOK_SECRET not configured");
    return res.status(500).json({ error: "Payment webhook not configured" });
  }

  const signature = req.headers["x-razorpay-signature"];
  const rawBody = req.rawBody ? req.rawBody.toString("utf8") : JSON.stringify(req.body);
  const expectedSig = crypto.createHmac("sha256", webhookSecret).update(rawBody).digest("hex");

  if (!signature || signature.length !== expectedSig.length || !crypto.timingSafeEqual(Buffer.from(signature), Buffer.from(expectedSig))) {
    return res.status(401).json({ error: "Invalid webhook signature" });
  }

  const event = req.body.event;
  if (event !== "payment.captured" && event !== "order.paid") {
    return res.status(200).json({ ignored: true });
  }

  const paymentEntity = req.body.payload?.payment?.entity || {};
  const notes = paymentEntity.notes || {};
  const buyerId = notes.buyerId;
  const creatorId = notes.creatorId;
  const contentId = notes.contentId;
  const contentType = (notes.contentType || "POST").toUpperCase();
  const amountInr = (paymentEntity.amount || 0) / 100;
  const paymentId = paymentEntity.id || `RZP_${Date.now()}`;

  if (!buyerId || !creatorId || !contentId || amountInr < 10) {
    return res.status(400).json({ error: "Invalid payment metadata" });
  }

  try {
    const outcome = await createPendingExclusivePurchase({
      buyerId,
      creatorId,
      contentId,
      contentType,
      amountInr,
      paymentId,
      paymentMethod: "UPI_RAZORPAY",
      title: notes.title || "",
      teaserCaption: notes.teaserCaption || "",
    });
    return res.status(200).json(outcome);
  } catch (err) {
    console.error("Webhook fulfillment failed:", err);
    return res.status(500).json({ error: "Fulfillment error" });
  }
});

/**
 * Creates a Razorpay Order (Live if server keys are configured, or Test Mode order otherwise)
 * using the authoritative price read from Firestore on the server.
 */
exports.createExclusiveRazorpayOrder = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError("unauthenticated", "Authentication required");
  }
  const buyerId = context.auth.uid;
  const contentId = String(data.contentId || "").trim();
  const requestedType = String(data.contentType || "POST").toUpperCase();
  if (!contentId) {
    throw new functions.https.HttpsError("invalid-argument", "contentId required");
  }

  const db = admin.firestore();
  const meta = await getAuthoritativeContentMeta(db, contentId, requestedType);
  if (meta.creatorId === buyerId) {
    return { alreadyOwner: true, amountInr: meta.priceInr };
  }

  const detId = `${buyerId}_${contentId}`;
  const existingP = await db.collection("exclusive_purchases").doc(detId).get();
  if (existingP.exists && (existingP.data().status === "approved" || existingP.data().status === "COMPLETED")) {
    return { alreadyUnlocked: true, purchaseId: detId, amountInr: meta.priceInr };
  }

  const amountPaise = Math.round(meta.priceInr * 100);
  const keyId = process.env.RAZORPAY_KEY_ID || "";
  const keySecret = process.env.RAZORPAY_KEY_SECRET || "";
  const now = Date.now();

  let orderId = "";
  let testMode = true;
  if (keyId && keySecret && !keyId.startsWith("rzp_test_")) {
    try {
      const authHeader = "Basic " + Buffer.from(`${keyId}:${keySecret}`).toString("base64");
      const resp = await fetch("https://api.razorpay.com/v1/orders", {
        method: "POST",
        headers: {
          Authorization: authHeader,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          amount: amountPaise,
          currency: "INR",
          receipt: `ex_${contentId.slice(0, 12)}_${now}`,
          notes: {
            buyerId,
            creatorId: meta.creatorId,
            contentId,
            contentType: meta.contentType,
          },
        }),
      });
      if (resp.ok) {
        const orderJson = await resp.json();
        orderId = orderJson.id || "";
        testMode = false;
      }
    } catch (err) {
      console.warn("Razorpay live order fallback to test mode:", err.message);
    }
  }

  if (!orderId) {
    orderId = `order_test_${crypto.randomBytes(6).toString("hex")}`;
    testMode = true;
  }

  await db.collection("payment_orders").doc(orderId).set({
    orderId,
    buyerId,
    userId: buyerId,
    creatorId: meta.creatorId,
    contentId,
    contentType: meta.contentType,
    amount: meta.priceInr,
    amountPaise,
    currency: "INR",
    status: "created",
    mode: testMode ? "TEST" : "LIVE",
    createdAt: now,
  });

  return {
    orderId,
    amountInr: meta.priceInr,
    amountPaise,
    currency: "INR",
    keyId: keyId || "rzp_test_socialindia",
    testMode,
  };
});

/**
 * Server-side Razorpay / UPI Payment Verification Callable.
 * Reads authoritative price directly from Firestore, verifies payment (Signature / REST API / Test Mode order),
 * unlocks content immediately for the buyer, and routes creator payout to Admin Pending.
 */
exports.verifyExclusiveRazorpayPayment = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError("unauthenticated", "Authentication required");
  }
  const buyerId = context.auth.uid;
  const contentId = String(data.contentId || "").trim();
  const requestedType = String(data.contentType || "POST").toUpperCase();
  const paymentId = String(data.razorpayPaymentId || data.transactionRef || "").trim();
  const orderId = String(data.razorpayOrderId || "").trim();
  const signature = String(data.razorpaySignature || "").trim();
  const requestedTestMode = data.testMode === true || orderId.startsWith("order_test_") || paymentId.startsWith("pay_test_");

  if (!contentId || !paymentId) {
    throw new functions.https.HttpsError("invalid-argument", "Invalid exclusive purchase details");
  }

  const db = admin.firestore();
  const meta = await getAuthoritativeContentMeta(db, contentId, requestedType);
  if (meta.creatorId === buyerId) {
    return { unlocked: true, alreadyOwner: true, purchaseId: `${buyerId}_${contentId}` };
  }

  const keySecret = process.env.RAZORPAY_KEY_SECRET || "";
  let verified = false;
  let paymentMode = requestedTestMode ? "RAZORPAY_TEST" : "LIVE";

  if (orderId && signature && keySecret && !requestedTestMode) {
    const expected = crypto.createHmac("sha256", keySecret).update(`${orderId}|${paymentId}`).digest("hex");
    if (signature.length === expected.length && crypto.timingSafeEqual(Buffer.from(signature), Buffer.from(expected))) {
      verified = true;
    } else {
      throw new functions.https.HttpsError("permission-denied", "Invalid Razorpay payment signature");
    }
  } else if (process.env.RAZORPAY_KEY_ID && keySecret && !requestedTestMode) {
    const apiCheck = await verifyRazorpayPaymentViaApi(paymentId, orderId, meta.priceInr);
    if (!apiCheck.verified) {
      throw new functions.https.HttpsError("permission-denied", apiCheck.reason || "Payment not captured");
    }
    verified = true;
  } else if (requestedTestMode) {
    if (orderId) {
      const orderSnap = await db.collection("payment_orders").doc(orderId).get();
      if (!orderSnap.exists) {
        throw new functions.https.HttpsError("not-found", "Razorpay test order not found");
      }
      const orderData = orderSnap.data() || {};
      if (orderData.buyerId !== buyerId || orderData.contentId !== contentId) {
        throw new functions.https.HttpsError("permission-denied", "Order mismatch");
      }
      if (Number(orderData.amount || 0) !== meta.priceInr) {
        throw new functions.https.HttpsError("failed-precondition", "Order price mismatch");
      }
      await orderSnap.ref.set({ status: "paid", paymentId, paidAt: Date.now() }, { merge: true });
    }
    verified = true;
    paymentMode = "RAZORPAY_TEST";
  } else {
    throw new functions.https.HttpsError("failed-precondition", "Server payment verification keys not configured");
  }

  if (!verified) {
    throw new functions.https.HttpsError("permission-denied", "Payment verification failed");
  }

  return await grantImmediateExclusivePurchase({
    buyerId,
    creatorId: meta.creatorId,
    contentId,
    contentType: meta.contentType,
    amountInr: meta.priceInr,
    paymentId,
    paymentMethod: paymentMode === "RAZORPAY_TEST" ? "RAZORPAY_TEST" : "UPI_RAZORPAY",
    paymentMode,
    title: String(data.title || meta.title),
    teaserCaption: String(data.teaserCaption || meta.teaserCaption),
    blurredThumbnailUrl: String(data.blurredThumbnailUrl || meta.blurredThumbnailUrl),
    creatorUsername: String(data.creatorUsername || ""),
    creatorAvatar: String(data.creatorAvatar || ""),
  });
});

/**
 * Atomic server-side Wallet payment for Exclusive Content.
 * Reads authoritative price from Firestore, debits buyer wallet, unlocks buyer immediately,
 * and places creator net earnings into Admin Pending (`adminPayoutStatus = "pending"`).
 */
exports.payExclusiveWithWallet = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError("unauthenticated", "Authentication required");
  }
  const buyerId = context.auth.uid;
  const contentId = String(data.contentId || "").trim();
  const requestedType = String(data.contentType || "POST").toUpperCase();
  if (!contentId) {
    throw new functions.https.HttpsError("invalid-argument", "contentId required");
  }

  const db = admin.firestore();
  const meta = await getAuthoritativeContentMeta(db, contentId, requestedType);
  if (meta.creatorId === buyerId) {
    return { unlocked: true, alreadyOwner: true, purchaseId: `${buyerId}_${contentId}` };
  }

  const paymentId = `EXW_${Date.now()}_${crypto.randomBytes(3).toString("hex").toUpperCase()}`;
  return await grantImmediateExclusivePurchase({
    buyerId,
    creatorId: meta.creatorId,
    contentId,
    contentType: meta.contentType,
    amountInr: meta.priceInr,
    paymentId,
    paymentMethod: "WALLET",
    paymentMode: "WALLET",
    title: String(data.title || meta.title),
    teaserCaption: String(data.teaserCaption || meta.teaserCaption),
    blurredThumbnailUrl: String(data.blurredThumbnailUrl || meta.blurredThumbnailUrl),
    creatorUsername: String(data.creatorUsername || ""),
    creatorAvatar: String(data.creatorAvatar || ""),
    debitBuyerWallet: true,
  });
});

/**
 * Admin-only idempotent approval of a Pending Exclusive Payment.
 * Strictly checks `adminPayoutStatus === "pending"` so the same payment can NEVER be approved twice.
 * Moves net creator earnings from Creator Pending Balance -> Creator Available Wallet + notifies Creator.
 */
exports.adminApproveExclusivePayment = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError("unauthenticated", "Authentication required");
  }
  const db = admin.firestore();
  const isAdmin = await isAdminCaller(db, context.auth);
  if (!isAdmin) {
    throw new functions.https.HttpsError("permission-denied", "Admin access required");
  }
  const purchaseId = String(data.purchaseId || "").trim();
  if (!purchaseId) {
    throw new functions.https.HttpsError("invalid-argument", "purchaseId required");
  }

  const pRef = db.collection("exclusive_purchases").doc(purchaseId);
  const entRef = db.collection("content_entitlements").doc(purchaseId);
  const now = Date.now();
  let result = { approved: false };

  await db.runTransaction(async (txn) => {
    const pSnap = await txn.get(pRef);
    if (!pSnap.exists) {
      throw new functions.https.HttpsError("not-found", "Payment record not found");
    }
    const pData = pSnap.data() || {};
    const payoutStatus = String(pData.adminPayoutStatus || "pending").toLowerCase();
    const idempKey = `EX_ADM_APP_${purchaseId}`;
    const idempRef = db.collection("idempotency_keys").doc(idempKey);
    const idempSnap = await txn.get(idempRef);
    if (payoutStatus === "approved" || idempSnap.exists) {
      result = {
        approved: true,
        alreadyApproved: true,
        deduplicated: true,
        purchaseId,
        transactionId: idempKey,
        adminPayoutStatus: "approved",
      };
      return;
    }
    if (payoutStatus !== "pending") {
      throw new functions.https.HttpsError(
        "failed-precondition",
        `Payment already processed (${payoutStatus}).`
      );
    }

    const buyerId = pData.buyerId;
    const creatorId = pData.creatorId;
    const contentId = pData.contentId;
    const contentType = String(pData.contentType || "POST").toUpperCase();
    const grossAmount = Number(pData.amount || 0);
    const commissionPct = Number(pData.platformCommissionPct || 15);
    const commissionAmount = Number(pData.platformCommissionAmount || (grossAmount * commissionPct) / 100);
    const creatorNetAmount = Number(pData.creatorNetAmount || Math.max(0, grossAmount - commissionAmount));
    const creatorUsername = pData.creatorUsername || "Creator";
    const buyerUsername = pData.buyerUsername || "Fan";
    const txnRef = pData.transactionRef || purchaseId;

    const creatorRef = db.collection("users").doc(creatorId);
    const creatorWalletRef = db.collection("wallets").doc(creatorId);
    const creatorSnap = await txn.get(creatorRef);
    const creatorWalletSnap = await txn.get(creatorWalletRef);

    const contentCollection = contentType === "STORY" ? "stories" : "posts";
    const contentRef = db.collection(contentCollection).doc(contentId);
    const contentSnap = await txn.get(contentRef);

    txn.update(pRef, {
      status: "approved",
      adminPayoutStatus: "approved",
      adminApprovedAt: now,
      adminApprovedBy: context.auth.uid,
      approvedAt: pData.approvedAt || now,
    });

    txn.set(
      entRef,
      {
        active: true,
        grantedAt: pData.approvedAt || now,
      },
      { merge: true }
    );

    if (creatorSnap.exists) {
      const curPending = Number(creatorSnap.data().pendingBalance || 0);
      txn.update(creatorRef, {
        pendingBalance: Math.max(0, curPending - creatorNetAmount),
        walletBalance: admin.firestore.FieldValue.increment(creatorNetAmount),
        earnings: admin.firestore.FieldValue.increment(creatorNetAmount),
      });
    }

    if (creatorWalletSnap.exists) {
      const curWalletPending = Number(creatorWalletSnap.data().pendingBalance || 0);
      txn.update(creatorWalletRef, {
        pendingBalance: Math.max(0, curWalletPending - creatorNetAmount),
        availableBalance: admin.firestore.FieldValue.increment(creatorNetAmount),
        updatedAt: now,
      });
    } else {
      const baseAvail = creatorSnap.exists ? Number(creatorSnap.data().walletBalance || 0) : 0;
      const baseCoins = creatorSnap.exists ? Number(creatorSnap.data().coins || 0) : 0;
      txn.set(creatorWalletRef, {
        userId: creatorId,
        availableBalance: baseAvail + creatorNetAmount,
        pendingBalance: 0,
        coinsBalance: baseCoins,
        currency: "INR",
        updatedAt: now,
      });
    }

    if (contentSnap.exists) {
      txn.update(contentRef, {
        unlockCount: admin.firestore.FieldValue.increment(1),
        exclusiveRevenue: admin.firestore.FieldValue.increment(creatorNetAmount),
      });
    }

    txn.set(db.collection("creator_earnings_ledger").doc(`LEDGER_ADM_${purchaseId}`), {
      ledgerId: `LEDGER_ADM_${purchaseId}`,
      creatorId,
      buyerId,
      orderId: txnRef,
      contentId,
      sourceType: "EXCLUSIVE_UNLOCK",
      grossAmount,
      platformFee: commissionAmount,
      platformCommissionPct: commissionPct,
      netAmount: creatorNetAmount,
      status: "CREDITED",
      createdAt: now,
    });

    const wTxnId = `EX_ADM_APP_${purchaseId}`;
    txn.set(db.collection("wallet_transactions").doc(wTxnId), {
      id: wTxnId,
      transactionId: wTxnId,
      userId: creatorId,
      counterpartyId: buyerId,
      contentId,
      purchaseId,
      type: "EXCLUSIVE_APPROVED",
      direction: "CREDIT_AVAILABLE",
      amount: creatorNetAmount,
      deltaInr: creatorNetAmount,
      grossAmount,
      status: "approved",
      adminPayoutStatus: "approved",
      description: `Admin approved payout from @${buyerUsername} (₹${creatorNetAmount.toFixed(2)} credited)`,
      timestamp: now,
    });
    txn.set(idempRef, {
      transactionId: wTxnId,
      userId: creatorId,
      purchaseId,
      type: "EXCLUSIVE_APPROVED",
      deltaInr: creatorNetAmount,
      createdAt: now,
    });
    txn.set(db.collection("wallet_audit_logs").doc(wTxnId), {
      auditId: wTxnId,
      transactionId: wTxnId,
      targetUid: creatorId,
      actorUid: context.auth.uid,
      type: "EXCLUSIVE_APPROVED",
      direction: "CREDIT_AVAILABLE",
      deltaInr: creatorNetAmount,
      reason: `Admin approved exclusive payout ${purchaseId}`,
      timestamp: now,
    });

    const creatorNotifRef = db.collection("users").doc(creatorId).collection("notifications").doc();
    const creatorMsg = `Admin approved ₹${creatorNetAmount.toFixed(0)} payout for @${buyerUsername}'s unlock! Added to your Available Wallet.`;
    txn.set(creatorNotifRef, {
      id: creatorNotifRef.id,
      recipientUid: creatorId,
      type: "exclusive_payout_approved",
      title: "Payout Added to Wallet!",
      message: creatorMsg,
      text: creatorMsg,
      actorUid: buyerId,
      actorId: buyerId,
      actorUsername: buyerUsername,
      senderId: context.auth.uid,
      targetId: contentId,
      targetType: contentType.toLowerCase(),
      postId: contentId,
      contentType,
      deepLink: "wallet",
      createdAt: now,
      timestamp: now,
      read: false,
      isRead: false,
    });

    result = { approved: true, purchaseId, creatorNetAmount, adminPayoutStatus: "approved" };
  });

  return result;
});

/**
 * Admin-only rejection of a Pending Exclusive Payment.
 * Refunds the buyer's Available Wallet, removes from Creator Pending Balance,
 * and revokes buyer access (`content_entitlements.active = false`).
 */
exports.adminRejectExclusivePayment = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError("unauthenticated", "Authentication required");
  }
  const db = admin.firestore();
  const isAdmin = await isAdminCaller(db, context.auth);
  if (!isAdmin) {
    throw new functions.https.HttpsError("permission-denied", "Admin access required");
  }
  const purchaseId = String(data.purchaseId || "").trim();
  const reason = String(data.reason || "Rejected by Admin review").trim();
  if (!purchaseId) {
    throw new functions.https.HttpsError("invalid-argument", "purchaseId required");
  }

  const pRef = db.collection("exclusive_purchases").doc(purchaseId);
  const entRef = db.collection("content_entitlements").doc(purchaseId);
  const now = Date.now();
  let result = { rejected: false };

  await db.runTransaction(async (txn) => {
    const pSnap = await txn.get(pRef);
    if (!pSnap.exists) {
      throw new functions.https.HttpsError("not-found", "Payment record not found");
    }
    const pData = pSnap.data() || {};
    const payoutStatus = String(pData.adminPayoutStatus || "pending").toLowerCase();
    if (payoutStatus !== "pending") {
      throw new functions.https.HttpsError(
        "failed-precondition",
        `Payment already processed (${payoutStatus}).`
      );
    }

    const buyerId = pData.buyerId;
    const creatorId = pData.creatorId;
    const contentId = pData.contentId;
    const contentType = String(pData.contentType || "POST").toUpperCase();
    const amount = Number(pData.amount || 0);
    const creatorNetAmount = Number(pData.creatorNetAmount || 0);
    const creatorUsername = pData.creatorUsername || "Creator";
    const buyerUsername = pData.buyerUsername || "Fan";

    const buyerRef = db.collection("users").doc(buyerId);
    const buyerWalletRef = db.collection("wallets").doc(buyerId);
    const creatorRef = creatorId ? db.collection("users").doc(creatorId) : null;
    const creatorWalletRef = creatorId ? db.collection("wallets").doc(creatorId) : null;

    const buyerSnap = await txn.get(buyerRef);
    const buyerWalletSnap = await txn.get(buyerWalletRef);
    const creatorSnap = creatorRef ? await txn.get(creatorRef) : null;
    const creatorWalletSnap = creatorWalletRef ? await txn.get(creatorWalletRef) : null;

    if (buyerSnap.exists && amount > 0) {
      txn.update(buyerRef, {
        walletBalance: admin.firestore.FieldValue.increment(amount),
      });
    }
    if (buyerWalletSnap.exists && amount > 0) {
      txn.update(buyerWalletRef, {
        availableBalance: admin.firestore.FieldValue.increment(amount),
        updatedAt: now,
      });
    } else if (amount > 0) {
      const baseAvail = buyerSnap.exists ? Number(buyerSnap.data().walletBalance || 0) : 0;
      const baseCoins = buyerSnap.exists ? Number(buyerSnap.data().coins || 0) : 0;
      txn.set(buyerWalletRef, {
        userId: buyerId,
        availableBalance: baseAvail + amount,
        pendingBalance: buyerSnap.exists ? Number(buyerSnap.data().pendingBalance || 0) : 0,
        coinsBalance: baseCoins,
        currency: "INR",
        updatedAt: now,
      });
    }

    if (creatorSnap && creatorSnap.exists && creatorNetAmount > 0) {
      const curPend = Number(creatorSnap.data().pendingBalance || 0);
      txn.update(creatorRef, {
        pendingBalance: Math.max(0, curPend - creatorNetAmount),
      });
    }
    if (creatorWalletSnap && creatorWalletSnap.exists && creatorNetAmount > 0) {
      const curPend = Number(creatorWalletSnap.data().pendingBalance || 0);
      txn.update(creatorWalletRef, {
        pendingBalance: Math.max(0, curPend - creatorNetAmount),
        updatedAt: now,
      });
    }

    txn.update(pRef, {
      status: "rejected",
      adminPayoutStatus: "rejected",
      adminRejectedAt: now,
      adminRejectedBy: context.auth.uid,
      refundReason: reason,
      refundedAt: now,
    });

    txn.set(entRef, { active: false }, { merge: true });

    const refundTxnId = `EX_ADM_REJ_${purchaseId}`;
    txn.set(db.collection("wallet_transactions").doc(refundTxnId), {
      id: refundTxnId,
      userId: buyerId,
      counterpartyId: creatorId,
      contentId,
      purchaseId,
      type: "EXCLUSIVE_REFUND",
      direction: "CREDIT_AVAILABLE",
      amount,
      status: "rejected",
      adminPayoutStatus: "rejected",
      description: `Admin rejected & refunded ₹${Math.round(amount)} (${reason})`,
      timestamp: now,
    });

    const buyerNotifRef = db.collection("users").doc(buyerId).collection("notifications").doc();
    const buyerRefundMsg = `₹${Math.round(amount)} has been refunded to your Wallet (${reason}).`;
    txn.set(buyerNotifRef, {
      id: buyerNotifRef.id,
      recipientUid: buyerId,
      type: "exclusive_rejected",
      title: "Payment Rejected — Refunded",
      message: buyerRefundMsg,
      text: buyerRefundMsg,
      actorUid: creatorId,
      actorId: creatorId,
      actorUsername: creatorUsername,
      senderId: context.auth.uid,
      targetId: contentId,
      targetType: contentType.toLowerCase(),
      postId: contentId,
      contentType,
      deepLink: "wallet",
      createdAt: now,
      timestamp: now,
      read: false,
      isRead: false,
    });

    if (creatorId) {
      const creatorNotifRef = db.collection("users").doc(creatorId).collection("notifications").doc();
      const creatorRefundMsg = `Admin rejected @${buyerUsername}'s ₹${Math.round(amount)} payment and refunded the buyer (${reason}).`;
      txn.set(creatorNotifRef, {
        id: creatorNotifRef.id,
        recipientUid: creatorId,
        type: "exclusive_rejected",
        title: "Pending Payment Rejected",
        message: creatorRefundMsg,
        text: creatorRefundMsg,
        actorUid: buyerId,
        actorId: buyerId,
        actorUsername: buyerUsername,
        senderId: context.auth.uid,
        targetId: contentId,
        targetType: contentType.toLowerCase(),
        postId: contentId,
        contentType,
        deepLink: "wallet",
        createdAt: now,
        timestamp: now,
        read: false,
        isRead: false,
      });
    }

    result = { rejected: true, purchaseId, adminPayoutStatus: "rejected", refundedAmount: amount };
  });

  return result;
});

/**
 * Creator approves a pending exclusive unlock request.
 * Moves net amount from Pending -> Available balance & flips entitlement active = true.
 */
exports.approveExclusiveRequest = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError("unauthenticated", "Authentication required");
  }
  const purchaseId = String(data.purchaseId || "").trim();
  if (!purchaseId) {
    throw new functions.https.HttpsError("invalid-argument", "purchaseId required");
  }
  const db = admin.firestore();
  const isAdmin = await isAdminCaller(db, context.auth);
  if (!isAdmin) {
    throw new functions.https.HttpsError(
      "permission-denied",
      "Paid content payouts go to Admin first and can only be released after Admin approval."
    );
  }
  return await settleExclusiveApproval({ purchaseId, actorUid: context.auth.uid, isAdmin });
});

/**
 * Creator rejects a pending exclusive unlock request -> auto-refunds buyer & removes creator Pending balance.
 */
exports.rejectExclusiveRequest = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError("unauthenticated", "Authentication required");
  }
  const purchaseId = String(data.purchaseId || "").trim();
  const reason = String(data.reason || "Creator declined request").trim();
  if (!purchaseId) {
    throw new functions.https.HttpsError("invalid-argument", "purchaseId required");
  }
  const db = admin.firestore();
  const isAdmin = await isAdminCaller(db, context.auth);
  return await settleExclusiveRefund({
    purchaseId,
    newStatus: "rejected",
    reason,
    actorUid: context.auth.uid,
    isAdmin,
  });
});

/**
 * Scheduled 48-hour auto-refund sweeper (runs every 60 minutes).
 */
exports.autoRefundExpiredExclusiveRequests = functions.pubsub
  .schedule("every 60 minutes")
  .onRun(async () => {
    const db = admin.firestore();
    const now = Date.now();
    const snap = await db
      .collection("exclusive_purchases")
      .where("status", "==", "pending_approval")
      .where("expiresAt", "<=", now)
      .limit(100)
      .get();

    for (const doc of snap.docs) {
      try {
        await settleExclusiveRefund({
          purchaseId: doc.id,
          newStatus: "refunded",
          reason: "Creator did not respond within 48 hours",
          isSystem: true,
        });
      } catch (e) {
        console.error(`Auto-refund failed for ${doc.id}:`, e);
      }
    }
    return null;
  });

/**
 * Server-side Signed URL / Vault Resolver.
 * Verifies authenticated caller owns an APPROVED & active entitlement (or is creator/admin)
 * before issuing a short-lived signed URL (15 min expiry) for private exclusive media.
 */
exports.getExclusiveSignedMediaUrl = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError("unauthenticated", "Sign in required");
  }
  const uid = context.auth.uid;
  const contentId = String(data.contentId || "").trim();
  if (!contentId) {
    throw new functions.https.HttpsError("invalid-argument", "Missing contentId");
  }

  const db = admin.firestore();
  const vaultSnap = await db.collection("exclusive_media_vault").doc(contentId).get();
  if (!vaultSnap.exists) {
    throw new functions.https.HttpsError("not-found", "Exclusive media not found");
  }
  const vault = vaultSnap.data();

  const isAdmin = await isAdminCaller(db, context.auth);
  let authorized = vault.creatorId === uid || isAdmin;
  if (!authorized) {
    const detId = `${uid}_${contentId}`;
    const [entSnap, pSnap] = await Promise.all([
      db.collection("content_entitlements").doc(detId).get(),
      db.collection("exclusive_purchases").doc(detId).get(),
    ]);
    const pStatus = pSnap.exists ? pSnap.data().status : "";
    if (
      entSnap.exists &&
      entSnap.data().active === true &&
      (pStatus === "approved" || pStatus === "COMPLETED")
    ) {
      authorized = true;
    }
  }
  if (!authorized) {
    throw new functions.https.HttpsError("permission-denied", "Payment unlock required to access exclusive media");
  }

  if (vault.storagePath) {
    const bucket = admin.storage().bucket();
    const [signedUrl] = await bucket.file(vault.storagePath).getSignedUrl({
      version: "v4",
      action: "read",
      expires: Date.now() + 15 * 60 * 1000,
    });
    return {
      authorized: true,
      creatorId: vault.creatorId || "",
      contentType: vault.contentType || "POST",
      mediaUrl: signedUrl,
      postUrls: vault.postUrls || [],
      thumbnailUrl: vault.thumbnailUrl || signedUrl,
      expiresInSeconds: 900,
    };
  }

  return {
    authorized: true,
    creatorId: vault.creatorId || "",
    contentType: vault.contentType || "POST",
    mediaUrl: vault.mediaUrl || "",
    postUrls: vault.postUrls || [],
    thumbnailUrl: vault.thumbnailUrl || vault.mediaUrl || "",
    expiresInSeconds: 900,
  };
});

/**
 * Admin-only atomic refund handler for Exclusive Purchases.
 */
exports.refundExclusivePurchase = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError("unauthenticated", "Authentication required");
  }
  const db = admin.firestore();
  const isAdmin = await isAdminCaller(db, context.auth);
  if (!isAdmin) {
    throw new functions.https.HttpsError("permission-denied", "Admin access required");
  }

  const purchaseId = String(data.purchaseId || "").trim();
  const reason = String(data.reason || "Admin refund").trim();
  if (!purchaseId) {
    throw new functions.https.HttpsError("invalid-argument", "purchaseId required");
  }

  return await settleExclusiveRefund({
    purchaseId,
    newStatus: "REFUNDED",
    reason,
    actorUid: context.auth.uid,
    isAdmin: true,
  });
});

// ============================================================================
// IN-HOUSE UPI PAYMENT VERIFICATION SYSTEM (2nd Gen, asia-south1, NVIDIA NIM)
// ============================================================================

/**
 * Verified vision-capable multimodal models on build.nvidia.com
 * (OpenAI-compatible endpoint: https://integrate.api.nvidia.com/v1/chat/completions).
 * If NVIDIA_VISION_MODEL is changed to a text-only model, we automatically
 * switch to the OCR text fallback pipeline.
 */
const BUILD_NVIDIA_VISION_MODELS = new Set([
  "meta/llama-3.2-90b-vision-instruct",
  "meta/llama-3.2-11b-vision-instruct",
  "microsoft/phi-3.5-vision-instruct",
  "nvidia/neva-22b",
  "nvidia/vila",
  "google/paligemma",
]);

function isNvidiaModelVisionCapable(modelName) {
  const clean = String(modelName || "").trim().toLowerCase();
  if (!clean) return false;
  if (BUILD_NVIDIA_VISION_MODELS.has(clean)) return true;
  return /vision|vl|neva|vila|paligemma|llava|multimodal/i.test(clean);
}

function getConfiguredNvidiaVisionModel() {
  try {
    const fromParam = NVIDIA_VISION_MODEL.value();
    if (fromParam && String(fromParam).trim()) {
      return String(fromParam).trim();
    }
  } catch (_e) {
    // Fallback to process.env if evaluated outside param runtime
  }
  return (
    process.env.NVIDIA_VISION_MODEL ||
    "meta/llama-3.2-90b-vision-instruct"
  ).trim();
}

function getConfiguredNvidiaApiKey() {
  try {
    const secretVal = NVIDIA_API_KEY.value();
    if (secretVal && String(secretVal).trim()) {
      return String(secretVal).trim();
    }
  } catch (_e) {
    // Fallback to process.env in local emulator
  }
  return (process.env.NVIDIA_API_KEY || "").trim();
}

function toTimestampMillis(val) {
  if (!val) return 0;
  if (typeof val === "number") return val;
  if (typeof val.toMillis === "function") return val.toMillis();
  if (val instanceof Date) return val.getTime();
  if (typeof val._seconds === "number") return val._seconds * 1000;
  if (typeof val.seconds === "number") return val.seconds * 1000;
  const parsed = Date.parse(String(val));
  return Number.isFinite(parsed) ? parsed : 0;
}

/**
 * Extracts raw JSON object string if the LLM accidentally wraps output in markdown fences,
 * then strictly runs JSON.parse(). Returns null if JSON.parse fails.
 */
function safeParseNvidiaJson(rawContent) {
  if (!rawContent || typeof rawContent !== "string") return null;
  const trimmed = rawContent.trim();
  try {
    return JSON.parse(trimmed);
  } catch (_firstErr) {
    const fencedMatch = trimmed.match(/```(?:json)?\s*([\s\S]*?)```/i);
    if (fencedMatch && fencedMatch[1]) {
      try {
        return JSON.parse(fencedMatch[1].trim());
      } catch (_secondErr) {
        return null;
      }
    }
    const firstBrace = trimmed.indexOf("{");
    const lastBrace = trimmed.lastIndexOf("}");
    if (firstBrace !== -1 && lastBrace > firstBrace) {
      try {
        return JSON.parse(trimmed.slice(firstBrace, lastBrace + 1));
      } catch (_thirdErr) {
        return null;
      }
    }
    return null;
  }
}

/**
 * OCR fallback when the configured NVIDIA_VISION_MODEL does not accept vision image_url input.
 * Uses any pre-extracted OCR text on the payment document or extracts printable receipt text from the image buffer.
 */
async function extractOcrTextForFallback(imageBuffer, paymentData) {
  const clientOcr = String(paymentData?.ocrFallbackText || "").trim();
  if (clientOcr.length > 0) {
    return clientOcr;
  }
  // Heuristic printable string scan from JPEG/PNG metadata/XMP/EXIF or text chunks if client OCR was not provided
  try {
    const rawAscii = imageBuffer
      .toString("latin1")
      .replace(/[^\x20-\x7E\r\n]/g, " ")
      .replace(/\s+/g, " ")
      .trim();
    const relevantTokens = rawAscii.match(
      /(?:UPI|UTR|Ref|INR|Rs|Paid|Success|Completed|[0-9]{12}|[a-zA-Z0-9.\-_]{2,}@[a-zA-Z]{2,}|[0-9]{4}-[0-9]{2}-[0-9]{2})/gi
    );
    if (relevantTokens && relevantTokens.length > 0) {
      return relevantTokens.slice(0, 60).join(" ");
    }
  } catch (_e) {}
  return "";
}

/**
 * Calls https://integrate.api.nvidia.com/v1/chat/completions with a 20-second timeout
 * and up to 2 retries (max 3 total attempts).
 */
async function callNvidiaEndpointWithRetry(payload, apiKey) {
  let lastError = null;
  for (let attempt = 0; attempt <= NVIDIA_MAX_RETRIES; attempt++) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), NVIDIA_TIMEOUT_MS);
    try {
      const response = await fetch(NVIDIA_CHAT_COMPLETIONS_URL, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Accept: "application/json",
          Authorization: `Bearer ${apiKey}`,
        },
        body: JSON.stringify(payload),
        signal: controller.signal,
      });
      clearTimeout(timer);

      const responseText = await response.text();
      if (!response.ok) {
        const err = new Error(
          `NVIDIA API HTTP ${response.status}: ${responseText.slice(0, 400)}`
        );
        err.status = response.status;
        err.body = responseText;
        // Do not retry 4xx client errors except 408/429
        if (
          response.status >= 400 &&
          response.status < 500 &&
          response.status !== 408 &&
          response.status !== 429
        ) {
          throw err;
        }
        lastError = err;
      } else {
        const bodyJson = JSON.parse(responseText);
        const content =
          bodyJson?.choices?.[0]?.message?.content || "";
        return {
          ok: true,
          attemptCount: attempt + 1,
          rawContent: typeof content === "string" ? content : JSON.stringify(content),
          rawApiResponse: bodyJson,
        };
      }
    } catch (err) {
      clearTimeout(timer);
      lastError = err;
      if (
        err.status &&
        err.status >= 400 &&
        err.status < 500 &&
        err.status !== 408 &&
        err.status !== 429
      ) {
        break;
      }
    }

    if (attempt < NVIDIA_MAX_RETRIES) {
      const backoffMs = 800 * Math.pow(2, attempt);
      await new Promise((resolve) => setTimeout(resolve, backoffMs));
    }
  }

  return {
    ok: false,
    error: lastError ? lastError.message : "NVIDIA API request failed",
    status: lastError?.status || 0,
  };
}

/**
 * Builds and executes the NVIDIA Vision (or OCR fallback) extraction request.
 * System prompt strictly instructs: "सिर्फ JSON लौटाओ"
 * Requests exact fields: amount, payee_upi, payee_name, utr, txn_datetime (ISO), status_text, confidence (0 to 1).
 */
async function analyzeScreenshotWithNvidia({
  base64Image,
  mimeType = "image/jpeg",
  imageBuffer,
  paymentData,
}) {
  const apiKey = getConfiguredNvidiaApiKey();
  const modelName = getConfiguredNvidiaVisionModel();

  if (!apiKey || apiKey === "YOUR_NVIDIA_API_KEY") {
    return {
      parseSuccess: false,
      usedOcrFallback: false,
      modelUsed: modelName,
      rawText: "",
      errorReason: "NVIDIA_API_KEY secret is not configured in Firebase Secret Manager",
      parsed: null,
    };
  }

  const systemPrompt =
    "सिर्फ JSON लौटाओ। Do not include markdown blocks or explanations. Return ONLY a single valid JSON object.";
  const extractionPrompt =
    "Extract the UPI payment receipt details from this payment screenshot and return ONLY valid JSON with these exact fields: " +
    '{"amount": number or null, "payee_upi": string or null, "payee_name": string or null, "utr": string (12-digit UPI UTR/Ref number) or null, "txn_datetime": string (ISO 8601 datetime) or null, "status_text": string or null, "confidence": number between 0 and 1}.';

  let useVision = isNvidiaModelVisionCapable(modelName);
  let usedOcrFallback = false;
  let apiResult = null;

  if (useVision) {
    const visionPayload = {
      model: modelName,
      temperature: 0,
      max_tokens: 512,
      messages: [
        {
          role: "system",
          content: systemPrompt,
        },
        {
          role: "user",
          content: [
            {
              type: "image_url",
              image_url: {
                url: `data:${mimeType};base64,${base64Image}`,
              },
            },
            {
              type: "text",
              text: extractionPrompt,
            },
          ],
        },
      ],
    };

    apiResult = await callNvidiaWithVisionOrFallback(visionPayload, apiKey);
    // If the configured model rejected image_url modality (e.g. HTTP 400/422), fall back to OCR text prompt
    if (!apiResult.ok && (apiResult.status === 400 || apiResult.status === 422)) {
      useVision = false;
    }
  }

  if (!useVision) {
    usedOcrFallback = true;
    const ocrText = await extractOcrTextForFallback(imageBuffer, paymentData);
    if (!ocrText) {
      return {
        parseSuccess: false,
        usedOcrFallback: true,
        modelUsed: modelName,
        rawText: "",
        errorReason:
          "Configured NVIDIA_VISION_MODEL does not accept vision input and no OCR text was available for fallback",
        parsed: null,
      };
    }

    const ocrPayload = {
      model: modelName,
      temperature: 0,
      max_tokens: 512,
      messages: [
        {
          role: "system",
          content: systemPrompt,
        },
        {
          role: "user",
          content: `${extractionPrompt}\n\nOCR Receipt Text:\n${ocrText}`,
        },
      ],
    };
    apiResult = await callNvidiaEndpointWithRetry(ocrPayload, apiKey);
  }

  if (!apiResult || !apiResult.ok) {
    return {
      parseSuccess: false,
      usedOcrFallback,
      modelUsed: modelName,
      rawText: "",
      errorReason: apiResult?.error || "NVIDIA API call failed after retries",
      parsed: null,
    };
  }

  const parsed = safeParseNvidiaJson(apiResult.rawContent);
  if (!parsed || typeof parsed !== "object") {
    return {
      parseSuccess: false,
      usedOcrFallback,
      modelUsed: modelName,
      rawText: apiResult.rawContent || "",
      errorReason: "JSON.parse failed on NVIDIA model response",
      parsed: null,
    };
  }

  return {
    parseSuccess: true,
    usedOcrFallback,
    modelUsed: modelName,
    rawText: apiResult.rawContent || "",
    errorReason: null,
    parsed,
  };
}

async function callNvidiaWithVisionOrFallback(visionPayload, apiKey) {
  return await callNvidiaEndpointWithRetry(visionPayload, apiKey);
}

/**
 * Fulfills an APPROVED in-house payment (either approved automatically by server rule checks
 * or approved by an Admin from MANUAL_REVIEW).
 */
async function fulfillApprovedInHousePayment(db, paymentId, paymentData, verifiedUtr) {
  const productType = String(paymentData.productType || "").toUpperCase();
  const userId = String(paymentData.userId || "").trim();
  const creatorId = String(paymentData.creatorId || "").trim();
  const contentId = String(paymentData.contentId || "").trim();
  const orderId = String(paymentData.orderId || paymentId).trim();
  const amountInr = Number(paymentData.expectedAmount || 0);
  const now = Date.now();

  if (!userId || amountInr <= 0) return;

  // 1. Update payment_orders/{orderId} if it exists
  if (orderId) {
    await db
      .collection("payment_orders")
      .doc(orderId)
      .set(
        {
          status: "VERIFIED",
          utrNumber: verifiedUtr || "",
          providerTxnId: verifiedUtr || paymentId,
          verifiedAt: now,
        },
        { merge: true }
      );
  }

  // 2. Product-specific fulfillment
  if (
    (productType === "INDIVIDUAL_POST_UNLOCK" ||
      productType === "EXCLUSIVE_POST" ||
      productType === "POST" ||
      productType === "REEL" ||
      productType === "STORY") &&
    contentId &&
    creatorId
  ) {
    try {
      await grantImmediateExclusivePurchase({
        buyerId: userId,
        creatorId,
        contentId,
        contentType: productType === "STORY" ? "STORY" : "POST",
        amountInr,
        paymentId: verifiedUtr || paymentId,
        paymentMethod: "IN_HOUSE_UPI_AI",
        paymentMode: "LIVE",
        debitBuyerWallet: false,
      });
    } catch (err) {
      console.error("Exclusive unlock fulfillment error:", err);
    }
  } else if (productType === "WALLET_DEPOSIT") {
    const handlers = createWalletSecurityHandlers({ db });
    await db.runTransaction(async (txn) => {
      await handlers.executeAtomicWalletMutation({
        db,
        txn,
        uid: userId,
        transactionId: `DEP_AI_${paymentId}`,
        type: "WALLET_DEPOSIT",
        direction: "CREDIT_AVAILABLE",
        description: `UPI Wallet Deposit verified (UTR: ${verifiedUtr || paymentId})`,
        actorUid: "SYSTEM_PAYMENT_AI",
        deltaInr: amountInr,
        deltaCoins: Math.floor(amountInr * 10),
        nowMs: now,
      });
    });
  } else if (productType === "BLUE_TICK_VERIFICATION") {
    await db
      .collection("users")
      .doc(userId)
      .set(
        {
          verificationPaid: true,
          verificationPaymentId: paymentId,
          verificationUtr: verifiedUtr || "",
        },
        { merge: true }
      );
  }
}

/**
 * Core Server-Side Verification & Deterministic Rule Engine for `payments/{paymentId}`.
 * AI output NEVER directly approves a payment; every decision must pass all rule checks.
 */
async function evaluatePaymentScreenshotOnServer({
  db,
  paymentId,
  imageBuffer,
  mimeType = "image/jpeg",
  storagePath = "",
}) {
  const paymentRef = db.collection("payments").doc(paymentId);
  const paymentSnap = await paymentRef.get();

  if (!paymentSnap.exists) {
    console.warn(`verifyPayment: payments/${paymentId} does not exist.`);
    return { status: "NOT_FOUND", paymentId };
  }

  const paymentData = paymentSnap.data() || {};
  // Do not re-process already terminal APPROVED or REJECTED records unless explicitly requested
  if (paymentData.status === "APPROVED" || paymentData.status === "REJECTED") {
    return {
      status: paymentData.status,
      decision: paymentData.decision || paymentData.status,
      alreadyFinalized: true,
      paymentId,
    };
  }

  // Record authoritative server timestamp for uploadedAt
  const serverUploadedAtMs = Date.now();
  await paymentRef.set(
    {
      status: "VERIFYING",
      screenshotStoragePath: storagePath || paymentData.screenshotStoragePath || "",
      uploadedAt: admin.firestore.FieldValue.serverTimestamp(),
    },
    { merge: true }
  );

  const createdAtMs =
    toTimestampMillis(paymentData.createdAt) || serverUploadedAtMs - 60 * 1000;
  const paymentDeadlineMs =
    toTimestampMillis(paymentData.paymentDeadline) ||
    createdAtMs + PAYMENT_DEADLINE_WINDOW_MS;

  // Rule Check 1: uploadedAt (serverTimestamp) > paymentDeadline -> REJECTED (deadline over)
  const deadlinePassed = serverUploadedAtMs <= paymentDeadlineMs;
  if (!deadlinePassed) {
    const deadlineDecision = {
      status: "REJECTED",
      decision: "REJECTED",
      decisionReason: "REJECTED: Payment deadline over (uploadedAt > paymentDeadline).",
      ruleChecks: {
        deadlinePassed: false,
        utrValid: false,
        utrUnique: false,
        amountMatched: false,
        payeeUpiMatched: false,
        txnDatetimeInWindow: false,
        statusSuccess: false,
        confidencePassed: false,
      },
      verifiedAt: admin.firestore.FieldValue.serverTimestamp(),
    };
    await paymentRef.set(deadlineDecision, { merge: true });
    return { ...deadlineDecision, paymentId };
  }

  // Call NVIDIA Vision API (or OCR fallback if model is non-vision)
  const base64Image = imageBuffer.toString("base64");
  const aiAnalysis = await analyzeScreenshotWithNvidia({
    base64Image,
    mimeType,
    imageBuffer,
    paymentData,
  });

  // If JSON.parse or API call failed -> MANUAL_REVIEW
  if (!aiAnalysis.parseSuccess || !aiAnalysis.parsed) {
    const manualOutcome = {
      status: "MANUAL_REVIEW",
      decision: "MANUAL_REVIEW",
      decisionReason: `MANUAL_REVIEW: ${aiAnalysis.errorReason || "Unable to parse AI JSON response"}`,
      confidence: 0,
      aiResponse: {
        rawText: (aiAnalysis.rawText || "").slice(0, 2000),
        modelUsed: aiAnalysis.modelUsed || "",
        usedOcrFallback: Boolean(aiAnalysis.usedOcrFallback),
        parseError: aiAnalysis.errorReason || "JSON.parse failed",
      },
      ruleChecks: {
        deadlinePassed: true,
        utrValid: false,
        utrUnique: false,
        amountMatched: false,
        payeeUpiMatched: false,
        txnDatetimeInWindow: false,
        statusSuccess: false,
        confidencePassed: false,
      },
      verifiedAt: admin.firestore.FieldValue.serverTimestamp(),
    };
    await paymentRef.set(manualOutcome, { merge: true });
    return { ...manualOutcome, paymentId };
  }

  const parsed = aiAnalysis.parsed;
  const extractedAmount =
    parsed.amount !== null && parsed.amount !== undefined && parsed.amount !== ""
      ? Number(String(parsed.amount).replace(/[^0-9.]/g, ""))
      : NaN;
  const extractedPayeeUpi = String(parsed.payee_upi || "").trim();
  const extractedPayeeName = String(parsed.payee_name || "").trim();
  const rawUtr = String(parsed.utr || "").trim();
  const cleanUtr = rawUtr.replace(/\s+/g, "");
  const extractedTxnDatetime = String(parsed.txn_datetime || "").trim();
  const extractedStatusText = String(parsed.status_text || "").trim();
  const rawConfidence = Number(parsed.confidence);
  const confidence = Number.isFinite(rawConfidence)
    ? Math.max(0, Math.min(1, rawConfidence))
    : 0;

  const aiResponseRecord = {
    amount: Number.isFinite(extractedAmount) ? extractedAmount : null,
    payee_upi: extractedPayeeUpi || null,
    payee_name: extractedPayeeName || null,
    utr: cleanUtr || null,
    txn_datetime: extractedTxnDatetime || null,
    status_text: extractedStatusText || null,
    confidence,
    modelUsed: aiAnalysis.modelUsed,
    usedOcrFallback: Boolean(aiAnalysis.usedOcrFallback),
    rawText: (aiAnalysis.rawText || "").slice(0, 2000),
  };

  // Fetch authoritative merchant UPI settings to compare against
  const expectedAmount = Number(paymentData.expectedAmount || 0);
  const expectedPayeeUpi = String(paymentData.expectedPayeeUpi || "")
    .trim()
    .toLowerCase();
  let allowedMerchantUpis = new Set(
    [expectedPayeeUpi].filter((u) => u && u.length > 0)
  );
  try {
    const settingsSnap = await db
      .collection("admin_settings")
      .doc("payment_settings")
      .get();
    if (settingsSnap.exists) {
      const sData = settingsSnap.data() || {};
      [sData.primary_upi_id, sData.secondary_upi_id, sData.upi_id]
        .map((v) => String(v || "").trim().toLowerCase())
        .filter((v) => v.length > 0)
        .forEach((v) => allowedMerchantUpis.add(v));
    }
  } catch (_e) {}

  // Rule Check 2: UTR empty or format invalid -> MANUAL_REVIEW
  // Standard Indian UPI UTR is 12 digits
  const utrValid = /^[0-9]{12}$/.test(cleanUtr);
  if (!utrValid) {
    const invalidUtrOutcome = {
      status: "MANUAL_REVIEW",
      decision: "MANUAL_REVIEW",
      decisionReason: cleanUtr
        ? `MANUAL_REVIEW: Invalid UTR format (${cleanUtr}). Expected 12-digit numeric UPI UTR.`
        : "MANUAL_REVIEW: UTR missing or unreadable in screenshot.",
      confidence,
      extractedAmount: Number.isFinite(extractedAmount) ? extractedAmount : 0,
      extractedPayeeUpi,
      extractedPayeeName,
      extractedUtr: cleanUtr,
      extractedTxnDatetime,
      extractedStatusText,
      aiResponse: aiResponseRecord,
      ruleChecks: {
        deadlinePassed: true,
        utrValid: false,
        utrUnique: false,
        amountMatched: false,
        payeeUpiMatched: false,
        txnDatetimeInWindow: false,
        statusSuccess: false,
        confidencePassed: confidence >= 0.85,
      },
      verifiedAt: admin.firestore.FieldValue.serverTimestamp(),
    };
    await paymentRef.set(invalidUtrOutcome, { merge: true });
    return { ...invalidUtrOutcome, paymentId };
  }

  // Evaluate field checks prior to transaction
  const hasExtractedAmount = Number.isFinite(extractedAmount) && extractedAmount > 0;
  const amountMatched =
    hasExtractedAmount && Math.abs(extractedAmount - expectedAmount) < 0.01;
  const amountClearlyMismatched =
    hasExtractedAmount && Math.abs(extractedAmount - expectedAmount) >= 0.01;

  const normalizedExtractedUpi = extractedPayeeUpi.toLowerCase();
  const hasExtractedUpi = normalizedExtractedUpi.length >= 3 && normalizedExtractedUpi.includes("@");
  const payeeUpiMatched =
    hasExtractedUpi && allowedMerchantUpis.has(normalizedExtractedUpi);
  const payeeUpiClearlyMismatched =
    hasExtractedUpi &&
    allowedMerchantUpis.size > 0 &&
    !allowedMerchantUpis.has(normalizedExtractedUpi);

  const normalizedStatus = extractedStatusText.toLowerCase();
  const statusSuccess =
    /\b(success|successful|completed|paid|succeeded|done)\b/i.test(normalizedStatus) ||
    normalizedStatus.includes("सफल");
  const statusClearlyFailed =
    /\b(fail|failed|declined|rejected|cancelled|canceled|expired|error)\b/i.test(
      normalizedStatus
    ) || normalizedStatus.includes("असफल");

  const parsedTxnMs = extractedTxnDatetime ? Date.parse(extractedTxnDatetime) : NaN;
  const hasValidTxnDatetime = Number.isFinite(parsedTxnMs) && parsedTxnMs > 0;
  // Allow 10-minute clock tolerance before order creation up to paymentDeadline
  const windowStartMs = createdAtMs - 10 * 60 * 1000;
  const windowEndMs = paymentDeadlineMs + 60 * 1000;
  const txnDatetimeInWindow =
    hasValidTxnDatetime &&
    parsedTxnMs >= windowStartMs &&
    parsedTxnMs <= windowEndMs;
  const txnDatetimeClearlyOutOfWindow =
    hasValidTxnDatetime &&
    (parsedTxnMs < windowStartMs || parsedTxnMs > windowEndMs);

  const confidencePassed = confidence >= 0.85;

  // Rule Check 3: Atomically create utrs/{utr} inside a Firestore transaction
  // If utrs/{utr} already exists for another payment -> REJECTED (duplicate UTR)
  let transactionOutcome = null;

  await db.runTransaction(async (txn) => {
    const utrRef = db.collection("utrs").doc(cleanUtr);
    const utrSnap = await txn.get(utrRef);

    let utrUnique = true;
    if (utrSnap.exists) {
      const existingPaymentId = String(utrSnap.data()?.paymentId || "");
      if (existingPaymentId && existingPaymentId !== paymentId) {
        utrUnique = false;
      }
    }

    const ruleChecks = {
      deadlinePassed: true,
      utrValid: true,
      utrUnique,
      amountMatched,
      payeeUpiMatched,
      txnDatetimeInWindow,
      statusSuccess,
      confidencePassed,
    };

    let decision = "MANUAL_REVIEW";
    let decisionReason = "MANUAL_REVIEW: Requires human admin verification.";

    if (!utrUnique) {
      decision = "REJECTED";
      decisionReason = `REJECTED: Duplicate UTR (${cleanUtr}) has already been used.`;
    } else if (amountClearlyMismatched) {
      decision = "REJECTED";
      decisionReason = `REJECTED: Amount mismatch — expected ₹${expectedAmount}, screenshot shows ₹${extractedAmount}.`;
    } else if (payeeUpiClearlyMismatched) {
      decision = "REJECTED";
      decisionReason = `REJECTED: Payee UPI mismatch — expected ${expectedPayeeUpi}, screenshot shows ${extractedPayeeUpi}.`;
    } else if (statusClearlyFailed) {
      decision = "REJECTED";
      decisionReason = `REJECTED: Payment status in screenshot is '${extractedStatusText}'.`;
    } else if (txnDatetimeClearlyOutOfWindow) {
      decision = "REJECTED";
      decisionReason = `REJECTED: Transaction datetime (${extractedTxnDatetime}) is outside the order payment deadline window.`;
    } else if (
      deadlinePassed &&
      utrValid &&
      utrUnique &&
      amountMatched &&
      payeeUpiMatched &&
      txnDatetimeInWindow &&
      statusSuccess &&
      confidencePassed
    ) {
      decision = "APPROVED";
      decisionReason = `APPROVED: All server rule checks passed with confidence ${(confidence * 100).toFixed(1)}%.`;
    } else {
      // Ambiguous or low confidence -> MANUAL_REVIEW
      const missingReasons = [];
      if (!amountMatched) missingReasons.push("amount unreadable");
      if (!payeeUpiMatched) missingReasons.push("payee_upi unreadable");
      if (!txnDatetimeInWindow) missingReasons.push("txn_datetime unreadable/missing");
      if (!statusSuccess) missingReasons.push(`status_text '${extractedStatusText || "missing"}' uncertain`);
      if (!confidencePassed) missingReasons.push(`confidence ${(confidence * 100).toFixed(0)}% < 85%`);
      decision = "MANUAL_REVIEW";
      decisionReason = `MANUAL_REVIEW: ${missingReasons.join(", ") || "Partial verification"}`;
    }

    // Create utrs/{utr} inside the transaction when unique and not rejected
    if (utrUnique && !utrSnap.exists && decision !== "REJECTED") {
      txn.create(utrRef, {
        utr: cleanUtr,
        paymentId,
        orderId: String(paymentData.orderId || paymentId),
        userId: String(paymentData.userId || ""),
        amount: Number.isFinite(extractedAmount) ? extractedAmount : expectedAmount,
        payeeUpi: extractedPayeeUpi || expectedPayeeUpi,
        status: decision === "APPROVED" ? "APPROVED" : "CLAIMED",
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
      });
    }

    transactionOutcome = {
      status: decision,
      decision,
      decisionReason,
      confidence,
      extractedAmount: Number.isFinite(extractedAmount) ? extractedAmount : 0,
      extractedPayeeUpi,
      extractedPayeeName,
      extractedUtr: cleanUtr,
      extractedTxnDatetime,
      extractedStatusText,
      aiResponse: aiResponseRecord,
      ruleChecks,
      verifiedAt: admin.firestore.FieldValue.serverTimestamp(),
    };

    txn.set(paymentRef, transactionOutcome, { merge: true });
  });

  if (transactionOutcome && transactionOutcome.decision === "APPROVED") {
    await fulfillApprovedInHousePayment(db, paymentId, paymentData, cleanUtr);
  }

  return { ...transactionOutcome, paymentId };
}

/**
 * 2. verifyPayment Function (Firebase Cloud Functions 2nd Gen, asia-south1)
 * Triggered automatically when a payment screenshot is uploaded to Cloud Storage at:
 *   payment_screenshots/{userId}/{paymentId}/{fileName}
 */
exports.verifyPayment = onObjectFinalized(
  {
    region: "asia-south1",
    secrets: [NVIDIA_API_KEY],
    timeoutSeconds: 120,
    memory: "512MiB",
  },
  async (event) => {
    const object = event.data;
    const filePath = String(object?.name || "");
    const contentType = String(object?.contentType || "image/jpeg");

    // Match payment_screenshots/{userId}/{paymentId}/{fileName}
    const pathMatch = filePath.match(
      /^payment_screenshots\/([^/]+)\/([^/]+)\/([^/]+)$/
    );
    const metadataPaymentId = object?.metadata?.paymentId;
    const paymentId = pathMatch ? pathMatch[2] : metadataPaymentId;

    if (!paymentId) {
      return null;
    }

    if (!contentType.startsWith("image/")) {
      console.warn(`verifyPayment skipped non-image file: ${filePath} (${contentType})`);
      return null;
    }

    const db = admin.firestore();
    const bucket = admin.storage().bucket(object.bucket);
    const [imageBuffer] = await bucket.file(filePath).download();

    return await evaluatePaymentScreenshotOnServer({
      db,
      paymentId,
      imageBuffer,
      mimeType: contentType,
      storagePath: filePath,
    });
  }
);

/**
 * 2nd Gen asia-south1 Callable allowing the client to trigger or retry server-side
 * verification for an uploaded screenshot on `payments/{paymentId}`.
 */
exports.triggerVerifyPayment = onCall(
  {
    region: "asia-south1",
    secrets: [NVIDIA_API_KEY],
    timeoutSeconds: 120,
    memory: "512MiB",
  },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Authentication required");
    }
    const paymentId = String(request.data?.paymentId || "").trim();
    if (!paymentId) {
      throw new HttpsError("invalid-argument", "paymentId is required");
    }

    const db = admin.firestore();
    const paymentSnap = await db.collection("payments").doc(paymentId).get();
    if (!paymentSnap.exists) {
      throw new HttpsError("not-found", "Payment verification record not found");
    }

    const paymentData = paymentSnap.data() || {};
    const isAdmin = await isAdminCaller(db, request.auth);
    if (paymentData.userId !== request.auth.uid && !isAdmin) {
      throw new HttpsError("permission-denied", "Not authorized for this payment");
    }

    let imageBuffer = null;
    let mimeType = "image/jpeg";
    const storagePath = String(
      request.data?.screenshotStoragePath || paymentData.screenshotStoragePath || ""
    ).trim();

    if (storagePath) {
      const bucket = admin.storage().bucket();
      const [downloaded] = await bucket.file(storagePath).download();
      imageBuffer = downloaded;
    } else if (request.data?.base64Image) {
      const cleanB64 = String(request.data.base64Image).replace(
        /^data:image\/[a-zA-Z+]+;base64,/,
        ""
      );
      imageBuffer = Buffer.from(cleanB64, "base64");
    } else if (paymentData.screenshotUrl && String(paymentData.screenshotUrl).startsWith("http")) {
      const resp = await fetch(String(paymentData.screenshotUrl));
      if (!resp.ok) {
        throw new HttpsError("failed-precondition", "Could not fetch screenshot URL");
      }
      const arrBuf = await resp.arrayBuffer();
      imageBuffer = Buffer.from(arrBuf);
      mimeType = resp.headers.get("content-type") || "image/jpeg";
    } else {
      throw new HttpsError("failed-precondition", "Screenshot not uploaded yet");
    }

    return await evaluatePaymentScreenshotOnServer({
      db,
      paymentId,
      imageBuffer,
      mimeType,
      storagePath,
    });
  }
);

/**
 * 5. Admin Manual Review Resolution Function (2nd Gen, asia-south1)
 * Approves or rejects a `MANUAL_REVIEW` payment, enforces UTR uniqueness in `utrs/{utr}`,
 * fulfills the order if approved, and writes an immutable entry to `admin_logs/{logId}`.
 */
exports.adminResolveManualPayment = onCall(
  {
    region: "asia-south1",
    timeoutSeconds: 60,
  },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Authentication required");
    }
    const db = admin.firestore();
    const isAdmin = await isAdminCaller(db, request.auth);
    if (!isAdmin) {
      throw new HttpsError("permission-denied", "Admin access required");
    }

    const paymentId = String(request.data?.paymentId || "").trim();
    const newDecision = String(request.data?.decision || "")
      .trim()
      .toUpperCase();
    const reason = String(
      request.data?.reason ||
        (newDecision === "APPROVED"
          ? "Approved by Admin after manual screenshot verification"
          : "Rejected by Admin during manual review")
    ).trim();
    const overrideUtr = String(request.data?.utr || "").trim();

    if (!paymentId || (newDecision !== "APPROVED" && newDecision !== "REJECTED")) {
      throw new HttpsError(
        "invalid-argument",
        "paymentId and decision ('APPROVED' or 'REJECTED') are required"
      );
    }

    const paymentRef = db.collection("payments").doc(paymentId);
    let paymentData = null;
    let finalUtr = "";

    await db.runTransaction(async (txn) => {
      const snap = await txn.get(paymentRef);
      if (!snap.exists) {
        throw new HttpsError("not-found", "Payment record not found");
      }
      paymentData = snap.data() || {};
      const previousStatus = String(paymentData.status || "MANUAL_REVIEW");
      if (previousStatus === "APPROVED" && newDecision === "APPROVED") {
        throw new HttpsError("failed-precondition", "Payment is already APPROVED");
      }

      finalUtr =
        overrideUtr ||
        String(paymentData.extractedUtr || paymentData.clientSubmittedUtr || "").trim();

      if (newDecision === "APPROVED" && /^[0-9]{12}$/.test(finalUtr)) {
        const utrRef = db.collection("utrs").doc(finalUtr);
        const utrSnap = await txn.get(utrRef);
        if (utrSnap.exists && utrSnap.data()?.paymentId !== paymentId) {
          throw new HttpsError(
            "already-exists",
            `Duplicate UTR: ${finalUtr} is already claimed by payment ${utrSnap.data()?.paymentId}`
          );
        }
        txn.set(
          utrRef,
          {
            utr: finalUtr,
            paymentId,
            orderId: String(paymentData.orderId || paymentId),
            userId: String(paymentData.userId || ""),
            amount: Number(paymentData.expectedAmount || 0),
            payeeUpi: String(paymentData.expectedPayeeUpi || ""),
            status: "APPROVED",
            createdAt: admin.firestore.FieldValue.serverTimestamp(),
          },
          { merge: true }
        );
      } else if (newDecision === "REJECTED" && /^[0-9]{12}$/.test(finalUtr)) {
        const utrRef = db.collection("utrs").doc(finalUtr);
        const utrSnap = await txn.get(utrRef);
        if (utrSnap.exists && utrSnap.data()?.paymentId === paymentId) {
          txn.delete(utrRef);
        }
      }

      txn.update(paymentRef, {
        status: newDecision,
        decision: newDecision,
        decisionReason: reason,
        reviewNote: reason,
        reviewedBy: request.auth.uid,
        reviewedAt: admin.firestore.FieldValue.serverTimestamp(),
        ...(finalUtr ? { extractedUtr: finalUtr } : {}),
      });

      const logRef = db.collection("admin_logs").doc();
      txn.set(logRef, {
        paymentId,
        orderId: String(paymentData.orderId || paymentId),
        userId: String(paymentData.userId || ""),
        utr: finalUtr,
        amount: Number(paymentData.expectedAmount || 0),
        previousStatus,
        newStatus: newDecision,
        action:
          newDecision === "APPROVED"
            ? "APPROVE_MANUAL_PAYMENT"
            : "REJECT_MANUAL_PAYMENT",
        reason,
        aiConfidence: Number(paymentData.confidence || 0),
        adminId: request.auth.uid,
        adminEmail: String(request.auth.token?.email || ""),
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
      });
    });

    if (newDecision === "APPROVED" && paymentData) {
      await fulfillApprovedInHousePayment(db, paymentId, paymentData, finalUtr);
    }

    return {
      success: true,
      paymentId,
      decision: newDecision,
      reason,
      utr: finalUtr,
    };
  }
);

// ============================================================================
// SERVER-AUTHORITATIVE WALLET, SPIN, GIFT, REFERRAL & ADMIN SECURITY ENDPOINTS
// ============================================================================
exports.walletConvertCurrency = wrapSecureCallable("convertCurrency");
exports.requestWithdrawal = wrapSecureCallable("requestWithdrawal");
exports.adminProcessWithdrawal = wrapSecureCallable("adminProcessWithdrawal");
exports.spinWheel = wrapSecureCallable("spinWheel");
exports.adminSetSpinEnabled = wrapSecureCallable("adminSetSpinEnabled");
exports.claimDailyCheckIn = wrapSecureCallable("claimDailyCheckIn");
exports.sendGiftOrTip = wrapSecureCallable("sendGiftOrTip");
exports.redeemReferralCode = wrapSecureCallable("redeemReferralCode");
exports.claimReferralMilestone = wrapSecureCallable("claimReferralMilestone");
exports.claimLeaderboardBonus = wrapSecureCallable("claimLeaderboardBonus");
exports.purchaseCosmetic = wrapSecureCallable("purchaseCosmetic");
exports.dropLuckyBox = wrapSecureCallable("dropLuckyBox");
exports.claimLuckyBox = wrapSecureCallable("claimLuckyBox");
exports.adminAdjustWallet = wrapSecureCallable("adminAdjustWallet");
exports.adminToggleWalletLock = wrapSecureCallable("adminToggleWalletLock");
exports.adminApproveDepositOrder = wrapSecureCallable("adminApproveDepositOrder");
exports.adminRejectDepositOrder = wrapSecureCallable("adminRejectDepositOrder");
exports.adminScanWrongBalances = wrapSecureCallable("adminScanWrongBalances");

exports.adminSetUserRole = functions.https.onCall(async (data, context) => {
  const db = admin.firestore();
  const handlers = createWalletSecurityHandlers({ db });
  let adminUid;
  try {
    adminUid = await handlers.assertAdminCaller(db, context.auth);
  } catch (err) {
    throw mapToHttpsError(err);
  }
  const targetUid = String(data?.userId || "").trim();
  const makeAdmin = Boolean(data?.isAdmin);
  if (!targetUid) {
    throw new functions.https.HttpsError("invalid-argument", "userId required");
  }
  await db.collection("users").doc(targetUid).set(
    {
      isAdmin: makeAdmin,
      role: makeAdmin ? "admin" : "user",
    },
    { merge: true }
  );
  await db.collection("admin_logs").doc(`ROLE_${targetUid}_${Date.now()}`).set({
    paymentId: targetUid,
    userId: targetUid,
    amount: 0,
    previousStatus: makeAdmin ? "USER" : "ADMIN",
    newStatus: makeAdmin ? "APPROVED" : "REJECTED",
    action: makeAdmin ? "APPROVE_MANUAL_PAYMENT" : "REJECT_MANUAL_PAYMENT",
    reason: `Admin role set to ${makeAdmin} by ${adminUid}`,
    adminId: adminUid,
    createdAt: admin.firestore.FieldValue.serverTimestamp(),
  });
  return { success: true, userId: targetUid, isAdmin: makeAdmin };
});

// ============================================================================
// GOOGLE DRIVE 5 TB SERVER POOL HELPERS & UPLOAD SESSION CALLABLES
// Keeps OAuth refresh tokens strictly server-side in `admin_secrets/drive_pool_credentials`.
// ============================================================================
const DRIVE_APP_FOLDER_NAME = "SocialIndia_App_Media";

async function getServerDriveOAuthCredentials(db) {
  const secretSnap = await db.collection("admin_secrets").doc("drive_pool_credentials").get();
  const sData = secretSnap.exists ? (secretSnap.data() || {}) : {};
  const clientId = String(sData.clientId || process.env.GOOGLE_DRIVE_CLIENT_ID || "").trim();
  const clientSecret = String(sData.clientSecret || process.env.GOOGLE_DRIVE_CLIENT_SECRET || "").trim();
  const refreshToken = String(sData.refreshToken || process.env.GOOGLE_DRIVE_REFRESH_TOKEN || "").trim();
  const cachedFolderId = String(sData.folderId || "").trim();
  if (!clientId || !clientSecret || !refreshToken) {
    throw new functions.https.HttpsError(
      "failed-precondition",
      "5 TB Drive OAuth refresh credentials not configured yet on server."
    );
  }
  const tokenResp = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      client_id: clientId,
      client_secret: clientSecret,
      refresh_token: refreshToken,
      grant_type: "refresh_token",
    }).toString(),
  });
  const tokenJson = await tokenResp.json();
  if (!tokenResp.ok || !tokenJson.access_token) {
    throw new functions.https.HttpsError(
      "failed-precondition",
      `Drive OAuth refresh failed: ${tokenJson.error_description || tokenJson.error || tokenResp.status}`
    );
  }
  return { accessToken: tokenJson.access_token, cachedFolderId };
}

async function ensureDrivePublicPermissionWithRetry(fileId, accessToken, maxRetries = 3) {
  for (let attempt = 1; attempt <= maxRetries; attempt++) {
    try {
      const resp = await fetch(
        `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(fileId)}/permissions?supportsAllDrives=true`,
        {
          method: "POST",
          headers: {
            Authorization: `Bearer ${accessToken}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ type: "anyone", role: "reader" }),
        }
      );
      if (resp.ok || resp.status === 200 || resp.status === 201) {
        return true;
      }
      const txt = await resp.text();
      if (txt.toLowerCase().includes("alreadyexists")) return true;
    } catch (_) {}
    if (attempt < maxRetries) {
      await new Promise((r) => setTimeout(r, 500 * Math.pow(2, attempt - 1)));
    }
  }
  return false;
}

async function refreshAccountOAuthToken(clientId, clientSecret, refreshToken) {
  if (!clientId || !refreshToken || refreshToken.startsWith("ya29.") || refreshToken.startsWith("pool_linked_")) {
    return null;
  }
  const params = new URLSearchParams({
    client_id: clientId,
    refresh_token: refreshToken,
    grant_type: "refresh_token",
  });
  if (clientSecret) params.set("client_secret", clientSecret);

  const tokenResp = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: params.toString(),
  });
  const tokenJson = await tokenResp.json();
  if (tokenResp.ok && tokenJson.access_token) {
    return {
      accessToken: tokenJson.access_token,
      expiresAtMs: Date.now() + Number(tokenJson.expires_in || 3600) * 1000,
    };
  }
  return null;
}

async function resolvePoolAccountToken(db, accountId, accData, globalSecretData) {
  const clientId = String(accData.clientId || globalSecretData?.clientId || "").trim();
  const clientSecret = String(accData.clientSecret || globalSecretData?.clientSecret || "").trim();
  const refreshToken = String(accData.refreshToken || "").trim();
  const storedAccess = String(accData.accessToken || "").trim();
  const tokenExpiry = Number(accData.tokenExpiry || 0);

  if (storedAccess && !storedAccess.startsWith("pool_linked_") && (tokenExpiry === 0 || tokenExpiry > Date.now() + 90_000)) {
    return storedAccess;
  }

  const refreshed = await refreshAccountOAuthToken(clientId, clientSecret, refreshToken);
  if (refreshed?.accessToken) {
    await db.collection("admin_drive_accounts").doc(accountId).set(
      { accessToken: refreshed.accessToken, tokenExpiry: refreshed.expiresAtMs },
      { merge: true }
    );
    return refreshed.accessToken;
  }

  if (storedAccess && !storedAccess.startsWith("pool_linked_")) {
    return storedAccess;
  }
  return null;
}

async function ensureServerSharedFolder(db, accessToken, cachedFolderId, accountDocId = null) {
  if (cachedFolderId) {
    const check = await fetch(
      `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(cachedFolderId)}?fields=id,trashed`,
      { headers: { Authorization: `Bearer ${accessToken}` } }
    );
    if (check.ok) {
      const info = await check.json();
      if (info && info.id && !info.trashed) {
        await ensureDrivePublicPermissionWithRetry(info.id, accessToken, 3);
        return info.id;
      }
    }
  }
  const q = encodeURIComponent(
    `name='${DRIVE_APP_FOLDER_NAME}' and mimeType='application/vnd.google-apps.folder' and trashed=false`
  );
  const searchResp = await fetch(
    `https://www.googleapis.com/drive/v3/files?q=${q}&fields=files(id,name)&pageSize=1`,
    { headers: { Authorization: `Bearer ${accessToken}` } }
  );
  if (searchResp.ok) {
    const searchJson = await searchResp.json();
    const existingId = searchJson?.files?.[0]?.id;
    if (existingId) {
      await ensureDrivePublicPermissionWithRetry(existingId, accessToken, 3);
      if (accountDocId) {
        await db.collection("admin_drive_accounts").doc(accountDocId).set({ folderId: existingId }, { merge: true });
      } else {
        await db.collection("admin_secrets").doc("drive_pool_credentials").set({ folderId: existingId }, { merge: true });
      }
      return existingId;
    }
  }
  const createResp = await fetch("https://www.googleapis.com/drive/v3/files?fields=id", {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      name: DRIVE_APP_FOLDER_NAME,
      mimeType: "application/vnd.google-apps.folder",
      description: "Social India shared app media (Anyone with link: Viewer)",
    }),
  });
  const created = await createResp.json();
  if (!createResp.ok || !created.id) {
    throw new functions.https.HttpsError("internal", "Could not create shared Drive app folder");
  }
  const ok = await ensureDrivePublicPermissionWithRetry(created.id, accessToken, 3);
  if (!ok) {
    throw new functions.https.HttpsError("internal", "Could not mark shared Drive folder as public reader");
  }
  if (accountDocId) {
    await db.collection("admin_drive_accounts").doc(accountDocId).set({ folderId: created.id }, { merge: true });
  } else {
    await db.collection("admin_secrets").doc("drive_pool_credentials").set({ folderId: created.id }, { merge: true });
  }
  return created.id;
}

exports.adminSaveDriveOAuthConfig = functions.https.onCall(async (data, context) => {
  const db = admin.firestore();
  if (!(await isAdminCaller(db, context.auth))) {
    throw new functions.https.HttpsError("permission-denied", "Admin only");
  }
  const clientId = String(data?.clientId || "").trim();
  const clientSecret = String(data?.clientSecret || "").trim();
  const refreshToken = String(data?.refreshToken || "").trim();
  const folderId = String(data?.folderId || "").trim();
  if (!clientId || !clientSecret || !refreshToken) {
    throw new functions.https.HttpsError("invalid-argument", "clientId, clientSecret, refreshToken required");
  }
  await db.collection("admin_secrets").doc("drive_pool_credentials").set(
    {
      clientId,
      clientSecret,
      refreshToken,
      folderId,
      updatedBy: context.auth.uid,
      updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    },
    { merge: true }
  );
  const { accessToken } = await getServerDriveOAuthCredentials(db);
  const resolvedFolderId = await ensureServerSharedFolder(db, accessToken, folderId);
  return { success: true, folderId: resolvedFolderId };
});

exports.mintDriveUploadSession = functions.https.onCall(async (data, context) => {
  if (!context.auth || !context.auth.uid) {
    throw new functions.https.HttpsError("unauthenticated", "Authentication required");
  }
  const db = admin.firestore();
  const fileName = String(data?.fileName || `SocialIndia_${Date.now()}.bin`).replace(/[^a-zA-Z0-9._-]/g, "_").slice(0, 120);
  const mimeType = String(data?.mimeType || "application/octet-stream").trim();
  const sizeBytes = Number(data?.sizeBytes || 0);
  if (!Number.isFinite(sizeBytes) || sizeBytes <= 0 || sizeBytes > 1024 * 1024 * 1024) {
    throw new functions.https.HttpsError("invalid-argument", "Valid file size <= 1 GB required");
  }

  const secretSnap = await db.collection("admin_secrets").doc("drive_pool_credentials").get();
  const globalSecretData = secretSnap.exists ? (secretSnap.data() || {}) : {};

  // Try Multi-Drive Admin Pool first (up to 100 active accounts, priority + LRU rotation + automatic full-rollover)
  const poolSnap = await db.collection("admin_drive_accounts").limit(100).get();
  const eligibleAccounts = poolSnap.docs
    .map((doc) => ({ id: doc.id, ...(doc.data() || {}) }))
    .filter((acc) => {
      if (acc.isActive === false || acc.isFull === true) return false;
      const total = Number(acc.totalStorageBytes || 15 * 1024 * 1024 * 1024);
      const used = Number(acc.usedStorageBytes || 0);
      const safeLimit = Math.max(1024 * 1024, total - 100 * 1024 * 1024);
      return used + sizeBytes < safeLimit;
    })
    .sort((a, b) => {
      const pDiff = Number(a.priorityOrder ?? 1) - Number(b.priorityOrder ?? 1);
      if (pDiff !== 0) return pDiff;
      return Number(a.lastUsedTimestamp ?? 0) - Number(b.lastUsedTimestamp ?? 0);
    });

  for (const acc of eligibleAccounts) {
    try {
      let accessToken = await resolvePoolAccountToken(db, acc.id, acc, globalSecretData);
      if (!accessToken) continue;

      let folderId = await ensureServerSharedFolder(db, accessToken, String(acc.folderId || "").trim(), acc.id);
      let initResp = await fetch(
        "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id,mimeType,size&supportsAllDrives=true",
        {
          method: "POST",
          headers: {
            Authorization: `Bearer ${accessToken}`,
            "Content-Type": "application/json; charset=UTF-8",
            "X-Upload-Content-Type": mimeType,
            "X-Upload-Content-Length": String(sizeBytes),
          },
          body: JSON.stringify({
            name: fileName,
            parents: [folderId],
            appProperties: { uploaderUid: context.auth.uid },
          }),
        }
      );

      // If cached accessToken returned 401/403, force-refresh via refreshToken and retry once
      if ((initResp.status === 401 || initResp.status === 403) && acc.refreshToken) {
        const clientId = String(acc.clientId || globalSecretData.clientId || "").trim();
        const clientSecret = String(acc.clientSecret || globalSecretData.clientSecret || "").trim();
        const fresh = await refreshAccountOAuthToken(clientId, clientSecret, String(acc.refreshToken || "").trim());
        if (fresh?.accessToken) {
          accessToken = fresh.accessToken;
          await db.collection("admin_drive_accounts").doc(acc.id).set(
            { accessToken, tokenExpiry: fresh.expiresAtMs },
            { merge: true }
          );
          folderId = await ensureServerSharedFolder(db, accessToken, String(acc.folderId || "").trim(), acc.id);
          initResp = await fetch(
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id,mimeType,size&supportsAllDrives=true",
            {
              method: "POST",
              headers: {
                Authorization: `Bearer ${accessToken}`,
                "Content-Type": "application/json; charset=UTF-8",
                "X-Upload-Content-Type": mimeType,
                "X-Upload-Content-Length": String(sizeBytes),
              },
              body: JSON.stringify({
                name: fileName,
                parents: [folderId],
                appProperties: { uploaderUid: context.auth.uid },
              }),
            }
          );
        }
      }

      const sessionUri = initResp.headers.get("location") || "";
      if (initResp.ok && sessionUri) {
        const nextUsed = Number(acc.usedStorageBytes || 0) + sizeBytes;
        const total = Number(acc.totalStorageBytes || 15 * 1024 * 1024 * 1024);
        const safeLimit = Math.max(1024 * 1024, total - 100 * 1024 * 1024);
        await db.collection("admin_drive_accounts").doc(acc.id).set(
          {
            lastUsedTimestamp: Date.now(),
            usedStorageBytes: nextUsed,
            uploadedFilesCount: admin.firestore.FieldValue.increment(1),
            isFull: nextUsed >= safeLimit,
          },
          { merge: true }
        );
        return { sessionUri, folderId, accountId: acc.id };
      }
    } catch (_) {
      // Roll over cleanly to next active Drive account
    }
  }

  // Fallback to single primary Server 5 TB Drive credentials if configured
  const { accessToken, cachedFolderId } = await getServerDriveOAuthCredentials(db);
  const folderId = await ensureServerSharedFolder(db, accessToken, cachedFolderId);

  const initResp = await fetch(
    "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id,mimeType,size&supportsAllDrives=true",
    {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json; charset=UTF-8",
        "X-Upload-Content-Type": mimeType,
        "X-Upload-Content-Length": String(sizeBytes),
      },
      body: JSON.stringify({
        name: fileName,
        parents: [folderId],
        appProperties: { uploaderUid: context.auth.uid },
      }),
    }
  );
  const sessionUri = initResp.headers.get("location") || "";
  if (!initResp.ok || !sessionUri) {
    const errText = await initResp.text();
    throw new functions.https.HttpsError("internal", `Drive session init failed (${initResp.status}): ${errText.slice(0, 200)}`);
  }
  return { sessionUri, folderId, accountId: "" };
});

exports.finalizeDriveUploadPermission = functions.https.onCall(async (data, context) => {
  if (!context.auth || !context.auth.uid) {
    throw new functions.https.HttpsError("unauthenticated", "Authentication required");
  }
  const db = admin.firestore();
  const fileId = String(data?.fileId || "").trim();
  const accountId = String(data?.accountId || "").trim();
  if (!/^[a-zA-Z0-9_-]{15,80}$/.test(fileId)) {
    throw new functions.https.HttpsError("invalid-argument", "Invalid Drive fileId");
  }

  let accessToken = null;
  if (accountId) {
    const accSnap = await db.collection("admin_drive_accounts").doc(accountId).get();
    if (accSnap.exists) {
      const secretSnap = await db.collection("admin_secrets").doc("drive_pool_credentials").get();
      const globalSecretData = secretSnap.exists ? (secretSnap.data() || {}) : {};
      accessToken = await resolvePoolAccountToken(db, accountId, accSnap.data() || {}, globalSecretData);
    }
  }
  if (!accessToken) {
    const creds = await getServerDriveOAuthCredentials(db);
    accessToken = creds.accessToken;
  }

  const shared = await ensureDrivePublicPermissionWithRetry(fileId, accessToken, 3);
  if (!shared) {
    throw new functions.https.HttpsError("internal", "Could not make Drive file publicly readable after 3 retries");
  }
  const metaResp = await fetch(
    `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(fileId)}?fields=id,mimeType,size,shared,parents`,
    { headers: { Authorization: `Bearer ${accessToken}` } }
  );
  const meta = metaResp.ok ? await metaResp.json() : {};
  return {
    shared: true,
    fileId,
    mimeType: String(meta.mimeType || data?.mimeType || ""),
    size: Number(meta.size || data?.sizeBytes || 0),
    parents: meta.parents || [],
  };
});


