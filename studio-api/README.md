# Social India Creator Studio

This preview uses Android, Compose Material 3, Firebase Authentication, Firestore and a dedicated Node 24 TypeScript web service. The Studio service never reads or writes balances, does not share the legacy backend, and has no Cloud Functions dependency. Thanks are free reaction strengths of 1, 3 or 5 hearts. There is no balance or value attached to a heart.

## Delivery plan and integration

1. Preserve the existing Firestore project, content, user identities and main release. Work in a separate Git branch. Keep the existing creator dashboard alongside Studio.
2. Give a separate service exclusive access to the new records. Test it on the local emulator before connecting a staging app.
3. Connect existing Profile, Settings, post, Reel, comment, notification and admin entry points to Studio. Show explicit setup status when the host is absent.
4. Run the Android and server tests. Require a separate staging acceptance run and owner approval of any live settings or rules.

## App entry points

- Profile → Creator Studio or profile menu → Creator & Monetization → Creator Studio. Overview, Content, Analytics, Monetization, Audience, Support history and Settings have distinct views. Reports use UTC. Custom periods allow 1–90 days.
- Content and the owner's Feed or Reel menu open the post review and pre-roll placement mock-up. Replacing the media or changing a caption invalidates a prior preview decision. Copyright is a manual review state.
- Thanks appears in the shared photo/video/Reel comment sheet on supported public posts by approved creators. It renders separate server-backed highlights above normal comments. Up to five recent records are fetched before privacy filtering. A creator or sender can hide a highlight. Sent and received histories retain the entry.
- Audience manages member text posts and announcements. Approved public creator profiles offer free membership, benefits and member-only reading. Member recognition reflects membership at the time of sending Thanks.
- Monetization contains the application, progress, campaign briefs, proposal submission and history. Campaign counters reflect proposals and decisions. Budget and ad previews create no payment obligations. The illustrative rate is ₹10 per 1,000 qualified views. Simulations use Studio views only.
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

1. Use a staging Firebase project and staging Android configuration for com.socialindia. Compare the deployed rules with the changes to firestore.advanced.rules. Merge only the Studio subtree denial and notification protections into the authorized staging rules. Check no broader allow matches those paths. The repository's firebase.json still points to the separate original rules. Running an unscoped deploy could overwrite unrelated policy.
2. Merge the additive posts composite index in firestore.indexes.json with existing indexes. The other queries use normal single-field indexes. TTL overrides apply to the five named Studio collection groups. Review retention, availability and cost before enabling TTL. TTL deletion can lag and is independent of the checks on day, minute and playback interval.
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
| review, preview | Owner-only public videos and Reels |
| campaigns, propose | Briefs, personal proposals and history |
| admin, configure, decide, campaign, resolve | Recent MFA and server-recognized Studio admin |

All Studio data is under creatorStudio/v1. The root document stores configuration. Subcollections creators, applications, reviews, proposals, campaigns, reports, flags and audit are server-only. Creator children include media, days, supporters, sent, received, members, posts and proposals. Highlights are keyed by viewer under each media record. The service also reads the existing users, posts, follows, privacy and block documents. Notifications go to users/{uid}/notifications using reserved IDs. Audit entries are created transactionally for mutations. A separately secured external log sink would be required for resistance to an infrastructure administrator.

Qualified playback requires a server session and valid time intervals. Each ten-second interval contributes watch time, with one view per account/post/UTC day, capped at 30 minutes per pair per day. The app checks foreground playback and advancing position. Timing checks and App Check cannot prove human attention. Flags need human review. No historical qualified views are fabricated. Legacy views are displayed separately. Followers use the existing follow action records. Qualification checks canonical document IDs up to the threshold, with a five-minute dashboard cache and fresh application checks. Eligibility notifications run on dashboard checks. Admin eligibility totals are last-observed values.

Initial preview defaults are 1,000 followers, 10,000 qualified views, 600 watch minutes and five Thanks per day. These are configurable starting values, not historical platform policy. Review data retention and account erasure for these new collections before production. The current preview supports text-only community posts, in-app notification documents and manual review. It has no ad network, automatic copyright matching or external campaign attribution.

## Render preview and Android handoff

Use the Studio branch and the custom Blueprint path `studio-api/render-studio.yaml`. This is a separate free web service. Do not deploy the repository root Blueprint for this API. Automatic deployment is off. Review the resolved revision and plan before applying. Free instances may sleep on idle. The first request can time out while waking. Verify Firestore and Play Integrity quotas separately.

The Blueprint expects a staging Google identity mounted by the hosting provider at `/etc/secrets/studio-identity.json`. Prefer short-lived workload credentials. The file path is not a credential. Do not paste credential contents into chat or commit a file. Only use an approved staging identity and verify the revision before granting it access. Set the staging project ID and the corresponding Firebase Android app ID on the hosting provider. Without those settings the environment is incomplete.

After deployment run `node studio-api/check-studio.mjs "$STUDIO_ORIGIN"` with an assigned HTTPS origin and no path. The script sends no account credentials and makes no writes. It requires HTTP 200 on /health and an uncached 401 on a Studio summary request with no credentials. This proves only process health and rejection of missing credentials. Perform positive checks using an enrolled staging account, and confirm failed sign-ins never produce user records.

The Social playback checks workflow for the Studio branch creates a debug preview artifact and its SHA256SUMS file for 14 days. It retains package com.socialindia and code 174 with a preview version suffix. It can replace a same-signed existing install. Keep testing on a dedicated device. Without the Studio host it only attempts owner-level read access for Studio. Other existing app features still use the app's normal Firebase configuration. The separately built x86_64 test binary uses the instrumentation runner with networking off and is not shipped.

For a connected build, ensure the Android Firebase configuration and API point at the same approved environment. Configure the protected repository's STUDIO_API_HOST variable with the exact hostname of the reviewed service only. Do not send ID or App Check tokens to a third-party test endpoint. Build again and validate with the correct signing certificate. Keep public rollouts separate from the preview. The normal main release pipeline should only be enabled for Studio once the signed staging build and production configuration have been reviewed.
