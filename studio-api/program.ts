import {
  FieldValue,
  FieldPath,
  type Firestore,
  type Transaction,
  type DocumentReference,
} from "firebase-admin/firestore"
import { createHash } from "node:crypto"
import { Failure, active, choice, day, id, integer, line, requireThat, visible, type Row } from "./policy.ts"

const inc = FieldValue.increment
const hash = (...s: string[]) => createHash("sha256").update(JSON.stringify(s)).digest("hex")
const monthOf = (n: number) => day(n).slice(0, 7)
const dayMs = 86400000
export const controls = [
  "setBudget",
  "judgeGrant",
  "blueDecision",
  "switchFeature",
  "freezeGrants",
  "takeDown",
]
export const changes = ["requestBlue", "setPlan", "subscribe", "unsubscribe", "removePrivate"]
export const reports = ["program", "mySubscriptions", "myGrants", "myPayments", "library", "benefits"]
export const features = ["photo", "video", "reel", "story", "subscription", "insights"]
const queues = ["grants", "identities", "access", "plans", "vault", "payments", "ledger", "contracts"]
export const reviewQueues = queues
const emptyBudget = { limit: 0, used: 0, trend: 50, viral: 200, shareBps: 0 }
type Notice = (owner: string, tab: string, msg: string) => void
export function sendNotice(
  db: Firestore,
  tx: Transaction,
  uid: string,
  key: string,
  tab: string,
  message: string,
  now: number,
) {
  tx.set(db.doc("users/" + uid + "/notifications/studio_" + key), {
    type: "creator_studio",
    actorUsername: "Creator Studio",
    senderName: "Creator Studio",
    targetId: tab,
    deepLink: "creator_studio/" + tab,
    message,
    content: message,
    recipientUid: uid,
    studioAt: now,
    isRead: false,
    createdAt: FieldValue.serverTimestamp(),
    timestamp: FieldValue.serverTimestamp(),
  })
}
const rootOf = (db: Firestore) => db.doc("creatorStudio/v1")
const publicProfile = (p: Row | undefined) => active(p) && !p?.isPrivate && !p?.isPrivateAccount
export const isVideo = (p: Row) => ["video", "reel"].includes(String(p.mediaType).toLowerCase())
export function fingerprint(p: Row) {
  return hash(
    ...["userId", "postUrl", "mediaId", "caption", "musicTrackUrl", "mediaType"].map((k) =>
      String(p[k] ?? ""),
    ),
  )
}

// Only invoked after a complete timed interval. Daily qualified counts use one viewer/post/day.
export async function recordInterval(
  db: Firestore,
  tx: Transaction,
  owner: string,
  uid: string,
  pid: string,
  post: Row,
  firstToday: boolean,
  now: number,
  notice: Notice,
) {
  if (!firstToday) return
  const root = rootOf(db),
    creator = root.collection("creators").doc(owner)
  const media = creator.collection("media").doc(pid)
  const trend = root.collection("velocity").doc(hash(owner, pid, day(now)))
  const lifetime = media.collection("audience").doc(hash(uid)),
    audience = creator.collection("audience").doc(hash(uid))
  const grant = root.collection("grants").doc(hash(owner, pid))
  const [velocity, seen, known, candidate, budget] = await tx.getAll(
    trend,
    lifetime,
    audience,
    grant,
    root.collection("budgets").doc(monthOf(now)),
  )
  const rules = { ...emptyBudget, ...budget.data() },
    v = fingerprint(post)
  const count = (velocity.get("version") === v ? (velocity.get("views") ?? 0) : 0) + 1
  if (!seen.exists) {
    tx.create(lifetime, { at: now })
    tx.set(media, { unique: inc(1) }, { merge: true })
  }
  if (!known.exists) {
    tx.create(audience, { at: now })
    tx.set(creator, { unique: inc(1) }, { merge: true })
  }
  tx.set(trend, { version: v, views: count, date: day(now) })
  if (count < rules.trend) return
  const viral = count >= rules.viral
  const change = !candidate.exists || (candidate.get("version") === v && viral && !candidate.get("viral"))
  if (!change) return
  if (!candidate.exists) {
    const entry = {
      owner,
      post: pid,
      title: String(post.caption || "Video").slice(0, 100),
      version: v,
      type:
        String(post.mediaType).toLowerCase() === "reel" ||
        (Number(post.videoWidth) > 0 && Number(post.videoHeight) > Number(post.videoWidth))
          ? "reel"
          : "video",
      viral,
      qualified: count,
      date: day(now),
      status: "Pending",
      amount: 0,
      at: now,
    }
    tx.create(grant, entry)
    tx.create(creator.collection("grants").doc(grant.id), entry)
  } else {
    const patch = { viral: true, qualified: count, date: day(now), at: now }
    tx.update(grant, patch)
    tx.update(creator.collection("grants").doc(grant.id), patch)
  }
  notice(owner, "rewards", viral ? "Your video reached the viral threshold." : "Your video is trending.")
}

export async function adminNumbers(db: Firestore, now: number) {
  const r = rootOf(db),
    month = monthOf(now)
  const [b, verified, pending, approved, viral, contracts, trending] = await Promise.all([
    r.collection("budgets").doc(month).get(),
    r.collection("identities").where("status", "==", "Approved").count().get(),
    r.collection("grants").where("status", "in", ["Pending", "Under Review"]).count().get(),
    r.collection("grants").where("status", "==", "Approved").count().get(),
    r.collection("grants").where("viral", "==", true).count().get(),
    r.collection("contracts").where("expires", ">", now).count().get(),
    r.collection("grants").where("type", "==", "reel").count().get(),
  ])
  return {
    month,
    budget: { ...emptyBudget, ...b.data() },
    verified: verified.data().count,
    pendingGrants: pending.data().count,
    approvedGrants: approved.data().count,
    trendingReels: trending.data().count,
    viral: viral.data().count,
    subscriptions: contracts.data().count,
  }
}

function accessOK(r: Row | undefined, feature: string) {
  return r?.verified === true && r[feature] === true
}
export async function programChange(
  db: Firestore,
  tx: Transaction,
  uid: string,
  op: string,
  b: Row,
  now: number,
  receipt: DocumentReference,
  notice: Notice,
) {
  const root = rootOf(db),
    month = monthOf(now),
    col = (name: string) => root.collection(name)
  const budget = col("budgets").doc(month)
  const owner = op === "requestBlue" || op === "setPlan" ? uid : id(b.target)
  if (op === "setBudget") {
    requireThat(owner === month, "Refresh the current month", 409)
    const limit = integer(b.limit, 10000000000),
      trend = integer(b.trend, 10000000, 1),
      viral = integer(b.viral, 10000000, trend),
      shareBps = integer(b.shareBps, 10000)
    const used = (await tx.get(budget)).get("used") ?? 0
    requireThat(limit >= used, "Limit below already reserved rewards", 409)
    tx.set(budget, { limit, used, trend, viral, shareBps, at: now })
    return { month, limit, used, trend, viral, shareBps }
  }
  if (op === "judgeGrant") {
    const ref = col("grants").doc(owner),
      g = (await tx.get(ref)).data()
    requireThat(g && g.owner !== uid && ["Pending", "Under Review"].includes(g.status), "Review closed", 409)
    const status = choice(b.status, ["Under Review", "Approved", "Rejected"])
    const creator = col("creators").doc(g.owner),
      user = db.doc("users/" + id(g.owner))
    const [account, elig, post, cap, review] = await tx.getAll(
      user,
      creator,
      db.doc("posts/" + id(g.post)),
      budget,
      creator.collection("media").doc(g.post),
    )
    const amount = status === "Rejected" ? 0 : integer(b.amount, 100000000, status === "Approved" ? 1 : 0)
    const prior = g.amount ?? 0
    const info = { status, reason: line(b.reason, 180), amount, at: now, month }
    if (status === "Approved") {
      requireThat(
        publicProfile(account.data()) &&
          !account.get("hasPolicyViolation") &&
          elig.get("status") === "Approved" &&
          !elig.get("frozen") &&
          elig.get("policy") !== "Flagged",
        "Creator ineligible",
      )
      requireThat(
        post.exists &&
          visible(post.data()!) &&
          g.version === fingerprint(post.data()!) &&
          review.get("status") === "Approved" &&
          review.get("version") === g.version,
        "Current video review required",
      )
      requireThat((cap.get("used") ?? 0) + amount <= (cap.get("limit") ?? 0), "Monthly budget exhausted", 409)
      tx.update(budget, { used: inc(amount) })
      tx.create(col("ledger").doc(ref.id), {
        ...info,
        owner: g.owner,
        post: g.post,
        actor: uid,
        request: receipt.id,
      })
      tx.set(creator.collection("months").doc(month), { approved: inc(amount) }, { merge: true })
    }
    tx.set(
      creator,
      {
        pending: inc((status === "Under Review" ? amount : 0) - prior),
        approved: inc(status === "Approved" ? amount : 0),
        at: now,
      },
      { merge: true },
    )
    tx.update(ref, info)
    tx.update(creator.collection("grants").doc(ref.id), info)
    notice(g.owner, "rewards", "Video reward · " + status)
    return info
  }
  if (op === "takeDown" || op === "removePrivate") {
    const ref = col("vault").doc(owner),
      item = await tx.get(ref)
    requireThat(item.exists && (op === "takeDown" || item.get("owner") === uid))
    tx.update(ref, { removed: true, status: "Removed", at: now })
    tx.update(col("creators").doc(item.get("owner")).collection("library").doc(owner), { removed: true })
    return { removed: true }
  }
  const badge = col("identities").doc(owner),
    access = col("access").doc(owner),
    user = db.doc("users/" + owner)
  const [identity, flags, profile] = await tx.getAll(badge, access, user)
  requireThat(profile.exists)
  if (op === "requestBlue") {
    requireThat(
      !["Pending", "Approved"].includes(identity.get("status")) && !profile.get("isVerified"),
      "Already verified or under review",
      409,
    )
    tx.set(badge, { owner, title: String(profile.get("username") || owner), status: "Pending", at: now })
    notice(owner, "verification", "Verification application received")
    return {}
  }
  if (op === "blueDecision") {
    const status = choice(b.status, ["Approved", "Rejected", "Revoked"])
    requireThat(
      owner !== uid && identity.get("status") === (status === "Revoked" ? "Approved" : "Pending"),
      "Invalid decision",
      409,
    )
    const yes = status === "Approved",
      reason = line(b.reason, 180)
    if (yes) {
      const proof = await tx.get(col("identityProofs").doc(owner))
      requireThat(
        active(profile.data()) &&
          !profile.get("isVerified") &&
          proof.get("verified") === true &&
          Number.isSafeInteger(proof.get("expires")) &&
          Number.isSafeInteger(proof.get("checkedAt")) &&
          proof.get("expires") > now &&
          proof.get("checkedAt") >= identity.get("at") &&
          proof.get("checkedAt") <= now &&
          proof.get("owner") === owner &&
          !!proof.get("providerRef"),
        "Current provider verification required",
      )
    }
    tx.update(badge, { status, reason, at: now })
    if (status !== "Rejected") {
      if (!yes)
        requireThat(profile.get("verificationBadgeUrl") === "socialindia://badge/blue", "Badge changed", 409)
      tx.update(user, {
        studioBadge: true,
        verificationSuspended: false,
        isVerified: yes,
        verified: yes,
        blueTick: yes,
        verificationBadgeUrl: yes ? "socialindia://badge/blue" : "",
        verificationStatus: yes ? "approved" : "REVOKED",
        verificationExpiryTimestamp: 0,
        verificationRequested: false,
      })
      tx.set(access, { owner, verified: yes, at: now, ...Object.fromEntries(features.map((k) => [k, yes])) })
    }
    notice(owner, "verification", "Verification · " + status)
    return { status, reason }
  }
  if (op === "switchFeature" || op === "freezeGrants") {
    requireThat(owner !== uid && typeof b.enabled === "boolean")
    const field = op === "freezeGrants" ? "frozen" : choice(b.feature, features)
    if (op === "switchFeature") requireThat(identity.get("status") === "Approved")
    tx.set(
      op === "freezeGrants" ? col("creators").doc(owner) : access,
      { [field]: b.enabled, at: now },
      { merge: true },
    )
    notice(owner, field === "frozen" ? "rewards" : "verification", "Creator permissions updated")
    return { field, enabled: b.enabled }
  }
  const plan = col("plans").doc(owner)
  if (op === "setPlan") {
    requireThat(accessOK(flags.data(), "subscription") && typeof b.enabled === "boolean")
    tx.set(plan, {
      owner,
      enabled: b.enabled,
      title: line(b.title, 70),
      benefit: line(b.benefit),
      days: integer(b.days, 365, 1),
      at: now,
    })
    return {}
  }
  const contract = col("contracts").doc(hash(owner, uid))
  const [current, tier] = await tx.getAll(contract, plan)
  requireThat(uid !== owner)
  if (op === "unsubscribe") {
    requireThat(current.get("expires") > now, "Subscription ended", 409)
    tx.update(contract, { expires: now, status: "Cancelled", at: now })
  } else {
    requireThat(op === "subscribe" && tier.get("enabled") && accessOK(flags.data(), "subscription"))
    requireThat(!(current.get("expires") > now), "Subscription still active", 409)
    tx.set(contract, {
      owner,
      member: uid,
      warned: false,
      status: "Active",
      at: now,
      expires: now + tier.get("days") * dayMs,
    })
    notice(owner, "exclusive", "You have a new subscriber")
  }
  return {}
}

export async function programReport(
  db: Firestore,
  uid: string,
  op: string,
  b: Row,
  now: number,
  storage: boolean,
) {
  const root = rootOf(db),
    me = root.collection("creators").doc(uid)
  if (op === "program") {
    const [summary, month, identity, flags, tier] = await db.getAll(
      me,
      me.collection("months").doc(monthOf(now)),
      root.collection("identities").doc(uid),
      root.collection("access").doc(uid),
      root.collection("plans").doc(uid),
    )
    return {
      month: monthOf(now),
      monthly: month.get("approved") ?? 0,
      pending: summary.get("pending") ?? 0,
      approved: summary.get("approved") ?? 0,
      paid: summary.get("paid") ?? 0,
      frozen: summary.get("frozen") === true,
      identity: identity.data() ?? {},
      features: flags.data() ?? {},
      plan: tier.data() ?? {},
      storage,
    }
  }
  if (op === "mySubscriptions") {
    let q = root
      .collection("contracts")
      .where("member", "==", uid)
      .orderBy("at", "desc")
      .orderBy(FieldPath.documentId(), "desc")
    if (b.cursor) q = q.startAfter(integer(b.after, Number.MAX_SAFE_INTEGER), id(b.cursor))
    const docs = (await q.limit(21).get()).docs
    return {
      rows: docs.slice(0, 20).map((d) => ({ ...d.data(), id: d.id, active: d.get("expires") > now })),
      more: docs.length > 20,
    }
  }
  if (op === "myGrants" || op === "myPayments") {
    let q = me
      .collection(op === "myGrants" ? "grants" : "payments")
      .orderBy("at", "desc")
      .orderBy(FieldPath.documentId(), "desc")
    if (b.cursor) q = q.startAfter(integer(b.after, Number.MAX_SAFE_INTEGER), id(b.cursor))
    const docs = (await q.limit(21).get()).docs
    return { rows: docs.slice(0, 20).map((d) => ({ ...d.data(), id: d.id })), more: docs.length > 20 }
  }
  const owner = id(b.owner)
  const ctx = await permissions(db, uid, owner, now)
  if (op === "benefits") {
    const n = await root
      .collection("contracts")
      .where("owner", "==", owner)
      .where("expires", ">", now)
      .count()
      .get()
    return {
      active: ctx.sub,
      subscribers: n.data().count,
      plan: ctx.plan ?? {},
      expires: ctx.expires,
      canJoin: ctx.enabled,
      subscriber: ctx.expires > now,
      storage,
    }
  }
  let q = root
    .collection("creators")
    .doc(owner)
    .collection("library")
    .orderBy("at", "desc")
    .orderBy(FieldPath.documentId(), "desc")
  if (b.cursor) q = q.startAfter(integer(b.after, Number.MAX_SAFE_INTEGER), id(b.cursor))
  const docs = (await q.limit(21).get()).docs
  const rows = docs.slice(0, 20).map((d) => {
    const p = d.data(),
      unavailable = p.removed || p.expires <= now
    const allowed = !unavailable && ctx.can(p)
    if (unavailable || (!allowed && p.audience !== "subscription"))
      return { id: d.id, at: p.at, hidden: true }
    return {
      id: d.id,
      at: p.at,
      kind: p.kind,
      hidden: false,
      locked: !allowed,
      title: allowed ? p.title : "Private content",
      audience: p.audience,
    }
  })
  return { rows, more: docs.length > 20 }
}

async function permissions(db: Firestore, uid: string, owner: string, now: number, tx?: Transaction) {
  const root = rootOf(db),
    a = db.doc("users/" + owner),
    b = db.doc("users/" + uid)
  const refs = [root, a, root.collection("access").doc(owner), root.collection("plans").doc(owner)]
  if (uid !== owner)
    refs.push(
      b,
      root.collection("contracts").doc(hash(owner, uid)),
      db.collection("follows").doc(uid + "_" + owner),
      a.collection("settings").doc("privacy"),
      ...["blockedUsers", "blocked_users"].flatMap((path) => [
        a.collection(path).doc(uid),
        b.collection(path).doc(owner),
      ]),
    )
  const [cfg, author, flags, tier, viewer, contract, follower, privacy, ...blocks] = await (tx
    ? tx.getAll(...refs)
    : db.getAll(...refs))
  requireThat(cfg.get("enabled") !== false && active(author.data()))
  const follows = follower?.get("followingId") === owner && follower.get("followerId") === uid
  if (uid !== owner) {
    requireThat(
      active(viewer.data()) &&
        !blocks.some((doc) => doc.exists) &&
        (follows || (publicProfile(author.data()) && !privacy.get("isPrivateAccount"))),
    )
    for (const k of ["blockedUsers", "blockedUserIds"])
      requireThat(!author.get(k)?.includes(uid) && !viewer.get(k)?.includes(owner))
  }
  const expires = contract?.get("expires") ?? 0
  const enabled =
    !author.get("verificationSuspended") &&
    !!tier.get("enabled") &&
    accessOK(flags.data(), "subscription") &&
    author.get("isVerified") === true
  const sub = enabled && expires > now
  function can(p: Row) {
    if (owner === uid) return true
    if (p.audience === "subscription") return sub && accessOK(flags.data(), String(p.kind))
    if (p.audience === "followers") return follows
    return (
      p.audience === "close" &&
      Array.isArray(author.get("closeFriends")) &&
      author.get("closeFriends").includes(uid)
    )
  }
  return { can, enabled, expires, sub, plan: tier.data(), features: flags.data() }
}

export type PrivateStore = {
  save: (key: string, data: Buffer, mime: string) => Promise<void>
  read: (key: string) => Promise<Buffer>
}
export const maxBytes = 32 * 1024 * 1024
export async function authorizeUpload(
  db: Firestore,
  uid: string,
  audience: string,
  kind: string,
  now: number,
  tx?: Transaction,
) {
  choice(audience, ["subscription", "close", "followers"])
  choice(kind, ["photo", "video", "reel", "story"])
  const ctx = await permissions(db, uid, uid, now, tx)
  if (audience === "subscription")
    requireThat(ctx.enabled && accessOK(ctx.features, kind), "Creator plan or feature disabled")
}
export async function putPrivate(
  db: Firestore,
  store: PrivateStore,
  uid: string,
  b: Row,
  data: Buffer,
  now: number,
) {
  const root = rootOf(db),
    audience = id(b.audience),
    kind = id(b.kind),
    request = id(b.request)
  const title = line(b.title, 240)
  const mime =
    data.subarray(0, 3).toString("hex") === "ffd8ff"
      ? "image/jpeg"
      : data.subarray(0, 8).toString("hex") === "89504e470d0a1a0a"
        ? "image/png"
        : data.subarray(4, 8).toString() === "ftyp"
          ? "video/mp4"
          : ""
  requireThat(
    data.length <= maxBytes && mime && (kind === "story" || (kind === "photo") === mime.startsWith("image")),
    "Choose a JPEG, PNG or MP4 up to 32 MB",
    400,
  )
  const content = hash(uid, request)
  const stamp = hash(title, audience, kind, createHash("sha256").update(data).digest("hex"))
  const ref = root.collection("vault").doc(content)
  await authorizeUpload(db, uid, audience, kind, now)
  const prior = await ref.get()
  if (prior.exists) {
    requireThat(prior.get("stamp") === stamp && !prior.get("removed"), "Request changed", 409)
    return { id: content }
  }
  const object = "studio_private/" + content + "/" + stamp
  await store.save(object, data, mime)
  await db.runTransaction(async (tx) => {
    await authorizeUpload(db, uid, audience, kind, now, tx)
    const old = await tx.get(ref)
    if (old.exists) {
      requireThat(old.get("stamp") === stamp && !old.get("removed"), "Request changed", 409)
      return
    }
    const item = {
      owner: uid,
      kind,
      title,
      audience,
      at: now,
      expires: kind === "story" ? now + dayMs : Number.MAX_SAFE_INTEGER,
    }
    tx.create(ref, { ...item, object, mime, stamp })
    tx.create(root.collection("creators").doc(uid).collection("library").doc(content), item)
    if (audience === "subscription")
      tx.create(root.collection("outbox").doc(content), { owner: uid, at: now })
  })
  return { id: content }
}
export async function getPrivate(
  db: Firestore,
  store: PrivateStore,
  uid: string,
  content: string,
  now: number,
) {
  const ref = rootOf(db).collection("vault").doc(id(content))
  const p = await db.runTransaction(async (tx) => {
    const item = (await tx.get(ref)).data()
    requireThat(item && !item.removed && item.expires > now, "Unavailable", 403)
    const ctx = await permissions(db, uid, id(item.owner), now, tx)
    requireThat(ctx.can(item), "Access required")
    return item
  })
  return { mime: String(p.mime), bytes: await store.read(p.object) }
}

// Bounded, resumable batches. Deterministic delivery markers prevent repeat notifications.
export async function notifySubscribers(db: Firestore, now = Date.now()) {
  const root = rootOf(db)
  async function deliver(member: string, key: string, message: string) {
    const sent = root.collection("deliveries").doc(key)
    await db.runTransaction(async (tx) => {
      if ((await tx.get(sent)).exists) return
      tx.create(sent, { at: now })
      sendNotice(db, tx, member, key, "exclusive", message, now)
    })
  }
  const work = await root.collection("outbox").orderBy("at").limit(3).get()
  for (const job of work.docs) {
    const owner = id(job.get("owner")),
      item = (await root.collection("vault").doc(job.id).get()).data()
    if (!item || item.removed || item.expires <= now) {
      await job.ref.delete()
      continue
    }
    let q = root.collection("contracts").where("owner", "==", owner).orderBy(FieldPath.documentId())
    if (job.get("cursor")) q = q.startAfter(job.get("cursor"))
    const docs = (await q.limit(25).get()).docs
    for (const subscription of docs) {
      if (subscription.get("expires") <= now || subscription.get("at") > item.at) continue
      const member = id(subscription.get("member"))
      try {
        const access = await permissions(db, member, owner, now)
        if (access.can(item))
          await deliver(member, hash(job.id, member), "New exclusive content from a subscription")
      } catch (err) {
        if (!(err instanceof Failure && err.status === 403)) throw err
      }
    }
    if (docs.length < 25) await job.ref.delete()
    else await job.ref.update({ cursor: docs.at(-1)!.id })
  }
  const expiring = await root
    .collection("contracts")
    .where("expires", ">", now)
    .where("expires", "<=", now + dayMs)
    .where("warned", "==", false)
    .orderBy("expires")
    .limit(25)
    .get()
  for (const doc of expiring.docs) {
    await db.runTransaction(async (tx) => {
      const current = await tx.get(doc.ref)
      if (current.get("expires") !== doc.get("expires") || current.get("warned") !== false) return
      tx.update(doc.ref, { warned: true })
      sendNotice(
        db,
        tx,
        id(doc.get("member")),
        hash(doc.id, String(doc.get("expires"))),
        "exclusive",
        "A free creator subscription expires within 24 hours",
        now,
      )
    })
  }
}
