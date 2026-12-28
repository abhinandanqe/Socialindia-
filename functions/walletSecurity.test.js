const test = require("node:test");
const assert = require("node:assert/strict");
const { createWalletSecurityHandlers, SPIN_WHEEL_SEGMENTS } = require("./walletSecurity");

function createMockDb(seed = {}) {
  const store = new Map();
  for (const [col, docs] of Object.entries(seed)) {
    const colMap = new Map();
    for (const [id, data] of Object.entries(docs)) {
      colMap.set(id, JSON.parse(JSON.stringify(data)));
    }
    store.set(col, colMap);
  }

  function ensureCol(name) {
    if (!store.has(name)) store.set(name, new Map());
    return store.get(name);
  }

  function docRef(col, id) {
    return {
      _col: col,
      _id: id,
      id,
      async get() {
        const colMap = ensureCol(col);
        const exists = colMap.has(id);
        return {
          id,
          exists,
          data: () => (exists ? JSON.parse(JSON.stringify(colMap.get(id))) : undefined),
        };
      },
      async set(data, opts) {
        const colMap = ensureCol(col);
        if (opts && opts.merge && colMap.has(id)) {
          colMap.set(id, { ...colMap.get(id), ...JSON.parse(JSON.stringify(data)) });
        } else {
          colMap.set(id, JSON.parse(JSON.stringify(data)));
        }
      },
      async update(data) {
        const colMap = ensureCol(col);
        if (!colMap.has(id)) throw new Error(`Missing doc ${col}/${id}`);
        colMap.set(id, { ...colMap.get(id), ...JSON.parse(JSON.stringify(data)) });
      },
    };
  }

  return {
    _store: store,
    collection(col) {
      return {
        doc: (id) => docRef(col, id),
        limit() {
          return {
            async get() {
              const docs = Array.from(ensureCol(col).entries()).map(([id, data]) => ({
                id,
                exists: true,
                data: () => JSON.parse(JSON.stringify(data)),
              }));
              return { docs };
            },
          };
        },
      };
    },
    async runTransaction(fn) {
      let hasWritten = false;
      const txn = {
        get: (ref) => {
          if (hasWritten) {
            throw new Error("Firestore transactions require all reads to be executed before all writes.");
          }
          return ref.get();
        },
        set: (ref, data, opts) => {
          hasWritten = true;
          return ref.set(data, opts);
        },
        update: (ref, data) => {
          hasWritten = true;
          return ref.update(data);
        },
      };
      return await fn(txn);
    },
  };
}

test("new user starts with zero balance and negative or invalid wallet adjustments are rejected", async () => {
  const db = createMockDb({
    users: {
      admin1: { uid: "admin1", email: "abhinandankumar7867@gmail.com", isAdmin: true },
      user1: { uid: "user1", walletBalance: 0, coins: 0 },
    },
  });
  const h = createWalletSecurityHandlers({ db });

  await assert.rejects(
    () => h.adminAdjustWallet({ userId: "user1", isCredit: true, amountInr: -50 }, { auth: { uid: "admin1" } }),
    /cannot be negative/
  );
  await assert.rejects(
    () => h.adminAdjustWallet({ userId: "user1", isCredit: true, amountInr: 0, coinsDelta: 0 }, { auth: { uid: "admin1" } }),
    /positive/
  );
  const u = (await db.collection("users").doc("user1").get()).data();
  assert.equal(u.walletBalance, 0);
  assert.equal(u.coins, 0);
});

test("idempotent transactionId prevents double credit on retry or double tap", async () => {
  const db = createMockDb({
    users: {
      admin1: { uid: "admin1", isAdmin: true },
      user1: { uid: "user1", walletBalance: 0, coins: 0 },
    },
  });
  const h = createWalletSecurityHandlers({ db, nowFn: () => 1700000000000 });

  const first = await h.adminAdjustWallet(
    { userId: "user1", isCredit: true, amountInr: 100, coinsDelta: 25, transactionId: "TXN_SINGLE_01", reason: "Valid topup" },
    { auth: { uid: "admin1" } }
  );
  const second = await h.adminAdjustWallet(
    { userId: "user1", isCredit: true, amountInr: 100, coinsDelta: 25, transactionId: "TXN_SINGLE_01", reason: "Valid topup" },
    { auth: { uid: "admin1" } }
  );

  assert.equal(first.deduplicated, false);
  assert.equal(second.deduplicated, true);

  const user = (await db.collection("users").doc("user1").get()).data();
  const wallet = (await db.collection("wallets").doc("user1").get()).data();
  assert.equal(user.walletBalance, 100);
  assert.equal(wallet.availableBalance, 100);
  assert.equal(user.coins, 25);
  assert.equal(wallet.coinsBalance, 25);
});

test("non-admin user is rejected from every admin endpoint", async () => {
  const db = createMockDb({
    users: {
      hacker: { uid: "hacker", isAdmin: false, email: "abhinandankumar7867@gmail.com" },
      victim: { uid: "victim", walletBalance: 500, coins: 100 },
    },
  });
  const h = createWalletSecurityHandlers({ db });

  // Unverified email claim must NOT grant admin access
  const unverifiedCtx = { auth: { uid: "hacker", token: { email: "abhinandankumar7867@gmail.com", email_verified: false } } };

  await assert.rejects(() => h.adminAdjustWallet({ userId: "victim", amountInr: 100 }, unverifiedCtx), /Admin role required/);
  await assert.rejects(() => h.adminSetSpinEnabled({ enabled: false }, unverifiedCtx), /Admin role required/);
  await assert.rejects(() => h.adminApproveDepositOrder({ userId: "hacker", orderId: "ORD1", amountRupees: 999 }, unverifiedCtx), /Admin role required/);
  await assert.rejects(() => h.adminScanWrongBalances({}, unverifiedCtx), /Admin role required/);
});

test("spinWheel enforces admin ON/OFF toggle and credits server-chosen prize once per day", async () => {
  const db = createMockDb({
    users: {
      admin1: { uid: "admin1", isAdmin: true },
      user1: { uid: "user1", walletBalance: 0, coins: 0 },
    },
    app_config: {
      spin_config: { enabled: false },
    },
  });
  const h = createWalletSecurityHandlers({ db, nowFn: () => 1700000000000, randomIntFn: () => 3 });

  // Spin OFF blocks spinning on server
  await assert.rejects(() => h.spinWheel({}, { auth: { uid: "user1" } }), /turned OFF by Admin/);

  // Admin turns Spin ON
  await h.adminSetSpinEnabled({ enabled: true }, { auth: { uid: "admin1" } });

  const spinRes = await h.spinWheel({}, { auth: { uid: "user1" } });
  assert.equal(spinRes.segmentIndex, 3);
  assert.equal(spinRes.wonCoins, SPIN_WHEEL_SEGMENTS[3]);

  // Second spin same day is blocked
  await assert.rejects(() => h.spinWheel({}, { auth: { uid: "user1" } }), /already used today/);

  const user = (await db.collection("users").doc("user1").get()).data();
  assert.equal(user.coins, SPIN_WHEEL_SEGMENTS[3]);
});

test("adminScanWrongBalances lists negative, mismatched, and unbacked balances without modifying them", async () => {
  const db = createMockDb({
    users: {
      admin1: { uid: "admin1", isAdmin: true, walletBalance: 0, coins: 0 },
      badNeg: { uid: "badNeg", username: "neg", walletBalance: -50, coins: 0 },
      badMismatch: { uid: "badMismatch", username: "mis", walletBalance: 200, coins: 10 },
      badUnbacked: { uid: "badUnbacked", username: "unbacked", walletBalance: 999, coins: 500 },
      goodUser: { uid: "goodUser", username: "good", walletBalance: 100, coins: 0 },
    },
    wallets: {
      badMismatch: { userId: "badMismatch", availableBalance: 50, coinsBalance: 10 },
      goodUser: { userId: "goodUser", availableBalance: 100, coinsBalance: 0 },
    },
    wallet_transactions: {
      TX_GOOD: { userId: "goodUser", direction: "CREDIT_AVAILABLE", deltaInr: 100, amount: 100 },
      TX_MIS: { userId: "badMismatch", direction: "CREDIT_AVAILABLE", deltaInr: 50, amount: 50 },
    },
  });
  const h = createWalletSecurityHandlers({ db });

  const scan = await h.adminScanWrongBalances({}, { auth: { uid: "admin1" } });
  assert.equal(scan.modifiedAutomatically, false);
  assert.equal(scan.anomalyCount, 3);

  const byId = Object.fromEntries(scan.anomalies.map((a) => [a.userId, a]));
  assert.ok(byId.badNeg.reasons.includes("NEGATIVE_BALANCE"));
  assert.ok(byId.badMismatch.reasons.some((r) => r.startsWith("INR_MISMATCH")));
  assert.ok(byId.badUnbacked.reasons.includes("UNBACKED_BALANCE_NO_LEDGER"));

  // Confirm balances were NOT auto-modified
  assert.equal((await db.collection("users").doc("badUnbacked").get()).data().walletBalance, 999);
  assert.equal((await db.collection("users").doc("badNeg").get()).data().walletBalance, -50);
});

test("double tap on adminApproveDepositOrder creates only one transaction and unlocks paid content only on admin approval", async () => {
  const db = createMockDb({
    users: {
      admin1: { uid: "admin1", isAdmin: true, walletBalance: 0, coins: 0 },
      buyer1: { uid: "buyer1", walletBalance: 0, coins: 0 },
      creator1: { uid: "creator1", walletBalance: 0, earnings: 0, coins: 0 },
    },
  });
  const h = createWalletSecurityHandlers({ db, nowFn: () => 1700000001000 });

  // Before approval, buyer has no entitlement and creator has 0 balance
  const entBefore = await db.collection("content_entitlements").doc("buyer1_POST_99").get();
  assert.equal(entBefore.exists, false);

  const first = await h.adminApproveDepositOrder(
    {
      orderId: "ORD_99",
      depositId: "ORD_99",
      userId: "buyer1",
      creatorId: "creator1",
      contentId: "POST_99",
      productType: "EXCLUSIVE_VIDEO",
      amountRupees: 100,
      utrNumber: "123456789012",
    },
    { auth: { uid: "admin1" } }
  );
  const second = await h.adminApproveDepositOrder(
    {
      orderId: "ORD_99",
      depositId: "ORD_99",
      userId: "buyer1",
      creatorId: "creator1",
      contentId: "POST_99",
      productType: "EXCLUSIVE_VIDEO",
      amountRupees: 100,
      utrNumber: "123456789012",
    },
    { auth: { uid: "admin1" } }
  );

  assert.equal(first.deduplicated, false);
  assert.equal(second.deduplicated, true);

  const creator = (await db.collection("users").doc("creator1").get()).data();
  const buyer = (await db.collection("users").doc("buyer1").get()).data();
  const entAfter = await db.collection("content_entitlements").doc("buyer1_POST_99").get();

  assert.equal(creator.walletBalance, 85);
  assert.equal(creator.earnings, 85);
  assert.equal(buyer.walletBalance, 0);
  assert.equal(entAfter.exists, true);
  assert.equal(entAfter.data().active, true);
});

test("double tap on sendGiftOrTip debits sender and credits creator only once per transactionId", async () => {
  const db = createMockDb({
    users: {
      sender1: { uid: "sender1", username: "s1", walletBalance: 0, coins: 100 },
      creator1: { uid: "creator1", username: "c1", walletBalance: 0, earnings: 0, coins: 0 },
    },
    wallets: {
      sender1: { userId: "sender1", availableBalance: 0, coinsBalance: 100 },
      creator1: { userId: "creator1", availableBalance: 0, coinsBalance: 0 },
    },
  });
  const h = createWalletSecurityHandlers({ db, nowFn: () => 1700000002000 });

  const first = await h.sendGiftOrTip(
    { creatorId: "creator1", coins: 20, transactionId: "TIP_DOUBLE_TAP_1", giftName: "Rose" },
    { auth: { uid: "sender1" } }
  );
  const second = await h.sendGiftOrTip(
    { creatorId: "creator1", coins: 20, transactionId: "TIP_DOUBLE_TAP_1", giftName: "Rose" },
    { auth: { uid: "sender1" } }
  );

  assert.equal(first.deduplicated, false);
  assert.equal(second.deduplicated, true);

  const sender = (await db.collection("users").doc("sender1").get()).data();
  const creator = (await db.collection("users").doc("creator1").get()).data();
  assert.equal(sender.coins, 80);
  assert.equal(creator.coins, 0); // Single-credit fix: no double coin + INR minting
  assert.equal(creator.walletBalance, 18); // 90% of 20 credited to Cash Wallet
  assert.equal(first.newCoins, 80);
  assert.equal(second.newCoins, 80);
});

test("cross-user idempotency key collision cannot leak balances or block another user's gift", async () => {
  const db = createMockDb({
    users: {
      userA: { uid: "userA", username: "a", walletBalance: 0, coins: 100 },
      userB: { uid: "userB", username: "b", walletBalance: 0, coins: 250 },
      creator1: { uid: "creator1", username: "c1", walletBalance: 0, earnings: 0, coins: 0 },
    },
  });
  const h = createWalletSecurityHandlers({ db, nowFn: () => 1700000002500 });

  const resA = await h.sendGiftOrTip(
    { creatorId: "creator1", coins: 10, transactionId: "SAME_TXN", giftName: "Rose" },
    { auth: { uid: "userA" } }
  );
  const resB = await h.sendGiftOrTip(
    { creatorId: "creator1", coins: 20, transactionId: "SAME_TXN", giftName: "Crown" },
    { auth: { uid: "userB" } }
  );

  assert.equal(resA.deduplicated, false);
  assert.equal(resB.deduplicated, false);
  assert.equal(resB.newCoins, 230);
  const creator = (await db.collection("users").doc("creator1").get()).data();
  assert.equal(creator.walletBalance, 27); // 9 + 18
  assert.equal(creator.coins, 0);
});

test("WALLET_DEPOSIT credits INR only once without minting bonus coins", async () => {
  const db = createMockDb({
    users: {
      admin1: { uid: "admin1", isAdmin: true, walletBalance: 0, coins: 0 },
      buyer1: { uid: "buyer1", walletBalance: 0, coins: 0 },
    },
  });
  const h = createWalletSecurityHandlers({ db, nowFn: () => 1700000002800 });

  await h.adminApproveDepositOrder(
    { orderId: "ORD_DEP_1", userId: "buyer1", productType: "WALLET_DEPOSIT", amountRupees: 100, utrNumber: "987654321012" },
    { auth: { uid: "admin1" } }
  );
  const buyer = (await db.collection("users").doc("buyer1").get()).data();
  assert.equal(buyer.walletBalance, 100);
  assert.equal(buyer.coins, 0);
});

test("claimLeaderboardBonus computes rank server-side instead of trusting client rank", async () => {
  const db = createMockDb({
    users: {
      top1: { uid: "top1", weeklyScore: 500, coins: 0 },
      cheater: { uid: "cheater", weeklyScore: 5, coins: 0 },
    },
  });
  const h = createWalletSecurityHandlers({ db, nowFn: () => 1700000002900 });

  const res = await h.claimLeaderboardBonus({ rank: 1 }, { auth: { uid: "cheater" } });
  assert.equal(res.rank, 2);
  assert.equal(res.bonus, 30); // Rank #2 bonus, NOT client-claimed #1 (50)
});

test("adminProcessWithdrawal supports rejecting illegal withdrawals without refunding wallet", async () => {
  const db = createMockDb({
    users: {
      admin1: { uid: "admin1", isAdmin: true, walletBalance: 0, coins: 0 },
      abuser1: { uid: "abuser1", walletBalance: 0, coins: 0 },
    },
    withdrawals: {
      WDR_ILLEGAL_1: {
        id: "WDR_ILLEGAL_1",
        userId: "abuser1",
        amount: 500,
        status: "Pending",
        deductedAtRequest: true,
      },
    },
  });
  const h = createWalletSecurityHandlers({ db, nowFn: () => 1700000003000 });

  const rejectRes = await h.adminProcessWithdrawal(
    {
      withdrawalId: "WDR_ILLEGAL_1",
      status: "Rejected",
      remarks: "Illegal auto-credited balance",
      refundToWallet: false,
    },
    { auth: { uid: "admin1" } }
  );

  assert.equal(rejectRes.success, true);
  assert.equal(rejectRes.status, "Rejected");
  const wDoc = (await db.collection("withdrawals").doc("WDR_ILLEGAL_1").get()).data();
  const abuser = (await db.collection("users").doc("abuser1").get()).data();
  assert.equal(wDoc.status, "Rejected");
  assert.equal(wDoc.refundedToWallet, false);
  assert.equal(abuser.walletBalance, 0);
});
