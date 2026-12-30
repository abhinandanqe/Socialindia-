# Social India — Reference Redesign Coverage Matrix (`v12.61.0` / Build `188`)

> **Environment honesty notice:** This headless Linux VM has **no attached Android emulator or physical device** (`adb devices` empty) and no `ffmpeg`. Before/after device screenshots and live 2-account runtime verification **could NOT be executed here**. Every item below distinguishes clearly between **code-level redesign compiled/tested in CI** vs **pending real-device / 2-account visual & runtime verification** vs **genuinely missing / externally blocked**.
> **Privacy notice:** No reference recordings, personal handles, messages, QR payloads, songs, ads, counters, or external URLs are stored in this repository.

---

## Status Legend
- `REDESIGNED_V12_61` — Implemented/redesigned in source during `v12.61.0` pass; needs real-device visual screenshot check
- `REDESIGNED_V12_60` — Redesigned & reimplemented in source during `v12.60.0` pass; needs real-device visual screenshot check
- `FIXED_V12_59` — Fixed/implemented in `v12.59.0` pass; CI unit tests 206/206 passed
- `IMPLEMENTED_PRIOR` — Already present in codebase prior to `v12.59.0` (not yet visually verified side-by-side on device)
- `PARTIAL` — Partially implemented; concrete remaining gap noted
- `MISSING` — Not yet implemented in full
- `UNRESOLVED` — External OS/OEM overlay (`STAR PIC` / `WHAT'S THE MOOD`) — intentionally excluded
- `EXTERNAL_BLOCKED` — Requires external credentials, OAuth review, or paid SDK license

---

## Redesign & Feature Verification Table

| Module | Reference | Control / Redesign Change | Source Files | Backend / Persistence | Code Status | Device Visual & 2-Account Status |
|---|---|---|---|---|---|---|
| Floating Bottom Nav & Active Pill | R1–R5 | Redesigned `LiquidGlassDock` to clean charcoal (`#1A1F24`) / crisp white floating capsule (`v12.60.0`), widened active tab inner capsule pill in `IosNavIcon` (`alpha = 0.16f`, `14dp x 7dp`) | `ui/components/LiquidGlass.kt`, `ui/ShortsApp.kt` | Nav state | `REDESIGNED_V12_61` | Needs device screenshot |
| Chat `Draw anywhere` 5-Tool Canvas | R1, R3 | Full freehand overlay (`Pen`, `Arrow`, `Marker`, `Glow`, `Eraser`) + left thickness slider, Undo, Cancel, 8 color dots, `Save as sticker` (gallery PNG), magenta `Send` exporting transparent PNG | `ui/chat/ChatDrawAnywhereSheet.kt`, `ui/FlagshipChatComponents.kt` | Local PNG → preview/upload | `REDESIGNED_V12_61` | Needs device touch-draw check |
| Chat Send-with-Effect Picker & Gradient Bubbles | R3 | Composer magnifier button opens 4-effect picker (`[FX_HEARTS]`, `[FX_GIFT]`, `[FX_BLUE]`, `[FX_FIRE]`); bubbles render matching horizontal gradient + emoji badge + white text; tags stripped in previews | `ui/chat/ChatMessageEffectsSheet.kt`, `ui/FlagshipChatComponents.kt`, `ui/ChatUpgradesComponents.kt` | Firestore message text prefix | `REDESIGNED_V12_61` | Needs 2-account chat check |
| Dedicated In-App `Message {name}` Camera | R1 | CameraX overlay with `Create / Boomerang / Layout / Photo` modes, flash, front/back flip, 4-corner QR guide frame, real JPEG capture (falls back cleanly when `CAMERA` permission denied) | `ui/chat/MessageCameraScreen.kt`, `ui/FlagshipChatComponents.kt` | Local JPEG → preview/upload | `REDESIGNED_V12_61` | Needs physical camera check |
| Chat Media Picker `Cutouts` & `Music` Tabs | R1 | Added `Cutouts` & `Music` tabs (`Stickers \| Cutouts \| Music \| GIFs \| Emojis`) wired to real `CutoutStudio` modal (image picker → cutout PNG preview) and `AudioPickerSheet` (sends clickable spinning-vinyl `shared_audio` message) | `ui/SocialMediaPicker.kt`, `ui/FlagshipChatComponents.kt` | Firestore `shared_audio` / cutout PNG | `REDESIGNED_V12_61` | Needs device check |
| Story Viewers Live Search | R1 | Added search bar inside `StoryViewersBottomSheet` prefetching viewer profiles and filtering live by username/displayName | `ui/StoryViewer.kt` | Firestore `stories/{id}` + `users` | `REDESIGNED_V12_61` | Needs multi-viewer check |
| World Map 3-Way Layers (`Light / Dark / Satellite`) | R1 | Added Esri `World_Dark_Gray_Base` & `World_Dark_Gray_Reference` layers; top-bar toggle cycles **Light → Dark → Satellite** | `ui/World3DMapScreen.kt` | WebView Leaflet tiles | `REDESIGNED_V12_61` | Needs device map check |
| Comments Incremental Reply Pagination | R7 | Added `"View {n} previous replies"` pagination (initial 3, +5 per tap, then `"Hide replies"`) | `ui/ModernCommentBottomSheet.kt` | Firestore comments | `REDESIGNED_V12_61` | Needs thread check |
| Discover People Contacts Sync Consent | R1 | Added Contacts icon + explicit `READ_CONTACTS` consent `AlertDialog` before launching runtime permission | `ui/DiscoverPeopleScreen.kt` | Runtime permission | `REDESIGNED_V12_61` | Needs device permission check |
| Editor Aspect Ratio Labels | R5 | Aligned `AspectRatioPreset` labels to `Portrait (9:16)`, `Portrait`, `Square` | `ui/editor/EditorModels.kt` | Editor state | `REDESIGNED_V12_61` | Needs visual check |
| Collab Stacked Avatars | R1 | Dual overlapping avatars (25dp top-left + 25dp bottom-right with background ring) in post header | `ui/HomeFeedScreen.kt` | Post `collaborators` | `REDESIGNED_V12_60` | Needs device screenshot |
| Feed Interest Card | R1 | Inline `"Are you interested in this post?"` (`×`, `Not interested`, `Interested`) every 5th post | `ui/HomeFeedScreen.kt` | SharedPreferences + Firestore `feed_feedback` | `REDESIGNED_V12_60` | Needs device check |
| `"In this video"` Sheet | R1 | Replaced 3-chip overlay with full `ModalBottomSheet` listing creator, collaborators, and tagged handles with individual profile navigation | `ui/HomeFeedScreen.kt` | Post `collaborators` & tags | `REDESIGNED_V12_60` | Needs device check |
| Upload Bar below Stories | R5 | Mounted durable `"Posting to @handle..."` thin progress bar with Retry/Dismiss directly below `OriginalStoryTray` | `ui/HomeFeedScreen.kt` | `GlobalUploadManager` | `REDESIGNED_V12_60` | Needs device upload check |
| Long-Press Drag Quick Share | R2 | Added `onLongClick` to `InstagramShareButton` + horizontal drag-to-select hover magnification (`1.28x`) + floating `@handle` pill + haptic + centered `Sent` overlay | `ui/InstagramActionMicroAnimations.kt`, `ui/InstagramQuickActions.kt`, `ui/HomeFeedScreen.kt` | Firestore DM + share count | `REDESIGNED_V12_60` | Needs touch-drag check on device |
| Repost + Undo + Rotating Prompt | R1 | Wired `onShowRepostToast?.invoke { undoRepost }` in Home Feed + rotating prompt pill (`Drop an emoji…`, `Add a thought…`, `Tag a friend…`) | `ui/HomeFeedScreen.kt`, `ui/InstagramActionMicroAnimations.kt` | Firestore repost write/delete | `FIXED_V12_59` | Needs 2-account check |
| Real Saved Collections | R1 | Connected Home bookmark picker to `FlagshipFeaturesRepository.listenCollections` / `createCollection` + `savedPosts` | `ui/HomeFeedScreen.kt` | Firestore `saved_collections` / `savedPosts` | `FIXED_V12_59` | Needs device check |
| Comments: Dislike, Blue Send, Search, Optimistic `"Posting…"` | R1, R7 | Exclusive thumbs-down vs like (`CommentReactionRules`), clickable `Search · {topic}` (both `ModernCommentBottomSheet` & `VideoFeedScreen`), blue `#0095F6` up-arrow pill, optimistic `"Posting…"` row with failure toast | `ui/ModernCommentBottomSheet.kt`, `ui/VideoFeedScreen.kt`, `utils/CommentReactionRules.kt` | Firestore comments | `REDESIGNED_V12_60` | Needs 2-account real-time check |
| Story Viewer: Add Yours, Watch Full Reel, Mention, Timer Pause | R1, R2 | Wired `onAddYoursClick`, explicit `Watch full reel` pill, own-story `Mention` button + hidden mentions dialog, complete `sheetOpen` pause guard | `ui/StoryViewer.kt` | Firestore `hiddenMentionUsernames` | `FIXED_V12_59` | Needs 2-account check |
| Reels Friends Caught-Up | R1 | Redesigned `FriendsFeedEmptyState` to `"You're all caught up with reels your friends are into."` + `"See more reels"` button switching to `FOR_YOU` | `ui/VideoFeedScreen.kt` | `VideoViewModel` | `REDESIGNED_V12_60` | Needs device check |
| Reels Nearby Honesty | R1 | Replaced Toast-only `"Near You"` stub with `"Explore Nearby on Map"` → `world_map` | `ui/VideoFeedScreen.kt` | Nav route | `FIXED_V12_59` | Needs device check |
| Discover Bar | R1 | `"Search with AI"` placeholder + Saved bookmark icon opening `saved_posts` | `ui/DiscoverScreen.kt` | Nav route | `FIXED_V12_59` | Needs device check |
| Profile Tab & QR | R1, R4 | Renamed `Mentions` → `Tagged` (updated `AppCrashAuditTest`), added 5 QR gradient palettes + `Save QR code` gallery export | `ui/ProfileScreen.kt`, `app/src/test/java/com/example/AppCrashAuditTest.kt` | `QrCodeGenerator` | `FIXED_V12_59` | Needs device gallery save check |
| Notifications Headers | R3 | Aligned section headers to `Featured`, `Last 7 days`, `Older` in both Notification Center screens | `ui/NotificationCenterScreen.kt`, `ui/FlagshipNotificationCenter.kt` | Firestore notifications | `FIXED_V12_59` | Needs device check |
| Session-Revoked `"Error"` Modal | R6 | Replaced toast-only revoke response with centered `"Error"` modal prompting re-login | `ui/security/AccountSecurityScreen.kt` | `AccountSecurityViewModel` | `REDESIGNED_V12_60` | Needs 2-device revoke check |
| Notes `Map` Tile & Quick `👀` | R1 | Added `Map` tile + `New` badge in Notes tray + `👀` / `🥰` quick reactions | `ui/NotesComponents.kt` | Nav + Firestore notes | `FIXED_V12_59` | Needs 2-account check |
| Friend Map Onboarding & Privacy | R1 | `"See what everyone's up to"` onboarding, `"Who can see your location"` (default **`No one`**), approximate ~1.1km rounding, 24h auto-expiry, instant `Stop sharing` | `ui/World3DMapScreen.kt`, `utils/MapLocationPrivacy.kt` | Firestore user map prefs | `FIXED_V12_59` | Needs 2-device GPS check |
| Chat Unsend, Copy, Purple Waveform & Spinning Vinyl | R1, R3 | Renamed `"Delete for everyone"` → **`Unsend`**, `"Delete for me"` → **`Delete for you`**, added **Copy** action, purple `#8B5CF6` voice waveform, spinning vinyl `SharedTrackCard` | `ui/FlagshipChatComponents.kt`, `ui/SharedTrack.kt` | Firestore messages | `REDESIGNED_V12_60` | Needs 2-account check |
| Incoming Call Actions, Warning Banner & Post-Call Feedback | R4 | Notification **Answer/Decline** launching `CallActivity`, live `mediaError` hint banner, post-call **`Good` / `Not good`** dialog saved to `call_feedback` | `service/SocialIndiaMessagingService.kt`, `MainActivity.kt`, `ui/CallActivity.kt` | FCM + Firestore `call_feedback` | `FIXED_V12_59` | **Needs real 2-device call test** |
| Audio Mini-Player Trim Shortcut | R8 | Added scissors (`ContentCut`) trim icon inside `AudioMiniPlayer` | `ui/components/AudioPickerSheet.kt` | Audio picker state | `REDESIGNED_V12_60` | Needs device check |
| Gallery 4-Col + 13 Edit Sliders | R5 | `GridCells.Fixed(4)` + added `Lux`, `Structure`, `Color`, `Highlights`, `Shadows`, `Tilt Shift` to `ColorAdjustments`, `ColorMatrix`, and UI sheet | `ui/CustomGalleryScreen.kt`, `ui/editor/EditorModels.kt`, `ui/editor/EditorToolSheetsA.kt` | Editor state | `FIXED_V12_59` | Needs visual check |
| Reel Timeline Direct Lanes | R8 | Always-visible **`+ Add audio`** & **`+ Add text`** lane pills directly under clip strip | `ui/editor/EditorTimelineBar.kt` | Editor state | `REDESIGNED_V12_60` | Needs device check |
| Upload `MoreOptionsBottomSheet` Persistence | R5 | Hoisted `PostMoreOptionsState` end-to-end (`allowComments`, `allowReuse`, `visualSearch`, `highQualityUpload`, `saveCopyToDevice`, `aiGeneratedLabel`, `includeWatermark`, `postOnlyToProfile`, `hideShareCounts`, `altText`) | `ui/UploadScreen.kt`, `model/GlobalUploadManager.kt`, `worker/MediaUploadWorker.kt`, `repository/PostRepository.kt` | Firestore `posts` | `FIXED_V12_59` | Needs upload + Firestore check |
| Plus Honesty | R1 | Removed unimplemented claims (`48h stories`, `6 pinned posts`, `rewatch counts`) | `ui/HomeFeedScreen.kt`, `ui/VerificationBadge.kt` | `PlusStatus.kt` | `FIXED_V12_59` | Needs device check |
| Settings Search, Accessibility Persistence & Exact R1 Groups | R1 | Live search bar, persistent `AccessibilityPreferences` (`fontScale` + `highContrast`), exact R1 group titles (`Your account`, `Your app and media`, `Your insights and tools`, `How you use Social India`, `How others can interact with you`, `Who can see your content`, `What you see`, `More info and support`), dynamic version label | `ui/SettingsScreen.kt`, `utils/AccessibilityPreferences.kt`, `MyApplication.kt`, `MainActivity.kt`, `ui/theme/Theme.kt` | SharedPreferences + Firestore | `REDESIGNED_V12_60` | Needs device check |

---

## Remaining Features Still `MISSING` / `PARTIAL` (Next Iterations)
- **Chat multi-select checkbox delete mode with Undo** (R3)
- **`Draw anywhere` Hide-all toggle & live sticker insertion into sticker tray** (R1/R3 — currently saves PNG to gallery + sends PNG message)
- **Message Camera live Boomerang loop / Layout grid capture & QR auto-decode** (R1 — currently CameraX mode UI + QR guide frame + real JPEG capture)
- **Contacts sync phone-hash matching query** in Discover People (R1 — currently consent dialog + `READ_CONTACTS` runtime permission)
- **Social India Plus remaining 16 server/client-enforced entitlements** (only App Icon #16 is active)

## Externally Blocked / Unresolved
- **Render Token04 (`ZEGO_SERVER_SECRET`, `ZEGO_CALLBACK_SECRET`)**: Still `zegoTokenConfigured: false` on `/health`; app auto-works via encrypted CI `ZEGO_APP_ID` + `ZEGO_APP_SIGN`.
- **Spotify OAuth**, **Facebook/WhatsApp official linking APIs**, **Google Play Billing**, **ZEGO Effects AR SDK**: require external credentials/approvals.
- **`STAR PIC` / `WHAT'S THE MOOD` right-edge tab**: unresolved OS/third-party floating overlay outside the app.
