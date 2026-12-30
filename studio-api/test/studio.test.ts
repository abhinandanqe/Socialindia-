import { friendMap } from "../friendMap.ts"
import { test, after, before } from "node:test"
import assert from "node:assert/strict"
import { randomUUID } from "node:crypto"
import { initializeApp, deleteApp } from "firebase-admin/app"
import { getFirestore } from "firebase-admin/firestore"
import { adminClaims, dateRange, eligible, defaults, type Row } from "../policy.ts"
import { studio } from "../studio.ts"
import { createHash } from "node:crypto"
import { initializeTestEnvironment, assertFails, assertSucceeds } from "@firebase/rules-unit-testing"
import { readFileSync } from "node:fs"
import { collection, getDocs, query, where, orderBy, and, or, limit, doc, setDoc, getDoc, updateDoc, arrayUnion, arrayRemove, writeBatch, runTransaction, increment, serverTimestamp } from "firebase/firestore"
import { studioServer } from "../http.ts"

const host = process.env.FIRESTORE_EMULATOR_HOST
if (!host || !/^127\.0\.0\.1:\d+$/.test(host)) throw Error("Start the local demo Firestore emulator first")
const projectId = "demo-studio175",
  url = "http://" + host + "/v1/projects/" + projectId + "/databases/(default)/documents"
const app = initializeApp({ projectId }),
  db = getFirestore(app)
const base = "creatorStudio/v1/",
  owner = "creator",
  u = "viewer"
const time = Date.now()
function call(uid: string, op: string, data: Row = {}, at = time) {
  return studio(db, { uid, admin: uid === "moderator" }, { op, request: randomUUID(), ...data }, at)
}
const admin = (op: string, b: Row) => call("moderator", op, b)
before(async () => {
  assert.equal((await fetch(url.replace("/v1/", "/emulator/v1/"), { method: "DELETE" })).ok, true)
  for (const uid of [owner, u, "moderator", "peer"]) await db.doc("users/" + uid).set({ username: uid })
  await db.doc("users/creator/followers/viewer").set({ userId: u })
  await db.doc("follows/viewer_creator").set({ followingId: owner, followerId: u })
  for (const pid of ["a", "b"])
    await db.doc("posts/" + pid).set({
      userId: owner,
      visibility: "PUBLIC",
      status: "PUBLISHED",
      mediaType: "video",
      viewsCount: 999999,
    })
})
after(async () => {
  await db.terminate()
  await deleteApp(app)
})
test("MFA, custom claim and recent sign in must all hold", () => {
  const c = { studioAdmin: true, firebase: { sign_in_second_factor: "totp" }, auth_time: 10 }
  assert(adminClaims(c, 50))
  assert(!adminClaims(c, 999))
  assert(!adminClaims({ ...c, studioAdmin: false }, 12))
  assert(!adminClaims({ ...c, firebase: {} }, 30))
  assert(!eligible(defaults, { isBanned: true }, { views: 1e7, seconds: 1e7 }, 1e7))
  assert.throws(() => dateRange({ start: "2023-02-29" }, time))
})
test("direct Firestore REST writes are denied", async () => {
  for (const path of ["", "/creators/creator", "/audit/fake"]) {
    const r = await fetch(url + "/creatorStudio/v1" + path, {
      method: "PATCH",
      headers: { "content-type": "application/json" },
      body: '{"fields":{"admin":{"booleanValue":true}}}',
    })
    assert.equal(r.status, 403)
  }
})
test("client roles, fake followers and public counters cannot approve or qualify", async () => {
  await assert.rejects(call(u, "configure", { admin: true }), /MFA/)
  await admin("configure", { ...defaults, followers: 1, views: 1, minutes: 0 })
  await assert.rejects(call(owner, "apply", { views: 1000, seconds: 99999 }), /Requirements/)
  await assert.rejects(call(owner, "start", { post: "a" }))
  await assert.rejects(call(u, "tick", { post: "a", session: "madeup" }), /changed/)
})
test("premature ticks flagged, qualified time counted by server, one daily view", async () => {
  await call(u, "start", { post: "a", request: "session1" })
  assert.equal((await call(u, "tick", { session: "session1", post: "a" }, time + 20)).stop, true)
  assert.equal((await db.collection(base + "flags").get()).size, 1)
  await call(u, "start", { post: "a", request: "session2" })
  for (const i of [1, 2]) await call(u, "tick", { post: "a", session: "session2" }, time + 10000 * i)
  const s = await call(owner, "summary", {}, time + 20000)
  assert.equal(s.views, 1)
  assert.equal(s.seconds, 20)
  assert.equal(s.status, "Eligible")
})
test("pending → approval, notification and audit", async () => {
  await call(owner, "apply")
  await assert.rejects(call(owner, "apply"))
  const decision = { queue: "applications", target: owner, status: "Approved", reason: "Reviewed" }
  await assert.rejects(call(owner, "decide", decision))
  await admin("decide", decision)
  await assert.rejects(admin("decide", decision))
  assert.equal((await db.collection(base + "audit").get()).size, 2)
  assert((await db.collection("users/creator/notifications").get()).size >= 2)
})
const thanks = { post: "a", points: 3, message: "Great tutorial" }
test("self, invalid points, blocked and closed comments", async () => {
  await assert.rejects(call(owner, "thanks", thanks))
  await assert.rejects(call(u, "thanks", { ...thanks, points: 20 }))
  const block = db.doc("users/creator/blocked_users/viewer")
  await block.set({ active: true })
  await assert.rejects(call(u, "thanks", thanks))
  await block.delete()
  await db.doc("posts/b").update({ allowComments: false })
  await assert.rejects(call(u, "thanks", { ...thanks, post: "b" }))
})
test("concurrent duplicate Thanks and lost response retry count once", async () => {
  const b = { ...thanks, request: "lostReply" }
  await Promise.all([call(u, "thanks", b), call(u, "thanks", b)])
  await assert.rejects(call(u, "thanks", { ...b, points: 1 }))
  await assert.rejects(call(u, "thanks", thanks))
  assert.equal((await call(owner, "summary")).supporters, 1)
  assert.equal((await call(u, "highlights", { post: "a" })).sent, true)
  assert.equal((await db.collection(base + "creators/creator/received").get()).size, 1)
  await call(owner, "hide", { post: "a", sender: u })
  assert.deepEqual((await call(u, "highlights", { post: "a" })).rows, [])
})
test("community posts stay private across join and leave", async () => {
  await call(owner, "publish", { title: "Announcement", message: "New video" })
  const community = () => call(u, "community", { owner })
  assert.deepEqual((await community()).rows, [])
  await call(u, "join", { owner })
  assert.equal(((await community()).rows as unknown[]).length, 1)
  await call(u, "leave", { owner })
  assert.deepEqual((await community()).rows, [])
})
test("ad previews stay disabled even after review; proposals remain separate", async () => {
  const preview = () => call(owner, "preview", { post: "a", enabled: true })
  await assert.rejects(preview())
  await call(owner, "review", { post: "a" })
  const target = (await db.collection(base + "reviews").get()).docs[0].id
  await admin("decide", { queue: "reviews", target, status: "Approved", reason: "Reviewed" })
  await assert.rejects(preview())
  await db.doc("posts/a").update({ postUrl: "different" })
  await assert.rejects(preview())
  await admin("campaign", { title: "Nature", requirements: "Film a park", budget: 100 })
  const campaign = (await db.collection(base + "campaigns").get()).docs[0].id
  await call(owner, "propose", { campaign, budget: 80, message: "Garden" })
  await assert.rejects(call(owner, "propose", { campaign, budget: 80, message: "Second" }))
  assert.equal(((await call(owner, "campaigns", { mine: true })).rows as unknown[]).length, 1)
})
test("admin suspension, support switch and restoration", async () => {
  const b = { queue: "applications", target: owner, reason: "Review" }
  await admin("decide", { ...b, status: "Suspended" })
  await assert.rejects(call("peer", "thanks", thanks))
  await admin("decide", { ...b, status: "Approved" })
  await admin("configure", { ...defaults, support: false })
  await assert.rejects(call("peer", "thanks", thanks))
})

test("private profiles, blocked words and repeated fake follow rows", async () => {
  await admin("configure", { ...defaults, followers: 2, views: 1, minutes: 0 })
  await db.doc("follows/fake_duplicate").set({ followerId: u, followingId: owner })
  const summary = await call(owner, "summary")
  assert.equal(summary.qualifiedFollowers, 1)
  assert.equal(summary.eligible, false)
  const prefs = db.doc("users/creator/settings/privacy")
  await prefs.set({ customBlockedWords: ["tutorial"] })
  await assert.rejects(call("peer", "thanks", thanks), /different message/)
  await prefs.set({ isPrivateAccount: true })
  await assert.rejects(call("peer", "thanks", thanks), /unavailable/)
  await prefs.delete()
})
test("disabled Studio fails closed and only admins can restore", async () => {
  await admin("configure", { ...defaults, enabled: false })
  await assert.rejects(call(u, "summary"), /paused/)
  await assert.rejects(call(u, "thanks", thanks), /paused/)
  await assert.rejects(call(u, "admin", { admin: true }))
  await admin("configure", defaults)
})
test("creator cannot read the preview report for another author's post", async () => {
  await assert.rejects(call("peer", "content", { post: "a" }))
  const { rows } = await call(owner, "content", { post: "a" })
  assert.equal((rows as Row[])[0].status, "Changed")
  assert.equal((rows as Row[])[0].preview, false)
})
test("spam rate limit survives across service instances", async () => {
  await db.doc(base + "studioLimits/" + keyFor("peer", String(Math.floor(time / 60000)))).set({ count: 60 })
  await assert.rejects(call("peer", "summary"), /minute/)
})
function keyFor(...parts: string[]) {
  return createHash("sha256").update(JSON.stringify(parts)).digest("hex")
}

test("authenticated Android clients cannot write or read Studio documents or forge notices", async () => {
  const env = await initializeTestEnvironment({
    projectId,
    firestore: {
      host: "127.0.0.1",
      port: Number(host!.split(":")[1]),
      rules: readFileSync(new URL("../../firestore.advanced.rules", import.meta.url), "utf8"),
    },
  })
  try {
    for (const auth of [
      env.authenticatedContext("viewer"),
      env.authenticatedContext("creator", { studioAdmin: true }),
      env.unauthenticatedContext(),
    ]) {
      const client = auth.firestore()
      const ref = doc(client, base + "creators/creator")
      await assertFails(setDoc(ref, { status: "Approved" }))
      await assertFails(getDoc(ref))
      for (const path of [
        "identityProofs",
        "mapApprovals","mapPins","mapLimits","mapRevisions",
        "payoutEligibility",
        "budgets",
        "grants",
        "ledger",
        "contracts",
        "vault",
        "payments",
      ]) {
        const resource = doc(client, base + path + "/creator")
        await assertFails(setDoc(resource, { verified: true, amount: 1 }))
        await assertFails(getDoc(resource))
      }
      await assertFails(setDoc(doc(client, base + "audit/test"), { spoof: true }))
      await assertFails(
        setDoc(doc(client, "users/creator/notifications/studio_test"), { type: "creator_studio" }),
      )
    }
    const client = env.authenticatedContext(u).firestore()
    await assertFails(
      setDoc(doc(client, "verification_requests/unknown"), { userId: u, documentUrl: "untrusted" }),
    )
    await assertFails(
      setDoc(doc(client, "users/" + u), { studioBadge: true, isVerified: true }, { merge: true }),
    )
    await assertFails(
      setDoc(doc(client, "users/creator/notifications/spoof"), { type: "creator_studio", senderId: u }),
    )
    await assertSucceeds(
      setDoc(doc(client, "users/creator/notifications/nonstudio"), {
        type: "comment",
        senderId: u,
        message: "test",
      }),
    )
  } finally {
    await env.cleanup()
  }
})

test("HTTP endpoint rejects missing, revoked, wrong-app and replayed credentials, recovers after network interruption", async () => {
  let online = false
  const server = studioServer(
    db,
    "android",
    {
      async verifyIdToken(token, revocation) {
        assert.equal(revocation, true)
        if (token !== "valid") throw Error("invalid")
        return { uid: owner }
      },
    },
    {
      async verifyToken(token, { consume }) {
        assert(consume)
        if (!online) throw Error("offline")
        return { appId: token === "other" ? "unknown" : "android", alreadyConsumed: token === "used" }
      },
    },
  )
  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve))
  try {
    const addr = server.address()
    assert(addr && typeof addr === "object")
    const endpoint = "http://127.0.0.1:" + addr.port + "/v1/studio"
    async function send(token: string, check: string, op = "summary") {
      const response = await fetch(endpoint, {
        method: "POST",
        headers: {
          "content-type": "application/json",
          authorization: token ? "Bearer " + token : "",
          "x-firebase-appcheck": check,
        },
        body: JSON.stringify({ op, uid: "moderator", admin: true }),
      })
      return response.status
    }
    assert.equal(await send("valid", "offline"), 401)
    online = true
    assert.equal(await send("", "fresh"), 401)
    assert.equal(await send("revoked", "fresh"), 401)
    assert.equal(await send("valid", "other"), 401)
    assert.equal(await send("valid", "used"), 401)
    assert.equal(await send("valid", "fresh", "admin"), 403)
    assert.equal(await send("valid", "fresh"), 200)
  } finally {
    server.close()
  }
})
test("moderation and restricted audiences override otherwise public posts", async () => {
  for (const field of [
    "closeFriendsOnly",
    "isRemovedByAdmin",
    "isAuthorBanned",
    "isTrialReel",
    "isSubscribersOnly",
  ]) {
    await db.doc("posts/a").update({ [field]: true })
    await assert.rejects(call(u, "highlights", { post: "a" }))
    await db.doc("posts/a").update({ [field]: false })
  }
})
test("server activity totals, review queues and campaign analytics agree", async () => {
  const report = await admin("admin", { queue: "campaigns" })
  assert.equal((report.totals as Row).views, 1)
  assert.equal((report.totals as Row).thanks, 1)
  assert.equal((report.rows as Row[])[0].proposals, 1)
  assert.equal(report.approved, 1)
  assert.equal(report.pending, 0)
})

import { notifySubscribers, putPrivate, getPrivate, type PrivateStore } from "../program.ts"
const budgetData = {
  target: new Date(time).toISOString().slice(0, 7),
  trend: 1,
  viral: 2,
  limit: 1000,
  shareBps: 8500,
}
const viewer = (op: string, b: Row, now = time) => call("fan", op, b, now)
test("views require an interval, per-person counts stay unique and counters cannot create grants", async () => {
  await db.doc("users/fan").set({ username: "fan" })
  await assert.rejects(viewer("setBudget", budgetData))
  await admin("setBudget", budgetData)
  for (const post of ["music", "short"]) {
    await db
      .doc("posts/" + post)
      .set({
        userId: owner,
        mediaType: post === "music" ? "video" : "reel",
        status: "PUBLISHED",
        visibility: "PUBLIC",
        postUrl: "test-" + post,
        likesCount: 345,
        viewsCount: 1000000,
      })
    await call(owner, "review", { post })
    const review = (
      await db
        .collection(base + "reviews")
        .where("post", "==", post)
        .get()
    ).docs[0]
    await admin("decide", {
      queue: "reviews",
      target: review.id,
      status: "Approved",
      reason: "Editorial review",
    })
    const request = randomUUID()
    await viewer("start", { post, request })
    assert.equal(
      (
        await db
          .collection(base + "grants")
          .where("post", "==", post)
          .get()
      ).size,
      0,
    )
    for (const delta of [10000, 20000]) await viewer("tick", { post, session: request }, time + delta)
    const item = ((await call(owner, "content", { post })).rows as Row[])[0]
    assert.equal(item.unique, 1)
    assert.equal(item.likes, undefined)
    assert.equal(item.views, 1)
    assert.equal(item.seconds, 20)
  }
  await db.doc("users/fan2").set({ username: "fan2" })
  await call("fan2", "start", { post: "short", request: "peerTick" })
  await call("fan2", "tick", { post: "short", session: "peerTick" }, time + 10000)
  const queue = await admin("admin", { queue: "grants" })
  assert.equal(queue.viral, 1)
  assert.equal(queue.pendingGrants, 2)
  assert.equal((await db.collection(base + "ledger").get()).size, 0)
})
test("holds, blocked self approval, suspension and race for the final monthly allowance", async () => {
  const grants = (await admin("admin", { queue: "grants" })).rows as Row[]
  const cmd = { target: grants[0].id, status: "Approved", amount: 700, reason: "Reviewed" }
  await assert.rejects(viewer("judgeGrant", cmd))
  await assert.rejects(
    studio(db, { uid: owner, admin: true }, { op: "judgeGrant", ...cmd, request: randomUUID() }),
  )
  await admin("judgeGrant", { ...cmd, status: "Under Review" })
  assert.equal((await call(owner, "program")).pending, 700)
  await admin("freezeGrants", { target: owner, enabled: true })
  await assert.rejects(admin("judgeGrant", cmd))
  await admin("freezeGrants", { target: owner, enabled: false })
  await assert.rejects(admin("judgeGrant", { ...cmd, amount: 0.4 }))
  await assert.rejects(admin("judgeGrant", { ...cmd, status: "Paid" }))
  const results = await Promise.allSettled(grants.map((x) => admin("judgeGrant", { ...cmd, target: x.id })))
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1)
  const already = grants[results.findIndex((r) => r.status === "fulfilled")]
  await assert.rejects(admin("judgeGrant", { ...cmd, target: already.id }))
  await assert.rejects(admin("setBudget", { ...budgetData, limit: 100 }))
  await admin("judgeGrant", { ...cmd, target: grants.find((x) => x !== already)!.id, status: "Rejected" })
  const summary = await call(owner, "program")
  assert.equal(summary.approved, 700)
  assert.equal(summary.pending, 0)
  assert.equal(summary.paid, 0)
  assert.equal(summary.monthly, 700)
  assert.equal((await db.collection(base + "ledger").get()).size, 1)
  assert.equal((await call(owner, "myPayments")).more, false)
})
test("provider proof is private, time bound and independent of grant approval", async () => {
  await call(owner, "requestBlue", { verified: true, proof: "forged" })
  const cmd = { target: owner, status: "Approved", reason: "Identity checked" }
  await assert.rejects(viewer("blueDecision", cmd))
  await assert.rejects(admin("blueDecision", cmd))
  const ref = db.doc(base + "identityProofs/creator")
  await ref.set({ owner, verified: true, expires: time - 1, checkedAt: time, providerRef: "emulator-only" })
  await assert.rejects(admin("blueDecision", cmd))
  await ref.update({ expires: time + dayMs })
  await admin("blueDecision", cmd)
  assert.equal((await db.doc("users/creator").get()).get("blueTick"), true)
  await db.doc("posts/music/likes/fan").set({ uid: "fan" })
  assert.equal((await call(owner, "engagement", { post: "music" })).likes, 1)
  await assert.rejects(viewer("engagement", { post: "music" }))
  await admin("switchFeature", { target: owner, enabled: false, feature: "insights" })
  await assert.rejects(call(owner, "engagement", { post: "music" }))
  assert.equal(JSON.stringify(await call(owner, "program")).includes("emulator-only"), false)
  assert.equal((await call(owner, "program")).paid, 0)
})
const dayMs = 86400000
const bytes = Buffer.from("ffd8ff001122", "hex")
const blobs = new Map<string, Buffer>()
const store: PrivateStore = {
  save: async (k, v) => {
    blobs.set(k, v)
  },
  read: async (k) => blobs.get(k)!,
}
test("private content rejects guessing, expired access, blocks, cancelled members and disabled features", async () => {
  await call(owner, "setPlan", { enabled: true, title: "Circle", benefit: "Behind the scenes", days: 2 })
  const item = { kind: "photo", request: randomUUID(), audience: "subscription", title: "My private post" }
  const post = await putPrivate(db, store, owner, item, bytes, time)
  assert.equal((await putPrivate(db, store, owner, item, bytes, time)).id, post.id)
  await assert.rejects(putPrivate(db, store, owner, { ...item, title: "Changed" }, bytes, time))
  const read = (t = time) => getPrivate(db, store, "fan", post.id, t)
  await assert.rejects(read())
  await assert.rejects(getPrivate(db, store, "fan", "fake", time))
  const locked = await viewer("library", { owner })
  assert.equal((locked.rows as Row[])[0].locked, true)
  assert(!JSON.stringify(locked).includes("My private post"))
  await viewer("subscribe", { target: owner })
  await assert.rejects(viewer("subscribe", { target: owner }))
  assert.deepEqual((await read()).bytes, bytes)
  assert.equal(((await viewer("mySubscriptions", {})).rows as Row[])[0].active, true)
  const notices = db.collection("users/fan/notifications")
  await notifySubscribers(db, time + dayMs)
  await notifySubscribers(db, time + dayMs)
  assert.equal((await notices.get()).size, 2)
  const block = db.doc("users/fan/blockedUsers/creator")
  await block.set({ blocked: true })
  await assert.rejects(read())
  await block.delete()
  await assert.rejects(read(time + dayMs * 2))
  await admin("switchFeature", { feature: "photo", target: owner, enabled: false })
  await assert.rejects(read())
  await admin("switchFeature", { feature: "photo", target: owner, enabled: true })
  await viewer("unsubscribe", { target: owner })
  await assert.rejects(read())
})
test("private audiences check canonical relationships, removal and 24-hour stories", async () => {
  const fields = { title: "Hello", kind: "story", request: "story", audience: "close" }
  const post = await putPrivate(db, store, owner, fields, bytes, time)
  await assert.rejects(getPrivate(db, store, u, post.id, time))
  await db.doc("users/creator").update({ closeFriends: [u] })
  await getPrivate(db, store, u, post.id, time)
  await assert.rejects(getPrivate(db, store, u, post.id, time + dayMs))
  const f = await putPrivate(
    db,
    store,
    owner,
    { ...fields, request: "followers", audience: "followers" },
    bytes,
    time,
  )
  await getPrivate(db, store, u, f.id, time)
  await assert.rejects(getPrivate(db, store, "fan", f.id, time))
  await admin("takeDown", { target: f.id })
  await assert.rejects(getPrivate(db, store, u, f.id, time))
  await admin("blueDecision", { target: owner, status: "Revoked", reason: "Expired evidence" })
  await assert.rejects(
    putPrivate(db, store, owner, { ...fields, request: "private", audience: "subscription" }, bytes, time),
  )
  assert.equal((await db.doc("users/creator").get()).get("blueTick"), false)
})

import { reconcile, type SettlementSource } from "../reconciliation.ts"
test("settlements require independent confirmation and separate eligibility, with immutable finality", async () => {
  // Only the isolated demo project is accessible. The adapter has no network or payout action.
  const entry = (await db.collection(base + "ledger").get()).docs[0]
  const record = {
    verified: true,
    owner,
    amount: entry.get("amount"),
    currency: "INR",
    reference: "testReceipt",
    grant: entry.id,
    confirmedAt: time,
    status: "Processing" as "Processing" | "Failed" | "Paid",
  }
  const source: SettlementSource = { verifiedRecord: async () => ({ ...record }) }
  const run = () => reconcile(db, entry.id, source, time)
  await assert.rejects(run(), /clearance/)
  await db
    .doc(base + "payoutEligibility/" + owner)
    .set({ eligibleOwner: true, kycVerified: true, providerApproved: true, expires: time + dayMs })
  await assert.rejects(reconcile(db, entry.id, { verifiedRecord: async () => null }, time))
  await assert.rejects(
    reconcile(db, entry.id, { verifiedRecord: async () => ({ ...record, amount: 1 }) }, time),
  )
  await run()
  assert.equal((await call(owner, "program")).paid, 0)
  record.status = "Failed"
  await run()
  assert.equal((await call(owner, "program")).paid, 0)
  record.status = "Paid"
  await assert.rejects(run(), /final/)
  await assert.rejects(admin("settle", record))
})
test("private HTTP endpoint rejects missing tokens, oversized or unauthorised uploads", async () => {
  const s = studioServer(
    db,
    "app",
    { verifyIdToken: async () => ({ uid: "fan" }) },
    { verifyToken: async () => ({ appId: "app", alreadyConsumed: false }) },
    store,
  )
  await new Promise<void>((resolve) => s.listen(0, "127.0.0.1", resolve))
  try {
    const addr = s.address()
    assert(addr && typeof addr === "object")
    const url = "http://127.0.0.1:" + addr.port + "/v1/private/"
    assert.equal(
      (
        await fetch(url + "view", {
          method: "POST",
          headers: { "content-type": "application/json" },
          body: "{}",
        })
      ).status,
      401,
    )
    const headers = {
      authorization: "Bearer emulator",
      "x-firebase-appcheck": "case",
      "content-type": "application/octet-stream",
      "x-kind": "photo",
      "x-title": "dGVzdA==",
      "x-audience": "subscription",
      "x-request": "id",
    }
    const response = await fetch(url + "publish", { method: "POST", headers, body: new Uint8Array(bytes) })
    assert.equal(response.status, 403)
    const accepted = await fetch(url + "publish", {
      method: "POST",
      headers: { ...headers, "x-audience": "followers" },
      body: new Uint8Array(bytes),
    })
    assert.equal(accepted.status, 200)
    const { id: content } = (await accepted.json()) as { id: string }
    const view = await fetch(url + "view", {
      method: "POST",
      headers: { ...headers, "content-type": "application/json" },
      body: JSON.stringify({ content }),
    })
    assert.equal(view.status, 200)
    assert.equal(view.headers.get("cache-control"), "no-store")
    assert.equal(view.headers.get("content-type"), "image/jpeg")
    assert.deepEqual(Buffer.from(await view.arrayBuffer()), bytes)
    assert.equal((await fetch(url + content)).status, 404)
    await assert.rejects(
      putPrivate(
        db,
        store,
        "fan",
        { audience: "followers", request: "big", title: "x", kind: "photo" },
        Buffer.alloc(33554433),
        time,
      ),
    )
  } finally {
    s.close()
  }
})

test("direct messages hide and restore only the caller, including concurrent hides", async () => {
  const env = await initializeTestEnvironment({
    projectId, firestore: { host: "127.0.0.1", port: Number(host!.split(":")[1]) },
  })
  try {
    const a = env.authenticatedContext(owner).firestore()
    const b = env.authenticatedContext(u).firestore()
    const c = env.authenticatedContext("peer").firestore()
    for (const id of ["first", "second"]) {
      await assertSucceeds(setDoc(doc(a,"chats",id), {senderId: owner, receiverId:u, message:id,timestamp:serverTimestamp()}))
    }
    const history = await assertSucceeds(getDocs(query(collection(b,"chats"),
      or(and(where("senderId","==",owner),where("receiverId","==",u)),
        and(where("senderId","==",u),where("receiverId","==",owner))),
      orderBy("timestamp","desc"),limit(250))))
    assert.equal(history.size,2)
    await assertFails(updateDoc(doc(a,"chats","first"), {participants:["peer"]}))
    await assertFails(updateDoc(doc(a,"chats","second"), {receiverId:"peer"}))
    await assertSucceeds(setDoc(doc(b,"users",u,"blockedUsers",owner),{active:true}))
    await assertFails(setDoc(doc(a,"chats","blocked"), {senderId:owner,receiverId:u,message:"no"}))
    await db.doc("users/"+u+"/blockedUsers/"+owner).delete()
    const batch = writeBatch(b)
    for (const id of ["first","second"]) batch.update(doc(b,"chats",id), {deletedFor:arrayUnion(u)})
    await Promise.all([
      assertSucceeds(batch.commit()),
      assertSucceeds(updateDoc(doc(a,"chats","first"), {deletedFor:arrayUnion(owner)}))
    ])
    await assertFails(getDoc(doc(c,"chats","first")))
    await assertFails(updateDoc(doc(c,"chats","first"), {deletedFor:arrayUnion("peer")}))
    await assertFails(updateDoc(doc(a,"chats","second"), {deletedFor:[]}))
    await assertFails(updateDoc(doc(b,"chats","first"), {message:"changed"}))
    await assertSucceeds(updateDoc(doc(b,"chats","first"), {deletedFor:arrayRemove(u)}))
    assert.deepEqual((await getDoc(doc(a,"chats","first"))).get("deletedFor"), [owner])
    assert.deepEqual((await getDoc(doc(b,"chats","second"))).get("deletedFor"), [u])
  } finally { await env.cleanup() }
})

test("map requires trusted approvals, mutual follows, current audience and unexpired consent", async () => {
  const a = "mapA", b = "mapB", c = "mapC"
  const read = (uid: string, at = time) => friendMap(db,uid,{op:"mapRead",pinsOnly:true},at)
  const send = (to: string, revision: number, audience = "custom", x = -50) =>
    friendMap(db,a,{op:"mapShare", revision, to, audience, x, y:500},time)
  const sees = async (uid:string, at=time) => (await read(uid,at)).rows.some(r => r.x === -50)
  const grant = (uid:string) => db.doc(base+"mapApprovals/"+uid)
  for(const uid of [a,b,c]) await db.doc("users/"+uid).set({username:uid})
  await assert.rejects(send(b,0))
  for(const uid of [a,b,c]) await grant(uid).set({peers:[a,b,c],ageEligible:true,supervisionCleared:true,until:time+80000})
  await assert.rejects(send(b,0))
  for(const [from,to] of [[a,b],[b,a],[a,c],[c,a]]) await db.doc("follows/"+from+"_"+to).set({followerId:from,followingId:to})
  await assert.rejects(send(b,0,"close_friends"))
  await assert.rejects(send(b,0,"custom",0.12345))
  await send(b,0)
  assert.equal(await sees(b),true)
  assert.equal(await sees(c),false)
  await assert.rejects(send(c,0))
  const block = db.doc("users/"+b+"/blocked_users/"+a)
  await block.set({active:true})
  assert.equal(await sees(b),false)
  await block.delete()
  await grant(b).update({supervisionCleared:false})
  assert.equal(await sees(b),false)
  await grant(b).update({supervisionCleared:true})
  await send(c,1)
  assert.equal(await sees(b),false)
  assert.equal(await sees(c),true)
  assert.equal(await sees(c,time+60000),false)
  await friendMap(db,a,{op:"mapStop"},time)
  assert.equal(await sees(c),false)
  await assert.rejects(send(b,2))
  assert.equal((await db.doc(base+"mapPins/"+a).get()).get("x"),undefined)
})

test("comment retry, parent binding, disabled posts, block and audience checks",async () => {
  const env = await initializeTestEnvironment({
    projectId, firestore: { host:"127.0.0.1",port:Number(host!.split(":")[1]) }
  })
  try {
    const a = env.authenticatedContext(owner).firestore()
    const b = env.authenticatedContext(u).firestore()
    const c = env.authenticatedContext("peer").firestore()
    const path = "posts/discussion"
    const thread = path+"/comments/"
    await db.doc(path).set({userId:owner,visibility:"FOLLOWERS_ONLY",commentsCount:0})
    const item = {userId:u, videoId:"discussion",text:"नमस्ते",gifUrl:null,parentCommentId:null,isPinned:false,timestamp:serverTimestamp()}
    const ref = doc(b,thread+"reply")
    const submit = () => runTransaction(b,async tx => {
      if ((await tx.get(ref)).exists()) return
      await tx.get(doc(b,path))
      tx.set(ref,{...item,parentCommentId:"root"})
      tx.update(doc(b,path),{commentsCount:increment(1)})
    })
    await assertFails(submit())
    await assertSucceeds(setDoc(doc(a,thread+"root"),{...item,userId:owner}))
    await assertSucceeds(submit())
    await assertSucceeds(submit())
    assert.equal((await db.doc(path).get()).get("commentsCount"),1)
    await assertFails(updateDoc(ref,{parentCommentId:"other"}))
    await assertFails(updateDoc(ref,{isPinned:true}))
    await assertSucceeds(updateDoc(doc(a,thread+"reply"),{isPinned:true}))
    await assertFails(getDoc(doc(c,thread+"reply")))
    await assertFails(setDoc(doc(c,thread+"outside"),{...item,userId:"peer"}))
    await assertFails(getDoc(doc(c,path+"/comment_typing/"+u)))
    await db.doc(path).update({allowComments:false})
    await assertFails(setDoc(doc(b,thread+"disabled"),item))
    await db.doc(path).update({allowComments:true,visibility:"PUBLIC"})
    await assertSucceeds(getDoc(doc(c,thread+"root")))
    await db.doc("users/creator/blockedUsers/peer").set({active:true})
    await assertFails(getDoc(doc(c,thread+"root")))
    await db.doc(path).update({visibility:"PRIVATE"})
    await assertFails(getDoc(doc(b,thread+"reply")))
    await assertSucceeds(getDoc(doc(a,thread+"reply")))
  } finally { await env.cleanup() }
})
