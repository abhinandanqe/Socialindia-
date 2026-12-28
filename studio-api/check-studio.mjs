import assert from "node:assert/strict"
import { pathToFileURL } from "node:url"

export function publicOrigin(value) {
  if (!/^https:\/\/[a-zA-Z0-9.-]+\/?$/.test(value)) throw Error("Expected a public HTTPS origin")
  const url = new URL(value)
  if (!url.hostname.includes(".") || url.hostname.endsWith(".") || /^[\d.]+$/.test(url.hostname)) {
    throw Error("Use the assigned public DNS hostname")
  }
  return url.origin
}

// No account, tokens or personal data. The check cannot write Studio records.
export async function verify(origin) {
  const headers = { "Content-Type": "application/json" }
  const request = (path, options) =>
    fetch(origin + path, { redirect: "error", signal: AbortSignal.timeout(90000), ...options })
  const health = await request("/health")
  assert.equal(health.status, 200)
  assert.equal((await health.json()).ok, true)
  const rejected = await request("/v1/studio", {
    method: "POST", headers, body: JSON.stringify({ op: "summary" }),
  })
  assert.equal(rejected.status, 401)
  assert.equal((await rejected.json()).error, "Authentication required")
  assert.equal(rejected.headers.get("cache-control"), "no-store")
  return { health: health.status, unauthenticated: rejected.status }
}

if (process.argv[1] && pathToFileURL(process.argv[1]).href === import.meta.url) {
  console.log(await verify(publicOrigin(process.argv[2])))
}
