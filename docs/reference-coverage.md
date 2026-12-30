# Social India — Reference Coverage Matrix

> Source of truth: actual Social India Android codebase (`app/src/main/java/com/example/`) audited against master specification Sections **02–19** and test scenarios **T01–T17**.
> Privacy notice: No reference recordings, personal handles, messages, QR payloads, songs, ads, counters, or external URLs are copied into this file or into source/test fixtures.

**Status legend:**
- `IMPLEMENTED` — Existing working implementation verified in codebase
- `FIXED_V12_59` — Implemented or fixed during the v12.59.0 pass (will be updated with exact evidence after verification)
- `PARTIAL` — Exists partially; specific gap noted
- `MISSING` — Not yet implemented in codebase
- `BROKEN` — Exists in UI but dead/disconnected/toast-only
- `UNRESOLVED` — Ambiguous visual item (likely OS / third-party overlay)
- `EXTERNAL_BLOCKED` — Requires external credentials, OAuth app approval, or store billing configuration

---

## Sections 02–19 Coverage Matrix

| Section | Item / Control / Gesture | Role / Audience | Entry Point | Expected Result | Data Write / Read | Failure / Undo | Source Files | Test ID | Status |
|---|---|---|---|---|---|---|---|---|---|
| 02 | Feed dropdown (`For You` / `Following` / `Favorites`) | Signed-in | Home header dropdown | Switches feed filter with active check | Local state + Firestore queries | Reset to `For You` | `ui/HomeFeedScreen.kt` | T01 | IMPLEMENTED |
| 02 | Story tray + upload progress ring | Signed-in | Home top tray | Live/close-friends/unseen/seen sorting & progress ring | Firestore stories + `GlobalUploadManager` | Retry/dismiss on fail | `ui/OriginalStoryTray.kt` | T05 | IMPLEMENTED |
| 02 | Floating capsule bottom nav | Signed-in | Global shell | Rounded pill dock (`Home`, `Reels`, `Messages`, `Search`, `Profile`) | Nav state | Low-RAM fallback | `ui/ShortsApp.kt`, `ui/components/LiquidGlass.kt` | T01 | IMPLEMENTED |
| 02 | Header scrim + scroll hide | Signed-in | Home top bar | Gradient scrim + hairline refraction | Scroll state | Always readable light/dark | `ui/HomeFeedScreen.kt`, `ui/components/LiquidGlass.kt` | T01 | IMPLEMENTED |
| 02 | Collab stacked avatars | Viewer | Post card header | Overlapping dual avatars for collabs | Post `collaborators` | Fallback single avatar | `ui/HomeFeedScreen.kt` | T01 | PARTIAL |
| 02 | Carousel `1/N` badge & animated dots | Viewer | Multi-media post | Page badge + expanding pill dots | Pager state | Safe clamp | `ui/HomeFeedScreen.kt` | T01 | IMPLEMENTED |
| 02 | Post metadata / `"In this video"` tags sheet | Viewer | Post media tag icon | Inline `@taggedName` chips work; modal tags sheet remains next slice | Post `taggedUsers` | Empty guard | `ui/HomeFeedScreen.kt` | T01 | PARTIAL |
| 02 | Unreachable hardcoded merch popover | Viewer | Dead code | Removed hardcoded merch stub (`₹999`) | None | N/A | `ui/HomeFeedScreen.kt` | T01 | FIXED_V12_59 |
| 02 | Inline `"Are you interested in this post?"` card | Viewer | Feed stream | Dismiss (`×`), `Not interested`, `Interested` persisted | SharedPreferences + optional Firestore signal | Reversible dismiss | `ui/HomeFeedScreen.kt` | T01 | MISSING |
| 02 | Suggested reels horizontal carousel | Viewer | Feed stream | Inline horizontal reel suggestions | Existing feed videos | Hidden if empty | `ui/HomeFeedScreen.kt` | T01 | MISSING |
| 02 | Double-tap heart pop animation | Viewer | Feed media | Gradient heart bursts at tap point | Likes toggle | Optimistic rollback | `ui/HomeFeedScreen.kt`, `ui/FlagshipLikeSystem.kt` | T01 | IMPLEMENTED |
| 02 | Global feed audio mute/unmute | Viewer | Home & Reels | Shared `isSoundEnabled` across feeds | `GlobalFeedAudioState` | Audio focus safe | `utils/GlobalFeedAudioState.kt` | T01 | IMPLEMENTED |
| 03 | Repost + floating `Reposted \| Undo` snackbar | Signed-in | Home & Reels repost | Wired `onShowRepostToast?.invoke { undoRepost }` in HomeFeedScreen + rotating prompt in `RepostFloatingPill` | Repost Firestore write/delete | Undo deletes repost | `ui/HomeFeedScreen.kt`, `ui/VideoFeedScreen.kt`, `ui/InstagramActionMicroAnimations.kt` | T02 | FIXED_V12_59 |
| 03 | Hold paper-plane quick-send capsule + haptic + centered `Sent` | Signed-in | Share button | Added haptic feedback (respecting `AccessibilityPreferences`) & centered `Sent` overlay in `QuickShareBar` (long-press radial fan remains optional polish) | DM send via Firestore | Error toast on send fail | `ui/InstagramActionMicroAnimations.kt`, `ui/InstagramQuickActions.kt` | T03 | FIXED_V12_59 (tap) / PARTIAL (radial hold) |
| 03 | Bookmark `"Saved to All Posts"` + `"Create Collection"` | Signed-in | Home bookmark picker | Connected to real `FlagshipFeaturesRepository.listenCollections` / `createCollection` + `savedPosts` | Firestore saved collections | Error safe | `ui/HomeFeedScreen.kt`, `ui/SavedCollectionsScreen.kt`, `ui/ReelsBottomSheet.kt` | T02 | FIXED_V12_59 |
| 04 | Light & dark comment sheet variants | Viewer | Comments sheet | Adapts to `rememberSocialSheetPalette()` | Theme pref | Safe defaults | `ui/ModernCommentBottomSheet.kt`, `ui/components/SocialSheetTheme.kt` | T04 | IMPLEMENTED |
| 04 | Thumbs-down exclusive reaction vs heart like | Signed-in | Comment row | Exclusive like/dislike toggle via `CommentReactionRules` | Local + Firestore like rollback | Revert on write fail | `ui/ModernCommentBottomSheet.kt`, `utils/CommentReactionRules.kt` | T04 | FIXED_V12_59 |
| 04 | Pinned comment + creator-approved heart | Creator / Viewer | Comments sheet | Pinned comment first; author mini-avatar heart badge | Firestore `isPinned` / `likedByAuthor` | Safe fallback | `ui/ModernCommentBottomSheet.kt` | T04 | IMPLEMENTED |
| 04 | Clickable `Search · {topic}` row | Viewer | Comments sheet header | Derived from caption hashtag/title, opens `search` route | Nav to search | Hidden if blank | `ui/ModernCommentBottomSheet.kt` | T04 | FIXED_V12_59 |
| 04 | Nested replies `"View {n} previous/more replies"` | Viewer | Comment thread | Expands replies + `"Hide replies"` (incremental previous pagination remains) | Firestore replies | Empty guard | `ui/ModernCommentBottomSheet.kt` | T04 | PARTIAL |
| 04 | Fixed emoji strip `❤️ 🙌 🔥 👏 😢 😍 😮 😂` | Signed-in | Comment composer | Animated pop + quick insert/send | Comment composer | Safe send guard | `ui/ModernCommentBottomSheet.kt` | T04 | IMPLEMENTED |
| 04 | Blue up-arrow send pill | Signed-in | Comment composer | Circular blue `#0095F6` up-arrow pill | `canSend` state | Disabled when blank | `ui/ModernCommentBottomSheet.kt` | T04 | FIXED_V12_59 |
| 04 | Optimistic `"Posting…"` indicator | Signed-in | Comment list | Pending row indicator remains next slice | Local pending list + Firestore | Shows retry/error on fail | `ui/ModernCommentBottomSheet.kt` | T04 | MISSING |
| 04 | Edit comment & inline translation | Author / Viewer | Comment overflow | Edit dialog + `"See translation"` | Firestore / GeminiService | Error toast | `ui/ModernCommentBottomSheet.kt` | T04 | IMPLEMENTED |
| 05 | Own story bar (`Activity`, `Highlight`, `Send`, `Mention`, `More`) | Owner | Own story viewer | Added `Mention` button + hidden mentions dialog persisting `hiddenMentionUsernames` (external Facebook API not linked) | Firestore story mentions | Safe guard | `ui/StoryViewer.kt` | T05 | FIXED_V12_59 |
| 05 | Add Yours sticker tap action | Viewer | Story sticker | Wired `onAddYoursClick` opening Add Yours dialog routing to `upload` | Local dialog + nav | Safe guard | `ui/StoryViewer.kt`, `ui/StoryStickersOverlay.kt` | T05 | FIXED_V12_59 |
| 05 | Explicit `"Watch full reel"` pill CTA | Viewer | Reposted reel in story | Explicit pill label + opens full reel player | Nav to reel ID | Error guard | `ui/StoryViewer.kt` | T05 | FIXED_V12_59 |
| 05 | 3D perspective swipe + complete timer pause | Viewer | Story pager | Expanded `sheetOpen` guard to ALL story dialogs/sheets | Local `sheetOpen` guard | Safe index bounds | `ui/StoryViewer.kt` | T05 | FIXED_V12_59 |
| 06 | Reels dropdown + `"Near You"` honesty | Viewer | Reels top header | Replaced Toast-only stub with honest `"Explore Nearby on Map"` routing to `world_map` | Nav to `world_map` | No fake toast stub | `ui/VideoFeedScreen.kt` | T06 | FIXED_V12_59 |
| 06 | Friends feed `"You're all caught up"` state | Viewer | End of Friends reels | Shows caught-up UI + `"See more reels"` action | Friends feed state | Switches to `For You` | `ui/VideoFeedScreen.kt` | T06 | MISSING |
| 06 | Discover `"Search with AI"` + Saved bookmark icon | Viewer | Discover top bar | Updated placeholder to `"Search with AI"`; replaced `Category` icon with Saved bookmark opening `saved_posts` | Nav routes | Safe fallback | `ui/DiscoverScreen.kt` | T06 | FIXED_V12_59 |
| 06 | 3-column Explore/Search staggered grid | Viewer | Discover / Search | Fixed 3-col grid | Firestore media | Empty guard | `ui/DiscoverScreen.kt`, `ui/FlagshipSearchScreen.kt` | T06 | IMPLEMENTED |
| 07 | Profile sticky tabs (`Posts`/`Reels`/`Reposts`/`Tagged`/`Collabs`) | Viewer | Profile screen | Renamed `Mentions` tab label to `Tagged` | Profile queries | Empty states | `ui/ProfileScreen.kt` | T07 | FIXED_V12_59 |
| 07 | Profile QR 5 palettes + `Save QR` button | Owner / Viewer | Profile QR dialog | Added 5 gradient palettes + `Save QR code` calling `QrCodeGenerator.saveQrBitmapToGallery()` | Gallery save | Permission/IO guard | `ui/ProfileScreen.kt`, `utils/QrCodeGenerator.kt` | T07 | FIXED_V12_59 |
| 07 | Discover people + Contacts sync consent | Signed-in | Discover people | Contacts sync requires explicit user consent + `READ_CONTACTS` | Runtime permission | Safe decline path | `ui/DiscoverPeopleScreen.kt` | T07 | MISSING |
| 07 | Follow state machine (`Follow`/`Requested`/`Following`/`Follow Back`) | Signed-in | Profile / lists | Optimistic transitions + reverse-follow check | Firestore follow docs | Rollback on error | `ui/DiscoverPeopleComponents.kt` | T07 | PARTIAL |
| 08 | Grouped Notifications (`Featured`, `Last 7 days`, `Older`) | Signed-in | Notification Center | Aligned headers in both `NotificationCenterScreen` & `FlagshipNotificationCenter` | Firestore notifications | Empty guard | `ui/NotificationCenterScreen.kt`, `ui/FlagshipNotificationCenter.kt` | T08 | FIXED_V12_59 |
| 08 | Unfamiliar login alert card + active session revoked modal | Signed-in | Notification / Security | Centered `"Error"` dialog prompting re-login on revoked session | `AccountSecurityViewModel` | Safe sign-out path | `ui/security/AccountSecurityScreen.kt`, `security/AccountSecurityViewModel.kt` | T08 | MISSING |
| 09 | Inbox `Your note` + `Map` tile + `New` badge | Signed-in | Inbox notes tray | Added `Map` tile with `New` badge opening `world_map` | Nav route | Safe fallback | `ui/NotesComponents.kt` | T09 | FIXED_V12_59 |
| 09 | Notes music composer + dismissible Spotify info banner | Signed-in | Note composer | Trimmer works; Spotify OAuth not connected | External OAuth | Never fakes Spotify login | `ui/NotesComponents.kt` | T09 | EXTERNAL_BLOCKED / PARTIAL |
| 09 | Note reply quick `👀` reaction + burst + heart | Signed-in | Friend note viewer | Added `👀` and `🥰` to quick reply emoji row | Firestore reactions + DM | Rollback on fail | `ui/NotesComponents.kt` | T09 | FIXED_V12_59 |
| 09 | `STAR PIC` / `WHAT'S THE MOOD` right-edge tab | N/A | Seen in R1 02:20 / R3 00:44 | Likely OEM/third-party Android floating overlay outside app | None | Do NOT invent feature | N/A | N/A | UNRESOLVED |
| 10 | Friend Map Dark / Light / Satellite toggle | Signed-in | Map controls | Satellite / Light Street toggle exists (Dark tile variant remains) | Local state | Offline Leaflet bundled | `ui/World3DMapScreen.kt` | T10 | PARTIAL |
| 10 | Map onboarding + `"Who can see your location"` (default `No one`) + approx + 24h expiry + `Stop sharing` | Signed-in | World Map | Onboarding dialog, privacy selector defaulting to `No one`, approximate ~1.1km rounding, 24h TTL filtering, instant `Stop sharing` | `MapLocationPrivacy` + Firestore user map prefs | Instant stop sharing | `ui/World3DMapScreen.kt`, `utils/MapLocationPrivacy.kt` | T10 | FIXED_V12_59 |
| 11 | Chat long-press `Copy` action | Participant | Chat thread | Added `Copy` clipboard button in long-press menu (checkbox multi-select delete remains) | ClipboardManager | Toast confirmed | `ui/FlagshipChatComponents.kt` | T11 | FIXED_V12_59 (Copy) / PARTIAL (multi-select) |
| 11 | Chat magnifier Send-with-Effect (`Hearts`, `Gift`, `Blue`, `Fire`) | Participant | Chat composer | Picks effect metadata rendered on message arrival | Firestore message `effect` | Graceful fallback | `ui/FlagshipChatComponents.kt` | T11 | MISSING |
| 11 | Purple voice note waveform + spinning vinyl music bubble | Participant | Chat bubbles | Purple `#8B5CF6` recording bars; animated spinning vinyl `SharedTrackCard` | Local UI anim | Safe cleanup | `ui/FlagshipChatComponents.kt`, `ui/SharedTrack.kt` | T11 | FIXED_V12_59 |
| 11 | Gift Box coin claim honesty | Participant | Chat gift bubble | Honest server-verification status copy (no fake local credit) | Server `/api/wallet` | Server-verified only | `ui/FlagshipChatComponents.kt` | T11 | PARTIAL |
| 11 | Chat `Draw anywhere` canvas + `Save as sticker` / `Hide all` | Participant | Chat composer | Freehand 5-tool overlay anchored to chat | Local/Firestore media | Needs full canvas slice | `ui/FlagshipChatComponents.kt` | T11 | MISSING |
| 11 | Sticker panel `Cutouts` & `Music` tabs | Participant | Media picker | Tabs inside chat sticker sheet | `CutoutStudio` / audio catalog | Safe fallback | `ui/SocialMediaPicker.kt` | T11 | PARTIAL |
| 12 | Dedicated `Message {name}` in-app camera (Create/Boomerang/Layout/QR) | Participant | Chat camera button | Replaces system camera intent with custom camera | CameraX | Permission fallback | `ui/FlagshipChatComponents.kt` | T12 | MISSING |
| 12 | Per-chat Mute / Read Receipts / Create Group from DM | Participant | Chat details | Unified Chat Details rows wired to Firestore | Firestore peer prefs | Sync errors toasted | `ui/FlagshipChatComponents.kt`, `ui/DirectInbox.kt` | T12 | PARTIAL |
| 13 | Incoming call notification `Answer` / `Decline` buttons | Callee | System FCM notification | Action buttons + direct `CallActivity` deep link + `ACTION_DECLINE_INCOMING_CALL` handler | FCM `data` + `PendingIntent` | Fallback safely | `service/SocialIndiaMessagingService.kt`, `MainActivity.kt` | T13 | FIXED_V12_59 |
| 13 | `"Your audio/video may not be working"` banner + post-call `Good` / `Not good` feedback | Caller / Callee | Call screen / post-call | Live `mediaError` banner + post-call quality rating dialog saved to `call_feedback` | Firestore `call_feedback` | Safe dismiss | `ui/CallActivity.kt` | T13 | FIXED_V12_59 |
| 13 | Video call live effects / touch up / backgrounds + Blend row | Caller / Callee | Call screen | ZEGO effects & AR assets | ZEGO Effects SDK | External license needed | `calls/CallUiScreens.kt` | T13 | EXTERNAL_BLOCKED / MISSING |
| 13 | Server Token04 (`ZEGO_SERVER_SECRET` / `ZEGO_CALLBACK_SECRET`) | All callers/hosts | Render backend `/health` | Auto-upgrades from AppSign to Token04 once set | Render env vars | Dual-mode AppSign works now | `functions/server.js`, `utils/SocialIndiaZegoTokenService.kt` | T13 | EXTERNAL_BLOCKED |
| 14 | Audio picker `Featured` carousel + trim scissors icon on mini-player | Creator | Audio picker | Featured row + trim shortcut | Audio catalog | Safe fallback | `ui/components/AudioPickerSheet.kt` | T14 | PARTIAL |
| 14 | Sound details page + QR | Viewer / Creator | Audio details | Trending tag, Save, video grid | Firestore audio docs | Empty guard | `ui/AudioDetailsScreen.kt`, `ui/MusicExploreBottomSheet.kt` | T14 | IMPLEMENTED |
| 15 | Gallery `4-col grid` + 6 missing Edit sliders (`Lux`, `Structure`, `Color`, `Highlights`, `Shadows`, `Tilt Shift`) | Creator | Creation gallery & editor | Switched gallery to `GridCells.Fixed(4)`; added 6 sliders to `ColorAdjustments`, `ColorMatrix`, and `EditorToolSheetsA` | `EditorModels.kt` / canvas preview | Reset restores defaults | `ui/CustomGalleryScreen.kt`, `ui/editor/EditorModels.kt`, `ui/editor/EditorToolSheetsA.kt` | T15 | FIXED_V12_59 |
| 16 | Reel timeline `Add audio` / `Add text` direct lane buttons | Creator | Reel timeline editor | Direct lane actions on multitrack bar | Editor state | Undo/Redo safe | `ui/editor/EditorTimelineBar.kt`, `ui/editor/InstagramProEditorScreen.kt` | T16 | PARTIAL |
| 16 | `"Try Edits"` external app handoff | Creator | Reel editor top bar | External Meta Edits app handoff | Intent check | Optional external app | `ui/editor/InstagramProEditorScreen.kt` | T16 | EXTERNAL_BLOCKED |
| 17 | `MoreOptionsBottomSheet` real persisted state + `Post only to profile` + `Hide share counts` + `Alt text` | Creator | Upload final post form | Hoisted `PostMoreOptionsState` passed end-to-end through `GlobalUploadManager` → `MediaUploadWorker` → `PostRepository` | Firestore post fields | Zero silent drops | `ui/UploadScreen.kt`, `model/GlobalUploadManager.kt`, `worker/MediaUploadWorker.kt`, `repository/PostRepository.kt` | T17 | FIXED_V12_59 |
| 17 | Upload progress bar below Stories tray | Creator | Home feed | Inline durable upload bar with Retry/Dismiss | `GlobalUploadManager` | Retry keeps draft | `ui/HomeFeedScreen.kt`, `ui/InstagramUploadBanner.kt` | T17 | PARTIAL |
| 17 | External WhatsApp / Facebook official cross-posting APIs | Creator | Share / Upload | System share sheet handoff works; official API linking blocked | Android Intent | No fake linked toggle | `ui/UploadScreen.kt` | T17 | EXTERNAL_BLOCKED |
| 18 | Social India Plus honesty & real enforcement (App Icon #16 + real copy alignment) | Subscriber | Plus modal & Gold badge | Removed unimplemented `48h stories`, `6 pinned posts`, `rewatch counts` claims; honestly aligned perks + coming-soon note | `PlusStatus.kt`, `AppIconCustomizer.kt` | Never mislead users | `ui/HomeFeedScreen.kt`, `ui/VerificationBadge.kt` | T17 | FIXED_V12_59 |
| 18 | Google Play Billing real subscriptions | Subscriber | Subscription screen | Currently uses unified QR+UTR manual verification (`"Social India verifying"`) | Firestore + Render wallet server | Play Billing not configured | `ui/SubscriptionActivity.kt` | T17 | EXTERNAL_BLOCKED |
| 19 | Settings live Search Bar | Signed-in | Settings screen | Live `OutlinedTextField` filtering 32 settings actions instantly | Local filter query | Clear resets list | `ui/SettingsScreen.kt` | T17 | FIXED_V12_59 |
| 19 | Settings `Accessibility Options` persistence (High Contrast, Large Text, Haptics) | Signed-in | Settings dialog | `AccessibilityPreferences` persisted in SharedPreferences + Firestore; `fontScale` & `highContrast` applied app-wide in `MainActivity`/`Theme.kt` | `AccessibilityPreferences` + Firestore | Actually persists | `utils/AccessibilityPreferences.kt`, `MyApplication.kt`, `MainActivity.kt`, `ui/theme/Theme.kt`, `ui/SettingsScreen.kt` | T17 | FIXED_V12_59 |
| 19 | Exact Instagram-style settings section grouping | Signed-in | Settings screen | Custom groupings remain (`Search` now finds all rows) | Local UI layout | Zero broken routes | `ui/SettingsScreen.kt` | T17 | PARTIAL |

---

## Test Scenarios (T01–T17) Mapping
| Test ID | Scope | Local Unit / Compile Verification | Device / 2-Account Verification Needed |
|---|---|---|---|
| T01 | Home feed, interest card, tag sheet, sound toggle | Kotlin compile + unit logic tests | Scroll smoothness & video autoplay on device |
| T02 | Repost Undo pill & real collection save | Kotlin compile + logic test | Visual pill animation & Firestore round-trip |
| T03 | Hold quick-send capsule + haptic + Sent | Kotlin compile | Physical touch hold + haptic feel on device |
| T04 | Comments dislike exclusive, Search row, blue send arrow, optimistic `Posting…` | Unit test for reaction exclusivity | Two-account real-time reply & author heart |
| T05 | Own story bar, Add Yours tap, Watch full reel, timer pause | Kotlin compile | Hold-to-pause & cross-account mention story |
| T06 | Reels Friends caught-up, Discover Search with AI & Saved icon | Kotlin compile | Feed pagination & saved screen nav |
| T07 | Profile Tagged tab, QR 5 palettes & Save QR | Kotlin compile | Gallery write permission + real QR scan |
| T08 | Grouped notifications & session-revoked dialog | Kotlin compile + grouping unit test | Two-device session revoke trigger |
| T09 | Notes Map tile, New badge, eyes quick reaction | Kotlin compile | Cross-account note reply delivery |
| T10 | Friend Map onboarding, visibility default `No one`, approx fuzzing, 24h TTL | Unit test for visibility/fuzzing/expiry | Two-device GPS & WebView Esri tiles |
| T11 | Chat Copy, Unsend/multi-select delete, effects, purple waveform, vinyl card | Kotlin compile | Two-account real-time message effects |
| T12 | Chat details / privacy prefs | Kotlin compile | Two-account read receipt sync |
| T13 | Call notification Answer/Decline, audio warning banner, post-call feedback | Kotlin compile | **Real 2-device audio/video ZEGO call test** |
| T14 | Audio picker featured carousel & trim icon | Kotlin compile | Audio playback & trim feel |
| T15 | 4-col gallery + 13 Edit sliders | Unit test for EditorParams defaults/reset | Preview color filter visual check |
| T16 | Reel timeline lane actions | Kotlin compile | Video export & frame smoothness |
| T17 | Upload MoreOptions persistence, Settings search, Accessibility prefs, Plus honesty | Unit test for UploadOptions & AccessibilityPrefs | End-to-end upload + Firestore field inspection |

---

## Externally Blocked Items (Cannot Be Completed Purely in App Code)
1. **Render Server Token04 (`ZEGO_SERVER_SECRET`, `ZEGO_CALLBACK_SECRET`)**: Currently `/health` reports `"zegoTokenConfigured": false`. App works immediately via encrypted CI `ZEGO_APP_ID` + `ZEGO_APP_SIGN` and auto-upgrades to Token04 once those two secrets are added in Render Environment.
2. **Spotify OAuth Linking**: Requires registered Spotify Developer app, client ID, redirect URI, and OAuth review. Banner is dismissible & honest (no fake link).
3. **Official Facebook / WhatsApp Cross-Post APIs**: Requires Meta app review & OAuth tokens. App uses honest Android system share intents instead.
4. **Google Play Billing Subscriptions**: Requires Play Console merchant account & SKU configuration. App uses unified QR+UTR manual verification (`"Social India verifying"`).
5. **ZEGO Effects AI AR Pack**: Requires paid ZEGO Effects license & model bundle.
6. **Unresolved Right-Edge Tab (`STAR PIC` / `WHAT'S THE MOOD`)**: Seen in reference recordings as an OS/third-party floating overlay outside the app — intentionally NOT built into Social India.
