import { type Firestore } from "firebase-admin/firestore"
import { active, choice, id, integer, requireThat, type Row } from "./policy.ts"

// One coarse pin per account. Eligibility grants are authored only by the trusted
// safety service. Unknown age, supervision state or audience always fails closed.
function approved(g: Row | undefined, now: number) {
  return !!g && g.ageEligible === true && g.supervisionCleared === true &&
    typeof g.until === "number" && g.until > now && Array.isArray(g.peers)
}

export async function friendMap(db: Firestore, uid: string, body: Row, now: number) {
  const op = choice(body.op, ["mapRead", "mapShare", "mapStop"] as const)
  const root = db.doc("creatorStudio/v1")
  const pin = (key: string) => root.collection("mapPins").doc(key)
  const grant = (key: string) => root.collection("mapApprovals").doc(key)
  const user = (key: string) => db.collection("users").doc(key)
  const follow = (a: string, b: string) => db.collection("follows").doc(a + "_" + b)
  const epoch = root.collection("mapRevisions").doc(uid)
  const quota = root.collection("mapLimits").doc(uid)
  return db.runTransaction(async tx => {
    const [own, version] = await tx.getAll(pin(uid),epoch)
    const rev = version.get("revision") || 0
    const off = { revision: rev + 1, until: 0 }
    if (op === "mapStop") {
      // Preserve the revision across revocation so delayed shares cannot restore a pin.
      const exists = (await tx.get(user(uid))).exists
      tx.set(epoch,{revision:off.revision})
      tx.delete(pin(uid))
      if (exists) tx.update(user(uid),{shareLocationOnMap:false, locationVisibility:"no_one", locationExpiresAt:0})
      return {rows: [], ...off, now}
    }
    const [me, consent, usage] = await tx.getAll(user(uid), grant(uid), quota)
    const window = Math.floor(now / 60000)
    const count = usage.get("window") === window ? usage.get("count") : 0
    requireThat(count < 10, "Wait before trying again", 429)
    const allowed = active(me.data()) && approved(consent.data(), now)
    const rows: Row[] = []
    const peers = allowed ? [...new Set<string>(consent.get("peers"))].filter(p => p !== uid).slice(0,10) : []
    const snapshots = peers.length ? await tx.getAll(...peers.map(p => pin(id(p)))) : []
    for (const [i,peer] of peers.entries()) {
      const marker = snapshots[i]
      if (op === "mapRead" && body.pinsOnly === true &&
         (!(marker.get("until") > now) || !marker.get("to")?.includes(uid))) continue
      id(peer)
      const [p, grantB, out, back, ...blocks] = await tx.getAll(
        user(peer), grant(peer), follow(uid,peer), follow(peer,uid),
        ...["blockedUsers","blocked_users"].flatMap(k => [user(uid).collection(k).doc(peer), user(peer).collection(k).doc(uid)])
      )
      if (!active(p.data()) || !approved(grantB.data(), now) || !grantB.get("peers").includes(uid) ||
          out.get("followerId") !== uid || out.get("followingId") !== peer ||
          back.get("followerId") !== peer || back.get("followingId") !== uid ||
          blocks.some(b => b.exists) || ["blockedUsers","blockedUserIds"].some(k =>
            me.get(k)?.includes(peer) || p.get(k)?.includes(uid))) continue
      const row: Row = {uid: peer, name: p.get("username") || peer, close: me.get("closeFriends")?.includes(peer) === true}
      if (op === "mapRead" && marker.get("until") > now && marker.get("to")?.includes(uid) &&
          (marker.get("audience") !== "close_friends" || p.get("closeFriends")?.includes(uid) === true)) {
        Object.assign(row,{x:marker.get("x"),y:marker.get("y"),
          until: Math.min(marker.get("until"),consent.get("until"),grantB.get("until"))})
      }
      rows.push(row)
    }
    tx.set(quota,{window,count:count+1})
    if (op === "mapRead") {
      if (own.get("until") && (!allowed || own.get("until") <= now)) {
        tx.set(epoch,{revision:off.revision})
        tx.delete(pin(uid))
        return {rows, allowed, now, ...off}
      }
      return {rows, allowed, now, revision: rev, until: allowed ? own.get("until") || 0 : 0}
    }
    requireThat(allowed && rev === body.revision, "Check permissions and reopen map settings", 409)
    const audience = choice(body.audience,["friends","close_friends","custom"])
    const to = [...new Set(String(body.to ?? "").split(",").map(id))]
    requireThat(to.length > 0 && to.every(k => rows.some(r => r.uid === k && (audience !== "close_friends" || r.close))))
    const until = Math.min(now + 60000,consent.get("until"))
    // Integer grid, fifty cells per degree. Never accept a raw GPS fix.
    const data = {revision:rev+1, until, audience, to, x:integer(body.x,4250,-4250), y:integer(body.y,9000,-9000)}
    tx.set(epoch,{revision:data.revision})
    tx.set(pin(uid), {...data, expires:new Date(until)})
    tx.set(user(uid),{shareLocationOnMap:false,locationVisibility:"no_one",locationExpiresAt:0},{merge:true})
    return {rows, now, revision: data.revision, until}
  })
}
