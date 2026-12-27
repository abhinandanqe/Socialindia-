import { createServer, type IncomingMessage } from "node:http"
import type { Firestore } from "firebase-admin/firestore"
import { adminClaims, Failure, requireThat, type Row } from "./policy.ts"
import { studio } from "./studio.ts"

type Identity = { verifyIdToken: (token: string, checkRevoked: true) => Promise<{ uid: string } & Row> }
type Attestation = {
  verifyToken: (
    token: string,
    options: { consume: true },
  ) => Promise<{ appId: string; alreadyConsumed?: boolean }>
}

export function studioServer(db: Firestore, appId: string, auth: Identity, appCheck: Attestation) {
  async function handle(req: IncomingMessage) {
    requireThat(req.method === "POST" && req.url === "/v1/studio", "Not found", 404)
    requireThat(req.headers["content-type"]?.split(";")[0] === "application/json", "Expected JSON", 415)
    const bearer = req.headers.authorization?.match(/^Bearer ([\w.-]+)$/)?.[1]
    const check = req.headers["x-firebase-appcheck"]
    requireThat(bearer && typeof check === "string", "Authentication required", 401)
    const chunks: Buffer[] = []
    let size = 0
    for await (const chunk of req) {
      size += chunk.length
      requireThat(size <= 4096, "Body too large", 413)
      chunks.push(chunk)
    }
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
    return studio(db, { uid: claims.uid, admin: adminClaims(claims, Date.now() / 1000) }, body)
  }
  return createServer({ requestTimeout: 15000, headersTimeout: 10000 }, async (req, res) => {
    res.setHeader("Cache-Control", "no-store")
    res.setHeader("Content-Type", "application/json")
    res.setHeader("X-Content-Type-Options", "nosniff")
    if (req.url === "/health" && req.method === "GET") return res.end('{"ok":true}')
    try {
      res.end(JSON.stringify(await handle(req)))
    } catch (e) {
      res.statusCode = e instanceof Failure ? e.status : 503
      res.end(
        JSON.stringify({ error: e instanceof Failure ? e.message : "Studio is temporarily unavailable" }),
      )
    }
  })
}
