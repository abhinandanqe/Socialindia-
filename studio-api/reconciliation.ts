import { FieldValue, type Firestore } from "firebase-admin/firestore"
import { active, id, requireThat } from "./policy.ts"
import { sendNotice } from "./program.ts"

// Internal accounting boundary only. No HTTP route, money movement or configured provider.
// The adapter must independently fetch and authenticate the settlement with the provider.
export type SettlementSource = {
  verifiedRecord(grant: string): Promise<{
    grant: string
    reference: string
    owner: string
    currency: string
    amount: number
    status: "Processing" | "Paid" | "Failed"
    verified: boolean
    confirmedAt: number
  } | null>
}

export async function reconcile(db: Firestore, grant: string, provider: SettlementSource, now = Date.now()) {
  const root = db.doc("creatorStudio/v1"),
    ledger = root.collection("ledger").doc(id(grant))
  const r = await provider.verifiedRecord(grant)
  requireThat(
    r?.verified === true &&
      r.grant === grant &&
      r.currency === "INR" &&
      Number.isSafeInteger(r.confirmedAt) &&
      r.confirmedAt <= now &&
      ["Processing", "Paid", "Failed"].includes(r.status),
    "Verified provider record required",
  )
  const ref = id(r.reference),
    owner = id(r.owner),
    creator = root.collection("creators").doc(owner)
  const payment = root.collection("payments").doc(grant),
    used = root.collection("settlements").doc(ref)
  return db.runTransaction(async (tx) => {
    const [entry, kyc, profile, account, prior, record] = await tx.getAll(
      ledger,
      root.collection("payoutEligibility").doc(owner),
      db.doc("users/" + owner),
      creator,
      payment,
      used,
    )
    requireThat(
      entry.get("status") === "Approved" &&
        entry.get("owner") === owner &&
        r.amount === entry.get("amount") &&
        r.confirmedAt >= entry.get("at"),
      "Record mismatch",
    )
    requireThat(!record.exists || record.get("grant") === grant, "Reference already used", 409)
    if (prior.exists) {
      requireThat(
        prior.get("reference") === ref && prior.get("amount") === r.amount,
        "Conflicting settlement",
        409,
      )
      if (prior.get("status") === r.status) return
      requireThat(
        prior.get("status") === "Processing" && prior.get("confirmedAt") <= r.confirmedAt,
        "Already final",
        409,
      )
    }
    requireThat(
      active(profile.data()) &&
        account.get("status") === "Approved" &&
        !account.get("frozen") &&
        kyc.get("eligibleOwner") === true &&
        kyc.get("kycVerified") === true &&
        kyc.get("providerApproved") === true &&
        kyc.get("expires") > now,
      "Payout clearance missing",
    )
    const item = {
      owner,
      grant,
      post: entry.get("post"),
      amount: r.amount,
      status: r.status,
      reference: ref,
      at: now,
      confirmedAt: r.confirmedAt,
    }
    tx.set(used, { grant })
    tx.set(payment, item)
    tx.set(creator.collection("payments").doc(grant), item)
    tx.update(root.collection("grants").doc(grant), { status: r.status, at: now })
    tx.update(creator.collection("grants").doc(grant), { status: r.status, at: now })
    tx.create(root.collection("audit").doc("settle_" + grant + "_" + r.status), {
      ...item,
      actor: "settlement-service",
    })
    if (r.status === "Paid") {
      tx.update(creator, { paid: FieldValue.increment(r.amount) })
      sendNotice(db, tx, owner, "paid_" + grant, "rewards", "Creator payment confirmed", now)
    }
  })
}
