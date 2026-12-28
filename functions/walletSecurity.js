const crypto = require("crypto");

const ADMIN_ALLOWLIST_EMAIL = "abhinandankumar7867@gmail.com";

// Exact wheel order matching DailyRewardsAndLuckyBoxScreen + SPIN_WHEEL_SEGMENTS
const SPIN_WHEEL_SEGMENTS = [1, 2, 3, 5, 2, 8, 10, 20];
const DAILY_STREAK_REWARDS = [2, 3, 5, 5, 8, 10, 15];

const COSMETIC_PRICES = {
  frame_none: 0,
  frame_royal_gold: 60,
  frame_neon_cyber: 80,
  frame_tiranga_pride: 75,
  frame_crimson_aura: 100,
  theme_none: 0,
  theme_obsidian_gold: 90,
  theme_cyber_violet: 85,
  theme_sunset_amber: 70,
  entrance_none: 0,
  entrance_vip_crown: 110,
  entrance_dragon_fire: 140,
  entrance_emerald_star: 95,
};

function makeHttpsError(code, message) {
  const err = new Error(message);
  err.code = code;
  return err;
}

function getTodayDateKey(nowMs = Date.now()) {
  // Match India Standard Time (UTC+5:30) yyyy-MM-dd
  const istOffsetMs = 330 * 60 * 1000;
  return new Date(nowMs + istOffsetMs).toISOString().slice(0, 10);
}

function getWeekKey(nowMs = Date.now()) {
  const d = new Date(nowMs);
  const utc = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()));
  const dayNum = utc.getUTCDay() || 7;
  utc.setUTCDate(utc.getUTCDate() + 4 - dayNum);
  const yearStart = new Date(Date.UTC(utc.getUTCFullYear(), 0, 1));
  const weekNo = Math.ceil(((utc - yearStart) / 86400000 + 1) / 7);
  return `${utc.getUTCFullYear()}-W${String(weekNo).padStart(2, "0")}`;
}

function assertCleanId(val, fieldName) {
  const s = String(val || "").trim();
  if (!s || s.length > 160 || /[/]/.test(s)) {
    throw makeHttpsError("invalid-argument", `Valid ${fieldName} is required`);
  }
  return s;
}

function assertPositiveFiniteNumber(val, fieldName, max = 500000) {
  const num = Number(val);
  if (!Number.isFinite(num) || num <= 0 || num > max) {
    throw makeHttpsError("invalid-argument", `${fieldName} must be a positive number <= ${max}`);
  }
  return Math.round(num * 100) / 100;
}

function assertPositiveInt(val, fieldName, max = 10000000) {
  const num = Number(val);
  if (!Number.isFinite(num) || !Number.isInteger(num) || num <= 0 || num > max) {
    throw makeHttpsError("invalid-argument", `${fieldName} must be a positive integer <= ${max}`);
  }
  return num;
}

function assertNonNegativeFiniteNumber(val, fieldName, max = 500000) {
  if (val === undefined || val === null || val === "") return 0;
  const num = Number(val);
  if (!Number.isFinite(num) || num < 0 || num > max) {
    throw makeHttpsError("invalid-argument", `${fieldName} cannot be negative or invalid`);
  }
  return Math.round(num * 100) / 100;
}

function assertNonNegativeInt(val, fieldName, max = 10000000) {
  if (val === undefined || val === null || val === "") return 0;
  const num = Number(val);
  if (!Number.isFinite(num) || !Number.isInteger(num) || num < 0 || num > max) {
    throw makeHttpsError("invalid-argument", `${fieldName} must be a non-negative integer`);
  }
  return num;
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
  if (!callerDoc.exists) return false;
  const data = callerDoc.data() || {};
  return data.isAdmin === true || data.role === "admin";
}

async function assertAdminCaller(db, auth) {
  if (!auth || !auth.uid) {
    throw makeHttpsError("unauthenticated", "Authentication required");
  }
  const ok = await isAdminCaller(db, auth);
  if (!ok) {
    throw makeHttpsError("permission-denied", "Admin role required");
  }
  return auth.uid;
}

function requireAuthUid(auth) {
  if (!auth || !auth.uid) {
    throw makeHttpsError("unauthenticated", "Authentication required");
  }
  return auth.uid;
}

function roundInr(v) {
  return Math.round((Number(v) || 0) * 100) / 100;
}

/**
 * Resolves authoritative user balance inside a Firestore transaction.
 * Rejects any corrupt negative state on debit operations and keeps users/{uid} + wallets/{uid} synchronized.
 */
function readBalancesFromSnaps(userSnap, walletSnap) {
  const uData = userSnap && userSnap.exists ? userSnap.data() || {} : {};
  const wData = walletSnap && walletSnap.exists ? walletSnap.data() || {} : {};

  // Authoritative read: prefer wallets/{uid} when it exists, otherwise users/{uid}. Never maxOf()!
  const availableInr = walletSnap && walletSnap.exists && wData.availableBalance !== undefined
    ? Number(wData.availableBalance || 0)
    : Number(uData.walletBalance ?? uData.earnings ?? 0);
  const pendingInr = walletSnap && walletSnap.exists && wData.pendingBalance !== undefined
    ? Number(wData.pendingBalance || 0)
    : Number(uData.pendingBalance ?? 0);
  const coins = walletSnap && walletSnap.exists && wData.coinsBalance !== undefined
    ? Number(wData.coinsBalance || 0)
    : Number(uData.coins ?? uData.coinBalance ?? 0);
  const earnings = Number(uData.earnings ?? availableInr ?? 0);
  const walletLocked = Boolean(uData.walletLocked || wData.walletLocked);
  const walletLockReason = String(uData.walletLockReason || wData.walletLockReason || "");

  return {
    uData,
    wData,
    availableInr: roundInr(availableInr),
    pendingInr: roundInr(pendingInr),
    coins: Math.trunc(coins),
    earnings: roundInr(earnings),
    walletLocked,
    walletLockReason,
  };
}

/**
 * Phase 1 (reads + validation only): prepares an atomic, idempotent balance update
 * inside a Firestore transaction. Executes ZERO writes so multi-user transactions
 * can prepare all participants before calling `commitAtomicWalletMutation`.
 */
async function prepareAtomicWalletMutation({
  db,
  txn,
  uid,
  transactionId,
  type,
  direction,
  description,
  actorUid,
  deltaInr = 0,
  deltaCoins = 0,
  deltaPending = 0,
  deltaEarnings = 0,
  counterpartyId = "",
  contentId = "",
  purchaseId = "",
  requireUnlocked = false,
  extraUserUpdates = {},
  extraWalletUpdates = {},
  nowMs = Date.now(),
  prefetchedUserSnap = null,
  prefetchedWalletSnap = null,
}) {
  const cleanTxnId = assertCleanId(transactionId, "transactionId");
  const cleanUid = assertCleanId(uid, "uid");
  const cleanType = String(type || "TXN").replace(/[^a-zA-Z0-9_]/g, "_").slice(0, 40);
  const scopedIdempKey = `${cleanUid}_${cleanType}_${cleanTxnId}`.slice(0, 180);
  const idempRef = db.collection("idempotency_keys").doc(scopedIdempKey);
  const existingIdemp = await txn.get(idempRef);
  if (existingIdemp.exists) {
    const existingData = existingIdemp.data() || {};
    if (existingData.userId && existingData.userId !== uid) {
      throw makeHttpsError("permission-denied", "Transaction key conflict");
    }
    return {
      deduplicated: true,
      transactionId: cleanTxnId,
      ...existingData,
    };
  }

  const userRef = db.collection("users").doc(uid);
  const walletRef = db.collection("wallets").doc(uid);
  const userSnap = prefetchedUserSnap || (await txn.get(userRef));
  const walletSnap = prefetchedWalletSnap || (await txn.get(walletRef));

  const cur = readBalancesFromSnaps(userSnap, walletSnap);
  if (requireUnlocked && cur.walletLocked) {
    throw makeHttpsError(
      "failed-precondition",
      `Wallet is locked: ${cur.walletLockReason || "Contact Admin"}`
    );
  }

  if (deltaInr < 0 && cur.availableInr + deltaInr < -0.001) {
    throw makeHttpsError(
      "failed-precondition",
      `Insufficient wallet balance: ₹${cur.availableInr.toFixed(2)} available`
    );
  }
  if (deltaCoins < 0 && cur.coins + deltaCoins < 0) {
    throw makeHttpsError(
      "failed-precondition",
      `Insufficient coins: ${cur.coins} coins available`
    );
  }
  if (deltaPending < 0 && cur.pendingInr + deltaPending < -0.001) {
    // Clamp pending safely only on pending->available release edge
    deltaPending = -cur.pendingInr;
  }

  const nextInr = roundInr(Math.max(0, cur.availableInr + deltaInr));
  const nextCoins = Math.max(0, Math.trunc(cur.coins + deltaCoins));
  const nextPending = roundInr(Math.max(0, cur.pendingInr + deltaPending));
  const nextEarnings = roundInr(Math.max(0, cur.earnings + deltaEarnings));

  const userUpdates = {
    walletBalance: nextInr,
    pendingBalance: nextPending,
    coins: nextCoins,
    earnings: nextEarnings,
    ...extraUserUpdates,
  };
  const walletUpdates = {
    userId: uid,
    availableBalance: nextInr,
    pendingBalance: nextPending,
    coinsBalance: nextCoins,
    currency: "INR",
    updatedAt: nowMs,
    ...extraWalletUpdates,
  };

  const idempRecord = {
    transactionId: cleanTxnId,
    userId: uid,
    type,
    deltaInr,
    deltaCoins,
    beforeInr: cur.availableInr,
    afterInr: nextInr,
    beforeCoins: cur.coins,
    afterCoins: nextCoins,
    afterPending: nextPending,
    createdAt: nowMs,
  };

  return {
    deduplicated: false,
    cleanTxnId,
    idempRef,
    userRef,
    walletRef,
    userExists: userSnap.exists,
    userUpdates,
    walletUpdates,
    idempRecord,
    uid,
    type,
    direction,
    description,
    actorUid: actorUid || uid,
    counterpartyId,
    contentId,
    purchaseId,
    deltaInr,
    deltaCoins,
    deltaPending,
    cur,
    nextInr,
    nextCoins,
    nextPending,
    nowMs,
  };
}

/**
 * Phase 2 (writes only): commits a prepared wallet mutation inside the same Firestore transaction.
 */
function commitAtomicWalletMutation({ db, txn, prepared }) {
  if (!prepared || prepared.deduplicated) {
    return prepared;
  }
  const {
    cleanTxnId,
    idempRef,
    userRef,
    walletRef,
    userExists,
    userUpdates,
    walletUpdates,
    idempRecord,
    uid,
    type,
    direction,
    description,
    actorUid,
    counterpartyId,
    contentId,
    purchaseId,
    deltaInr,
    deltaCoins,
    deltaPending,
    cur,
    nextInr,
    nextCoins,
    nextPending,
    nowMs,
  } = prepared;

  if (userExists) {
    txn.update(userRef, userUpdates);
  } else {
    txn.set(userRef, { uid, id: uid, ...userUpdates }, { merge: true });
  }
  txn.set(walletRef, walletUpdates, { merge: true });

  const displayAmount = Math.abs(deltaInr) > 0 ? Math.abs(deltaInr) : Math.abs(deltaCoins);
  txn.set(db.collection("wallet_transactions").doc(cleanTxnId), {
    id: cleanTxnId,
    transactionId: cleanTxnId,
    userId: uid,
    counterpartyId,
    contentId,
    purchaseId,
    type,
    direction,
    amount: displayAmount,
    deltaInr,
    deltaCoins,
    deltaPending,
    beforeInr: cur.availableInr,
    afterInr: nextInr,
    beforeCoins: cur.coins,
    afterCoins: nextCoins,
    status: "Completed",
    description,
    actorUid,
    timestamp: nowMs,
  });

  txn.set(db.collection("wallet_audit_logs").doc(cleanTxnId), {
    auditId: cleanTxnId,
    transactionId: cleanTxnId,
    targetUid: uid,
    actorUid,
    type,
    direction,
    deltaInr,
    deltaCoins,
    deltaPending,
    beforeInr: cur.availableInr,
    afterInr: nextInr,
    beforeCoins: cur.coins,
    afterCoins: nextCoins,
    beforePending: cur.pendingInr,
    afterPending: nextPending,
    reason: description,
    timestamp: nowMs,
  });

  txn.set(idempRef, idempRecord);

  return {
    deduplicated: false,
    ...idempRecord,
  };
}

/**
 * Atomic, idempotent balance updater inside a Firestore transaction.
 * Strictly enforces `transactionId` uniqueness via `idempotency_keys/{transactionId}`
 * and writes immutable audit logs to `wallet_audit_logs/{transactionId}` and `wallet_transactions/{transactionId}`.
 */
async function executeAtomicWalletMutation(params) {
  const prepared = await prepareAtomicWalletMutation(params);
  return commitAtomicWalletMutation({ db: params.db, txn: params.txn, prepared });
}

function createWalletSecurityHandlers({ db, nowFn = () => Date.now(), randomIntFn = crypto.randomInt }) {
  async function convertCurrency(data, context) {
    const uid = requireAuthUid(context?.auth);
    const mode = String(data?.mode || "").trim().toUpperCase();
    const txnId = assertCleanId(
      data?.transactionId || `CONV_${uid}_${mode}_${data?.amount}_${nowFn()}`,
      "transactionId"
    );

    if (mode !== "COINS_TO_INR" && mode !== "INR_TO_COINS") {
      throw makeHttpsError("invalid-argument", "mode must be COINS_TO_INR or INR_TO_COINS");
    }

    const settingsSnap = await db.collection("admin_settings").doc("monetization_settings").get();
    const sData = settingsSnap.exists ? settingsSnap.data() || {} : {};
    const coinsToInrRate = Math.max(0.01, Math.min(10.0, Number(sData.coinsToInrRate || 0.10)));
    const inrToCoinsRate = Math.max(1, Math.min(1000, Number(sData.inrToCoinsRate || 10.0)));

    let outcome = null;
    await db.runTransaction(async (txn) => {
      if (mode === "COINS_TO_INR") {
        const coins = assertPositiveInt(data?.coinsAmount ?? data?.amount, "coinsAmount", 1000000);
        const inrYield = roundInr(coins * coinsToInrRate);
        if (inrYield <= 0) {
          throw makeHttpsError("invalid-argument", "Converted INR amount must be > 0");
        }
        outcome = await executeAtomicWalletMutation({
          db,
          txn,
          uid,
          transactionId: txnId,
          type: "COINS_TO_INR",
          direction: "CONVERSION",
          description: `Converted ${coins} Coins into ₹${inrYield.toFixed(2)}`,
          actorUid: uid,
          deltaInr: inrYield,
          deltaCoins: -coins,
          requireUnlocked: true,
          nowMs: nowFn(),
        });
        if (!outcome.deduplicated) {
          txn.set(db.collection("wallet_conversions").doc(txnId), {
            id: txnId,
            userId: uid,
            type: "COINS_TO_INR",
            coinsAmount: coins,
            inrAmount: inrYield,
            timestamp: nowFn(),
          });
        }
        outcome.coinsAmount = coins;
        outcome.inrAmount = inrYield;
      } else {
        const inr = assertPositiveFiniteNumber(data?.inrAmount ?? data?.amount, "inrAmount", 100000);
        const coinsYield = Math.floor(inr * inrToCoinsRate);
        if (coinsYield <= 0) {
          throw makeHttpsError("invalid-argument", "Converted coins must be > 0");
        }
        outcome = await executeAtomicWalletMutation({
          db,
          txn,
          uid,
          transactionId: txnId,
          type: "INR_TO_COINS",
          direction: "CONVERSION",
          description: `Purchased ${coinsYield} Coins using ₹${inr.toFixed(2)}`,
          actorUid: uid,
          deltaInr: -inr,
          deltaCoins: coinsYield,
          requireUnlocked: true,
          nowMs: nowFn(),
        });
        if (!outcome.deduplicated) {
          txn.set(db.collection("wallet_conversions").doc(txnId), {
            id: txnId,
            userId: uid,
            type: "INR_TO_COINS",
            coinsAmount: coinsYield,
            inrAmount: inr,
            timestamp: nowFn(),
          });
        }
        outcome.coinsAmount = coinsYield;
        outcome.inrAmount = inr;
      }
    });

    return {
      success: true,
      ...outcome,
    };
  }

  async function requestWithdrawal(data, context) {
    const uid = requireAuthUid(context?.auth);
    const amount = assertPositiveFiniteNumber(data?.amount, "amount", 500000);
    const txnId = assertCleanId(data?.transactionId || `WDR_${uid}_${nowFn()}`, "transactionId");
    const payoutMethod = String(data?.payoutMethod || "UPI").trim().toUpperCase();
    const upiId = String(data?.upiId || "").trim();
    const bankName = String(data?.bankName || "").trim();
    const accountNumber = String(data?.accountNumber || "").trim();
    const ifscCode = String(data?.ifscCode || "").trim();
    const accountHolderName = String(data?.accountHolderName || "").trim();

    if (payoutMethod === "UPI" && !upiId.includes("@")) {
      throw makeHttpsError("invalid-argument", "Valid UPI ID required for UPI withdrawal");
    }
    if (payoutMethod !== "UPI" && (!accountNumber || !ifscCode)) {
      throw makeHttpsError("invalid-argument", "Valid bank account number & IFSC required");
    }

    const settingsSnap = await db.collection("admin_settings").doc("monetization_settings").get();
    const minWithdrawal = Number(settingsSnap.exists ? settingsSnap.data()?.minWithdrawalInr || 100 : 100);
    if (amount < minWithdrawal) {
      throw makeHttpsError("failed-precondition", `Minimum withdrawal is ₹${minWithdrawal}`);
    }

    const now = nowFn();
    let result = null;
    await db.runTransaction(async (txn) => {
      const userSnap = await txn.get(db.collection("users").doc(uid));
      const username = userSnap.exists ? String(userSnap.data()?.username || "Creator") : "Creator";
      const mutation = await executeAtomicWalletMutation({
        db,
        txn,
        uid,
        transactionId: txnId,
        type: "WITHDRAWAL",
        direction: "DEBIT",
        description: `Creator payout request (${payoutMethod})`,
        actorUid: uid,
        deltaInr: -amount,
        requireUnlocked: true,
        nowMs: now,
      });

      if (!mutation.deduplicated) {
        const reqPayload = {
          id: txnId,
          userId: uid,
          username,
          amount,
          payoutMethod,
          upiId,
          bankName: payoutMethod === "UPI" ? `UPI Direct (${upiId})` : bankName,
          accountNumber: payoutMethod === "UPI" ? upiId : accountNumber,
          ifscCode: payoutMethod === "UPI" ? "UPI" : ifscCode,
          accountHolderName: accountHolderName || username,
          status: "Pending",
          utrReference: "",
          adminRemarks: "",
          timestamp: now,
        };
        txn.set(db.collection("withdrawals").doc(txnId), reqPayload);
        txn.set(db.collection("creator_payouts").doc(txnId), {
          id: txnId,
          userId: uid,
          creatorName: accountHolderName || username,
          amount,
          currency: "INR",
          paymentMethod: payoutMethod,
          accountDetails: payoutMethod === "UPI" ? upiId : accountNumber,
          ifscOrRouting: ifscCode,
          status: "Pending",
          remarks: "",
          timestamp: now,
        });
      }
      result = {
        success: true,
        withdrawalId: txnId,
        amount,
        ...mutation,
      };
    });

    return result;
  }

  async function adminProcessWithdrawal(data, context) {
    const adminUid = await assertAdminCaller(db, context?.auth);
    const withdrawalId = assertCleanId(data?.withdrawalId, "withdrawalId");
    const newStatus = String(data?.status || "").trim();
    const remarks = String(data?.remarks || "").trim();
    const utrReference = String(data?.utrReference || "").trim();
    const refundToWallet = data?.refundToWallet !== false;
    if (!["Processing", "Paid", "Completed", "Rejected"].includes(newStatus)) {
      throw makeHttpsError("invalid-argument", "Invalid withdrawal target status");
    }

    const now = nowFn();
    let outcome = null;
    await db.runTransaction(async (txn) => {
      const wRef = db.collection("withdrawals").doc(withdrawalId);
      const wSnap = await txn.get(wRef);
      if (!wSnap.exists) {
        throw makeHttpsError("not-found", "Withdrawal request not found");
      }
      const wData = wSnap.data() || {};
      const prevStatus = String(wData.status || "Pending");
      const targetUid = String(wData.userId || "").trim();
      const amount = Number(wData.amount || 0);
      const deductedAtRequest = wData.deductedAtRequest !== false;

      if (prevStatus === newStatus) {
        outcome = { success: true, deduplicated: true, withdrawalId, status: newStatus };
        return;
      }
      if (prevStatus === "Rejected" || prevStatus === "Completed" || prevStatus === "Paid") {
        throw makeHttpsError("failed-precondition", `Withdrawal already finalized (${prevStatus})`);
      }

      if (newStatus === "Rejected" && refundToWallet && deductedAtRequest && amount > 0 && targetUid) {
        await executeAtomicWalletMutation({
          db,
          txn,
          uid: targetUid,
          transactionId: `WDR_REFUND_${withdrawalId}`,
          type: "WITHDRAWAL_REFUND",
          direction: "CREDIT_AVAILABLE",
          description: `Withdrawal rejected & refunded (${remarks || "Verification issue"})`,
          actorUid: adminUid,
          deltaInr: amount,
          nowMs: now,
        });
      } else if ((newStatus === "Completed" || newStatus === "Paid") && !deductedAtRequest && amount > 0 && targetUid) {
        await executeAtomicWalletMutation({
          db,
          txn,
          uid: targetUid,
          transactionId: `WDR_SETTLE_${withdrawalId}`,
          type: "WITHDRAWAL_PAYOUT",
          direction: "DEBIT",
          description: `Withdrawal approved & paid (UTR: ${utrReference || withdrawalId})`,
          actorUid: adminUid,
          deltaInr: -amount,
          nowMs: now,
        });
      }

      txn.update(wRef, {
        status: newStatus,
        adminRemarks: remarks,
        utrReference,
        refundedToWallet: newStatus === "Rejected" && refundToWallet && deductedAtRequest,
        reviewedBy: adminUid,
        updatedAt: now,
      });
      txn.set(
        db.collection("creator_payouts").doc(withdrawalId),
        {
          status: newStatus,
          remarks,
          utrReference,
          processedAt: now,
          reviewedBy: adminUid,
        },
        { merge: true }
      );
      outcome = { success: true, deduplicated: false, withdrawalId, status: newStatus, amount };
    });

    return outcome;
  }

  async function spinWheel(data, context) {
    const uid = requireAuthUid(context?.auth);
    const spinCfgSnap = await db.collection("app_config").doc("spin_config").get();
    const isSpinEnabled = spinCfgSnap.exists ? spinCfgSnap.data()?.enabled !== false : true;
    if (!isSpinEnabled) {
      throw makeHttpsError("failed-precondition", "Lucky Spin Wheel is currently turned OFF by Admin");
    }

    const now = nowFn();
    const today = getTodayDateKey(now);
    const deterministicTxnId = `SPIN_${uid}_${today}`;

    let result = null;
    await db.runTransaction(async (txn) => {
      const idempSnap = await txn.get(db.collection("idempotency_keys").doc(deterministicTxnId));
      const userSnap = await txn.get(db.collection("users").doc(uid));
      const lastSpin = userSnap.exists ? String(userSnap.data()?.lastSpinDate || "") : "";
      if (idempSnap.exists || lastSpin === today) {
        throw makeHttpsError("failed-precondition", "You already used today's free spin!");
      }

      const segmentIndex = randomIntFn(0, SPIN_WHEEL_SEGMENTS.length);
      const wonCoins = SPIN_WHEEL_SEGMENTS[segmentIndex];

      const mutation = await executeAtomicWalletMutation({
        db,
        txn,
        uid,
        transactionId: deterministicTxnId,
        type: "DAILY_SPIN_REWARD",
        direction: "CREDIT_COINS",
        description: `Lucky Spin Wheel reward (+${wonCoins} Coins)`,
        actorUid: "SYSTEM_SPIN",
        deltaCoins: wonCoins,
        extraUserUpdates: {
          lastSpinDate: today,
          weeklyScore: Number(userSnap.exists ? userSnap.data()?.weeklyScore || 0 : 0) + 20,
        },
        nowMs: now,
      });

      result = {
        success: true,
        segmentIndex,
        wonCoins,
        today,
        transactionId: deterministicTxnId,
        newCoins: mutation.afterCoins,
      };
    });

    return result;
  }

  async function adminSetSpinEnabled(data, context) {
    const adminUid = await assertAdminCaller(db, context?.auth);
    const enabled = Boolean(data?.enabled);
    const now = nowFn();
    await db.collection("app_config").doc("spin_config").set(
      {
        enabled,
        updatedAt: now,
        updatedBy: adminUid,
      },
      { merge: true }
    );
    await db.collection("admin_logs").doc(`SPIN_CFG_${now}_${crypto.randomBytes(2).toString("hex")}`).set({
      paymentId: "spin_config",
      userId: adminUid,
      amount: 0,
      previousStatus: enabled ? "OFF" : "ON",
      newStatus: enabled ? "APPROVED" : "REJECTED",
      action: enabled ? "APPROVE_MANUAL_PAYMENT" : "REJECT_MANUAL_PAYMENT",
      reason: `Spin Wheel toggled ${enabled ? "ON" : "OFF"} by Admin`,
      adminId: adminUid,
      createdAt: new Date(now),
    });
    return { success: true, enabled, updatedAt: now };
  }

  async function claimDailyCheckIn(data, context) {
    const uid = requireAuthUid(context?.auth);
    const now = nowFn();
    const today = getTodayDateKey(now);
    const txnId = `CHK_${uid}_${today}`;

    let outcome = null;
    await db.runTransaction(async (txn) => {
      const idempSnap = await txn.get(db.collection("idempotency_keys").doc(txnId));
      const userSnap = await txn.get(db.collection("users").doc(uid));
      const uData = userSnap.exists ? userSnap.data() || {} : {};
      const lastDate = String(uData.lastCheckInDate || "");
      if (idempSnap.exists || lastDate === today) {
        throw makeHttpsError("failed-precondition", "Already checked in today! Come back tomorrow.");
      }
      const curStreak = Math.trunc(Number(uData.streakDay || 0));
      const nextDay = curStreak >= 7 ? 1 : curStreak + 1;
      const awardedCoins = DAILY_STREAK_REWARDS[Math.min(DAILY_STREAK_REWARDS.length - 1, Math.max(0, nextDay - 1))];
      const totalClaims = Math.trunc(Number(uData.totalStreakClaims || 0)) + 1;

      const mutation = await executeAtomicWalletMutation({
        db,
        txn,
        uid,
        transactionId: txnId,
        type: "DAILY_CHECKIN_REWARD",
        direction: "CREDIT_COINS",
        description: `Day ${nextDay} Check-in Streak (+${awardedCoins} Coins)`,
        actorUid: "SYSTEM_CHECKIN",
        deltaCoins: awardedCoins,
        extraUserUpdates: {
          streakDay: nextDay,
          lastCheckInDate: today,
          totalStreakClaims: totalClaims,
          weeklyScore: Number(uData.weeklyScore || 0) + 15,
        },
        nowMs: now,
      });
      outcome = { success: true, day: nextDay, coins: awardedCoins, newCoins: mutation.afterCoins, transactionId: txnId };
    });

    return outcome;
  }

  async function sendGiftOrTip(data, context) {
    const senderId = requireAuthUid(context?.auth);
    const receiverId = assertCleanId(data?.creatorId || data?.receiverId || data?.recipientId, "creatorId");
    if (senderId === receiverId) {
      throw makeHttpsError("invalid-argument", "Cannot send gift to your own account");
    }
    const coins = assertPositiveInt(data?.coins, "coins", 100000);
    const txnId = assertCleanId(data?.transactionId || `GIFT_${senderId}_${nowFn()}`, "transactionId");
    const giftId = String(data?.giftId || "gift").trim();
    const giftName = String(data?.giftName || "Gift").trim();
    const emoji = String(data?.emoji || "🎁").trim();
    const sticker3dUrl = String(data?.sticker3dUrl || "").trim();
    const contentId = String(data?.contentId || "").trim();
    const liveId = String(data?.liveId || "").trim();
    const contentType = String(data?.contentType || (liveId ? "LIVE" : "POST")).trim().toUpperCase();
    const now = nowFn();

    const netCreatorInr = roundInr(coins * 0.90);
    const platformFee = roundInr(coins - netCreatorInr);
    const senderScopedTxnId = `${senderId}_${txnId}`;

    let result = null;
    await db.runTransaction(async (txn) => {
      const idempSnap = await txn.get(
        db.collection("idempotency_keys").doc(`${senderId}_${contentType}_GIFT_SENT_SND_${senderScopedTxnId}`.slice(0, 180))
      );
      if (idempSnap.exists) {
        const prev = idempSnap.data() || {};
        result = {
          success: true,
          deduplicated: true,
          transactionId: txnId,
          newBalance: prev.afterInr ?? 0,
          newCoins: prev.afterCoins ?? 0,
          netCreatorInr,
          platformFee,
        };
        return;
      }

      const senderSnap = await txn.get(db.collection("users").doc(senderId));
      const senderWalletSnap = await txn.get(db.collection("wallets").doc(senderId));
      const senderBal = readBalancesFromSnaps(senderSnap, senderWalletSnap);

      const senderUsername = String(senderSnap.exists ? senderSnap.data()?.username || "User" : "User");
      const senderAvatar = String(senderSnap.exists ? senderSnap.data()?.profilePicUrl || senderSnap.data()?.avatarUrl || "" : "");

      const totalAvail = senderBal.coins + Math.floor(senderBal.availableInr);
      if (totalAvail < coins) {
        throw makeHttpsError("failed-precondition", `Insufficient coins: need ${coins}, have ${totalAvail}`);
      }
      const debitCoins = Math.min(senderBal.coins, coins);
      const debitInr = roundInr(coins - debitCoins);

      // Execute ALL Firestore reads before ANY writes (required by Firestore transactions)
      const preparedDebit = await prepareAtomicWalletMutation({
        db,
        txn,
        uid: senderId,
        transactionId: `SND_${senderScopedTxnId}`,
        type: `${contentType}_GIFT_SENT`,
        direction: "DEBIT_COINS",
        description: `Sent ${giftName} ${emoji} (${coins} ${coins === 1 ? "Coin" : "Coins"})`,
        actorUid: senderId,
        counterpartyId: receiverId,
        contentId: contentId || liveId,
        deltaCoins: -debitCoins,
        deltaInr: -debitInr,
        requireUnlocked: true,
        prefetchedUserSnap: senderSnap,
        prefetchedWalletSnap: senderWalletSnap,
        nowMs: now,
      });

      if (preparedDebit.deduplicated) {
        result = {
          success: true,
          deduplicated: true,
          transactionId: txnId,
          newBalance: preparedDebit.afterInr ?? 0,
          newCoins: preparedDebit.afterCoins ?? 0,
          netCreatorInr,
          platformFee,
        };
        return;
      }

      // Single-credit fix: creator receives net 90% INR in withdrawable Cash Wallet (no double coin+INR credit)
      const preparedCredit = await prepareAtomicWalletMutation({
        db,
        txn,
        uid: receiverId,
        transactionId: `RCV_${senderScopedTxnId}`,
        type: `${contentType}_GIFT_RECEIVED`,
        direction: "CREDIT_AVAILABLE",
        description: `Received ${giftName} ${emoji} (${coins} ${coins === 1 ? "Coin" : "Coins"}) from @${senderUsername}`,
        actorUid: senderId,
        counterpartyId: senderId,
        contentId: contentId || liveId,
        deltaCoins: 0,
        deltaInr: netCreatorInr,
        deltaEarnings: netCreatorInr,
        nowMs: now,
      });

      const debitMutation = commitAtomicWalletMutation({ db, txn, prepared: preparedDebit });
      commitAtomicWalletMutation({ db, txn, prepared: preparedCredit });

      txn.set(db.collection("gifts").doc(`${senderId}_${txnId}`.slice(0, 180)), {
        id: `${senderId}_${txnId}`.slice(0, 180),
        transactionId: txnId,
        senderId,
        senderUsername,
        senderAvatar,
        receiverId,
        giftId,
        giftName,
        emoji,
        sticker3dUrl,
        coins,
        netCreatorAmount: netCreatorInr,
        platformFee,
        contentId,
        liveId,
        contentType,
        timestamp: now,
      });

      txn.set(db.collection("creator_earnings_ledger").doc(`GFT_${senderScopedTxnId}`.slice(0, 180)), {
        ledgerId: `GFT_${senderScopedTxnId}`.slice(0, 180),
        creatorId: receiverId,
        creatorUid: receiverId,
        buyerId: senderId,
        payerUid: senderId,
        payerUsername: senderUsername,
        sourceType: `${contentType}_GIFT`,
        contentId: contentId || liveId,
        description: `${emoji} ${giftName} from @${senderUsername}`,
        grossAmount: coins,
        platformFee,
        netCreatorAmount: netCreatorInr,
        status: "CREDITED",
        timestamp: now,
      });

      result = {
        success: true,
        deduplicated: false,
        transactionId: txnId,
        newBalance: debitMutation.afterInr,
        newCoins: debitMutation.afterCoins,
        netCreatorInr,
        platformFee,
      };
    });

    return result;
  }

  async function redeemReferralCode(data, context) {
    const uid = requireAuthUid(context?.auth);
    const code = String(data?.code || "").trim().toUpperCase();
    if (code.length < 4 || code.length > 32) {
      throw makeHttpsError("invalid-argument", "Enter a valid referral code");
    }

    const cfgSnap = await db.collection("admin_settings").doc("referral_config").get();
    const cfg = cfgSnap.exists ? cfgSnap.data() || {} : {};
    if (cfg.isEnabled === false) {
      throw makeHttpsError("failed-precondition", "Referral rewards program is currently paused by Admin");
    }
    const referrerReward = Math.max(1, Number(cfg.referrerRewardCoins || 250));
    const refereeBonus = Math.max(1, Number(cfg.refereeBonusCoins || 150));

    const codeSnap = await db.collection("referral_codes").doc(code).get();
    if (!codeSnap.exists) {
      throw makeHttpsError("not-found", `Referral code "${code}" not found`);
    }
    const referrerId = String(codeSnap.data()?.userId || "").trim();
    const referrerUsername = String(codeSnap.data()?.username || "Creator");
    if (!referrerId || referrerId === uid) {
      throw makeHttpsError("invalid-argument", "You cannot redeem your own referral code");
    }

    const now = nowFn();
    const claimRef = db.collection("referral_claims").doc(`claim_${uid}`);
    let msg = "";
    await db.runTransaction(async (txn) => {
      const existingClaim = await txn.get(claimRef);
      const meSnap = await txn.get(db.collection("users").doc(uid));
      const existingCode = meSnap.exists ? String(meSnap.data()?.referredByCode || "") : "";
      if (existingClaim.exists || existingCode) {
        throw makeHttpsError("failed-precondition", "You have already redeemed a referral code");
      }

      const myUsername = meSnap.exists ? String(meSnap.data()?.username || "User") : "User";
      const myAvatar = meSnap.exists ? String(meSnap.data()?.profilePicUrl || "") : "";
      const refUserSnap = await txn.get(db.collection("users").doc(referrerId));
      const prevRefs = Number(refUserSnap.exists ? refUserSnap.data()?.totalReferrals || 0 : 0);
      const prevRefEarned = Number(refUserSnap.exists ? refUserSnap.data()?.referralCoinsEarned || 0 : 0);

      // Prepare both mutations before any writes inside transaction
      const preparedReferee = await prepareAtomicWalletMutation({
        db,
        txn,
        uid,
        transactionId: `REF_EE_${uid}`,
        type: "REFERRAL_SIGNUP_BONUS",
        direction: "CREDIT_COINS",
        description: `Referral welcome bonus (Code: ${code})`,
        actorUid: "SYSTEM_REFERRAL",
        counterpartyId: referrerId,
        deltaCoins: refereeBonus,
        extraUserUpdates: {
          referredByCode: code,
          referredByUserId: referrerId,
        },
        prefetchedUserSnap: meSnap,
        nowMs: now,
      });

      const preparedReferrer = await prepareAtomicWalletMutation({
        db,
        txn,
        uid: referrerId,
        transactionId: `REF_ER_${uid}`,
        type: "REFERRAL_INVITE_REWARD",
        direction: "CREDIT_COINS",
        description: `Referral reward for inviting @${myUsername}`,
        actorUid: uid,
        counterpartyId: uid,
        deltaCoins: referrerReward,
        extraUserUpdates: {
          totalReferrals: prevRefs + 1,
          referralCoinsEarned: prevRefEarned + referrerReward,
        },
        prefetchedUserSnap: refUserSnap,
        nowMs: now,
      });

      commitAtomicWalletMutation({ db, txn, prepared: preparedReferee });
      commitAtomicWalletMutation({ db, txn, prepared: preparedReferrer });

      txn.set(claimRef, {
        referrerId,
        referrerUsername,
        refereeId: uid,
        refereeUsername: myUsername,
        refereeAvatarUrl: myAvatar,
        referralCode: code,
        referrerCoins: referrerReward,
        refereeCoins: refereeBonus,
        timestamp: now,
      });

      msg = `Congrats! +${refereeBonus} coins added & +${referrerReward} coins awarded to @${referrerUsername}!`;
    });

    return { success: true, message: msg, refereeBonus, referrerReward };
  }

  async function claimReferralMilestone(data, context) {
    const uid = requireAuthUid(context?.auth);
    const requiredInvites = assertPositiveInt(data?.requiredInvites, "requiredInvites", 10000);
    const milestonesMap = { 2: 500, 5: 2000, 10: 6000, 25: 15000 };
    const bonusCoins = milestonesMap[requiredInvites];
    if (!bonusCoins) {
      throw makeHttpsError("invalid-argument", "Unknown milestone tier");
    }

    const now = nowFn();
    const txnId = `REF_MS_${uid}_${requiredInvites}`;
    await db.runTransaction(async (txn) => {
      const userSnap = await txn.get(db.collection("users").doc(uid));
      const uData = userSnap.exists ? userSnap.data() || {} : {};
      const invites = Number(uData.totalReferrals || 0);
      const claimed = Array.isArray(uData.claimedReferralMilestones) ? [...uData.claimedReferralMilestones] : [];
      if (invites < requiredInvites) {
        throw makeHttpsError("failed-precondition", `Invite ${requiredInvites - invites} more friends to unlock this tier`);
      }
      if (claimed.includes(requiredInvites)) {
        throw makeHttpsError("failed-precondition", "Milestone already claimed");
      }
      claimed.push(requiredInvites);
      await executeAtomicWalletMutation({
        db,
        txn,
        uid,
        transactionId: txnId,
        type: "REFERRAL_MILESTONE_BONUS",
        direction: "CREDIT_COINS",
        description: `Referral milestone (${requiredInvites} invites) bonus`,
        actorUid: "SYSTEM_REFERRAL",
        deltaCoins: bonusCoins,
        extraUserUpdates: {
          claimedReferralMilestones: claimed,
          referralCoinsEarned: Number(uData.referralCoinsEarned || 0) + bonusCoins,
        },
        nowMs: now,
      });
    });
    return { success: true, bonusCoins };
  }

  async function claimLeaderboardBonus(data, context) {
    const uid = requireAuthUid(context?.auth);
    const now = nowFn();
    const weekKey = getWeekKey(now);
    const txnId = `LB_${uid}_${weekKey}`;

    // Verify caller rank server-side instead of trusting client-supplied rank
    let rank = 11;
    try {
      const usersSnap = await db.collection("users").limit(200).get();
      const sorted = (usersSnap.docs || [])
        .map((d) => ({ id: d.id, score: Number((d.data() || {}).weeklyScore || 0) }))
        .sort((a, b) => b.score - a.score);
      const foundIdx = sorted.findIndex((item) => item.id === uid);
      if (foundIdx >= 0 && sorted[foundIdx].score > 0) {
        rank = foundIdx + 1;
      }
    } catch (_) {
      rank = 11;
    }

    const bonus = rank === 1 ? 50 : rank === 2 ? 30 : rank === 3 ? 20 : rank <= 10 ? 10 : 5;

    await db.runTransaction(async (txn) => {
      const userSnap = await txn.get(db.collection("users").doc(uid));
      const uData = userSnap.exists ? userSnap.data() || {} : {};
      if (uData.lastLeaderboardRewardWeek === weekKey) {
        throw makeHttpsError("failed-precondition", "Already claimed this week's leaderboard reward!");
      }
      const tier = rank === 1 ? "GOLD" : rank === 2 ? "SILVER" : rank === 3 ? "BRONZE" : String(uData.creatorBadgeTier || "");
      await executeAtomicWalletMutation({
        db,
        txn,
        uid,
        transactionId: txnId,
        type: "LEADERBOARD_WEEKLY_BONUS",
        direction: "CREDIT_COINS",
        description: `Weekly Leaderboard Rank #${rank} reward`,
        actorUid: "SYSTEM_LEADERBOARD",
        deltaCoins: bonus,
        extraUserUpdates: {
          lastLeaderboardRewardWeek: weekKey,
          creatorBadgeTier: tier,
          weeklyScore: Number(uData.weeklyScore || 0) + 25,
        },
        nowMs: now,
      });
    });

    return { success: true, rank, bonus };
  }

  async function purchaseCosmetic(data, context) {
    const uid = requireAuthUid(context?.auth);
    const itemId = assertCleanId(data?.itemId, "itemId");
    const price = COSMETIC_PRICES[itemId];
    if (price === undefined || price <= 0) {
      throw makeHttpsError("invalid-argument", "Invalid cosmetic item");
    }
    const txnId = assertCleanId(data?.transactionId || `COS_${uid}_${itemId}`, "transactionId");
    const now = nowFn();

    await db.runTransaction(async (txn) => {
      const userSnap = await txn.get(db.collection("users").doc(uid));
      const uData = userSnap.exists ? userSnap.data() || {} : {};
      const owned = Array.isArray(uData.ownedCosmetics) ? [...uData.ownedCosmetics] : [];
      if (owned.includes(itemId)) {
        throw makeHttpsError("failed-precondition", "You already own this item");
      }
      owned.push(itemId);
      await executeAtomicWalletMutation({
        db,
        txn,
        uid,
        transactionId: txnId,
        type: "COSMETIC_PURCHASE",
        direction: "DEBIT_COINS",
        description: `Purchased cosmetic ${itemId}`,
        actorUid: uid,
        deltaCoins: -price,
        extraUserUpdates: { ownedCosmetics: owned },
        requireUnlocked: true,
        nowMs: now,
      });
    });
    return { success: true, itemId };
  }

  async function dropLuckyBox(data, context) {
    const uid = requireAuthUid(context?.auth);
    const totalCoins = assertPositiveInt(data?.totalCoins, "totalCoins", 100000);
    if (totalCoins < 20) {
      throw makeHttpsError("invalid-argument", "Minimum 20 coins required");
    }
    const maxClaimants = Math.min(50, Math.max(2, Number(data?.maxClaimants || 10)));
    const title = String(data?.title || "Lucky Coin Drop 🎁").trim().slice(0, 80);
    const txnId = assertCleanId(data?.transactionId || `DROPBOX_${uid}_${nowFn()}`, "transactionId");
    const boxId = `box_${crypto.randomBytes(5).toString("hex")}`;
    const now = nowFn();

    await db.runTransaction(async (txn) => {
      const uSnap = await txn.get(db.collection("users").doc(uid));
      const uData = uSnap.exists ? uSnap.data() || {} : {};
      const mutation = await executeAtomicWalletMutation({
        db,
        txn,
        uid,
        transactionId: txnId,
        type: "LUCKY_BOX_DROP",
        direction: "DEBIT_COINS",
        description: `Dropped Lucky Box (${totalCoins} Coins)`,
        actorUid: uid,
        deltaCoins: -totalCoins,
        requireUnlocked: true,
        nowMs: now,
      });
      if (!mutation.deduplicated) {
        txn.set(db.collection("lucky_boxes").doc(boxId), {
          creatorId: uid,
          creatorUsername: String(uData.username || "Creator"),
          creatorAvatar: String(uData.profilePicUrl || ""),
          isCreatorVerified: Boolean(uData.isVerified),
          title: title || "Lucky Coin Drop 🎁",
          totalCoins,
          remainingCoins: totalCoins,
          maxClaimants,
          claimedBy: {},
          createdAt: now,
          expiresAt: now + 24 * 60 * 60 * 1000,
        });
      }
    });

    return { success: true, boxId };
  }

  async function claimLuckyBox(data, context) {
    const uid = requireAuthUid(context?.auth);
    const boxId = assertCleanId(data?.boxId, "boxId");
    const now = nowFn();
    const txnId = `CLAIMBOX_${boxId}_${uid}`;
    let claimedAmount = 0;

    await db.runTransaction(async (txn) => {
      const boxRef = db.collection("lucky_boxes").doc(boxId);
      const boxDoc = await txn.get(boxRef);
      if (!boxDoc.exists) throw makeHttpsError("not-found", "Lucky box expired");
      const bData = boxDoc.data() || {};
      const remaining = Math.trunc(Number(bData.remainingCoins || 0));
      const maxClaimants = Math.max(1, Math.trunc(Number(bData.maxClaimants || 10)));
      const claimedBy = { ...(bData.claimedBy || {}) };
      if (claimedBy[uid] !== undefined) {
        throw makeHttpsError("failed-precondition", "You already claimed from this Lucky Box!");
      }
      const claimedCount = Object.keys(claimedBy).length;
      if (remaining <= 0 || claimedCount >= maxClaimants) {
        throw makeHttpsError("failed-precondition", "All coins in this Lucky Box have been claimed!");
      }
      const slotsLeft = Math.max(1, maxClaimants - claimedCount);
      if (slotsLeft === 1) {
        claimedAmount = remaining;
      } else {
        const avg = Math.max(1, Math.floor(remaining / slotsLeft));
        const maxSlice = Math.max(1, Math.min(remaining - (slotsLeft - 1), avg * 2));
        claimedAmount = randomIntFn(1, maxSlice + 1);
      }
      claimedBy[uid] = claimedAmount;

      await executeAtomicWalletMutation({
        db,
        txn,
        uid,
        transactionId: txnId,
        type: "LUCKY_BOX_CLAIM",
        direction: "CREDIT_COINS",
        description: `Claimed +${claimedAmount} Coins from Lucky Box`,
        actorUid: "SYSTEM_LUCKY_BOX",
        contentId: boxId,
        deltaCoins: claimedAmount,
        nowMs: now,
      });

      txn.update(boxRef, {
        remainingCoins: Math.max(0, remaining - claimedAmount),
        claimedBy,
      });
    });

    return { success: true, claimedAmount };
  }

  async function adminAdjustWallet(data, context) {
    const adminUid = await assertAdminCaller(db, context?.auth);
    const targetUid = assertCleanId(data?.userId, "userId");
    const isCredit = data?.isCredit !== false;
    const amountInr = assertNonNegativeFiniteNumber(data?.amountInr, "amountInr", 500000);
    const coinsDelta = assertNonNegativeInt(data?.coinsDelta, "coinsDelta", 10000000);
    const reason = String(data?.reason || (isCredit ? "Admin Wallet Credit" : "Admin Wallet Debit")).trim().slice(0, 240);
    const txnId = assertCleanId(data?.transactionId || `ADM_ADJ_${targetUid}_${nowFn()}`, "transactionId");

    if (amountInr <= 0 && coinsDelta <= 0) {
      throw makeHttpsError("invalid-argument", "Enter a valid positive ₹ amount or coins > 0");
    }

    const now = nowFn();
    let result = null;
    await db.runTransaction(async (txn) => {
      result = await executeAtomicWalletMutation({
        db,
        txn,
        uid: targetUid,
        transactionId: txnId,
        type: isCredit ? "ADMIN_WALLET_CREDIT" : "ADMIN_WALLET_DEBIT",
        direction: isCredit ? "CREDIT_AVAILABLE" : "DEBIT",
        description: reason,
        actorUid: adminUid,
        deltaInr: isCredit ? amountInr : -amountInr,
        deltaCoins: isCredit ? coinsDelta : -coinsDelta,
        extraUserUpdates: { lastWalletAdminAdjustmentAt: now },
        nowMs: now,
      });
    });

    return {
      success: true,
      ...result,
    };
  }

  async function adminToggleWalletLock(data, context) {
    const adminUid = await assertAdminCaller(db, context?.auth);
    const targetUid = assertCleanId(data?.userId, "userId");
    const lock = Boolean(data?.lock);
    const cleanReason = lock
      ? String(data?.reason || "Wallet temporarily locked by Admin for verification").trim().slice(0, 240)
      : "";
    const now = nowFn();

    await db.runTransaction(async (txn) => {
      const userRef = db.collection("users").doc(targetUid);
      const walletRef = db.collection("wallets").doc(targetUid);
      txn.set(userRef, { walletLocked: lock, walletLockReason: cleanReason }, { merge: true });
      txn.set(walletRef, { userId: targetUid, walletLocked: lock, walletLockReason: cleanReason, updatedAt: now }, { merge: true });
    });

    return { success: true, userId: targetUid, locked: lock, reason: cleanReason };
  }

  async function adminApproveDepositOrder(data, context) {
    const adminUid = await assertAdminCaller(db, context?.auth);
    const targetUid = assertCleanId(data?.userId, "userId");
    const orderId = assertCleanId(data?.orderId || data?.depositId, "orderId");
    const depositId = String(data?.depositId || orderId).trim();
    const productType = String(data?.productType || "WALLET_DEPOSIT").trim().toUpperCase();
    const creatorId = String(data?.creatorId || "").trim();
    const contentId = String(data?.contentId || "").trim();
    const utrNumber = String(data?.utrNumber || "").trim();
    const amountRupees = assertPositiveFiniteNumber(data?.amountRupees ?? data?.amount, "amountRupees", 500000);
    const now = nowFn();
    const txnId = `DEP_ADM_${orderId}`;

    let outcome = null;
    await db.runTransaction(async (txn) => {
      const idempSnap = await txn.get(db.collection("idempotency_keys").doc(txnId));
      if (idempSnap.exists) {
        outcome = { success: true, deduplicated: true, orderId, ...(idempSnap.data() || {}) };
        return;
      }

      if (productType === "WALLET_DEPOSIT") {
        // Single-credit fix: UPI cash deposit credits INR Cash Wallet only (users can convert to coins explicitly)
        const m = await executeAtomicWalletMutation({
          db,
          txn,
          uid: targetUid,
          transactionId: txnId,
          type: "WALLET_DEPOSIT",
          direction: "CREDIT_AVAILABLE",
          description: `Social India verified UPI deposit (UTR: ${utrNumber || orderId})`,
          actorUid: adminUid,
          deltaInr: amountRupees,
          deltaCoins: 0,
          nowMs: now,
        });
        outcome = { success: true, deduplicated: false, orderId, ...m };
      } else if (productType === "BLUE_TICK_VERIFICATION") {
        txn.set(
          db.collection("users").doc(targetUid),
          {
            isVerified: true,
            blueTick: true,
            verificationStatus: "approved",
            verificationPaid: true,
            verificationTxnId: utrNumber || orderId,
            verifiedAt: now,
          },
          { merge: true }
        );
        txn.set(db.collection("idempotency_keys").doc(txnId), { transactionId: txnId, userId: targetUid, type: productType, createdAt: now });
        outcome = { success: true, deduplicated: false, orderId, type: productType };
      } else if (productType === "VIP_PRO_PASS") {
        txn.set(
          db.collection("users").doc(targetUid),
          {
            isPremium: true,
            isVerified: true,
            subscriptionTier: "VIP_PRO",
            subscriptionActive: true,
          },
          { merge: true }
        );
        txn.set(db.collection("idempotency_keys").doc(txnId), { transactionId: txnId, userId: targetUid, type: productType, createdAt: now });
        outcome = { success: true, deduplicated: false, orderId, type: productType };
      } else {
        if (creatorId && creatorId !== targetUid) {
          const netCreator = roundInr(amountRupees * 0.85);
          const platformFee = roundInr(amountRupees - netCreator);
          const m = await executeAtomicWalletMutation({
            db,
            txn,
            uid: creatorId,
            transactionId: txnId,
            type: productType || "EXCLUSIVE_UNLOCK",
            direction: "CREDIT_AVAILABLE",
            description: `Admin approved ${productType || "paid content"} payout (UTR: ${utrNumber || orderId})`,
            actorUid: adminUid,
            counterpartyId: targetUid,
            contentId: contentId || orderId,
            deltaInr: netCreator,
            deltaEarnings: netCreator,
            deltaTotalCreatorRevenue: amountRupees,
            extraLedgerFields: {
              orderId,
              grossAmount: amountRupees,
              platformFee,
              creatorNetAmount: netCreator,
            },
            nowMs: now,
          });
          if (contentId) {
            const entitlementId = `${targetUid}_${contentId}`;
            txn.set(
              db.collection("content_entitlements").doc(entitlementId),
              {
                entitlementId,
                userId: targetUid,
                creatorId,
                contentId,
                entitlementType: productType || "INDIVIDUAL_POST",
                validUntil: -1,
                active: true,
                purchaseTxnId: utrNumber || orderId,
                grantedAt: now,
              },
              { merge: true }
            );
            txn.set(
              db.collection("exclusive_purchases").doc(entitlementId),
              {
                id: entitlementId,
                buyerId: targetUid,
                creatorId,
                contentId,
                contentType: productType || "EXCLUSIVE_POST",
                amount: amountRupees,
                creatorNetAmount: netCreator,
                platformFee,
                status: "approved",
                adminPayoutStatus: "approved",
                adminApprovedAt: now,
                adminApprovedBy: adminUid,
                paymentVerified: true,
                transactionRef: utrNumber || orderId,
              },
              { merge: true }
            );
          }
          outcome = { success: true, deduplicated: false, orderId, type: productType, netCreator, ...m };
        } else {
          txn.set(db.collection("idempotency_keys").doc(txnId), { transactionId: txnId, userId: targetUid, type: productType, creatorId, contentId, amountRupees, createdAt: now });
          outcome = { success: true, deduplicated: false, orderId, type: productType };
        }
      }

      txn.set(
        db.collection("payment_orders").doc(orderId),
        {
          status: "VERIFIED",
          utrNumber: utrNumber || orderId,
          providerTxnId: utrNumber || orderId,
          verifiedBy: adminUid,
          verifiedAt: now,
        },
        { merge: true }
      );
      txn.set(
        db.collection("deposit_requests").doc(depositId),
        {
          status: "Approved",
          utrNumber: utrNumber || orderId,
          verifiedBy: adminUid,
          verifiedAt: now,
        },
        { merge: true }
      );
      if (utrNumber) {
        txn.set(
          db.collection("pending_utr_verifications").doc(utrNumber),
          { status: "APPROVED", verifiedBy: adminUid, verifiedAt: now },
          { merge: true }
        );
      }
    });

    return outcome;
  }

  async function adminRejectDepositOrder(data, context) {
    const adminUid = await assertAdminCaller(db, context?.auth);
    const orderId = assertCleanId(data?.orderId || data?.depositId, "orderId");
    const depositId = String(data?.depositId || orderId).trim();
    const utrNumber = String(data?.utrNumber || "").trim();
    const reason = String(data?.reason || "Rejected by Admin review").trim().slice(0, 240);
    const now = nowFn();

    await db.runTransaction(async (txn) => {
      txn.set(
        db.collection("payment_orders").doc(orderId),
        { status: "FAILED", rejectedBy: adminUid, rejectionReason: reason, updatedAt: now },
        { merge: true }
      );
      txn.set(
        db.collection("deposit_requests").doc(depositId),
        { status: "Rejected", adminRemarks: reason, rejectedBy: adminUid, updatedAt: now },
        { merge: true }
      );
      if (utrNumber) {
        txn.set(
          db.collection("pending_utr_verifications").doc(utrNumber),
          { status: "REJECTED", rejectionReason: reason, rejectedBy: adminUid, updatedAt: now },
          { merge: true }
        );
      }
    });

    return { success: true, orderId, status: "Rejected" };
  }

  /**
   * Read-only diagnostic scan for Admin Review of existing wrong/unbacked/mismatched balances.
   * NEVER modifies any user or wallet document automatically.
   */
  async function adminScanWrongBalances(_data, context) {
    await assertAdminCaller(db, context?.auth);

    const [usersSnap, walletsSnap, txnsSnap, ledgerSnap] = await Promise.all([
      db.collection("users").limit(300).get(),
      db.collection("wallets").limit(300).get(),
      db.collection("wallet_transactions").limit(1000).get(),
      db.collection("creator_earnings_ledger").limit(1000).get(),
    ]);

    const walletMap = new Map();
    walletsSnap.docs.forEach((d) => walletMap.set(d.id, d.data() || {}));

    const creditCountsByUser = new Map();
    const bumpCredit = (uid, amt) => {
      if (!uid) return;
      const prev = creditCountsByUser.get(uid) || { inrCredits: 0, coinCredits: 0, txCount: 0 };
      prev.txCount += 1;
      if (amt > 0) prev.inrCredits += amt;
      creditCountsByUser.set(uid, prev);
    };
    txnsSnap.docs.forEach((d) => {
      const t = d.data() || {};
      const dir = String(t.direction || "").toUpperCase();
      if (dir.includes("CREDIT") || t.type === "WALLET_DEPOSIT" || t.type === "ADMIN_WALLET_CREDIT") {
        bumpCredit(String(t.userId || ""), Number(t.deltaInr ?? t.amount ?? 0));
      }
    });
    ledgerSnap.docs.forEach((d) => {
      const l = d.data() || {};
      bumpCredit(String(l.creatorId || l.creatorUid || ""), Number(l.netAmount ?? l.netCreatorAmount ?? 0));
    });

    const anomalies = [];
    usersSnap.docs.forEach((uDoc) => {
      const u = uDoc.data() || {};
      const w = walletMap.get(uDoc.id);
      const uInr = Number(u.walletBalance ?? 0);
      const uCoins = Number(u.coins ?? 0);
      const wInr = w ? Number(w.availableBalance ?? 0) : null;
      const wCoins = w ? Number(w.coinsBalance ?? 0) : null;
      const hist = creditCountsByUser.get(uDoc.id) || { inrCredits: 0, coinCredits: 0, txCount: 0 };

      const reasons = [];
      if (uInr < 0 || uCoins < 0 || (wInr !== null && wInr < 0) || (wCoins !== null && wCoins < 0)) {
        reasons.push("NEGATIVE_BALANCE");
      }
      if (wInr !== null && Math.abs(uInr - wInr) > 0.01) {
        reasons.push(`INR_MISMATCH(users=${uInr},wallets=${wInr})`);
      }
      if (wCoins !== null && Math.trunc(uCoins) !== Math.trunc(wCoins)) {
        reasons.push(`COINS_MISMATCH(users=${uCoins},wallets=${wCoins})`);
      }
      if ((uInr > 0 || uCoins > 0) && hist.txCount === 0) {
        reasons.push("UNBACKED_BALANCE_NO_LEDGER");
      }

      if (reasons.length > 0) {
        anomalies.push({
          userId: uDoc.id,
          username: String(u.username || u.displayName || "User"),
          email: String(u.email || ""),
          userWalletBalance: uInr,
          walletAvailableBalance: wInr,
          userCoins: uCoins,
          walletCoins: wCoins,
          reasons,
        });
      }
    });

    return {
      success: true,
      scannedUsers: usersSnap.docs.length,
      anomalyCount: anomalies.length,
      anomalies,
      modifiedAutomatically: false,
    };
  }

  return {
    SPIN_WHEEL_SEGMENTS,
    DAILY_STREAK_REWARDS,
    isAdminCaller,
    assertAdminCaller,
    executeAtomicWalletMutation,
    convertCurrency,
    requestWithdrawal,
    adminProcessWithdrawal,
    spinWheel,
    adminSetSpinEnabled,
    claimDailyCheckIn,
    sendGiftOrTip,
    redeemReferralCode,
    claimReferralMilestone,
    claimLeaderboardBonus,
    purchaseCosmetic,
    dropLuckyBox,
    claimLuckyBox,
    adminAdjustWallet,
    adminToggleWalletLock,
    adminApproveDepositOrder,
    adminRejectDepositOrder,
    adminScanWrongBalances,
  };
}

module.exports = {
  ADMIN_ALLOWLIST_EMAIL,
  SPIN_WHEEL_SEGMENTS,
  DAILY_STREAK_REWARDS,
  COSMETIC_PRICES,
  makeHttpsError,
  getTodayDateKey,
  createWalletSecurityHandlers,
};
