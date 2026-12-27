export type Row = Record<string, unknown>
export type Actor = { uid: string; admin: boolean }
export class Failure extends Error {
  status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}
export function requireThat(ok: unknown, message = "Access denied", status = 403): asserts ok {
  if (!ok) throw new Failure(status, message)
}
export function id(value: unknown) {
  requireThat(
    typeof value === "string" && /^[A-Za-z0-9_-]{1,128}$/.test(value) && !/^__.*__$/.test(value),
    "Invalid identifier",
    400,
  )
  return value
}
export function line(v: unknown, max = 240) {
  requireThat(
    typeof v === "string" &&
      v.trim() &&
      v.length <= max &&
      !/[\u0000-\u001f\u202a-\u202e\u2066-\u2069]/u.test(v),
    "Check the text and length",
    400,
  )
  return v.trim()
}
export function integer(v: unknown, max = 1e9, min = 0) {
  requireThat(
    typeof v === "number" && Number.isSafeInteger(v) && v >= min && v <= max,
    "Number out of range",
    400,
  )
  return v
}
export function choice<T extends string | number>(v: unknown, options: readonly T[]): T {
  requireThat(options.includes(v as T), "Invalid selection", 400)
  return v as T
}
export function adminClaims(claims: Row, now: number) {
  const meta = claims.firebase as Row | undefined
  const age = now - Number(claims.auth_time)
  return (
    claims.studioAdmin === true &&
    typeof meta?.sign_in_second_factor === "string" &&
    !!meta.sign_in_second_factor &&
    age >= 0 &&
    age <= 900
  )
}
export const defaults = {
  enabled: true,
  support: true,
  followers: 1000,
  views: 10000,
  minutes: 600,
  limit: 5,
}
export function settings(v: Row) {
  requireThat(typeof v.enabled === "boolean" && typeof v.support === "boolean", "Invalid settings", 400)
  return {
    enabled: v.enabled,
    support: v.support,
    followers: integer(v.followers),
    views: integer(v.views),
    minutes: integer(v.minutes),
    limit: integer(v.limit, 30, 1),
  }
}
export function active(p: Row | undefined) {
  return (
    !!p &&
    !p.isBanned &&
    !p.isSuspended &&
    !p.isDeleted &&
    !p.isDeactivated &&
    !["BANNED", "SUSPENDED", "DELETED", "DEACTIVATED"].includes(String(p.status).toUpperCase())
  )
}
export function visible(p: Row) {
  return (
    p.visibility === "PUBLIC" &&
    p.status === "PUBLISHED" &&
    !p.isArchived &&
    !p.isDeleted &&
    !p.isExclusive &&
    !p.isSubscribersOnly &&
    !p.isTrial &&
    !p.isTrialReel &&
    !p.isHidden &&
    !p.isBlocked &&
    !p.isRemovedByAdmin &&
    !p.isAuthorBanned &&
    !p.closeFriendsOnly &&
    !p.isPremium &&
    !["INDIVIDUAL_PAID", "SUBSCRIBERS_ONLY", "CLOSE_FRIENDS"].includes(String(p.accessType).toUpperCase())
  )
}
export function eligible(config: typeof defaults, profile: Row, metrics: Row, followers: number) {
  return (
    active(profile) &&
    !profile.hasPolicyViolation &&
    metrics.policy !== "Flagged" &&
    followers >= config.followers &&
    Number(metrics.views ?? 0) >= config.views &&
    Number(metrics.seconds ?? 0) >= config.minutes * 60
  )
}
export function state(status: unknown, qualifies: boolean) {
  return ["Approved", "Suspended", "Pending", "Rejected"].includes(String(status))
    ? String(status)
    : qualifies
      ? "Eligible"
      : "Not eligible"
}
export function transition(old: string, next: string) {
  const allowed: Record<string, string[]> = {
    Pending: ["Approved", "Rejected"],
    Approved: ["Suspended"],
    Suspended: ["Approved"],
  }
  requireThat(allowed[old]?.includes(next), "Review status changed. Refresh.", 409)
}
export function day(ms: number) {
  return new Date(ms).toISOString().slice(0, 10)
}
export function dateRange(input: Row, now: number) {
  const end = String(input.end ?? day(now)),
    start = String(input.start ?? day(now - 27 * 86400000))
  for (const v of [start, end])
    requireThat(
      /^\d{4}-\d\d-\d\d$/.test(v) && Number.isFinite(Date.parse(v)) && day(Date.parse(v)) === v,
      "Invalid date",
      400,
    )
  requireThat(
    start <= end && end <= day(now) && Date.parse(end) - Date.parse(start) < 90 * 86400000,
    "Choose up to 90 days ending today or earlier",
    400,
  )
  return { start, end }
}
