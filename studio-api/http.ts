import { friendMap } from "./friendMap.ts"
import { createServer, type IncomingMessage } from "node:http"
import type { Firestore } from "firebase-admin/firestore"
import { id, adminClaims, Failure, requireThat, type Row } from "./policy.ts"
import { authorizeUpload, getPrivate, maxBytes, putPrivate, type PrivateStore } from "./program.ts"
import { studio } from "./studio.ts"

type Identity = { verifyIdToken: (token: string, checkRevoked: true) => Promise<{ uid: string } & Row> }
type Attestation = {
  verifyToken: (
    token: string,
    options: { consume: true },
  ) => Promise<{ appId: string; alreadyConsumed?: boolean }>
}

export function studioServer(
  db: Firestore,
  appId: string,
  auth: Identity,
  appCheck: Attestation,
  store?: PrivateStore,
) {
  let transferring = 0
  async function handle(req: IncomingMessage) {
    const upload = req.url === "/v1/private/publish",
      download = req.url === "/v1/private/view"
    requireThat(req.method === "POST" && (upload || download || req.url === "/v1/studio"), "Not found", 404)
    const expected = upload ? "application/octet-stream" : "application/json"
    requireThat(req.headers["content-type"]?.split(";")[0] === expected, "Incorrect media type", 415)
    const bearer = req.headers.authorization?.match(/^Bearer ([\w.-]+)$/)?.[1]
    const check = req.headers["x-firebase-appcheck"]
    requireThat(bearer && typeof check === "string", "Authentication required", 401)
    const [claims, attestation] = await Promise.all([
      auth.verifyIdToken(bearer, true),
      appCheck.verifyToken(check, { consume: true }),
    ]).catch(() => {
      throw new Failure(401, "Sign in again and verify this device")
    })
    requireThat(
      attestation.alreadyConsumed === false && attestation.appId === appId,
      "App verification failed",
      401,
    )
    const uid = id(claims.uid)
    if (upload || download) {
      requireThat(store, "Private storage unavailable", 503)
      const limit = db.doc("creatorStudio/v1/studioLimits/blob_" + uid + "_" + Math.floor(Date.now() / 60000))
      await db.runTransaction(async (tx) => {
        const count = (await tx.get(limit)).get("count") ?? 0
        requireThat(count < 20, "Try again later", 429)
        tx.set(limit, { count: count + 1, expires: new Date(Date.now() + 86400000) })
      })
    }
    if (upload)
      await authorizeUpload(db, uid, id(req.headers["x-audience"]), id(req.headers["x-kind"]), Date.now())
    const chunks: Buffer[] = []
    let size = 0
    for await (const chunk of req) {
      size += chunk.length
      requireThat(size <= (upload ? maxBytes : 4096), "Body too large", 413)
      chunks.push(chunk)
    }
    if (upload)
      return putPrivate(
        db,
        store!,
        uid,
        {
          request: req.headers["x-request"],
          kind: req.headers["x-kind"],
          audience: req.headers["x-audience"],
          title: Buffer.from(String(req.headers["x-title"] ?? ""), "base64").toString("utf8"),
        },
        Buffer.concat(chunks),
        Date.now(),
      )
    let body: Row
    try {
      body = JSON.parse(Buffer.concat(chunks).toString("utf8"))
    } catch {
      throw new Failure(400, "Invalid JSON")
    }
    requireThat(
      body &&
        typeof body === "object" &&
        !Array.isArray(body) &&
        Object.values(body).every((v) => ["boolean", "string", "number"].includes(typeof v)),
      "Invalid request",
      400,
    )
    if (download) return getPrivate(db, store!, uid, id(body.content), Date.now())
    if (["mapRead","mapShare","mapStop"].includes(String(body.op))) {
      if (body.op !== "mapStop") requireThat(process.env.PRIVATE_MAP_ENABLED === "true", "Private map unavailable", 503)
      return friendMap(db,uid,body,Date.now())
    }
    return studio(db, { uid, admin: adminClaims(claims, Date.now() / 1000) }, body, Date.now(), !!store)
  }
  return createServer({ requestTimeout: 120000, headersTimeout: 10000 }, async (req, res) => {
    res.setHeader("Cache-Control", "no-store")
    res.setHeader("Content-Type", "application/json")
    res.setHeader("X-Content-Type-Options", "nosniff")
    if (req.url === "/health" && req.method === "GET") return res.end('{"ok":true}')
    const media = req.url?.startsWith("/v1/private/")
    // Keep bounded payloads from exhausting a small instance, including slow downloads.
    if (media) {
      if (transferring >= 2) {
        res.statusCode = 503
        return res.end(JSON.stringify({ error: "Private storage busy. Retry." }))
      }
      transferring++
      res.once("close", () => {
        transferring--
      })
    }
    try {
      const result = await handle(req)
      if ("bytes" in result && Buffer.isBuffer(result.bytes)) {
        res.setHeader("Content-Type", String(result.mime))
        res.setHeader("Content-Length", result.bytes.length)
        res.end(result.bytes)
      } else res.end(JSON.stringify(result))
    } catch (e) {
      res.statusCode = e instanceof Failure ? e.status : 503
      res.end(
        JSON.stringify({ error: e instanceof Failure ? e.message : "Studio is temporarily unavailable" }),
      )
    }
  })
}
