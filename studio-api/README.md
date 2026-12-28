# Social India Creator Studio

This preview uses Android, Compose Material 3, Firebase Authentication, Firestore and a dedicated Node 24 TypeScript web service. Studio keeps editorial grant records separate from the legacy backend. It has no payment, advertising or Cloud Functions integration. Thanks are free reaction strengths of 1, 3 or 5 hearts. There is no balance or value attached to a heart.

## Delivery plan and integration

1. Preserve the existing Firestore project, content, user identities and main release. Work in a separate Git branch. Keep the existing creator dashboard alongside Studio.
2. Give a separate service exclusive access to the new records. Test it on the local emulator before connecting a staging app.
3. Connect existing Profile, Settings, post, Reel, comment, notification and admin entry points to Studio. Show explicit setup status when the host is absent.
4. Run the Android and server tests. Require a separate staging acceptance run and owner approval of any live settings or rules.

## App entry points

- Profile → Creator Studio or profile menu → Creator & Monetization → Creator Studio. Overview, Content, Analytics, Monetization, Audience, Earnings, Verification, Exclusive, Support history and Settings have distinct views. Reports use UTC. Custom periods allow 1–90 days.
- Content and the owner's Feed or Reel menu open the editorial review and content analytics. Replacing the media or changing a caption invalidates a prior review. Copyright is a manual review state.
- Thanks appears in the shared photo/video/Reel comment sheet on supported public posts by approved creators. It renders separate server-backed highlights above normal comments. Up to five recent records are fetched before privacy filtering. A creator or sender can hide a highlight. Sent and received histories retain the entry.
- Audience manages member text posts and announcements. Approved public creator profiles offer free membership, benefits and member-only reading. Member recognition reflects membership at the time of sending Thanks.
- Monetization contains the application, progress, campaign briefs, proposal submission and history. Campaign counters reflect proposals and decisions. Only amounts explicitly approved by a reviewer count as approved. No conversion from views to earnings is used.
- Admin → Creator Studio provides reviews, campaigns, moderation flags, counts, audit and settings. The Android menu uses the existing admin entry gate. The service independently requires a verified custom claim and recent MFA.

## Run locally

Use Node 24.12 or later in the 24.x line, npm, a JDK 21 runtime, bash, curl and sha256sum. From the repository root run these commands.

```sh
cd studio-api
npm ci --ignore-scripts
export FIRESTORE_EMULATOR_JAR="$PWD/../.gradle/studio-emulator.jar"
mkdir -p ../.gradle
curl -fsSL --retry 2 -o "$FIRESTORE_EMULATOR_JAR" https://storage.googleapis.com/firebase-preview-drop/emulator/cloud-firestore-emulator-v1.19.8.jar
bash verify-emulator.sh
```

The script checks the emulator hash, type-checks TypeScript, starts a temporary Firestore instance on loopback port 8927 and stops it on exit. Tests clear only the isolated demo-studio175 emulator project. Admin SDK calls in tests use the local emulator. HTTP identity and attestation responses are test doubles. The production entry point refuses emulator overrides.

From the Android repository root use the existing Gradle 9.3.1 and JDK 21 setup.

```sh
gradle :app:assembleDebug :app:testDebugUnitTest --tests com.example.StudioTest
```

The social playback workflow runs the selected regression suites and verifies the debug APK signature. The Studio branch also runs the emulator job.

## Connect staging

1. Use a staging Firebase project and staging Android configuration for com.socialindia. Compare the deployed rules with the changes to firestore.advanced.rules. Review the Studio subtree denial, notification protections, verification documents and server-managed badge protections against the authorized staging rules. Check no broader allow matches those paths. The repository's firebase.json still points to the separate original rules. Running an unscoped deploy could overwrite unrelated policy.
2. Merge the additive posts and contracts composite indexes in firestore.indexes.json with existing indexes. Enable the owner and expiry indexes before launching the worker. TTL overrides apply to the five named Studio collection groups. Review retention, availability and cost before enabling TTL. TTL deletion can lag and is independent of the checks on day, minute and playback interval.
3. Set up a dedicated runtime identity using Application Default Credentials, preferably workload identity. Grant only required Firestore read/write, Firebase Auth user lookup for revoked token checks and Firebase App Check Token Verifier permissions. Restrict who can impersonate that identity. Admin SDK bypasses Firestore client rules. Protect the host accordingly.
4. Configure Play Integrity and App Check for the correct Android registration, package and signing certificate. Check token consumption quotas and distribution requirements on the staging track. An ordinary sideloaded debug APK may fail Play Integrity. Never add a public bypass. Enroll reviewers in Firebase MFA, set the boolean studioAdmin custom claim from a trusted admin environment and require sign-in with a second factor within 15 minutes. The app does not provision MFA or grant claims.
5. Use the server variables in .env.example. STUDIO_ANDROID_APP_ID is the Firebase Android app ID, distinct from the Java package. Supply variables in the service environment. From studio-api run npm ci --omit=dev --ignore-scripts and npm start on a private port behind an HTTPS ingress. Pin Node 24. Use edge rate limits, bounded requests, TLS, no caching and redacted logging. Never log authorization, attestation tokens or user text. GET /health is a process liveness check only.
6. Set STUDIO_API_HOST to the approved DNS hostname in the Android build environment. The build constructs an HTTPS origin and rejects paths, URLs and credentials. Rebuild for staging. A blank host enables only the owner read-only fallback. There is no built-in production endpoint.
7. Before rollout verify sign-in, App Check consumption, MFA renewal, final notification routing, two-account support, blocked accounts, community leave, media review and interrupted playback. Review any App Check impact on other Firebase traffic. Measure reads, write contention and Play Integrity quotas. Back up existing rules, indexes and data with a tested restore path. Use Controls to pause Studio during incidents. Existing records persist. No automated production deployment is included.

## API and records

POST /v1/studio accepts a flat JSON object up to 4 KiB, a Bearer Firebase ID token and X-Firebase-AppCheck with a fresh limited-use token per attempt. Mutations supply a request UUID. On a lost response retry the same logical mutation with the same request UUID and fresh attestation. Reusing a UUID with different fields is rejected. Rate limiting allows 60 calls per account per minute and support has an additional 30 second cooldown and daily cap. All mutation receipts and side effects commit in a single Firestore transaction, separate from the rate limiter.

| Operations | Scope |
| --- | --- |
| summary, content, history, preferences, apply | Signed-in creator's own data |
| start, tick | Timed, non-self public playback |
| highlights, thanks, hide | Filtered public comments and owner or sender moderation |
| community, join, leave, publish, remove | Free member-only reading and creator posting |
| review, engagement | Owner media review and verified creator engagement analysis |
| program, myGrants, myPayments, requestBlue | Owner totals, records and verification |
| benefits, library, subscribe, unsubscribe, setPlan, mySubscriptions, removePrivate | Free subscriptions and protected content |
| setBudget, judgeGrant, freezeGrants, blueDecision, switchFeature, takeDown | Studio admin with recent MFA |
| campaigns, propose | Briefs, personal proposals and history |
| admin, configure, decide, campaign, resolve | Recent MFA and server-recognized Studio admin |

All Studio data is under creatorStudio/v1. The root document stores configuration. Subcollections creators, applications, reviews, proposals, campaigns, reports, flags and audit are server-only. Creator children include media, days, supporters, sent, received, members, posts and proposals. Highlights are keyed by viewer under each media record. The service also reads the existing users, posts, follows, privacy and block documents. Notifications go to users/{uid}/notifications using reserved IDs. Audit entries are created transactionally for mutations. A separately secured external log sink would be required for resistance to an infrastructure administrator.

Qualified playback requires a server session and valid time intervals. Each ten-second interval contributes watch time, with one view per account/post/UTC day, capped at 30 minutes per pair per day. The app checks foreground playback and advancing position. Timing checks and App Check cannot prove human attention. Flags need human review. No historical qualified views are fabricated. Legacy views are displayed separately. Followers use the existing follow action records. Qualification checks canonical document IDs up to the threshold, with a five-minute dashboard cache and fresh application checks. Eligibility notifications run on dashboard checks. Admin eligibility totals are last-observed values.

Initial preview defaults are 1,000 followers, 10,000 qualified views, 600 watch minutes and five Thanks per day. These are configurable starting values, not historical platform policy. Review data retention and account erasure for these new collections before production. The current preview supports text-only community posts, in-app notification documents and manual review. It has no ad network, automatic copyright matching or external campaign attribution.

## Render preview and Android handoff

Use the Studio branch and the custom Blueprint path `studio-api/render-studio.yaml`. This is a separate free web service. Do not deploy the repository root Blueprint for this API. Automatic deployment is off. Review the resolved revision and plan before applying. Free instances may sleep on idle. The first request can time out while waking. Verify Firestore and Play Integrity quotas separately.

The Blueprint expects a staging Google identity mounted by the hosting provider at `/etc/secrets/studio-identity.json`. Prefer short-lived workload credentials. The file path is not a credential. Do not paste credential contents into chat or commit a file. Only use an approved staging identity and verify the revision before granting it access. Set the staging project ID and the corresponding Firebase Android app ID on the hosting provider. Without those settings the environment is incomplete.

After deployment run `node studio-api/check-studio.mjs "$STUDIO_ORIGIN"` with an assigned HTTPS origin and no path. The script sends no account credentials and makes no writes. It requires HTTP 200 on /health and an uncached 401 on a Studio summary request with no credentials. This proves only process health and rejection of missing credentials. Perform positive checks using an enrolled staging account, and confirm failed sign-ins never produce user records.

The Social playback checks workflow for the Studio branch creates a debug preview artifact and its SHA256SUMS file for 14 days. It retains package com.socialindia and code 175 with a preview version suffix. It can replace a same-signed existing install. Keep testing on a dedicated device. Without the Studio host it only attempts owner-level read access for Studio. Other existing app features still use the app's normal Firebase configuration. The separately built x86_64 test binary uses the instrumentation runner with networking off and is not shipped.

For a connected build, ensure the Android Firebase configuration and API point at the same approved environment. Configure the protected repository's STUDIO_API_HOST variable with the exact hostname of the reviewed service only. Do not send ID or App Check tokens to a third-party test endpoint. Build again and validate with the correct signing certificate. Keep public rollouts separate from the preview. The normal main release pipeline should only be enabled for Studio once the signed staging build and production configuration have been reviewed.

## Editorial awards and identity review

The service extends the existing creatorStudio/v1 tree. All times are server UTC milliseconds. Reports count one view per account/video/day after a qualifying interval. Unique counts begin at rollout and use per-account markers under both creator and media audience collections. Trending counts use a UTC day, with published vertical videos and explicit reels classified as reels. A video reaches the grants queue once, with a later upgrade to viral where applicable. Default daily thresholds are 50 and 200, and each new month starts with no budget. Review these settings each month. Put the video through its own editorial review before grant approval. An unresolved content change blocks approval. Reject stale entries for manual investigation.

The approval transaction reads the current post, review, eligibility, freeze flag and monthly budget. Only a recent MFA Studio administrator other than the creator may hold, reject or approve. Amounts use integer INR paise. Holdings are proposals and do not reserve funds. Approval increments monthly usage and writes the grant, creator totals, creator month, creator history, unique ledger entry, notification, audit and request receipt together. The current policy is one award per creator/post. A failed remittance keeps its reservation. There is no release or retry automation for paid transfers. The subscription share in basis points is configuration only. Every available subscription is free, has a fixed end date and requires manual renewal.

Blue tick review is separate. After an application, an independent identity provider must authenticate the applicant and communicate with a trusted server integration. The protected identityProofs/{uid} record must bind owner, verified, providerRef, checkedAt and expires to the applicant. The proof must be fresh for that application. Never let client applications populate it. The provider and callback are not configured. No identity documents or provider references are copied to public profiles. The user projection only changes badge state. Review any legacy document URLs and revoke old access privately before launch. Changes here cannot make previously distributed copies private.

The optional reconciliation module has no HTTP route, provider implementation or transfer capability. It accepts only independent server lookups of an existing grant. It requires matching amount, currency, owner and reference, an unexpired private payoutEligibility record with eligibleOwner, kycVerified and providerApproved, and an approved, unfrozen creator. Processing, Failed and Paid observations create audit entries. Provider onboarding, adult or legal eligibility checks, any required guardian consent, Google Play policy review, tax and compliance sign-off, payment sandbox certification and independent security review are outstanding. Do not mark settlements paid by hand.

## Protected media and notifications

Configure STUDIO_PRIVATE_BUCKET on the trusted host only, using a separate private GCS bucket with uniform bucket-level access, public access prevention and no public or Firebase download tokens. Review IAM separately from Firebase Storage rules. Keep all client access denied under studio_private. The proposed storage.rules also removes an overlapping public wildcard. Check legacy object paths against the intended allowlist on staging first. New files go through authenticated POST /v1/private/publish and /v1/private/view. Neither returns a URL. Download access is rechecked on each request using active profiles, block relationships, publication state, creator flags, follows or close friends, and current membership as appropriate.

The Android library supports one JPEG, PNG or MP4 per upload, up to 32 MiB. It plays a temporary private cache file, disables image disk caching and removes the temporary file after closing the viewer. Protect devices and manage abandoned cache files after abnormal termination. Access gates cannot revoke copies already delivered. Protected story visibility expires after 24 hours. These files are independent from the legacy public feed and its Drive URLs. Only the selected file and caption are included. Plan media retention, content validation, abuse handling and orphan cleanup before scaling. Enforce upload sizes, timeouts, TLS and abuse limits at ingress. The service currently buffers accepted media, with two concurrent transfers per instance.

Enable STUDIO_NOTIFICATIONS=enabled only on an active staging host after indexes are ready. New approvals and status changes use the existing in-app notification collection. The periodic worker processes a bounded outbox and upcoming expiries every minute. It retries from stored cursors, deduplicates delivery and does not send credentials or links to private files. Sleeping instances can delay or miss reminders. Monitor outbox age, delivery records and Firestore usage. No push service or always-on scheduler is provisioned by this branch.

## Storage verification

Use Firebase CLI 14.22.0 with JDK 21, the isolated demo-studio176 project and Storage emulator bound to 127.0.0.1 port 9399. The firebase.json in that temporary project must point to a copy of this branch's storage.rules. From the temporary project root, after installing studio-api dependencies, run the following command.

```sh
firebase emulators:exec --project demo-studio176 --only storage 'cd studio-api && node storage.test.mjs'
```

The test seeds one private fixture and checks client read, overwrite and delete denial under three identities. It also checks that an authenticated client can still post and read a public photo. This covers Firebase Storage SDK access. Check private bucket IAM, token absence and public access prevention separately on staging.
