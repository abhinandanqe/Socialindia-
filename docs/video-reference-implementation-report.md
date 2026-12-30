# Social India video reference implementation

This is a partial rebuild of the existing Android app. No entire screen or end-to-end feature is classified VERIFIED. IMPLEMENTED denotes a source change. BLOCKED identifies a dependency. NOT IMPLEMENTED covers remaining scope, including existing paths still awaiting comparison.

## Source and release

The repository was cloned from abhinandanqe/Socialindia- and fetched with all configured branches and tags. The remote default was main at 11262f8. The latest published GitHub release was v12.61.0-c188-b153 at 5ef51e7, one commit behind main. The extra commit updates the download page. The local working branch is codex/video-reference-complete-redesign. The Android version is now 12.62.0 (189). Public downloads, release metadata, Firebase project configuration, signing material and production data were left unchanged.

The app is the existing Kotlin Android Gradle module with Compose, Material 3, Navigation Compose in ShortsApp, view models, repositories, flows and Firebase listeners. The project targets SDK 35 with minimum 26, Android Gradle Plugin 9.1.1 and Gradle 9.3.1. Firebase Auth identifies users. Firestore holds users, posts, nested comments, reposts and messaging state. The app also integrates Realtime Database signaling, Functions, FCM, Firebase Storage, existing media upload services, Media3 and ZEGO Express. The repository includes separate web, server and function sources. No server deployment was performed.

## Reference inventory

All eight MP4s were accessible at the playlist's media paths. The times below are the publisher's chapter markers from data.js. The recordings were decoded across their durations, sampled at two-second intervals, and inspected more closely in selected windows. This is not a continuous, frame-by-frame or audio review. Short gestures, menus and exact transition timing may be missing. No personal footage or music was copied into the project.

### R1 — Feed, Stories & chat

00:00 Feed & carousel · 00:10 Comments · 00:18 Repost · 00:26 Quick share · 00:43 Your story · 00:53 Mentions · 00:59 Story viewer · 01:17 Profile · 01:27 Reels & Friends · 01:53 Inbox · 01:56 Map & privacy · 02:22 Music notes · 02:48 Chat · 02:53 Draw in chat · 03:08 Stickers & songs · 03:28 Gallery & voice · 03:42 Camera · 04:10 Chat settings · 04:34 Cutouts · 04:41 Note replies · 04:58 Explore · 05:04 Own profile · 05:21 Settings · 05:48 Reel comments · 06:00 Suggestions · 06:10 Tags & feedback · 06:38 Repost a Reel · 06:52 Profile tabs · 07:08 Navigation

### R2 — Quick share & comments

00:00 Collaborators · 00:03 Quick share · 00:14 Like & carousel · 00:18 Shared story · 00:20 Profile · 00:24 Post · 00:26 Empty comments · 00:28 Add comment

### R3 — Notifications & messages

00:00 Notifications · 00:07 Suggestions · 00:13 Find people · 00:25 Feedback menu · 00:31 Save post · 00:38 Profile · 00:43 Explore · 00:45 Inbox · 00:49 Note reply · 00:59 Reactions · 01:01 Delete for you · 01:05 Drawing options · 01:14 Message input · 01:24 Message effects · 01:35 Call menu · 01:40 Audio call

### R4 — Video calls & music

00:00 Incoming call · 00:07 Video controls · 00:10 Call feedback · 00:13 Chat history · 00:48 Suggested accounts · 00:52 Follow · 00:57 Posts · 01:05 Sounds · 01:13 Post details · 01:22 Audio page · 01:26 Song options · 01:29 QR code · 01:35 Save audio · 01:45 Use audio · 01:50 Back to feed

### R5 — Photo editor & publishing

00:00 Gallery · 00:15 Preview · 00:17 Editor · 00:21 Audio · 00:38 Ratio · 00:43 Crop · 00:48 Text · 01:07 Color · 01:09 Fonts · 01:18 Adjustments · 01:24 Filters · 01:31 Post details · 01:35 Tag people · 01:37 Collaborators · 01:44 AI label · 01:46 Plus · 01:51 Audience · 01:53 More options · 01:59 Crossposting · 02:04 Upload progress · 02:09 Open Reel

### R6 — Session expired

00:00 Sign-out dialog · 00:02 Comments · 00:03 Browser transition

### R7 — Comments in light mode

00:00 Pinned comment · 00:01 Post emoji · 00:03 Like replies · 00:06 Thumbs down · 00:10 Topic search & Edit

### R8 — Reel editor & timeline

00:00 Timeline · 00:03 Playback · 00:06 Scrub · 00:08 Effects & Save · 00:10 Audio browser · 00:16 Track preview · 00:20 Back to timeline

## Changes and comparison

| Recording | Earlier behavior and visible reference | Work in this branch | Status |
| --- | --- | --- | --- |
| R1 00:18–00:25 and 06:38 | Repost pill, Undo and thought bubble. Index writes could fail separately and reel Undo removed state before acknowledgement. | Combine post and index writes in Firestore transactions. Update or remove existing notes together. Clear the reel repost only after success and allow lower counts to display. | IMPLEMENTED |
| R2 00:26–00:30 | The reference transitions from a text-only empty state to a posting row. The old sheet used a large icon and a spinner at the composer. | Change empty styling and show the sender, content and Posting… above the list. Match pending UUID to snapshots, suppress duplicate submit, restore failed drafts when the composer is still empty. | IMPLEMENTED |
| R3 01:05 and R1 02:53 | Save as sticker was a gallery write with premature success. | Save a private PNG per account on the device. Show saved drawings in the sticker picker, preview, then upload through the existing media path as a sticker. Export errors are visible. This covers the canvas, not the long-press menu for received drawings. | IMPLEMENTED |
| R4 00:07–00:13 | The reference ends on a dark screen with duration, avatar and Good / Not good. The original feedback dialog could postpone hang-up. | Wait for ZEGO playback before marking connected. Stop media, foreground service and audio routing before showing feedback. Store feedback only on explicit rating and allow retry on failure. | IMPLEMENTED |
| R5 01:44–01:54 | Audience previously cycled immediately on tap. The recording shows a labelled sheet, explicit radio selection, and AI labelling on the publishing screen. | Added a selection sheet, visible audience summary and top-level AI and profile-only switches bound to existing upload options. Retained extra private options and gated restricted publishing on the private service. | IMPLEMENTED |
| R6 00:00–00:03 | The reference shows an error over comments. Settings previously reported sign-out without awaiting success. | Owner-scoped session registration, server-confirmed revocation, local logout and an acknowledgement dialog. Failed writes no longer report successful sign-out. This is client enforcement on participating devices. It does not invalidate Firebase refresh tokens globally. | IMPLEMENTED |
| R7 00:00–00:10 | Light comments use pink accents, inline Edit, heart counts and negative reactions on replies. Previously negative reactions were temporary and reply controls differed. | Share reaction controls between comments and replies, enforce mutually exclusive taps, store negative reactions privately and show failures. Add inline author editing with pending and failure states and a theme-aware dialog. | IMPLEMENTED |
| R8 00:00–00:08 | The reference slides the strip under a central needle. The old needle moved across the viewport independently of scroll. | Center the playhead, map pixel drag to clip times across widths and zoom, accumulate trim deltas, sample local video thumbnails across the trimmed interval. | IMPLEMENTED |
| R1 01:56–02:21 | Privacy settings appear before the map. The old code queried public profiles and confirmed writes immediately. | Store only newly consented one-time pins in friendLocations. Support mutual followers, close friends, selected friends and stopping sharing. Require device permission, quantize approximate location before writing, use server timestamps, restrict reads and expire markers. | IMPLEMENTED |

## Dependencies and limits

- BLOCKED — Firestore rules are local only. Validate and deploy separately before relying on private dislikes, session records, friend pins or feedback. The map uses up to 120 following records. A declined listener may need a map reopen after a sharing change. Expiry restricts reads and clears markers. It does not physically purge documents. Older profile coordinates are not migrated or deleted.
- BLOCKED — No connected Android device, no /dev/kvm and no authorized pair of live accounts were available. Device QA, two-client synchronization, foreground camera and microphone behavior, live ZEGO connections, real uploads, export playback, payment and production Firebase behavior remain unverified. No release signing keystore was configured.
- NOT IMPLEMENTED — A complete visual and interaction comparison of feed, carousel, suggestions, share paths, save collections, stories, mentions, highlights, reels, explore, profiles, groups, chat camera, message effects, GIFs, voice messages, drawing Hide all, multi-select delete, settings and account switching remains. These areas include prior code and have not been certified against the recordings.
- NOT IMPLEMENTED — R5 gallery, photo tools, collaborators, AI label, audience and publishing flow, Plus screens and entitlements, R4 audio and QR, R8 music picker, waveform, voiceover and full export flow still need a dedicated pass. No billing, entitlement or external licensing permissions were inferred.
- NOT IMPLEMENTED — Complete before/after device captures for all reference flows, animation timing, accessibility, restart, performance, offline and crash testing remain outstanding.

## QA evidence

- IMPLEMENTED — Debug APK at `app/build/outputs/apk/debug/app-debug.apk`. The Android build used JDK 21, Gradle 9.3.1 and Android SDK 35. Android Build Tools confirmed package `com.socialindia`, version 12.62.0, code 189, minimum SDK 26 and target SDK 35. APK signatures v2 and v3 verified and the ZIP integrity check passed. SHA-256 is `cd4d8395cceb1991f0f88c8cfa2a3dc7c0400aaf6ce84b7b1d2590bfc03df366`.
- VERIFIED for isolated checks only — 46 local Firestore emulator requests passed including setup. The script uses only a demo project and test identities. It checks denials for blocked, unrelated and expired viewers, allowed mutual, close and selected audiences, owner-only reaction reads, cross-account session access, feedback ownership, comment editing and combined writes for reactions and reposts. This does not exercise Firebase production or the Android client.
- BLOCKED — The connected Android test APK built. The Gradle connected task reported “No connected devices!” No install, cold start, or call between physical devices was verified.
- The original editor component from 11262f8 was rendered with the same two clip fixture as the updated component. The temporary baseline code was removed after capture. Test inputs use a local launcher drawable and synthetic durations. Thumbnails are decoded asynchronously. These are Robolectric component captures, not full device sessions or exports. The feedback capture uses an empty avatar and a test duration. It does not represent a completed live call.

| Component | Before | After |
| --- | --- | --- |
| Timeline, 360 dp | [Original](screenshots/baseline-compact.png) | [Revised](screenshots/timeline-compact.png) |
| Timeline, 600 dp | [Original](screenshots/baseline-wide.png) | [Revised](screenshots/timeline-wide.png) |
| Call feedback, 360 dp | No baseline | [Revised](screenshots/call-feedback.png) |

### Final test results

The final Gradle unit run passed 231 tests in 41 suites with zero failures, errors or skips. The earlier count of 232 included two temporary baseline cases and preceded the audience test. An intermediate capture failed in Compose window redraw. Both screenshot tests passed after switching to a Roborazzi PNG pixel check for decoded thumbnails. The old wide baseline still shows unloaded previews. The revised timeline captures show loaded previews and stacked lanes. The editor tests exercise the audio and text entry points. Call feedback tests cover rejection and retry. No actual connection or publication was attempted.

The Android test run used the local SDK and JDK, a temporary Gradle init script for Maven access and screenshot recording, and the project's existing Gradle tasks. To reproduce the rules checks, launch the Firestore emulator for the demo-socialindia project on localhost port 8787 with firestore.rules and run `python scripts/test_reference_rules.py`. The test script targets loopback only.

### Changed files

- `app/build.gradle.kts`
- `app/src/main/java/com/example/model/SocialRepository.kt`
- `app/src/main/java/com/example/security/AccountSecurityRepository.kt`
- `app/src/main/java/com/example/security/AccountSecurityViewModel.kt`
- `app/src/main/java/com/example/ui/CallActivity.kt`
- `app/src/main/java/com/example/ui/FlagshipChatComponents.kt`
- `app/src/main/java/com/example/ui/FriendLocationSharing.kt`
- `app/src/main/java/com/example/ui/ModernCommentBottomSheet.kt`
- `app/src/main/java/com/example/ui/SettingsScreen.kt`
- `app/src/main/java/com/example/ui/ShortsApp.kt`
- `app/src/main/java/com/example/ui/SocialMediaPicker.kt`
- `app/src/main/java/com/example/ui/UploadScreen.kt`
- `app/src/main/java/com/example/ui/VideoFeedScreen.kt`
- `app/src/main/java/com/example/ui/World3DMapScreen.kt`
- `app/src/main/java/com/example/ui/chat/ChatDrawAnywhereSheet.kt`
- `app/src/main/java/com/example/ui/chat/DrawingStickerStore.kt`
- `app/src/main/java/com/example/ui/editor/EditorTimelineBar.kt`
- `app/src/main/java/com/example/ui/editor/TimelineScale.kt`
- `app/src/main/java/com/example/ui/security/AccountSecurityScreen.kt`
- `app/src/main/java/com/example/ui/security/SessionExpiryHost.kt`
- `app/src/test/java/com/example/CallFeedbackTest.kt`
- `app/src/test/java/com/example/PostAudienceTest.kt`
- `app/src/test/java/com/example/TimelineScreenshotTest.kt`
- `app/src/test/java/com/example/VideoReferenceTest.kt`
- `firestore.rules`
- `scripts/test_reference_rules.py`
- `version.properties`

### JVM suites

| Suite | Passed |
| --- | ---: |
| com.example.AppCrashAuditTest | 25 |
| com.example.CallFeedbackTest | 1 |
| com.example.Creation172Test | 8 |
| com.example.CreatorMonetizationEngineTest | 8 |
| com.example.ExampleRobolectricTest | 8 |
| com.example.ExampleUnitTest | 1 |
| com.example.FeedRecoveryTest | 5 |
| com.example.GalleryControlsTest | 7 |
| com.example.GalleryPlaybackTest | 8 |
| com.example.GreetingScreenshotTest | 1 |
| com.example.InstagramFilterPipelineTest | 5 |
| com.example.IosObsidianUpgradeTest | 7 |
| com.example.Live173Test | 7 |
| com.example.LiveEngineBindingTest | 5 |
| com.example.MediaMultiUploadFixTest | 2 |
| com.example.PostAudienceTest | 1 |
| com.example.ProfileTrialsTest | 6 |
| com.example.Real3DAIFilterEngineTest | 10 |
| com.example.SecurityAuditV121Test | 5 |
| com.example.Social170Test | 8 |
| com.example.SocialIndiaFlowsTest | 8 |
| com.example.StudioTest | 10 |
| com.example.TimelineScreenshotTest | 2 |
| com.example.V117FeaturesTest | 6 |
| com.example.V118FeaturesTest | 7 |
| com.example.V119FeaturesTest | 7 |
| com.example.V120FeaturesTest | 5 |
| com.example.V128DriveEffectsCallsTest | 3 |
| com.example.V129UploadAndUiFixTest | 2 |
| com.example.V130PerformanceAndRecoveryTest | 4 |
| com.example.V131MasterUiAndSecurityTest | 3 |
| com.example.V132FixesAndMediaSyncTest | 5 |
| com.example.VideoReferenceTest | 5 |
| com.example.payments.PaymentVerificationUnitTest | 7 |
| com.example.repository.CoinErrorMapperTest | 5 |
| com.example.repository.StoryRingStateEvaluatorTest | 4 |
| com.example.repository.VideoCreatorRankingTest | 6 |
| com.example.ui.ChatPowerUpsTest | 2 |
| com.example.utils.AudioColorUtilsTest | 4 |
| com.example.utils.FirestoreSafeExtensionsTest | 1 |
| com.example.utils.MasterSpecCoreTest | 7 |
