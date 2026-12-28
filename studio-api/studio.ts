import {
  controls,
  changes,
  reports,
  reviewQueues,
  recordInterval,
  adminNumbers,
  programReport,
  programChange,
  fingerprint as version,
  isVideo,
} from "./program.ts"
import {
  AggregateField,
  FieldPath,
  FieldValue,
  Timestamp,
  type Firestore,
  type DocumentReference,
  type Query,
  type Transaction,
} from "firebase-admin/firestore"
import { createHash } from "node:crypto"
import {
  active,
  choice,
  dateRange,
  day,
  defaults,
  eligible,
  Failure,
  id,
  integer,
  line,
  requireThat,
  settings,
  state,
  transition,
  visible,
  type Actor,
  type Row,
} from "./policy.ts"

const inc = FieldValue.increment
const key = (...parts: string[]) => createHash("sha256").update(JSON.stringify(parts)).digest("hex")
const expires = (now: number) => Timestamp.fromMillis(now + 86400000)
const adminOps = [...controls, "configure", "decide", "campaign", "resolve", "admin"]
const reads = [
  ...reports,
  "engagement",
  "summary",
  "history",
  "content",
  "community",
  "highlights",
  "campaigns",
  "admin",
]
const actions = [
  ...adminOps,
  ...reads,
  "apply",
  ...changes,
  "review",
  "thanks",
  "join",
  "leave",
  "publish",
  "remove",
  "propose",
  "start",
  "tick",
  "preferences",
  "hide",
]
const PAGE = 20
async function page(q: Query, b: Row, order = "at") {
  q = q.orderBy(order, "desc").orderBy(FieldPath.documentId(), "desc")
  if (b.after) q = q.startAfter(integer(b.after, Number.MAX_SAFE_INTEGER), id(b.cursor))
  const docs = (await q.limit(PAGE + 1).get()).docs
  return { rows: docs.slice(0, PAGE).map((d) => ({ ...d.data(), id: d.id })), more: docs.length > PAGE }
}
export async function studio(
  db: Firestore,
  actor: Actor,
  b: Row,
  now = Date.now(),
  storage = false,
): Promise<Row> {
  const uid = id(actor.uid),
    op = choice(b.op, actions),
    isAdmin = adminOps.includes(op)
  if (isAdmin) requireThat(actor.admin, "Studio administrator and recent MFA required")
  const root = db.doc("creatorStudio/v1"),
    col = (name: string) => root.collection(name)
  const user = (u: string) => db.collection("users").doc(u)
  const creator = (u: string) => col("creators").doc(u)
  const post = (p: string) => db.collection("posts").doc(p)
  const me = creator(uid),
    today = day(now)
  // Inbound profile follower rows can also be written by the profile owner.
  // For qualification count only canonical follow actions signed by the follower.
  async function followers(u: string, minimum: number, cache = false) {
    const cacheRef = col("studioFollowerCache").doc(u)
    if (cache) {
      const prior = (await cacheRef.get()).data()
      if (prior && prior.minimum === minimum && now - prior.at < 300000)
        return { reported: Number(prior.reported), qualified: Number(prior.qualified) }
    }
    const query = db.collection("follows").where("followingId", "==", u)
    const reported = (await query.count().get()).data().count
    if (reported < minimum || !minimum) return { reported, qualified: reported }
    let qualified = 0
    const ordered = query.select("followerId").orderBy(FieldPath.documentId())
    let cursor = ""
    while (qualified < minimum) {
      const docs = (await (cursor ? ordered.startAfter(cursor) : ordered).limit(200).get()).docs
      for (const doc of docs) {
        const f = doc.get("followerId")
        if (typeof f === "string" && f && f !== u && doc.id === f + "_" + u) qualified++
      }
      if (docs.length < 200) break
      cursor = docs[docs.length - 1].id
    }
    if (cache) await cacheRef.set({ reported, qualified, minimum, at: now })
    return { reported, qualified }
  }
  const minute = Math.floor(now / 60000)
  const bucket = col("studioLimits").doc(key(uid, String(minute)))
  await db.runTransaction(async (tx) => {
    const count = (await tx.get(bucket)).get("count") ?? 0
    requireThat(count < 60, "Try again in a minute", 429)
    tx.set(bucket, { count: count + 1, expires: expires(now) })
  })
  async function pair(other: string, tx?: Transaction) {
    requireThat(other !== uid)
    const refs = [user(uid), user(other)]
    for (const path of ["blockedUsers", "blocked_users"]) {
      refs.push(user(uid).collection(path).doc(other), user(other).collection(path).doc(uid))
    }
    refs.push(
      user(uid).collection("settings").doc("privacy"),
      user(other).collection("settings").doc("privacy"),
    )
    const docs = await (tx ? tx.getAll(...refs) : db.getAll(...refs))
    const a = docs[0].data(),
      c = docs[1].data()
    requireThat(
      active(a) &&
        active(c) &&
        !c?.isPrivate &&
        !c?.isPrivateAccount &&
        !docs[7].get("isPrivateAccount") &&
        !docs.slice(2, 6).some((d) => d.exists),
      "This profile is unavailable",
    )
    for (const field of ["blockedUsers", "blockedUserIds"]) {
      requireThat(!a?.[field]?.includes?.(other) && !c?.[field]?.includes?.(uid))
    }
    return {
      ...a,
      privateSender: a?.isPrivate || a?.isPrivateAccount || docs[6].get("isPrivateAccount"),
      blockedWords: docs[7].get("customBlockedWords"),
    } as Record<string, unknown>
  }
  if (reads.includes(op)) {
    const [cfg, profile, stats] = await db.getAll(root, user(uid), me)
    const config = settings({ ...defaults, ...cfg.data() })
    const metrics = stats.data() ?? {},
      account = profile.data()
    requireThat(active(account))
    if (op === "admin") {
      const name = choice(b.queue ?? "applications", [
        ...reviewQueues,
        "applications",
        "reviews",
        "proposals",
        "flags",
        "audit",
        "creators",
        "campaigns",
      ])
      // Shards created by playback and by Thanks can have disjoint fields.
      // A single composite sum excludes shards that lack either field.
      const [result, all, approved, pending, suspended, qualified, views, thanks] = await Promise.all([
        page(col(name), b),
        col("creators").count().get(),
        col("applications").where("status", "==", "Approved").count().get(),
        col("applications").where("status", "==", "Pending").count().get(),
        col("applications").where("status", "==", "Suspended").count().get(),
        col("creators").where("eligible", "==", true).count().get(),
        col("reports")
          .aggregate({ sum: AggregateField.sum("views") })
          .get(),
        col("reports")
          .aggregate({ sum: AggregateField.sum("thanks") })
          .get(),
      ])
      return {
        ...result,
        ...(reviewQueues.includes(name) ? await adminNumbers(db, now) : {}),
        config,
        total: all.data().count,
        approved: approved.data().count,
        pending: pending.data().count,
        suspended: suspended.data().count,
        eligible: qualified.data().count,
        totals: { views: views.data().sum ?? 0, thanks: thanks.data().sum ?? 0 },
      }
    }
    requireThat(config.enabled, "Creator Studio is paused", 503)
    if (reports.includes(op)) return programReport(db, uid, op, b, now, storage)
    if (op === "summary") {
      const { start, end } = dateRange(b, now)
      const [count, timeline, reported, grants] = await Promise.all([
        followers(uid, config.followers, true),
        me
          .collection("days")
          .where(FieldPath.documentId(), ">=", start)
          .where(FieldPath.documentId(), "<=", end)
          .orderBy(FieldPath.documentId())
          .limit(90)
          .get(),
        // Existing client-visible counters are informational only.
        db
          .collection("posts")
          .where("userId", "==", uid)
          .aggregate({ total: AggregateField.sum("viewsCount") })
          .get()
          .then((result) => result.data().total)
          .catch(() => null),
        me.collection("months").doc(today.slice(0, 7)).get(),
      ])
      const ok = eligible(config, account!, metrics, count.qualified)
      if (metrics.eligible !== ok)
        await db.runTransaction(async (tx) => {
          const fresh = await tx.get(me)
          if (fresh.get("eligible") === ok || fresh.updateTime?.toMillis() !== stats.updateTime?.toMillis())
            return
          tx.set(me, { eligible: ok, at: now }, { merge: true })
          if (ok && !metrics.status)
            tx.set(user(uid).collection("notifications").doc("studio_eligible"), {
              recipientUid: uid,
              type: "creator_studio",
              studioAt: now,
              message: "Creator requirements met. You can apply for a review.",
              targetId: "monetization",
              deepLink: "creator_studio/monetization",
              createdAt: FieldValue.serverTimestamp(),
              actorUsername: "Creator Studio",
              senderName: "Creator Studio",
              isRead: false,
            })
        })
      return {
        config,
        reportedViews: reported,
        followers: count.reported,
        qualifiedFollowers: count.qualified,
        monthly: grants.get("approved") ?? 0,
        month: today.slice(0, 7),
        ...metrics,
        eligible: ok,
        status: state(metrics.status, ok),
        start,
        end,
        account: "Active",
        policy: metrics.policy ?? (account?.hasPolicyViolation ? "Flagged" : "Awaiting review"),
        timeline: timeline.docs.map((d) => ({ date: d.id, ...d.data() })),
      }
    }
    if (op === "history") return page(me.collection(b.sent === true ? "sent" : "received"), b)
    if (op === "engagement") {
      const pid = id(b.post),
        ref = post(pid)
      const [doc, flags] = await db.getAll(ref, col("access").doc(uid))
      requireThat(doc.get("userId") === uid && flags.get("verified") && flags.get("insights"))
      const [likes, comments, shares] = await Promise.all(
        ["likes", "comments", "shares"].map(
          async (field) => (await ref.collection(field).count().get()).data().count,
        ),
      )
      const reported = Number(doc.get("viewsCount"))
      return {
        likes,
        comments,
        shares,
        rate:
          Number.isSafeInteger(reported) && reported > 0
            ? (((likes + comments + shares) * 100) / reported).toFixed(2) + "%"
            : null,
      }
    }
    if (op === "content") {
      let q = db.collection("posts").where("userId", "==", uid).orderBy(FieldPath.documentId())
      if (b.cursor) q = q.startAfter(id(b.cursor))
      const docs = b.post ? [await post(id(b.post)).get()] : (await q.limit(PAGE + 1).get()).docs
      requireThat(docs.every((d) => d.get("userId") === uid))
      const posts = docs.slice(0, PAGE)
      const media = posts.length ? await db.getAll(...posts.map((d) => me.collection("media").doc(d.id))) : []
      const feature = (await col("access").doc(uid).get()).data()
      const rows = posts.map((d, index) => {
        const p = d.data()!,
          r = media[index].data()
        return {
          id: d.id,
          title: String(p.caption || p.mediaType || "Post").slice(0, 100),
          type: p.mediaType,
          reported: p.viewsCount,
          insights: feature?.verified === true && feature?.insights === true,
          public: visible(p),
          approvedCreator: metrics.status === "Approved",
          ...r,
          ...(r?.version && r.version !== version(p)
            ? { status: "Changed", copyright: "New review required", preview: false, reason: "" }
            : {}),
        }
      })
      return { rows, more: docs.length > PAGE }
    }
    if (op === "highlights") {
      requireThat(config.support)
      const pid = id(b.post),
        p = (await post(pid).get()).data()
      requireThat(p && visible(p) && p.allowComments !== false)
      const owner = id(p.userId)
      if (owner !== uid) await pair(owner)
      const c = await creator(owner).get()
      requireThat(c.get("status") === "Approved" && c.get("allowThanks") !== false)
      const list = creator(owner).collection("media").doc(pid).collection("highlights")
      const docs = (await list.orderBy("at", "desc").limit(5).get()).docs
      const rows = await Promise.all(
        docs.map(async (d) => {
          if (d.get("hidden")) return null
          if (d.id !== uid) {
            try {
              await pair(d.id)
            } catch (e) {
              if (e instanceof Failure) return null
              throw e
            }
          }
          return { ...d.data(), sender: d.id }
        }),
      )
      return { rows: rows.filter(Boolean), owner, sent: (await list.doc(uid).get()).exists }
    }
    if (op === "community") {
      const owner = id(b.owner),
        ref = creator(owner)
      if (owner !== uid) await pair(owner)
      const [c, m] = await db.getAll(ref, ref.collection("members").doc(uid))
      requireThat(c.get("status") === "Approved" && c.get("open") !== false, "Community unavailable")
      const member = m.exists || owner === uid
      return {
        member,
        members: c.get("members") ?? 0,
        ...(member && b.check !== true ? await page(ref.collection("posts"), b) : { rows: [] }),
      }
    }
    return b.mine === true ? page(me.collection("proposals"), b) : page(col("campaigns"), b)
  }
  const request = id(b.request)
  const receipt = col("studioRequests").doc(key(uid, request))
  const fingerprint = key(JSON.stringify(Object.entries(b).sort(([a], [z]) => a.localeCompare(z))))
  const needsCount = op === "apply" || (op === "decide" && b.queue === "applications")
  const countConfig = needsCount ? settings({ ...defaults, ...(await root.get()).data() }) : defaults
  const countFor = needsCount
    ? await followers(op === "apply" ? uid : id(b.target), countConfig.followers)
    : { reported: 0, qualified: 0 }
  return db.runTransaction(async (tx) => {
    const [old, cfg, profile, stats] = await tx.getAll(receipt, root, user(uid), me)
    requireThat(active(profile.data()))
    if (old.exists) {
      requireThat(old.get("fingerprint") === fingerprint, "Request changed", 409)
      return old.get("result") as Row
    }
    const config = settings({ ...defaults, ...cfg.data() })
    if (needsCount)
      requireThat(countConfig.followers === config.followers, "Requirements changed. Retry.", 409)
    requireThat(config.enabled || isAdmin, "Creator Studio is paused", 503)
    const self = stats.data() ?? {}
    const merge = (ref: DocumentReference, data: Row) => tx.set(ref, data, { merge: true })
    function notice(owner: string, tab: string, message: string) {
      tx.create(
        user(owner)
          .collection("notifications")
          .doc("studio_" + receipt.id),
        {
          recipientUid: owner,
          actorUid: uid,
          senderId: uid,
          actorUsername: "Creator Studio",
          senderName: "Creator Studio",
          type: "creator_studio",
          studioAt: now,
          message,
          content: message,
          targetId: tab,
          deepLink: "creator_studio/" + tab,
          createdAt: FieldValue.serverTimestamp(),
          timestamp: FieldValue.serverTimestamp(),
          isRead: false,
        },
      )
    }
    const totals = col("reports").doc(receipt.id.slice(0, 2))
    const result: Row = { ok: true }
    if (controls.includes(op) || changes.includes(op)) {
      if (op === "subscribe") await pair(id(b.target), tx)
      result.details = await programChange(db, tx, uid, op, b, now, receipt, notice)
    } else if (op === "configure") tx.set(root, settings(b), { merge: true })
    else if (op === "preferences") {
      requireThat(
        typeof b.open === "boolean" && typeof b.allowThanks === "boolean",
        "Invalid preferences",
        400,
      )
      merge(me, { open: b.open, allowThanks: b.allowThanks, at: now })
    } else if (op === "apply") {
      requireThat(!self.status || self.status === "Rejected", "Check your current application", 409)
      requireThat(eligible(config, profile.data()!, self, countFor.qualified), "Requirements not met")
      tx.set(col("applications").doc(uid), {
        owner: uid,
        status: "Pending",
        followers: countFor.reported,
        views: self.views ?? 0,
        seconds: self.seconds ?? 0,
        at: now,
      })
      merge(me, { at: now, status: "Pending", eligible: true, reason: "" })
      notice(uid, "monetization", "Your Studio application was submitted")
    } else if (op === "campaign") {
      tx.create(col("campaigns").doc(receipt.id), {
        at: now,
        title: line(b.title, 80),
        requirements: line(b.requirements),
        budget: integer(b.budget),
      })
    } else if (op === "propose") {
      const campaign = id(b.campaign),
        item = (await tx.get(col("campaigns").doc(campaign))).data()
      requireThat(item && self.status === "Approved")
      const k = key(uid, campaign)
      const proposal = {
        campaign,
        owner: uid,
        title: item.title,
        message: line(b.message),
        budget: integer(b.budget),
        status: "Pending",
        at: now,
      }
      requireThat(!(await tx.get(col("proposals").doc(k))).exists, "Proposal already submitted", 409)
      merge(col("campaigns").doc(campaign), { proposals: inc(1) })
      tx.create(col("proposals").doc(k), proposal)
      tx.create(me.collection("proposals").doc(k), proposal)
      notice(uid, "monetization", "Sponsorship proposal received")
    } else if (op === "decide") {
      const queue = choice(b.queue, ["applications", "reviews", "proposals"])
      const target = id(b.target),
        ref = col(queue).doc(target),
        item = (await tx.get(ref)).data()
      requireThat(item, "Item unavailable", 404)
      const owner = id(item.owner),
        next = choice(b.status, ["Approved", "Rejected", "Suspended"])
      requireThat(owner !== uid, "You cannot review your own application")
      transition(item.status, next)
      requireThat(queue === "applications" || item.status === "Pending")
      const patch = { status: next, at: now, reason: line(b.reason, 140) }
      if (queue === "applications") {
        const [person, record] = await tx.getAll(user(owner), creator(owner))
        const ok = eligible(config, person.data() ?? {}, record.data() ?? {}, countFor.qualified)
        if (next === "Approved") requireThat(person.exists && ok, "Requirements no longer met")
        merge(creator(owner), {
          ...patch,
          eligible: ok,
          policy: next === "Approved" ? "Reviewed" : (record.get("policy") ?? "Awaiting review"),
        })
      } else if (queue === "reviews") {
        const p = (await tx.get(post(id(item.post)))).data()
        requireThat(p && p.userId === owner && visible(p))
        requireThat(item.version === version(p), "Content changed. Request review again.", 409)
        merge(creator(owner).collection("media").doc(item.post), {
          ...patch,
          copyright: next,
          preview: false,
        })
      } else {
        merge(creator(owner).collection("proposals").doc(target), patch)
        merge(col("campaigns").doc(item.campaign), {
          [next === "Approved" ? "accepted" : "rejected"]: inc(1),
        })
      }
      merge(ref, patch)
      notice(owner, queue === "reviews" ? "content" : "monetization", queue + " · " + next)
    } else if (op === "resolve") {
      const ref = col("flags").doc(id(b.target))
      requireThat((await tx.get(ref)).get("status") === "Open", "Already handled", 409)
      tx.update(ref, { status: "Reviewed", at: now })
    } else if (op === "join" || op === "leave") {
      const owner = id(b.owner),
        ref = creator(owner),
        member = ref.collection("members").doc(uid)
      const [c, m] = await tx.getAll(ref, member)
      if (op === "join") {
        await pair(owner, tx)
        requireThat(c.get("status") === "Approved" && c.get("open") !== false && !m.exists)
        tx.create(member, { at: now })
      } else {
        requireThat(m.exists)
        tx.delete(member)
      }
      merge(ref, { members: inc(op === "join" ? 1 : -1), at: now })
    } else if (op === "publish" || op === "remove") {
      requireThat(self.status === "Approved")
      const posts = me.collection("posts")
      if (op === "remove") tx.delete(posts.doc(id(b.target)))
      else {
        requireThat(self.open !== false)
        tx.create(posts.doc(receipt.id), {
          at: now,
          message: line(b.message, 600),
          title: choice(b.title, ["Announcement", "Community post"]),
        })
      }
    } else {
      const pid = id(b.post),
        p = (await tx.get(post(pid))).data()
      requireThat(p && visible(p), "Content unavailable")
      const owner = id(p.userId),
        ref = creator(owner),
        media = ref.collection("media").doc(pid)
      const [c, m] = await tx.getAll(ref, media)
      const daily = ref.collection("days").doc(today)
      if (op === "review") {
        requireThat(owner === uid && self.status === "Approved" && isVideo(p))
        const v = version(p)

        requireThat(
          m.get("version") !== v || !["Pending", "Approved"].includes(m.get("status")),
          "Already submitted",
          409,
        )
        tx.set(col("reviews").doc(key(uid, pid)), {
          owner,
          post: pid,
          status: "Pending",
          at: now,
          version: v,
          title: String(p.caption || "Video").slice(0, 100),
        })
        merge(media, { version: v, status: "Pending", copyright: "Pending", preview: false, reason: "" })
      } else if (op === "hide") {
        requireThat(uid === owner || uid === b.sender)
        const highlight = media.collection("highlights").doc(id(b.sender))
        requireThat((await tx.get(highlight)).exists)
        tx.update(highlight, { hidden: true, message: "" })
      } else {
        const sender = await pair(owner, tx)
        if (op === "thanks") {
          requireThat(
            config.support &&
              c.get("status") === "Approved" &&
              c.get("allowThanks") !== false &&
              p.allowComments !== false &&
              !sender.privateSender,
          )
          const points = choice(b.points, [1, 3, 5]),
            message = line(b.message, 140)
          requireThat(!/https?:|www\.|(.)\1{11}/iu.test(message), "Please revise the message", 400)
          if (Array.isArray(sender.blockedWords))
            requireThat(
              !sender.blockedWords.some(
                (w) =>
                  typeof w === "string" &&
                  w.trim() &&
                  message.normalize("NFKC").toLowerCase().includes(w.normalize("NFKC").toLowerCase()),
              ),
              "Choose a different message",
              400,
            )
          const supporter = ref.collection("supporters").doc(uid),
            highlight = media.collection("highlights").doc(uid)
          const quota = col("studioDaily").doc(key(uid, today))
          const [who, existing, q, membership] = await tx.getAll(
            supporter,
            highlight,
            quota,
            ref.collection("members").doc(uid),
          )
          requireThat(!existing.exists, "Already thanked this post", 409)
          requireThat(
            (q.get("count") ?? 0) < config.limit && now - (q.get("last") ?? 0) >= 30000,
            "Thanks limit reached. Try later.",
            429,
          )
          const entry = {
            owner,
            post: pid,
            points,
            message,
            at: now,
            sender: uid,
            member: membership.exists,
            username: String(sender.username ?? "").slice(0, 50),
          }
          tx.create(highlight, entry)
          tx.create(ref.collection("received").doc(receipt.id), entry)
          tx.create(me.collection("sent").doc(receipt.id), entry)
          merge(quota, { count: inc(1), last: now, expires: expires(now) })
          merge(supporter, { count: inc(1), at: now })
          merge(ref, { supporters: inc(who.exists ? 0 : 1), thanks: inc(1), at: now })
          merge(daily, { thanks: inc(1) })
          merge(totals, { thanks: inc(1) })
          notice(owner, "support", "New Thanks from @" + entry.username)
        } else {
          requireThat(isVideo(p))
          const session = col("studioSessions").doc(uid),
            unique = col("studioDailyViews").doc(key(uid, pid, today))
          const [s, u] = await tx.getAll(session, unique)
          if (op === "start") {
            tx.set(session, {
              pid,
              owner,
              version: version(p),
              at: now,
              token: request,
              expires: expires(now),
            })
          } else {
            requireThat(
              op === "tick" &&
                s.get("pid") === pid &&
                s.get("token") === id(b.session) &&
                s.get("owner") === owner &&
                s.get("version") === version(p),
              "Playback changed",
              409,
            )
            const elapsed = now - s.get("at")
            if (elapsed < 9500 || elapsed > 35000 || (u.get("seconds") ?? 0) >= 1800) {
              if (elapsed <= 35000) {
                merge(col("flags").doc(key(uid, today)), {
                  owner: uid,
                  post: pid,
                  at: now,
                  status: "Open",
                  title: "Playback timing or daily cap",
                  count: inc(1),
                })
              }
              tx.delete(session)
              result.stop = true
            } else {
              await recordInterval(db, tx, owner, uid, pid, p, !u.exists, now, notice)
              const delta = { views: inc(u.exists ? 0 : 1), seconds: inc(10) }
              merge(unique, { seconds: inc(10), expires: expires(now) })
              tx.update(session, { at: now })
              merge(media, delta)
              merge(ref, { ...delta, at: now })
              merge(daily, delta)
              merge(totals, delta)
            }
          }
        }
      }
    }
    if (isAdmin)
      tx.create(col("audit").doc(receipt.id), {
        details: result.details ?? {},
        actor: uid,
        at: now,
        title: op,
        queue: b.queue ?? "",
        target: b.target ?? "",
        status: b.status ?? "",
        reason: b.reason ?? "",
        ...(op === "configure" ? { config: settings(b) } : {}),
      })
    tx.create(receipt, { fingerprint, result, expires: expires(now) })
    return result
  })
}
