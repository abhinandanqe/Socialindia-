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
    versionName: "12.70.0",
    versionCode: 197,
    fileSizeMb: 77.85,
    releaseDate: "2027-01-01",
    apkSha256: "6904bf8fbbe116b23d988e596c344978c6727971b73b2f5f41d920c8f4877029",
    apkName: "SocialIndia-v12.70.0-code197.apk",
    downloadUrl: "https://github.com/abhinandanqe/Socialindia-/releases/download/v12.70.0-c197-b168/SocialIndia-v12.70.0-code197.apk",
    releasePageUrl: "https://github.com/abhinandanqe/Socialindia-/releases/tag/v12.70.0-c197-b168",
    popupBannerUrl: "",
    notes: "• Fixed main-thread PERMISSION_DENIED crash in Wallet & Admin Payouts (replaced unsafe Compose rememberCoroutineScope.async calls with supervisorScope + per-query safeFirestoreOrNull error isolation).\n• Added live FirebaseAuth UID verification guard on Wallet queries, listeners & Save Payout Method so stale or signed-out UIDs never trigger uncaught PERMISSION_DENIED crashes.\n• All Wallet, UPI, Gifts, Rewards & Commerce & Live Pro 20 features stay active.",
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
