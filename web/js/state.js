import { APP_ICON_EDITIONS } from "./apk-modal.js";

export const SPOILER_PALETTE = "telegram"; // "telegram" | "rainbow" | "gold"

export const state = {
  route: "home", // home | reels | messages | discover | profile | wallet | store | world_map | daily_rewards | leaderboard | brand_collabs | ai_hub | admin_panel | templates | watch_party | cosmetics_store
  subRouteParam: "",
  drawer: null, // desktop secondary drawer: null | search | notifications
  overlayDepth: 0, // hides mobile bottom nav while modals/sheets/chat thread active
  theme: localStorage.getItem("si_theme") || "dark",
  dataSaver: localStorage.getItem("si_data_saver") === "1",
  feedMode: localStorage.getItem("si_feed_mode") || "FOR_YOU", // FOR_YOU | FOLLOWING | FAVORITES
  webIconId: localStorage.getItem("si_web_icon") || "classic",
  deferredInstallPrompt: null,
  showFeedMenu: false,

  firebaseUser: null,
  currentProfile: null,
  savedAccounts: (() => {
    try { return JSON.parse(localStorage.getItem("si_saved_accounts") || "[]"); } catch { return []; }
  })(),

  posts: [],
  postsLoaded: false,
  stories: [],
  storyIndexMap: new Map(), // ownerId -> { latestStoryAt, activeCount, closeFriendsOnly }
  storySeenMap: new Map(),  // ownerId -> lastSeenTimestamp
  activeLives: new Map(),   // ownerId -> liveSession
  suggestedUsers: [],
  notifications: [],
  chats: [],
  spinEnabled: true,

  wallet: {
    coins: 0,
    walletBalance: 0,
    pendingBalance: 0,
    streakDay: 0,
    lastCheckInDate: "",
    walletLocked: false,
    walletLockReason: "",
    isMonetized: false,
    monetizationStatus: "NOT_ELIGIBLE",
    withdrawals: []
  },

  followingSet: new Set(),
  savedSet: new Set(),
  repostedSet: new Map(), // postId -> thoughtNote
  unlockedExclusiveSet: new Set(),
  favoriteCreatorSet: new Set(
    (() => { try { return JSON.parse(localStorage.getItem("si_favorite_creators") || "[]"); } catch { return []; } })()
  ),
  hiddenPostIds: new Set(),
  mutedUserIds: new Set(),

  activeProfileUid: "",
  activeProfileTab: "posts",
  activeProfileUser: null,
  activeChatUid: "",
  reelsMuted: true,
  feedMuted: true,
  selectedReelId: "",
  carouselIndices: new Map(),
  aspectOverrides: new Map(), // postId -> "Original" | "4:5" | "1:1" | "16:9"
  scrollPositions: new Map(),
  renderedKey: "",
  handledDeepLink: false,

  apkInfo: {
    versionName: "12.57.0",
    versionCode: 184,
    fileSizeMb: 77.3,
    releaseDate: "2026-12-29",
    apkName: "SocialIndia-v12.57.0-code184.apk",
    downloadUrl: "https://github.com/abhinandanqe/Socialindia-/releases/download/v12.57.0-c184-b148/SocialIndia-v12.57.0-code184.apk",
    releasePageUrl: "https://github.com/abhinandanqe/Socialindia-/releases/tag/v12.57.0-c184-b148",
    popupBannerUrl: "",
    notes: "• Major Reels & App-Wide Crash Fix Release: eliminated per-recomposition Coil ImageLoader leaks (Comments & Replies GIF OOM / pthread_create crash), fixed NoSuchElementException on comment typing exit animation, fixed TrackRetention crash on released ExoPlayer, and fixed double CacheDataSource deadlock in MediaPreloadManager.\n• Hardened ExoPlayer pool & low-RAM stability: adaptive RAM-tier pool cap, atomic tracking, never pooling software-fallback/errored players, deferred error release outside onPlayerError, main-thread eviction, fresh MediaMetadataRetriever per candidate with safe Bitmap recycle, and Activity context leak fixes across VideoCacheManager & Downloads.\n• Fixed Android 14+ Call ForegroundServiceDidNotStartInTimeException, dispatched all ZEGO Live callbacks on the main thread with disposed guards, kept com.example.security.** in R8 release builds, and hardened CoWatchPartyOverlay playback.\n• Replaced unsafe Firestore getLong/getDouble casts across Live, Maps, Gifts, Chat & Inbox; fixed duplicate LazyColumn/LazyRow keys in HomeFeed, Comments, Share, Chat & Broadcasts; bounds-checked StoryViewer mutations, empty clipboard paste, Bitmap OOM downsampling, unsafe !! casts & unguarded startActivity calls.",
  }
};

export function getActiveBrandLogoUrl() {
  return APP_ICON_EDITIONS.find((e) => e.id === state.webIconId)?.src || "./assets/icon-classic.svg";
}

export function applyTheme(mode) {
  state.theme = mode === "light" ? "light" : "dark";
  document.body.classList.toggle("theme-light", state.theme === "light");
  document.body.classList.toggle("route-fullscreen", ["reels", "world_map"].includes(state.route) || (state.route === "messages" && Boolean(state.activeChatUid)));
  localStorage.setItem("si_theme", state.theme);
  const meta = document.getElementById("siThemeColorMeta");
  if (meta) {
    meta.setAttribute("content", state.route === "reels" ? "#0C1014" : (state.theme === "light" ? "#FFFFFF" : "#0D0D11"));
  }
}

export function isReducedMotion() {
  return typeof window !== "undefined" &&
    window.matchMedia &&
    window.matchMedia("(prefers-reduced-motion: reduce)").matches;
}

export function hasActiveUnseenStory(userId) {
  if (!userId) return { hasStory: false, seen: false, closeFriends: false, isLive: false };
  const isLive = state.activeLives.has(userId);
  const idx = state.storyIndexMap.get(userId);
  const group = state.stories.find((g) => g.user?.id === userId);
  const now = Date.now();
  const latestFromIndex = idx && idx.activeCount > 0 && (now - idx.latestStoryAt) < 24 * 60 * 60 * 1000
    ? idx.latestStoryAt
    : 0;
  const latestFromGroup = group?.items?.length
    ? Math.max(...group.items.map((it) => it.timestampMs || 0))
    : 0;
  const latestAt = Math.max(latestFromIndex, latestFromGroup);
  if (latestAt <= 0 && !group?.items?.length && !isLive) {
    return { hasStory: false, seen: false, closeFriends: false, isLive: false };
  }
  const seenAt = state.storySeenMap.get(userId) || 0;
  const allViewedInGroup = group?.items?.length && state.firebaseUser?.uid
    ? group.items.every((it) => Array.isArray(it.viewers) && it.viewers.includes(state.firebaseUser.uid))
    : false;
  const seen = (seenAt > 0 && latestAt > 0 && seenAt >= latestAt) || allViewedInGroup;
  return {
    hasStory: Boolean(latestAt > 0 || group?.items?.length),
    seen: Boolean(seen),
    closeFriends: Boolean(idx?.closeFriendsOnly),
    isLive
  };
}
