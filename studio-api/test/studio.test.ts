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
import { doc, setDoc, getDoc } from "firebase/firestore"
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
test("only a reviewed current video may preview; proposals remain separate", async () => {
  const preview = () => call(owner, "preview", { post: "a", enabled: true })
  await assert.rejects(preview())
  await call(owner, "review", { post: "a" })
  const target = (await db.collection(base + "reviews").get()).docs[0].id
  await admin("decide", { queue: "reviews", target, status: "Approved", reason: "Reviewed" })
  await preview()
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
      await assertFails(setDoc(doc(client, base + "audit/test"), { spoof: true }))
      await assertFails(
        setDoc(doc(client, "users/creator/notifications/studio_test"), { type: "creator_studio" }),
      )
    }
    const client = env.authenticatedContext(u).firestore()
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
