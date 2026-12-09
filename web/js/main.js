import {
  subscribeAuth,
  checkUsernameAvailable,
  loginWithEmailOrUsername,
  signUpAccount,
  loginWithGoogle,
  resetPassword,
  logoutAccount,
  subscribePublicPosts,
  subscribeActiveStories,
  markStoryViewed,
  fetchSuggestedUsers,
  searchUsersLive,
  toggleLikePost,
  deleteOwnPost,
  fetchSavedPostIds,
  toggleSavePost,
  subscribePostComments,
  addPostComment,
  fetchFollowingSet,
  toggleFollowUser,
  subscribeNotifications,
  markAllNotificationsRead,
  subscribeAllChats,
  sendChatMessage,
  uploadMediaBlob,
  updateMyProfile,
  getUserProfile,
  subscribeMyWallet,
  claimDailyCheckInWeb,
  submitWithdrawalWeb,
  DAILY_STREAK_REWARDS,
  todayDateKey,
  fetchLatestApkRelease,
  timeAgo,
  formatCompactCount
} from "./api.js";
import {
  avatarFallbackDataUri,
  getFallbackImageUrls,
  getVideoPreviewEmbedUrl
} from "./media.js";
import {
  ensureSvgFilterFor,
  createVignetteStyle
} from "./filters.js";
import {
  APP_ICON_EDITIONS,
  escapeHtml,
  renderApkDownloadModalContent
} from "./apk-modal.js";
import { openCreateModal } from "./create-modal.js";

const ICONS = {
  home: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><path d="M3 10.5L12 3l9 7.5V21a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z"/></svg>`,
  homeActive: `<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor"><path d="M22 23h-6.001a1 1 0 0 1-1-1v-5.455a2.997 2.997 0 1 0-5.993 0V22a1 1 0 0 1-1 1H2a1 1 0 0 1-1-1V11.543a1.002 1.002 0 0 1 .31-.724l10-9.543a1.001 1.001 0 0 1 1.38 0l10 9.543a1.002 1.002 0 0 1 .31.724V22a1 1 0 0 1-1 1Z"/></svg>`,
  search: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>`,
  explore: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="9"/><polygon points="10 10 15.5 8.5 14 14 8.5 15.5 10 10"/></svg>`,
  reels: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="3" width="18" height="18" rx="4"/><path d="M3 8h18M8 3l2 5M14 3l2 5"/><polygon points="10 11 16 14.5 10 18" fill="currentColor" stroke="none"/></svg>`,
  messages: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><path d="M21 11.5a8.5 8.5 0 0 1-12.5 7.5L3 20.5l1.6-4.7A8.5 8.5 0 1 1 21 11.5z"/><path d="m8.5 12.5 2.3-2.3 2.4 2.4 2.3-2.3"/></svg>`,
  notifications: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z"/></svg>`,
  heartFilled: `<svg viewBox="0 0 24 24" width="24" height="24" fill="#ff3040"><path d="M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z"/></svg>`,
  create: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="3" width="18" height="18" rx="5"/><path d="M12 8v8M8 12h8"/></svg>`,
  wallet: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><rect x="2" y="5" width="20" height="14" rx="3"/><path d="M16 12h4"/><circle cx="16" cy="12" r="1.2" fill="currentColor"/></svg>`,
  apk: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 3v12m0 0-4-4m4 4 4-4"/><path d="M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"/></svg>`,
  comment: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><path d="M20.656 17.008a9.993 9.993 0 1 0-3.59 3.615L22 22Z"/></svg>`,
  share: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><line x1="22" y1="3" x2="9.2" y2="10"/><polygon points="11.7 20.3 22 3 2 3 9.2 10.1 11.7 20.3"/></svg>`,
  bookmark: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><polygon points="20 21 12 13.44 4 21 4 3 20 3 20 21"/></svg>`,
  bookmarkFilled: `<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor"><polygon points="20 21 12 13.44 4 21 4 3 20 3 20 21"/></svg>`,
  verified: `<svg viewBox="0 0 40 40" width="14" height="14"><path fill="#0095F6" d="M19.998 3.094 14.638 0l-2.972 5.15H5.432v6.354L0 14.64 3.094 20 0 25.359l5.432 3.137v5.905h5.975L14.638 40l5.36-3.094L25.358 40l3.232-5.6h6.162v-6.01L40 25.359 36.905 20 40 14.641l-5.248-3.03v-6.46h-6.419L25.358 0l-5.36 3.094Zm7.415 11.225 2.254 2.287-11.43 11.5-6.835-6.93 2.244-2.258 4.587 4.581 9.18-9.18Z"/></svg>`,
  theme: `<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41"/></svg>`
};

const state = {
  route: "home", // home | explore | reels | messages | wallet | profile
  drawer: null, // null | search | notifications
  theme: localStorage.getItem("si_theme") || "dark",
  webIconId: localStorage.getItem("si_web_icon") || "classic",
  deferredInstallPrompt: null,
  firebaseUser: null,
  currentProfile: null,
  posts: [],
  postsLoaded: false,
  stories: [],
  suggestedUsers: [],
  notifications: [],
  chats: [],
  wallet: { coins: 0, walletBalance: 0, streakDay: 0, lastCheckInDate: "", walletLocked: false, walletLockReason: "", withdrawals: [] },
  followingSet: new Set(),
  savedSet: new Set(),
  activeProfileUid: "",
  activeProfileTab: "posts",
  activeProfileUser: null,
  activeChatUid: "",
  reelsMuted: true,
  carouselIndices: new Map(),
  renderedKey: "",
  handledDeepLink: false,
  apkInfo: {
    versionName: "11.9.2",
    versionCode: 123,
    fileSizeMb: 92.10,
    releaseDate: "2026-12-09",
    apkName: "SocialIndia-v11.9.2-code123.apk",
    downloadUrl: "https://github.com/abhinandanqe/Socialindia-/releases/download/v11.9.2-c123-b58/SocialIndia-v11.9.2-code123.apk",
    releasePageUrl: "https://github.com/abhinandanqe/Socialindia-/releases",
    popupBannerUrl: "",
    notes: "• Fixed Profile Blue Tick mismatch so only Admin-verified accounts display verification badge everywhere\n• Google Drive API video preview, public cross-account playback & black-screen fix\n• Real 3D World Map with dual-CDN MapLibre v5 Earth Globe + Leaflet real-country fallback\n• Real ML Kit Instagram-style Video KYC (Human vs Bot) + Appeal Retry KYC & Wallet sync"
  }
};

let unsubPosts = null;
let unsubStories = null;
let unsubNotifs = null;
let unsubChats = null;
let unsubWallet = null;
let reelsObserver = null;
let toastTimer = null;

function getActiveBrandLogoUrl() {
  return APP_ICON_EDITIONS.find((e) => e.id === state.webIconId)?.src || "./assets/logo.svg";
}

function applyWebIcon(iconId) {
  const found = APP_ICON_EDITIONS.find((e) => e.id === iconId) || APP_ICON_EDITIONS[0];
  state.webIconId = found.id;
  localStorage.setItem("si_web_icon", found.id);
  const fav = document.getElementById("siFavicon");
  if (fav) fav.href = found.src;
  renderNavRail();
}

function applyTheme(t) {
  state.theme = t === "light" ? "light" : "dark";
  document.body.classList.toggle("theme-light", state.theme === "light");
  localStorage.setItem("si_theme", state.theme);
}

function showToast(msg) {
  let el = document.getElementById("siToast");
  if (!el) {
    el = document.createElement("div");
    el.id = "siToast";
    el.className = "si-toast";
    document.body.appendChild(el);
  }
  el.textContent = msg;
  el.style.display = "block";
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { el.style.display = "none"; }, 3200);
}

/**
 * Web Audio API synthesizer matching Android's SoundManager metallic coin clink & cashout fanfare.
 */
function playWebCoinSound(kind = "collect") {
  try {
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return;
    const ctx = new AudioCtx();
    const notes = kind === "withdraw"
      ? [[1046.5, 0], [1318.5, 0.06], [1567.98, 0.12], [2093.0, 0.18], [2637.0, 0.25]]
      : [[1318.5, 0], [1760.0, 0.07], [2637.0, 0.14]];
    notes.forEach(([freq, delay]) => {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = "triangle";
      osc.frequency.setValueAtTime(freq, ctx.currentTime + delay);
      gain.gain.setValueAtTime(0.001, ctx.currentTime + delay);
      gain.gain.exponentialRampToValueAtTime(0.18, ctx.currentTime + delay + 0.01);
      gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + delay + 0.26);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(ctx.currentTime + delay);
      osc.stop(ctx.currentTime + delay + 0.28);
    });
    setTimeout(() => ctx.close().catch(() => {}), 800);
  } catch {}
}

function triggerWebCoinCelebration(kind = "collect", titleText = "+Coins Collected!") {
  playWebCoinSound(kind);
  const overlay = document.getElementById("siCoinOverlay");
  if (!overlay) return;
  overlay.innerHTML = "";
  const isWithdraw = kind === "withdraw";
  for (let i = 0; i < 24; i++) {
    const coin = document.createElement("div");
    coin.className = "si-coin-particle";
    coin.textContent = "₹";
    const leftPct = 6 + ((i / 24) * 86) + (Math.random() - 0.5) * 4;
    const dur = (1.15 + Math.random() * 0.55).toFixed(2);
    const delay = (Math.random() * 0.25).toFixed(2);
    coin.style.left = `${leftPct}%`;
    coin.style.animation = `${isWithdraw ? "siCoinRise" : "siCoinFall"} ${dur}s ease-in-out ${delay}s forwards`;
    overlay.appendChild(coin);
  }
  const banner = document.createElement("div");
  banner.className = "si-coin-banner";
  banner.textContent = `🪙 ${titleText}`;
  overlay.appendChild(banner);
  setTimeout(() => { overlay.innerHTML = ""; }, 2100);
}

function getSafeAvatar(url, name) {
  return url || avatarFallbackDataUri(name);
}

function handleImgErrorChain(img) {
  const raw = img.dataset.rawUrl || "";
  const step = Number(img.dataset.errStep || "0");
  const list = getFallbackImageUrls(raw);
  if (step + 1 < list.length) {
    img.dataset.errStep = String(step + 1);
    img.src = list[step + 1];
  } else {
    const fallbackKind = img.dataset.fallbackKind || "avatar";
    if (fallbackKind === "avatar") {
      img.src = avatarFallbackDataUri(img.alt || "SI");
    } else {
      img.style.display = "none";
    }
  }
}
window.__siImgErr = handleImgErrorChain;
window.__siTileImgErr = function (img) {
  const vSrc = img.dataset.videoSrc;
  const raw = img.dataset.rawUrl || "";
  const step = Number(img.dataset.errStep || "0");
  const list = getFallbackImageUrls(raw);
  if (step + 1 < list.length) {
    img.dataset.errStep = String(step + 1);
    img.src = list[step + 1];
    return;
  }
  if (vSrc && img.parentElement) {
    const vid = document.createElement("video");
    vid.src = vSrc + "#t=0.2";
    vid.muted = true;
    vid.playsInline = true;
    vid.preload = "metadata";
    vid.style.cssText = img.style.cssText;
    img.replaceWith(vid);
    return;
  }
  img.style.display = "none";
};

function verifiedHtml(isVerified) {
  return isVerified ? `<span class="si-verified-badge" title="Verified">${ICONS.verified}</span>` : "";
}

function computeAspectStyle(post) {
  if (post.aspectRatio > 0) {
    const clamped = Math.max(0.45, Math.min(2.5, post.aspectRatio));
    return `aspect-ratio:${clamped.toFixed(4)};`;
  }
  return "aspect-ratio:4/5;";
}

function renderFilteredMediaHtml(post, mediaIndex = 0, { autoplay = false, isReel = false } = {}) {
  const urls = post.mediaUrls;
  const idx = Math.max(0, Math.min(mediaIndex, urls.length - 1));
  const url = urls[idx] || "";
  const flt = ensureSvgFilterFor(post.filterId, post.filterIntensity, post.isFilterBaked);
  const vStyle = createVignetteStyle(flt.vignette);
  const styleFilter = flt.cssFilter !== "none" ? `filter:${flt.cssFilter};` : "";

  if (post.isExclusive && post.userId !== state.firebaseUser?.uid) {
    const preview = post.posterUrl || url;
    return `
      <img src="${escapeHtml(preview)}" referrerpolicy="no-referrer" class="si-media-el" style="filter:blur(22px);transform:scale(1.08);" data-raw-url="${escapeHtml(post.rawUrl)}" onerror="window.__siImgErr(this)" />
      <div class="si-exclusive-lock">
        <div style="font-size:28px;">🔒</div>
        <div style="font-weight:700;font-size:15px;">Exclusive Creator Post</div>
        <div style="color:var(--text-muted);font-size:13px;">Unlockable in Social India Android App (₹${escapeHtml(post.exclusivePrice || 49)})</div>
        <button type="button" class="si-btn-primary" data-open-apk>Get Android App</button>
      </div>
    `;
  }

  if (post.isVideo) {
    const driveEmbed = getVideoPreviewEmbedUrl(post.rawUrl);
    return `
      <video
        class="si-media-el si-video-el"
        src="${escapeHtml(url)}"
        poster="${escapeHtml(post.posterUrl || "")}"
        playsinline
        loop
        ${autoplay ? "autoplay" : ""}
        ${state.reelsMuted ? "muted" : ""}
        preload="${autoplay ? "auto" : "metadata"}"
        style="${styleFilter}"
        data-drive-embed="${escapeHtml(driveEmbed)}"
      ></video>
      ${vStyle ? `<div class="si-vignette-overlay" style="${vStyle}"></div>` : ""}
      <button type="button" class="si-mute-pill" data-toggle-mute title="Mute / Unmute">${state.reelsMuted ? "🔇" : "🔊"}</button>
      ${isReel ? "" : `<span class="si-tile-type-icon" style="top:10px;right:10px;left:auto;background:rgba(0,0,0,0.6);padding:3px 9px;border-radius:99px;font-size:11px;font-weight:700;">▶ Reel</span>`}
    `;
  }

  return `
    <img
      class="si-media-el"
      src="${escapeHtml(url)}"
      alt="${escapeHtml(post.caption || post.username)}"
      loading="lazy"
      referrerpolicy="no-referrer"
      data-raw-url="${escapeHtml(post.rawUrl)}"
      data-fallback-kind="media"
      data-auto-aspect="${post.aspectRatio <= 0 ? "1" : "0"}"
      style="${styleFilter}"
      onerror="window.__siImgErr(this)"
    />
    ${vStyle ? `<div class="si-vignette-overlay" style="${vStyle}"></div>` : ""}
    ${urls.length > 1 ? `
      <button type="button" class="si-carousel-btn prev" data-carousel-dir="-1" data-post-id="${escapeHtml(post.id)}">‹</button>
      <button type="button" class="si-carousel-btn next" data-carousel-dir="1" data-post-id="${escapeHtml(post.id)}">›</button>
    ` : ""}
  `;
}

function renderStoriesStrip() {
  const me = state.currentProfile;
  const ownTile = `
    <div class="si-story-item" data-create-trigger>
      <div class="si-story-ring add-own">
        <img class="si-story-avatar-inner" src="${escapeHtml(getSafeAvatar(me?.avatarUrl, me?.username || "SI"))}" alt="Your story" referrerpolicy="no-referrer" />
        <span class="si-story-plus">+</span>
      </div>
      <span class="si-story-name">Your story</span>
    </div>
  `;

  const storyTiles = state.stories.map((group, idx) => `
    <div class="si-story-item" data-open-story-idx="${idx}">
      <div class="si-story-ring">
        <img class="si-story-avatar-inner" src="${escapeHtml(getSafeAvatar(group.user.avatarUrl, group.user.username))}" alt="${escapeHtml(group.user.username)}" referrerpolicy="no-referrer" onerror="window.__siImgErr(this)" />
      </div>
      <span class="si-story-name">${escapeHtml(group.user.username)}</span>
    </div>
  `).join("");

  return `<div class="si-stories-bar">${ownTile}${storyTiles}</div>`;
}

function renderPostCard(post) {
  const uid = state.firebaseUser?.uid || "";
  const isLiked = uid && post.likedByUserIds.includes(uid);
  const isSaved = uid && state.savedSet.has(post.id);
  const isFollowing = uid && state.followingSet.has(post.userId);
  const isMine = uid && post.userId === uid;
  const cIdx = state.carouselIndices.get(post.id) || 0;
  const aspectStyle = computeAspectStyle(post);

  return `
    <article class="si-post-card" data-post-card="${escapeHtml(post.id)}">
      <div class="si-post-header">
        <div class="si-post-author" data-open-profile="${escapeHtml(post.userId)}">
          <div class="si-avatar-ring-sm">
            <img src="${escapeHtml(getSafeAvatar(post.authorAvatar, post.username))}" alt="${escapeHtml(post.username)}" referrerpolicy="no-referrer" onerror="window.__siImgErr(this)" />
          </div>
          <div class="si-author-meta">
            <div class="si-author-row">
              <span>${escapeHtml(post.username)}</span>
              ${verifiedHtml(post.isUserVerified)}
              <span style="color:var(--text-muted);font-weight:400;">• ${escapeHtml(timeAgo(post.createdAtMillis))}</span>
            </div>
            ${post.musicTrack ? `<div class="si-author-sub">♫ ${escapeHtml(post.musicTrack)}</div>` : ""}
          </div>
        </div>
        <div style="display:flex;align-items:center;gap:6px;">
          ${post.userId && post.userId !== uid ? `
            <button type="button" class="si-follow-inline-btn ${isFollowing ? "following" : ""}" data-follow-uid="${escapeHtml(post.userId)}">
              ${isFollowing ? "Following" : "Follow"}
            </button>
          ` : ""}
          ${isMine ? `<button type="button" class="si-icon-btn" style="color:var(--text-muted);font-size:14px;" data-delete-post="${escapeHtml(post.id)}" title="Delete post">🗑</button>` : ""}
        </div>
      </div>

      <div class="si-post-media-box ${post.aspectRatio > 0 ? "has-aspect" : ""}" style="${aspectStyle}" data-media-dblclick="${escapeHtml(post.id)}">
        ${renderFilteredMediaHtml(post, cIdx, { autoplay: false })}
      </div>

      <div class="si-post-meta-pad">
        <div class="si-post-actions">
          <div class="si-post-actions-left">
            <button type="button" class="si-icon-btn ${isLiked ? "liked" : ""}" data-like-post="${escapeHtml(post.id)}" title="Like">
              ${isLiked ? ICONS.heartFilled : ICONS.notifications}
            </button>
            <button type="button" class="si-icon-btn" data-open-post="${escapeHtml(post.id)}" title="Comments">
              ${ICONS.comment}
            </button>
            <button type="button" class="si-icon-btn" data-share-post="${escapeHtml(post.id)}" title="Copy link">
              ${ICONS.share}
            </button>
          </div>
          <button type="button" class="si-icon-btn" data-save-post="${escapeHtml(post.id)}" title="Save">
            ${isSaved ? ICONS.bookmarkFilled : ICONS.bookmark}
          </button>
        </div>

        <div class="si-likes-count" data-like-count="${escapeHtml(post.id)}">${formatCompactCount(post.likesCount)} ${post.likesCount === 1 ? "like" : "likes"}${post.isVideo && post.viewsCount ? ` • ${formatCompactCount(post.viewsCount)} ${post.viewsCount === 1 ? "view" : "views"}` : ""}</div>
        ${post.caption ? `<div class="si-caption-line"><b data-open-profile="${escapeHtml(post.userId)}" style="cursor:pointer;">${escapeHtml(post.username)}</b> ${escapeHtml(post.caption)}</div>` : ""}
        <button type="button" class="si-comments-trigger" data-open-post="${escapeHtml(post.id)}" data-comment-trigger="${escapeHtml(post.id)}">
          ${post.commentsCount > 0 ? `View all ${post.commentsCount} comments` : "Add a comment..."}
        </button>

        <form class="si-inline-comment-row" data-inline-comment-form="${escapeHtml(post.id)}">
          <input type="text" class="si-inline-comment-input" placeholder="Add a comment..." maxlength="500" />
          <button type="submit" class="si-inline-post-btn">Post</button>
        </form>
      </div>
    </article>
  `;
}

function renderRightSidebar() {
  const me = state.currentProfile;
  const uid = state.firebaseUser?.uid || "";

  return `
    <aside class="si-right-col">
      <div class="si-user-switch-card">
        ${me ? `
          <div style="display:flex;align-items:center;gap:12px;cursor:pointer;" data-open-profile="${escapeHtml(me.id)}">
            <img class="si-avatar-sm" style="width:44px;height:44px;" src="${escapeHtml(getSafeAvatar(me.avatarUrl, me.username))}" alt="${escapeHtml(me.username)}" referrerpolicy="no-referrer" />
            <div>
              <div style="font-weight:700;display:flex;align-items:center;gap:4px;">${escapeHtml(me.username)} ${verifiedHtml(me.isVerified)}</div>
              <div style="color:var(--text-muted);font-size:12.5px;">🪙 ${formatCompactCount(state.wallet.coins)} Coins • ₹${Number(state.wallet.walletBalance || 0).toFixed(0)}</div>
            </div>
          </div>
          <button type="button" class="si-follow-inline-btn" data-logout>Log out</button>
        ` : `
          <div style="display:flex;align-items:center;gap:12px;">
            <img src="${escapeHtml(getActiveBrandLogoUrl())}" alt="Social India" style="width:44px;height:44px;border-radius:12px;" />
            <div>
              <div style="font-weight:700;">Social India Web</div>
              <div style="color:var(--text-muted);font-size:12px;">Sign in to post, chat & earn coins</div>
            </div>
          </div>
          <button type="button" class="si-btn-primary" data-open-login>Log in</button>
        `}
      </div>

      <div class="si-section-row-head">
        <span>Suggested for you</span>
        <button type="button" style="color:var(--text);font-size:12px;" data-nav="explore">See All</button>
      </div>

      <div>
        ${state.suggestedUsers.slice(0, 5).map((u) => {
          const isF = uid && state.followingSet.has(u.id);
          return `
            <div class="si-suggest-item">
              <div style="display:flex;align-items:center;gap:10px;min-width:0;cursor:pointer;" data-open-profile="${escapeHtml(u.id)}">
                <img class="si-avatar-sm" src="${escapeHtml(getSafeAvatar(u.avatarUrl, u.username))}" alt="${escapeHtml(u.username)}" referrerpolicy="no-referrer" onerror="window.__siImgErr(this)" />
                <div style="min-width:0;">
                  <div style="font-weight:600;font-size:13px;display:flex;align-items:center;gap:4px;">${escapeHtml(u.username)} ${verifiedHtml(u.isVerified)}</div>
                  <div style="color:var(--text-muted);font-size:12px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${formatCompactCount(u.followerCount)} followers</div>
                </div>
              </div>
              <button type="button" class="si-follow-inline-btn ${isF ? "following" : ""}" data-follow-uid="${escapeHtml(u.id)}">
                ${isF ? "Following" : "Follow"}
              </button>
            </div>
          `;
        }).join("")}
      </div>

      <div class="si-apk-card">
        <div style="display:flex;align-items:center;gap:10px;">
          <img src="${escapeHtml(getActiveBrandLogoUrl())}" alt="APK" style="width:42px;height:42px;border-radius:11px;" />
          <div>
            <div style="font-weight:700;font-size:14px;">Get the Android App</div>
            <div style="color:var(--text-muted);font-size:12px;">v${escapeHtml(state.apkInfo.versionName)} • ${escapeHtml(state.apkInfo.fileSizeMb)} MB</div>
          </div>
        </div>
        <div class="si-mini-icons-row" title="6 Official App Icon Editions">
          ${APP_ICON_EDITIONS.map((ic) => `<img src="${ic.src}" alt="${escapeHtml(ic.title)}" />`).join("")}
        </div>
        <div style="font-size:12px;color:var(--text-muted);">6 Glass App Icons, 200+ 3D AR & AI Filters, 3D World Map, Coins & Instant Updates.</div>
        <div style="display:flex;gap:8px;">
          <a href="${escapeHtml(state.apkInfo.downloadUrl)}" download="${escapeHtml(state.apkInfo.apkName || `SocialIndia-v${state.apkInfo.versionName}.apk`)}" target="_blank" rel="noopener" class="si-btn-primary si-btn-glow" style="flex:1;padding:9px 10px;font-size:12px;">⬇ Download v${escapeHtml(state.apkInfo.versionName)}</a>
          <button type="button" class="si-btn-secondary" data-open-apk style="font-size:12px;">Details</button>
        </div>
      </div>

      <div style="margin-top:16px;font-size:11px;color:var(--text-subtle);line-height:1.6;">
        Social India Desktop & Mobile Web • Synced live with Android App v${escapeHtml(state.apkInfo.versionName)}
      </div>
    </aside>
  `;
}

function renderHomeApkHeroBanner() {
  const apk = state.apkInfo;
  return `
    <section class="si-home-apk-banner" aria-label="Download Social India App Update">
      <div style="display:flex;align-items:center;gap:12px;min-width:0;flex:1 1 240px;">
        <img src="${escapeHtml(getActiveBrandLogoUrl())}" alt="Social India APK" style="width:46px;height:46px;border-radius:13px;flex-shrink:0;box-shadow:0 6px 18px rgba(255,30,86,0.34);" />
        <div style="min-width:0;">
          <div style="display:flex;align-items:center;gap:7px;flex-wrap:wrap;">
            <b style="font-size:14.5px;">Social India v${escapeHtml(apk.versionName)} Out Now</b>
            <span class="si-update-pill-badge">NEW UPDATE</span>
          </div>
          <div style="font-size:12px;color:var(--text-muted);margin-top:2px;">
            ${escapeHtml(apk.fileSizeMb)} MB APK • 3D World Map, 200+ AR Filters, Fast Reels &amp; UPI Wallet
          </div>
        </div>
      </div>
      <div style="display:flex;align-items:center;gap:8px;flex-shrink:0;">
        <a href="${escapeHtml(apk.downloadUrl)}" download="${escapeHtml(apk.apkName || `SocialIndia-v${apk.versionName}.apk`)}" target="_blank" rel="noopener" class="si-btn-primary si-btn-glow" style="padding:9px 14px;font-size:12.5px;">
          ⬇ Download APK
        </a>
        <button type="button" class="si-btn-secondary" data-open-apk style="padding:9px 12px;font-size:12px;">What's New</button>
      </div>
    </section>
  `;
}

function renderHomeView() {
  if (!state.postsLoaded && !state.posts.length) {
    return `
      <div class="si-home-grid">
        <div class="si-feed-col">
          ${renderHomeApkHeroBanner()}
          ${renderStoriesStrip()}
          <div class="si-feed-stream">
            <div class="si-skeleton" style="height:460px;"></div>
            <div class="si-skeleton" style="height:460px;"></div>
          </div>
        </div>
        ${renderRightSidebar()}
      </div>
    `;
  }
  if (!state.posts.length) {
    return `
      <div class="si-home-grid">
        <div class="si-feed-col">
          ${renderHomeApkHeroBanner()}
          ${renderStoriesStrip()}
          <div style="padding:56px 20px;text-align:center;color:var(--text-muted);">No public posts yet. Tap + Create to share the first photo or reel!</div>
        </div>
        ${renderRightSidebar()}
      </div>
    `;
  }
  return `
    <div class="si-home-grid">
      <div class="si-feed-col">
        ${renderHomeApkHeroBanner()}
        ${renderStoriesStrip()}
        <div class="si-feed-stream">
          ${state.posts.map(renderPostCard).join("")}
        </div>
      </div>
      ${renderRightSidebar()}
    </div>
  `;
}

function renderGridTileHtml(p) {
  const flt = ensureSvgFilterFor(p.filterId, p.filterIntensity, p.isFilterBaked);
  const fStyle = flt.cssFilter !== "none" ? `filter:${flt.cssFilter};` : "";
  const poster = p.posterUrl || "";
  const mediaHtml = p.isVideo
    ? (poster
        ? `<img src="${escapeHtml(poster)}" referrerpolicy="no-referrer" loading="lazy" data-video-src="${escapeHtml(p.mediaUrls[0] || "")}" data-raw-url="${escapeHtml(p.rawUrl)}" data-fallback-kind="media" onerror="window.__siTileImgErr(this)" style="${fStyle}" />`
        : `<video src="${escapeHtml(p.mediaUrls[0] || "")}#t=0.2" muted playsinline preload="metadata" style="${fStyle}"></video>`)
    : `<img src="${escapeHtml(poster || p.mediaUrls[0] || "")}" referrerpolicy="no-referrer" loading="lazy" data-raw-url="${escapeHtml(p.rawUrl)}" data-fallback-kind="media" onerror="window.__siImgErr(this)" style="${fStyle}" />`;

  return `
    <div class="si-grid-tile" data-open-post="${escapeHtml(p.id)}">
      ${mediaHtml}
      <span class="si-tile-type-icon">${p.isVideo ? "▶" : (p.mediaUrls.length > 1 ? "❏" : "")}</span>
      <div class="si-grid-hover">
        <span>♥ ${formatCompactCount(p.likesCount)}</span>
        <span>💬 ${formatCompactCount(p.commentsCount)}</span>
      </div>
    </div>
  `;
}

function renderExploreView() {
  return `
    <div class="si-container-wide">
      <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:16px;flex-wrap:wrap;gap:10px;">
        <h2 style="margin:0;font-size:20px;">Explore Social India</h2>
        <span style="color:var(--text-muted);font-size:13px;">${state.posts.length} live posts & reels</span>
      </div>
      <div class="si-grid-3">
        ${state.posts.map(renderGridTileHtml).join("")}
      </div>
    </div>
  `;
}

function renderReelsView() {
  const reels = state.posts.filter((p) => p.isVideo);
  if (!reels.length) {
    return `<div style="padding:80px 20px;text-align:center;color:var(--text-muted);">No video reels loaded yet.</div>`;
  }
  const uid = state.firebaseUser?.uid || "";

  return `
    <div class="si-reels-snap-feed" id="siReelsFeed">
      ${reels.map((r, idx) => {
        const isLiked = uid && r.likedByUserIds.includes(uid);
        const isSaved = uid && state.savedSet.has(r.id);
        return `
          <section class="si-reels-slide" data-reel-idx="${idx}">
            <div class="si-reel-card">
              ${renderFilteredMediaHtml(r, 0, { autoplay: idx === 0, isReel: true })}
              <div class="si-reel-overlay-bottom">
                <div style="display:flex;align-items:center;gap:10px;margin-bottom:8px;">
                  <img class="si-avatar-sm" src="${escapeHtml(getSafeAvatar(r.authorAvatar, r.username))}" alt="${escapeHtml(r.username)}" referrerpolicy="no-referrer" data-open-profile="${escapeHtml(r.userId)}" style="cursor:pointer;" />
                  <b data-open-profile="${escapeHtml(r.userId)}" style="cursor:pointer;">${escapeHtml(r.username)}</b>
                  ${verifiedHtml(r.isUserVerified)}
                  ${r.userId && r.userId !== uid ? `<button type="button" class="si-btn-secondary" style="padding:4px 10px;font-size:12px;background:rgba(255,255,255,0.22);color:#fff;" data-follow-uid="${escapeHtml(r.userId)}">${state.followingSet.has(r.userId) ? "Following" : "Follow"}</button>` : ""}
                </div>
                ${r.caption ? `<div style="font-size:13px;line-height:1.4;max-height:60px;overflow:hidden;">${escapeHtml(r.caption)}</div>` : ""}
                ${r.musicTrack ? `<div style="font-size:12px;opacity:0.9;margin-top:6px;">♫ ${escapeHtml(r.musicTrack)}</div>` : ""}
              </div>
            </div>

            <div class="si-reel-rail">
              <button type="button" class="si-reel-action ${isLiked ? "liked" : ""}" data-like-post="${escapeHtml(r.id)}">
                ${isLiked ? ICONS.heartFilled : ICONS.notifications}
                <span data-like-count="${escapeHtml(r.id)}">${formatCompactCount(r.likesCount)}</span>
              </button>
              <button type="button" class="si-reel-action" data-open-post="${escapeHtml(r.id)}">
                ${ICONS.comment}
                <span>${formatCompactCount(r.commentsCount)}</span>
              </button>
              <button type="button" class="si-reel-action" data-share-post="${escapeHtml(r.id)}">
                ${ICONS.share}
                <span>Share</span>
              </button>
              <button type="button" class="si-reel-action" data-save-post="${escapeHtml(r.id)}">
                ${isSaved ? ICONS.bookmarkFilled : ICONS.bookmark}
              </button>
            </div>
          </section>
        `;
      }).join("")}
    </div>
  `;
}

function renderMessagesView() {
  const uid = state.firebaseUser?.uid || "";
  if (!uid) {
    return `
      <div style="display:flex;flex-direction:column;align-items:center;justify-content:center;height:80vh;gap:14px;padding:20px;text-align:center;">
        <div style="font-size:52px;">💬</div>
        <h2 style="margin:0;">Your Messages</h2>
        <div style="color:var(--text-muted);max-width:340px;">Sign in with your Social India account to chat live across Android and Desktop Web.</div>
        <button type="button" class="si-btn-primary" data-open-login>Sign in to Messages</button>
      </div>
    `;
  }

  const peersMap = new Map();
  for (const m of state.chats) {
    const peerId = m.senderId === uid ? m.receiverId : m.senderId;
    if (!peerId || peerId === uid) continue;
    const prev = peersMap.get(peerId);
    if (!prev || m.timestampMs > prev.lastTime) {
      peersMap.set(peerId, { peerId, lastMsg: m.message || "Attachment", lastTime: m.timestampMs });
    }
  }
  for (const u of state.suggestedUsers) {
    if (!peersMap.has(u.id)) {
      peersMap.set(u.id, { peerId: u.id, lastMsg: `@${u.username}`, lastTime: 0, user: u });
    } else {
      peersMap.get(u.id).user = u;
    }
  }
  const peers = Array.from(peersMap.values()).sort((a, b) => b.lastTime - a.lastTime);
  const activePeerId = state.activeChatUid;
  const activePeer = peers.find((p) => p.peerId === activePeerId)?.user || { id: activePeerId, username: "Chat", avatarUrl: "" };
  const threadMsgs = activePeerId
    ? state.chats.filter((m) => (m.senderId === uid && m.receiverId === activePeerId) || (m.senderId === activePeerId && m.receiverId === uid))
    : [];

  return `
    <div class="si-dm-shell ${activePeerId ? "chat-active" : ""}">
      <div class="si-dm-list-pane">
        <div style="padding:18px 20px;border-bottom:1px solid var(--border);display:flex;justify-content:space-between;align-items:center;">
          <b style="font-size:17px;">${escapeHtml(state.currentProfile?.username || "Messages")}</b>
          <span style="color:var(--text-muted);font-size:12px;">Real-time</span>
        </div>
        <div class="si-dm-list-scroll">
          ${peers.map((p) => {
            const u = p.user || { username: p.peerId.slice(0, 8), avatarUrl: "" };
            return `
              <div class="si-dm-user-row ${p.peerId === activePeerId ? "active" : ""}" data-select-chat="${escapeHtml(p.peerId)}">
                <img class="si-avatar-sm" style="width:46px;height:46px;" src="${escapeHtml(getSafeAvatar(u.avatarUrl, u.username))}" alt="${escapeHtml(u.username)}" referrerpolicy="no-referrer" onerror="window.__siImgErr(this)" />
                <div style="min-width:0;flex:1;">
                  <div style="font-weight:600;display:flex;align-items:center;gap:4px;">${escapeHtml(u.username)} ${verifiedHtml(u.isVerified)}</div>
                  <div style="color:var(--text-muted);font-size:12px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escapeHtml(p.lastMsg)}</div>
                </div>
              </div>
            `;
          }).join("")}
        </div>
      </div>

      <div class="si-dm-thread-pane">
        ${!activePeerId ? `
          <div style="flex:1;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:12px;color:var(--text-muted);">
            <div style="font-size:48px;">✉️</div>
            <div style="font-size:18px;color:var(--text);font-weight:600;">Select a conversation</div>
            <div>Choose any friend on the left to chat live.</div>
          </div>
        ` : `
          <div style="padding:14px 20px;border-bottom:1px solid var(--border);display:flex;align-items:center;justify-content:space-between;">
            <div style="display:flex;align-items:center;gap:10px;cursor:pointer;" data-open-profile="${escapeHtml(activePeerId)}">
              <button type="button" class="si-btn-secondary" data-select-chat="" style="padding:4px 8px;display:none;" id="siDmBackBtn">←</button>
              <img class="si-avatar-sm" src="${escapeHtml(getSafeAvatar(activePeer.avatarUrl, activePeer.username))}" alt="${escapeHtml(activePeer.username)}" referrerpolicy="no-referrer" />
              <div>
                <div style="font-weight:700;">${escapeHtml(activePeer.username)} ${verifiedHtml(activePeer.isVerified)}</div>
                <div style="font-size:11px;color:var(--text-muted);">Active on Social India</div>
              </div>
            </div>
          </div>

          <div class="si-dm-messages" id="siDmScroll">
            ${threadMsgs.length === 0 ? `<div style="text-align:center;color:var(--text-muted);margin-top:40px;">Say hello to @${escapeHtml(activePeer.username)}!</div>` : ""}
            ${threadMsgs.map((m) => `
              <div class="si-msg-bubble ${m.senderId === uid ? "me" : "them"}">
                ${m.mediaUrl ? `<img src="${escapeHtml(m.mediaUrl)}" referrerpolicy="no-referrer" style="border-radius:10px;max-height:220px;margin-bottom:6px;" />` : ""}
                <div>${escapeHtml(m.message)}</div>
              </div>
            `).join("")}
          </div>

          <form class="si-dm-composer" id="siDmForm">
            <input type="text" id="siDmInput" placeholder="Message..." autocomplete="off" />
            <button type="submit" class="si-inline-post-btn">Send</button>
          </form>
        `}
      </div>
    </div>
  `;
}

function renderWalletView() {
  const uid = state.firebaseUser?.uid || "";
  if (!uid) {
    return `
      <div style="display:flex;flex-direction:column;align-items:center;justify-content:center;height:75vh;gap:14px;padding:20px;text-align:center;">
        <div style="font-size:52px;">🪙</div>
        <h2 style="margin:0;">Social India Wallet & Coins</h2>
        <div style="color:var(--text-muted);max-width:340px;">Sign in to collect daily coins with animations, convert rewards & withdraw via UPI.</div>
        <button type="button" class="si-btn-primary" data-open-login>Sign in to Wallet</button>
      </div>
    `;
  }
  const w = state.wallet;
  const canClaimToday = w.lastCheckInDate !== todayDateKey();

  return `
    <div class="si-container-wide" style="max-width:680px;">
      <h2 style="margin:0 0 16px;font-size:21px;">Wallet & Daily Coins</h2>

      ${w.walletLocked ? `
        <div style="background:rgba(220,38,38,0.16);border:1.5px solid #ef4444;border-radius:14px;padding:14px 16px;margin-bottom:16px;color:#fecaca;">
          <div style="font-weight:800;font-size:14px;color:#fff;">🔒 Wallet Locked by Admin</div>
          <div style="font-size:12.5px;margin-top:4px;">${escapeHtml(w.walletLockReason || "Withdrawals & spending are paused until Admin unlocks your wallet.")}</div>
        </div>
      ` : ""}

      <div class="si-wallet-card">
        <div style="display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:14px;">
          <div>
            <div style="font-size:12px;opacity:0.8;text-transform:uppercase;">Coins Balance</div>
            <div style="font-size:32px;font-weight:900;color:#ffd54f;">🪙 ${formatCompactCount(w.coins)}</div>
          </div>
          <div style="text-align:right;">
            <div style="font-size:12px;opacity:0.8;text-transform:uppercase;">Cash Balance (INR)</div>
            <div style="font-size:28px;font-weight:800;color:#6ee7b7;">₹${Number(w.walletBalance || 0).toFixed(2)}</div>
          </div>
        </div>

        <div style="margin-top:16px;font-weight:700;font-size:13px;">🔥 Daily Check-In Streak (Day ${w.streakDay}/7)</div>
        <div class="si-streak-grid">
          ${DAILY_STREAK_REWARDS.map((rew, i) => {
            const day = i + 1;
            const claimed = day <= w.streakDay;
            return `
              <div class="si-streak-day ${claimed ? "claimed" : ""}">
                <div style="opacity:0.75;">D${day}</div>
                <div style="font-weight:800;color:#ffd54f;margin-top:2px;">+${rew}</div>
              </div>
            `;
          }).join("")}
        </div>
        <button type="button" id="siClaimDailyBtn" class="si-btn-primary" style="width:100%;background:${canClaimToday ? "#ff6d00" : "#27272a"};" ${canClaimToday ? "" : "disabled"}>
          ${canClaimToday ? `Claim Day ${w.streakDay >= 7 ? 1 : w.streakDay + 1} Coins 🪙` : "Checked In Today ✓ Come Back Tomorrow"}
        </button>
      </div>

      <div class="si-apk-card" style="margin-top:0;">
        <div style="font-weight:700;font-size:16px;">Request UPI Withdrawal</div>
        <div style="color:var(--text-muted);font-size:12px;">Minimum withdrawal ₹100 • Triggers live payout & coin burst animation</div>
        <form id="siWithdrawForm" style="display:flex;flex-direction:column;gap:10px;">
          <input id="siWithdrawUpi" class="si-input" type="text" placeholder="Your UPI ID (e.g. name@okaxis)" ${w.walletLocked ? "disabled" : ""} required />
          <input id="siWithdrawAmt" class="si-input" type="number" min="100" step="1" placeholder="Amount in INR (₹100+)" ${w.walletLocked ? "disabled" : ""} required />
          <button type="submit" class="si-btn-primary" style="background:${w.walletLocked ? "#475569" : "#ee1d52"};" ${w.walletLocked ? "disabled" : ""}>${w.walletLocked ? "🔒 Wallet Locked by Admin" : "Submit Withdrawal Request 🪙"}</button>
        </form>
      </div>

      ${w.withdrawals.length ? `
        <div style="margin-top:18px;">
          <div style="font-weight:700;margin-bottom:8px;">Recent Withdrawals</div>
          ${w.withdrawals.map((row) => `
            <div style="display:flex;justify-content:space-between;padding:10px 12px;border:1px solid var(--border);border-radius:10px;margin-bottom:8px;background:var(--bg-elevated);">
              <div>
                <div style="font-weight:600;">₹${Number(row.amount || 0).toFixed(0)} • ${escapeHtml(row.upiId || row.accountNumber || "UPI")}</div>
                <div style="font-size:12px;color:var(--text-muted);">${escapeHtml(timeAgo(Number(row.timestamp || 0)))}</div>
              </div>
              <span style="font-weight:700;font-size:12px;color:${row.status === "Completed" || row.status === "Paid" ? "#10b981" : "#fbbf24"};">${escapeHtml(row.status || "Pending")}</span>
            </div>
          `).join("")}
        </div>
      ` : ""}
    </div>
  `;
}

function renderProfileView() {
  const uid = state.firebaseUser?.uid || "";
  const targetUid = state.activeProfileUid || uid;
  const user = state.activeProfileUser || (targetUid === uid ? state.currentProfile : null);

  if (!targetUid && !user) {
    return `
      <div style="display:flex;flex-direction:column;align-items:center;justify-content:center;height:75vh;gap:14px;">
        <h2>Log in to view your Profile</h2>
        <button type="button" class="si-btn-primary" data-open-login>Log in / Sign up</button>
      </div>
    `;
  }

  const u = user || { id: targetUid, username: "user", displayName: "", avatarUrl: "", followerCount: 0, followingCount: 0, bio: "" };
  const isMe = uid && u.id === uid;
  const userPosts = state.posts.filter((p) => p.userId === u.id);
  const shownList = state.activeProfileTab === "reels"
    ? userPosts.filter((p) => p.isVideo)
    : state.activeProfileTab === "saved" && isMe
      ? state.posts.filter((p) => state.savedSet.has(p.id))
      : userPosts;

  return `
    <div class="si-container-wide">
      <header class="si-profile-header">
        <div class="si-profile-avatar-xl">
          <img src="${escapeHtml(getSafeAvatar(u.avatarUrl, u.username))}" alt="${escapeHtml(u.username)}" referrerpolicy="no-referrer" onerror="window.__siImgErr(this)" />
        </div>
        <div style="flex:1;min-width:0;">
          <div style="display:flex;flex-wrap:wrap;align-items:center;gap:10px;justify-content:inherit;">
            <span style="font-size:20px;font-weight:600;">${escapeHtml(u.username)}</span>
            ${verifiedHtml(u.isVerified)}
            ${isMe ? `
              <button type="button" class="si-btn-secondary" data-open-edit-profile>Edit profile</button>
              <button type="button" class="si-btn-secondary" data-nav="wallet">🪙 Wallet</button>
              <button type="button" class="si-btn-secondary" data-open-apk>Get APK</button>
              <button type="button" class="si-btn-secondary" data-logout>Log out</button>
            ` : `
              <button type="button" class="si-btn-primary" data-follow-uid="${escapeHtml(u.id)}">${state.followingSet.has(u.id) ? "Following" : "Follow"}</button>
              <button type="button" class="si-btn-secondary" data-message-uid="${escapeHtml(u.id)}">Message</button>
            `}
          </div>

          <div class="si-profile-stats">
            <span><b>${userPosts.length}</b> posts</span>
            <span><b>${formatCompactCount(u.followerCount)}</b> followers</span>
            <span><b>${formatCompactCount(u.followingCount)}</b> following</span>
          </div>

          <div>
            <div style="font-weight:600;">${escapeHtml(u.displayName)}</div>
            ${u.bio ? `<div style="white-space:pre-line;margin-top:4px;">${escapeHtml(u.bio)}</div>` : ""}
            ${u.websiteUrl ? `<a href="${escapeHtml(u.websiteUrl)}" target="_blank" rel="noopener" style="color:var(--accent);font-weight:600;display:inline-block;margin-top:4px;">${escapeHtml(u.websiteUrl)}</a>` : ""}
          </div>
        </div>
      </header>

      <div class="si-profile-tabs">
        <button type="button" class="si-profile-tab ${state.activeProfileTab === "posts" ? "active" : ""}" data-profile-tab="posts">Posts</button>
        <button type="button" class="si-profile-tab ${state.activeProfileTab === "reels" ? "active" : ""}" data-profile-tab="reels">Reels</button>
        ${isMe ? `<button type="button" class="si-profile-tab ${state.activeProfileTab === "saved" ? "active" : ""}" data-profile-tab="saved">Saved</button>` : ""}
      </div>

      ${shownList.length === 0 ? `
        <div style="padding:56px 20px;text-align:center;color:var(--text-muted);">No items here yet.</div>
      ` : `
        <div class="si-grid-3">
          ${shownList.map(renderGridTileHtml).join("")}
        </div>
      `}
    </div>
  `;
}

function renderDrawer() {
  const drawerEl = document.getElementById("siDrawer");
  if (!drawerEl) return;
  if (!state.drawer) {
    drawerEl.classList.remove("open");
    return;
  }
  drawerEl.classList.add("open");

  if (state.drawer === "search") {
    drawerEl.innerHTML = `
      <div class="si-drawer-header">
        <div style="display:flex;justify-content:space-between;align-items:center;">
          <h3 class="si-drawer-title">Search</h3>
          <button type="button" data-close-drawer style="color:var(--text-muted);font-size:18px;">✕</button>
        </div>
        <div class="si-search-input-wrap">
          <input id="siSearchInput" type="search" class="si-search-input" placeholder="Search creators..." autofocus />
        </div>
      </div>
      <div class="si-drawer-body" id="siSearchResults">
        <div style="padding:12px 24px;font-weight:600;color:var(--text-muted);font-size:13px;">Suggested creators</div>
        ${state.suggestedUsers.slice(0, 14).map((u) => `
          <div class="si-dm-user-row" data-open-profile="${escapeHtml(u.id)}">
            <img class="si-avatar-sm" style="width:42px;height:42px;" src="${escapeHtml(getSafeAvatar(u.avatarUrl, u.username))}" alt="${escapeHtml(u.username)}" referrerpolicy="no-referrer" />
            <div>
              <div style="font-weight:600;display:flex;align-items:center;gap:4px;">${escapeHtml(u.username)} ${verifiedHtml(u.isVerified)}</div>
              <div style="color:var(--text-muted);font-size:12px;">${escapeHtml(u.displayName)}</div>
            </div>
          </div>
        `).join("")}
      </div>
    `;
    const input = drawerEl.querySelector("#siSearchInput");
    input?.addEventListener("input", async () => {
      const val = input.value.trim();
      const box = drawerEl.querySelector("#siSearchResults");
      if (!box) return;
      if (!val) {
        box.innerHTML = `
          <div style="padding:12px 24px;font-weight:600;color:var(--text-muted);font-size:13px;">Suggested creators</div>
          ${state.suggestedUsers.slice(0, 14).map((u) => `
            <div class="si-dm-user-row" data-open-profile="${escapeHtml(u.id)}">
              <img class="si-avatar-sm" style="width:42px;height:42px;" src="${escapeHtml(getSafeAvatar(u.avatarUrl, u.username))}" alt="${escapeHtml(u.username)}" referrerpolicy="no-referrer" />
              <div>
                <div style="font-weight:600;display:flex;align-items:center;gap:4px;">${escapeHtml(u.username)} ${verifiedHtml(u.isVerified)}</div>
                <div style="color:var(--text-muted);font-size:12px;">${escapeHtml(u.displayName)}</div>
              </div>
            </div>
          `).join("")}
        `;
        return;
      }
      try {
        const users = await searchUsersLive(val);
        box.innerHTML = users.length
          ? users.map((u) => `
              <div class="si-dm-user-row" data-open-profile="${escapeHtml(u.id)}">
                <img class="si-avatar-sm" style="width:42px;height:42px;" src="${escapeHtml(getSafeAvatar(u.avatarUrl, u.username))}" alt="${escapeHtml(u.username)}" referrerpolicy="no-referrer" />
                <div>
                  <div style="font-weight:600;display:flex;align-items:center;gap:4px;">${escapeHtml(u.username)} ${verifiedHtml(u.isVerified)}</div>
                  <div style="color:var(--text-muted);font-size:12px;">${escapeHtml(u.displayName)}</div>
                </div>
              </div>
            `).join("")
          : `<div style="padding:24px;color:var(--text-muted);text-align:center;">No accounts found for "${escapeHtml(val)}"</div>`;
      } catch {
        box.innerHTML = `<div style="padding:24px;color:var(--text-muted);text-align:center;">Could not search right now.</div>`;
      }
    });
  } else if (state.drawer === "notifications") {
    if (state.firebaseUser?.uid) markAllNotificationsRead(state.firebaseUser.uid, state.notifications);
    drawerEl.innerHTML = `
      <div class="si-drawer-header">
        <div style="display:flex;justify-content:space-between;align-items:center;">
          <h3 class="si-drawer-title" style="margin:0;">Notifications</h3>
          <button type="button" data-close-drawer style="color:var(--text-muted);font-size:18px;">✕</button>
        </div>
      </div>
      <div class="si-drawer-body">
        ${!state.firebaseUser ? `
          <div style="padding:36px 24px;text-align:center;">
            <p style="color:var(--text-muted);">Sign in to see likes, comments & new followers.</p>
            <button type="button" class="si-btn-primary" data-open-login>Log in</button>
          </div>
        ` : state.notifications.length === 0 ? `
          <div style="padding:36px 24px;text-align:center;color:var(--text-muted);">No notifications yet.</div>
        ` : state.notifications.map((n) => `
          <div class="si-dm-user-row" ${n.postId ? `data-open-post="${escapeHtml(n.postId)}"` : `data-open-profile="${escapeHtml(n.actorId)}"`}>
            <img class="si-avatar-sm" style="width:40px;height:40px;" src="${escapeHtml(getSafeAvatar(n.actorAvatar, n.actorUsername))}" alt="${escapeHtml(n.actorUsername)}" referrerpolicy="no-referrer" />
            <div style="flex:1;min-width:0;font-size:13px;">
              <b>${escapeHtml(n.actorUsername)}</b> ${escapeHtml(n.content)}
              <span style="color:var(--text-muted);margin-left:4px;">${escapeHtml(timeAgo(n.timestampMs))}</span>
            </div>
            ${n.thumb ? `<img src="${escapeHtml(n.thumb)}" referrerpolicy="no-referrer" style="width:40px;height:40px;object-fit:cover;border-radius:6px;" />` : ""}
          </div>
        `).join("")}
      </div>
    `;
  }
}

function renderNavRail() {
  const uid = state.firebaseUser?.uid || "";
  const me = state.currentProfile;
  const unreadCount = state.notifications.filter((n) => !n.isRead).length;
  const railEl = document.getElementById("siRail");
  const logoSrc = getActiveBrandLogoUrl();
  const isNav = (r) => !state.drawer && state.route === r;

  if (railEl) {
    railEl.innerHTML = `
      <div>
        <a href="#home" class="si-brand-wrap" data-nav="home">
          <img class="si-brand-logo" src="${escapeHtml(logoSrc)}" alt="Social India" />
          <span class="si-brand-wordmark">Social India</span>
        </a>

        <nav class="si-nav-list">
          <button type="button" class="si-nav-item ${isNav("home") ? "active" : ""}" data-nav="home">
            <span class="si-nav-icon">${isNav("home") ? ICONS.homeActive : ICONS.home}</span>
            <span class="si-nav-label">Home</span>
          </button>
          <button type="button" class="si-nav-item ${state.drawer === "search" ? "active" : ""}" data-drawer="search">
            <span class="si-nav-icon">${ICONS.search}</span>
            <span class="si-nav-label">Search</span>
          </button>
          <button type="button" class="si-nav-item ${isNav("explore") ? "active" : ""}" data-nav="explore">
            <span class="si-nav-icon">${ICONS.explore}</span>
            <span class="si-nav-label">Explore</span>
          </button>
          <button type="button" class="si-nav-item ${isNav("reels") ? "active" : ""}" data-nav="reels">
            <span class="si-nav-icon">${ICONS.reels}</span>
            <span class="si-nav-label">Reels</span>
          </button>
          <button type="button" class="si-nav-item ${isNav("messages") ? "active" : ""}" data-nav="messages">
            <span class="si-nav-icon">${ICONS.messages}</span>
            <span class="si-nav-label">Messages</span>
          </button>
          <button type="button" class="si-nav-item ${state.drawer === "notifications" ? "active" : ""}" data-drawer="notifications">
            <span class="si-nav-icon">
              ${ICONS.notifications}
              ${unreadCount > 0 ? `<span class="si-badge-dot">${Math.min(unreadCount, 99)}</span>` : ""}
            </span>
            <span class="si-nav-label">Notifications</span>
          </button>
          <button type="button" class="si-nav-item" data-create-trigger>
            <span class="si-nav-icon">${ICONS.create}</span>
            <span class="si-nav-label">Create</span>
          </button>
          <button type="button" class="si-nav-item ${isNav("wallet") ? "active" : ""}" data-nav="wallet">
            <span class="si-nav-icon">${ICONS.wallet}</span>
            <span class="si-nav-label">Wallet &amp; Coins</span>
          </button>
          <button type="button" class="si-nav-item ${isNav("profile") ? "active" : ""}" data-nav="profile">
            <span class="si-nav-icon">
              <img class="si-nav-avatar" src="${escapeHtml(getSafeAvatar(me?.avatarUrl, me?.username || "SI"))}" alt="Profile" referrerpolicy="no-referrer" />
            </span>
            <span class="si-nav-label">Profile</span>
          </button>
        </nav>
      </div>

      <div class="si-rail-footer">
        <button type="button" class="si-nav-item si-apk-pill" data-open-apk>
          <span class="si-nav-icon">${ICONS.apk}</span>
          <span class="si-nav-label">Get Android APK</span>
        </button>
        <button type="button" class="si-nav-item" data-toggle-theme>
          <span class="si-nav-icon">${ICONS.theme}</span>
          <span class="si-nav-label">${state.theme === "dark" ? "Light mode" : "Dark mode"}</span>
        </button>
        ${uid ? "" : `
          <button type="button" class="si-nav-item" data-open-login>
            <span class="si-nav-icon">→</span>
            <span class="si-nav-label" style="color:var(--accent);font-weight:700;">Log in / Sign up</span>
          </button>
        `}
      </div>
    `;
  }

  const mTop = document.getElementById("siMobileTop");
  if (mTop) {
    mTop.innerHTML = `
      <div style="display:flex;align-items:center;gap:8px;cursor:pointer;" data-nav="home">
        <img src="${escapeHtml(logoSrc)}" alt="Social India" style="width:28px;height:28px;border-radius:8px;" />
        <span class="si-brand-wordmark" style="font-size:17px;">Social India</span>
      </div>
      <div style="display:flex;align-items:center;gap:6px;">
        <button type="button" class="si-btn-secondary" style="padding:5px 9px;font-size:11.5px;border-radius:99px;" data-nav="wallet">🪙 ${formatCompactCount(state.wallet.coins)}</button>
        <button type="button" class="si-btn-primary si-btn-glow" style="padding:5px 10px;font-size:11.5px;border-radius:99px;" data-open-apk>v${escapeHtml(state.apkInfo.versionName)} APK</button>
        <button type="button" class="si-icon-btn" data-drawer="search" title="Search">${ICONS.search}</button>
        <button type="button" class="si-icon-btn" data-create-trigger title="Create">${ICONS.create}</button>
        <button type="button" class="si-icon-btn" style="position:relative;" data-drawer="notifications" title="Notifications">
          ${ICONS.notifications}
          ${unreadCount > 0 ? `<span class="si-badge-dot">${Math.min(unreadCount, 99)}</span>` : ""}
        </button>
      </div>
    `;
  }

  // Matches exact 5-tab Floating Watercolor-Glass Bottom Nav Pill in Android App: Home, Reels, Messages, Search/Explore, Profile
  const mBottom = document.getElementById("siMobileBottom");
  if (mBottom) {
    mBottom.innerHTML = `
      <button type="button" class="si-mobile-pill-btn ${isNav("home") ? "active" : ""}" data-nav="home" aria-label="Home">${isNav("home") ? ICONS.homeActive : ICONS.home}</button>
      <button type="button" class="si-mobile-pill-btn ${isNav("reels") ? "active" : ""}" data-nav="reels" aria-label="Reels">${ICONS.reels}</button>
      <button type="button" class="si-mobile-pill-btn ${isNav("messages") ? "active" : ""}" data-nav="messages" aria-label="Messages">${ICONS.messages}</button>
      <button type="button" class="si-mobile-pill-btn ${isNav("explore") ? "active" : ""}" data-nav="explore" aria-label="Explore">${ICONS.search}</button>
      <button type="button" class="si-mobile-pill-btn ${isNav("profile") ? "active" : ""}" data-nav="profile" aria-label="Profile">
        <img class="si-nav-avatar" src="${escapeHtml(getSafeAvatar(me?.avatarUrl, me?.username || "SI"))}" alt="Profile" referrerpolicy="no-referrer" />
      </button>
    `;
  }
}

function wireAfterViewRender(view) {
  // Auto-aspect adjust for posts missing stored dimensions
  view.querySelectorAll('img[data-auto-aspect="1"]').forEach((img) => {
    img.addEventListener("load", () => {
      if (img.naturalWidth > 0 && img.naturalHeight > 0) {
        const ratio = Math.max(0.45, Math.min(2.5, img.naturalWidth / img.naturalHeight));
        const box = img.closest(".si-post-media-box");
        if (box) {
          box.style.aspectRatio = ratio.toFixed(4);
          box.classList.add("has-aspect");
          img.style.objectFit = "cover";
        }
      }
    }, { once: true });
  });

  // Fallback video iframe if Google Drive stream fails, or clean preview card if video expired
  view.querySelectorAll("video.si-video-el").forEach((vid) => {
    vid.addEventListener("error", () => {
      const embed = vid.dataset.driveEmbed;
      if (embed && vid.parentElement && !vid.parentElement.querySelector("iframe")) {
        const iframe = document.createElement("iframe");
        iframe.src = embed;
        iframe.allow = "autoplay; encrypted-media";
        iframe.allowFullscreen = true;
        iframe.style.cssText = "width:100%;height:100%;border:0;";
        vid.replaceWith(iframe);
      } else if (vid.parentElement && !vid.parentElement.querySelector(".si-video-fallback")) {
        const posterSrc = vid.getAttribute("poster");
        const fallback = document.createElement("div");
        fallback.className = "si-video-fallback";
        fallback.style.cssText = "position:relative;width:100%;height:100%;min-height:240px;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:10px;background:radial-gradient(circle at top,#1f1535,#0c0e18);color:#e5e7eb;padding:20px;text-align:center;";
        fallback.innerHTML = `${posterSrc ? `<img src="${escapeHtml(posterSrc)}" alt="" style="position:absolute;inset:0;width:100%;height:100%;object-fit:cover;opacity:0.28;" onerror="this.remove()" />` : ""}<div style="position:relative;z-index:1;font-size:28px;">🎬</div><div style="position:relative;z-index:1;font-weight:700;font-size:14px;">Preview available in Social India App</div><button type="button" class="si-btn-primary" data-open-apk style="position:relative;z-index:1;font-size:12px;padding:8px 14px;">Open App</button>`;
        vid.replaceWith(fallback);
      }
    }, { once: true });
  });

  // Reels auto-play active slide / pause offscreen slides smoothly
  reelsObserver?.disconnect();
  const reelsFeed = view.querySelector("#siReelsFeed");
  if (reelsFeed) {
    reelsObserver = new IntersectionObserver((entries) => {
      entries.forEach((entry) => {
        const vid = entry.target.querySelector("video");
        if (!vid) return;
        if (entry.isIntersecting && entry.intersectionRatio >= 0.65) {
          vid.play().catch(() => {});
        } else {
          vid.pause();
        }
      });
    }, { root: reelsFeed, threshold: [0.25, 0.65] });
    reelsFeed.querySelectorAll(".si-reels-slide").forEach((slide) => reelsObserver.observe(slide));
  }
}

function syncPostCountersInPlace() {
  const uid = state.firebaseUser?.uid || "";
  for (const post of state.posts) {
    const isLiked = uid && post.likedByUserIds.includes(uid);
    const isSaved = uid && state.savedSet.has(post.id);
    document.querySelectorAll(`[data-like-post="${CSS.escape(post.id)}"]`).forEach((btn) => {
      btn.classList.toggle("liked", Boolean(isLiked));
      btn.innerHTML = isLiked ? ICONS.heartFilled : ICONS.notifications;
    });
    document.querySelectorAll(`[data-like-count="${CSS.escape(post.id)}"]`).forEach((el) => {
      el.textContent = el.closest(".si-reel-rail")
        ? formatCompactCount(post.likesCount)
        : `${formatCompactCount(post.likesCount)} ${post.likesCount === 1 ? "like" : "likes"}${post.isVideo && post.viewsCount ? ` • ${formatCompactCount(post.viewsCount)} ${post.viewsCount === 1 ? "view" : "views"}` : ""}`;
    });
    document.querySelectorAll(`[data-comment-trigger="${CSS.escape(post.id)}"]`).forEach((btn) => {
      btn.textContent = post.commentsCount > 0 ? `View all ${post.commentsCount} comments` : "Add a comment...";
    });
    document.querySelectorAll(`[data-save-post="${CSS.escape(post.id)}"]`).forEach((btn) => {
      btn.innerHTML = isSaved ? ICONS.bookmarkFilled : ICONS.bookmark;
    });
  }
}

function render(forceFull = false) {
  renderNavRail();
  renderDrawer();

  const view = document.getElementById("siView");
  if (!view) return;

  const currentKey = `${state.route}:${state.activeProfileUid}:${state.activeProfileTab}:${state.activeChatUid}:${state.firebaseUser?.uid || ""}:${state.apkInfo.versionCode}:${state.posts.map((p) => p.id).join(",")}:${Array.from(state.carouselIndices.entries()).join(",")}:${state.stories.length}:${state.wallet.streakDay}:${state.wallet.coins}:${state.wallet.walletBalance}:${Boolean(state.wallet.walletLocked)}:${state.wallet.withdrawals.length}`;

  if (!forceFull && currentKey === state.renderedKey) {
    syncPostCountersInPlace();
    return;
  }

  // Never break a user actively typing inside a comment/DM input on background snapshots
  const activeTag = document.activeElement?.tagName;
  if (!forceFull && (activeTag === "INPUT" || activeTag === "TEXTAREA")) {
    syncPostCountersInPlace();
    return;
  }

  state.renderedKey = currentKey;
  if (state.route === "home") view.innerHTML = renderHomeView();
  else if (state.route === "explore") view.innerHTML = renderExploreView();
  else if (state.route === "reels") view.innerHTML = renderReelsView();
  else if (state.route === "wallet") view.innerHTML = renderWalletView();
  else if (state.route === "messages") {
    view.innerHTML = renderMessagesView();
    const scroller = document.getElementById("siDmScroll");
    if (scroller) scroller.scrollTop = scroller.scrollHeight;
  } else if (state.route === "profile") {
    view.innerHTML = renderProfileView();
  }

  wireAfterViewRender(view);
}

function openPostDetailModal(postId) {
  const post = state.posts.find((p) => p.id === postId);
  if (!post) return;
  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";
  let unsubComments = null;

  const close = () => { unsubComments?.(); backdrop.remove(); };

  backdrop.innerHTML = `
    <button type="button" class="si-modal-close" aria-label="Close">✕</button>
    <div class="si-post-detail-modal">
      <div class="si-detail-media">
        ${renderFilteredMediaHtml(post, state.carouselIndices.get(post.id) || 0, { autoplay: true })}
      </div>
      <div class="si-detail-sidebar">
        <div style="padding:14px 16px;border-bottom:1px solid var(--border);display:flex;align-items:center;justify-content:space-between;">
          <div style="display:flex;align-items:center;gap:10px;cursor:pointer;" data-open-profile="${escapeHtml(post.userId)}">
            <img class="si-avatar-sm" src="${escapeHtml(getSafeAvatar(post.authorAvatar, post.username))}" alt="${escapeHtml(post.username)}" referrerpolicy="no-referrer" />
            <b style="display:flex;align-items:center;gap:4px;">${escapeHtml(post.username)} ${verifiedHtml(post.isUserVerified)}</b>
          </div>
          <button type="button" class="si-follow-inline-btn" data-follow-uid="${escapeHtml(post.userId)}">
            ${state.followingSet.has(post.userId) ? "Following" : "Follow"}
          </button>
        </div>

        <div class="si-detail-comments" id="siDetailComments">
          ${post.caption ? `
            <div style="display:flex;gap:10px;">
              <img class="si-avatar-sm" src="${escapeHtml(getSafeAvatar(post.authorAvatar, post.username))}" alt="" referrerpolicy="no-referrer" />
              <div><b>${escapeHtml(post.username)}</b> ${escapeHtml(post.caption)}</div>
            </div>
          ` : ""}
          <div style="color:var(--text-muted);font-size:13px;">Loading comments...</div>
        </div>

        <div style="padding:12px 16px;border-top:1px solid var(--border);">
          <div style="display:flex;justify-content:space-between;margin-bottom:8px;">
            <div style="display:flex;gap:14px;">
              <button type="button" class="si-icon-btn" data-like-post="${escapeHtml(post.id)}">${state.firebaseUser && post.likedByUserIds.includes(state.firebaseUser.uid) ? ICONS.heartFilled : ICONS.notifications}</button>
              <button type="button" class="si-icon-btn" data-share-post="${escapeHtml(post.id)}">${ICONS.share}</button>
            </div>
            <button type="button" class="si-icon-btn" data-save-post="${escapeHtml(post.id)}">${state.savedSet.has(post.id) ? ICONS.bookmarkFilled : ICONS.bookmark}</button>
          </div>
          <div class="si-likes-count" data-like-count="${escapeHtml(post.id)}">${formatCompactCount(post.likesCount)} likes</div>
          <form class="si-inline-comment-row" id="siModalCommentForm" style="margin-top:8px;">
            <input type="text" id="siModalCommentInput" class="si-inline-comment-input" placeholder="Add a comment..." maxlength="500" />
            <button type="submit" class="si-inline-post-btn">Post</button>
          </form>
        </div>
      </div>
    </div>
  `;

  backdrop.querySelector(".si-modal-close")?.addEventListener("click", close);
  backdrop.addEventListener("click", (e) => {
    if (e.target === backdrop) close();
    if (e.target.closest("[data-open-profile]")) close();
  });

  unsubComments = subscribePostComments(post.id, (comments) => {
    const box = backdrop.querySelector("#siDetailComments");
    if (!box) return;
    const capHtml = post.caption ? `
      <div style="display:flex;gap:10px;">
        <img class="si-avatar-sm" src="${escapeHtml(getSafeAvatar(post.authorAvatar, post.username))}" alt="" referrerpolicy="no-referrer" />
        <div><b>${escapeHtml(post.username)}</b> ${escapeHtml(post.caption)}</div>
      </div>
    ` : "";
    const listHtml = comments.length
      ? comments.map((c) => `
          <div style="display:flex;gap:10px;align-items:flex-start;">
            <img class="si-avatar-sm" src="${escapeHtml(getSafeAvatar(c.avatarUrl, c.username))}" alt="${escapeHtml(c.username)}" referrerpolicy="no-referrer" />
            <div style="flex:1;min-width:0;">
              <div><b>${escapeHtml(c.username)}</b> ${verifiedHtml(c.isVerified)} ${escapeHtml(c.text)}</div>
              <div style="font-size:11px;color:var(--text-muted);margin-top:2px;">${escapeHtml(timeAgo(c.timestampMs))}</div>
            </div>
          </div>
        `).join("")
      : `<div style="color:var(--text-muted);font-size:13px;">No comments yet. Be the first!</div>`;
    box.innerHTML = capHtml + listHtml;
  });

  backdrop.querySelector("#siModalCommentForm")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const input = backdrop.querySelector("#siModalCommentInput");
    const val = input?.value?.trim();
    if (!val) return;
    if (!state.firebaseUser) return openLoginModal();
    input.value = "";
    await addPostComment(post, state.firebaseUser.uid, val);
  });

  document.body.appendChild(backdrop);
}

function openStoryViewer(startGroupIdx) {
  let groupIdx = startGroupIdx;
  let itemIdx = 0;
  let timer = null;
  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";

  const close = () => { clearTimeout(timer); backdrop.remove(); };

  function showCurrent() {
    clearTimeout(timer);
    const group = state.stories[groupIdx];
    if (!group || !group.items.length) return close();
    const item = group.items[itemIdx] || group.items[0];
    if (state.firebaseUser?.uid) markStoryViewed(item.id, state.firebaseUser.uid);
    const flt = ensureSvgFilterFor(item.filterId, item.filterIntensity, item.isFilterBaked);

    backdrop.innerHTML = `
      <button type="button" class="si-modal-close" aria-label="Close">✕</button>
      <div class="si-reel-card" style="height:min(90vh,780px);">
        <div style="position:absolute;top:10px;left:10px;right:10px;display:flex;gap:4px;z-index:5;">
          ${group.items.map((_, i) => `<div style="flex:1;height:3px;border-radius:3px;background:${i <= itemIdx ? "#fff" : "rgba(255,255,255,0.35)"};"></div>`).join("")}
        </div>
        <div style="position:absolute;top:22px;left:12px;right:12px;display:flex;align-items:center;gap:10px;z-index:5;color:#fff;text-shadow:0 1px 6px rgba(0,0,0,0.8);">
          <img class="si-avatar-sm" src="${escapeHtml(getSafeAvatar(group.user.avatarUrl, group.user.username))}" alt="" referrerpolicy="no-referrer" />
          <b>${escapeHtml(group.user.username)}</b>
          <span style="opacity:0.8;font-size:12px;">${escapeHtml(timeAgo(item.timestampMs))}</span>
        </div>
        ${item.isVideo
          ? `<video src="${escapeHtml(item.mediaUrl)}" autoplay playsinline controls style="width:100%;height:100%;object-fit:cover;filter:${flt.cssFilter};"></video>`
          : `<img src="${escapeHtml(item.mediaUrl)}" referrerpolicy="no-referrer" style="width:100%;height:100%;object-fit:cover;filter:${flt.cssFilter};" />`
        }
        ${item.textOverlay ? `<div style="position:absolute;bottom:28px;left:16px;right:16px;text-align:center;color:#fff;font-size:17px;font-weight:700;text-shadow:0 2px 10px #000;">${escapeHtml(item.textOverlay)}</div>` : ""}
        <button type="button" data-st-prev style="position:absolute;inset:0 auto 0 0;width:30%;background:transparent;"></button>
        <button type="button" data-st-next style="position:absolute;inset:0 0 0 auto;width:30%;background:transparent;"></button>
      </div>
    `;

    backdrop.querySelector(".si-modal-close")?.addEventListener("click", close);
    backdrop.querySelector("[data-st-prev]")?.addEventListener("click", () => {
      if (itemIdx > 0) itemIdx--;
      else if (groupIdx > 0) { groupIdx--; itemIdx = 0; }
      showCurrent();
    });
    const next = () => {
      if (itemIdx + 1 < group.items.length) itemIdx++;
      else if (groupIdx + 1 < state.stories.length) { groupIdx++; itemIdx = 0; }
      else return close();
      showCurrent();
    };
    backdrop.querySelector("[data-st-next]")?.addEventListener("click", next);
    if (!item.isVideo) timer = setTimeout(next, 6000);
  }

  backdrop.addEventListener("click", (e) => { if (e.target === backdrop) close(); });
  document.body.appendChild(backdrop);
  showCurrent();
}

function openApkModal() {
  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";

  function drawModal() {
    backdrop.innerHTML = `
      <button type="button" class="si-modal-close" aria-label="Close">✕</button>
      <div class="si-card-modal">${renderApkDownloadModalContent(state.apkInfo, state.webIconId, Boolean(state.deferredInstallPrompt))}</div>
    `;
    backdrop.querySelector(".si-modal-close")?.addEventListener("click", () => backdrop.remove());
    backdrop.querySelector("#siInstallPwaBtn")?.addEventListener("click", async () => {
      if (!state.deferredInstallPrompt) return;
      state.deferredInstallPrompt.prompt();
      await state.deferredInstallPrompt.userChoice;
      state.deferredInstallPrompt = null;
      drawModal();
    });
  }

  backdrop.addEventListener("click", (e) => {
    if (e.target === backdrop) backdrop.remove();
    const copyBtn = e.target.closest("[data-copy-apk]");
    if (copyBtn) {
      navigator.clipboard?.writeText(copyBtn.dataset.copyApk);
      showToast("APK download link copied!");
    }
    const pick = e.target.closest("[data-select-web-icon]");
    if (pick) {
      applyWebIcon(pick.dataset.selectWebIcon);
      drawModal();
      showToast("Social India Web icon theme updated!");
    }
  });
  document.body.appendChild(backdrop);
  drawModal();
}

function openLoginModal() {
  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";
  let mode = "login"; // login | signup | forgot
  let unameCheckTimer = null;

  const close = () => backdrop.remove();

  function renderAuth() {
    backdrop.innerHTML = `
      <button type="button" class="si-modal-close" aria-label="Close">✕</button>
      <div class="si-card-modal" style="max-width:400px;padding:30px 26px;">
        <div style="text-align:center;margin-bottom:18px;">
          <img src="${escapeHtml(getActiveBrandLogoUrl())}" alt="Social India" style="width:56px;height:56px;border-radius:15px;margin:0 auto 10px;" />
          <div class="si-brand-wordmark" style="font-size:24px;">Social India</div>
          <div style="color:var(--text-muted);font-size:13px;margin-top:4px;">
            ${mode === "signup" ? "Create an account synced with Android & Web" : mode === "forgot" ? "Reset your Social India password" : "Sign in to see photos, reels & chat"}
          </div>
        </div>

        <form id="siAuthForm" style="display:flex;flex-direction:column;gap:10px;">
          ${mode === "signup" ? `
            <input id="siAuthName" class="si-input" type="text" placeholder="Full name" required />
            <input id="siAuthUsername" class="si-input" type="text" placeholder="Unique username (e.g. rahul_sharma)" required />
            <div id="siUnameHint" style="font-size:11.5px;min-height:14px;color:var(--text-muted);"></div>
            <input id="siAuthEmail" class="si-input" type="email" placeholder="Email address" required />
            <input id="siAuthPass" class="si-input" type="password" placeholder="Password (6+ chars)" minlength="6" required />
          ` : mode === "forgot" ? `
            <input id="siAuthEmail" class="si-input" type="email" placeholder="Registered email address" required />
          ` : `
            <input id="siAuthId" class="si-input" type="text" placeholder="Username or email" required />
            <input id="siAuthPass" class="si-input" type="password" placeholder="Password" required />
          `}

          <div id="siAuthErr" style="color:var(--danger);font-size:12px;display:none;"></div>
          <button type="submit" class="si-btn-primary" style="margin-top:4px;">
            ${mode === "signup" ? "Sign up" : mode === "forgot" ? "Send Reset Email" : "Log in"}
          </button>
        </form>

        ${mode === "login" ? `
          <button type="button" id="siGoogleBtn" class="si-btn-secondary" style="width:100%;margin-top:10px;">
            Continue with Google
          </button>
        ` : ""}

        <div style="margin-top:16px;text-align:center;font-size:13px;color:var(--text-muted);display:flex;flex-direction:column;gap:8px;">
          ${mode === "login" ? `
            <button type="button" data-auth-mode="forgot" style="color:var(--text-muted);">Forgot password?</button>
            <div>Don't have an account? <button type="button" data-auth-mode="signup" style="color:var(--accent);font-weight:700;">Sign up</button></div>
          ` : `
            <div>Already have an account? <button type="button" data-auth-mode="login" style="color:var(--accent);font-weight:700;">Log in</button></div>
          `}
        </div>
      </div>
    `;

    backdrop.querySelector(".si-modal-close")?.addEventListener("click", close);
    backdrop.querySelectorAll("[data-auth-mode]").forEach((btn) => {
      btn.addEventListener("click", () => { mode = btn.dataset.authMode; renderAuth(); });
    });

    const unameEl = backdrop.querySelector("#siAuthUsername");
    const unameHint = backdrop.querySelector("#siUnameHint");
    if (unameEl && unameHint) {
      unameEl.addEventListener("input", () => {
        clearTimeout(unameCheckTimer);
        const val = unameEl.value;
        unameHint.textContent = "Checking availability...";
        unameHint.style.color = "var(--text-muted)";
        unameCheckTimer = setTimeout(async () => {
          const res = await checkUsernameAvailable(val);
          unameHint.textContent = res.reason;
          unameHint.style.color = res.available ? "#10b981" : "#ff5252";
        }, 350);
      });
    }

    const errBox = backdrop.querySelector("#siAuthErr");
    const showErr = (m) => { errBox.textContent = m; errBox.style.display = "block"; };

    backdrop.querySelector("#siGoogleBtn")?.addEventListener("click", async () => {
      try {
        await loginWithGoogle();
        showToast("Signed in!");
        close();
      } catch (err) {
        showErr(err.message || "Google sign-in failed.");
      }
    });

    backdrop.querySelector("#siAuthForm")?.addEventListener("submit", async (e) => {
      e.preventDefault();
      errBox.style.display = "none";
      try {
        if (mode === "login") {
          await loginWithEmailOrUsername(
            backdrop.querySelector("#siAuthId").value,
            backdrop.querySelector("#siAuthPass").value
          );
          showToast("Welcome back!");
          close();
        } else if (mode === "signup") {
          await signUpAccount({
            fullName: backdrop.querySelector("#siAuthName").value,
            username: backdrop.querySelector("#siAuthUsername").value,
            email: backdrop.querySelector("#siAuthEmail").value,
            password: backdrop.querySelector("#siAuthPass").value
          });
          showToast("Account created!");
          close();
        } else {
          await resetPassword(backdrop.querySelector("#siAuthEmail").value);
          showToast("Password reset link sent to your email.");
          mode = "login";
          renderAuth();
        }
      } catch (err) {
        showErr(err?.message || "Authentication failed.");
      }
    });
  }

  backdrop.addEventListener("click", (e) => { if (e.target === backdrop) close(); });
  document.body.appendChild(backdrop);
  renderAuth();
}

function openEditProfileModal() {
  const me = state.currentProfile;
  if (!me) return;
  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";
  const close = () => backdrop.remove();
  let newAvatarUrl = "";

  backdrop.innerHTML = `
    <button type="button" class="si-modal-close" aria-label="Close">✕</button>
    <div class="si-card-modal" style="max-width:440px;padding:24px;">
      <h3 style="margin:0 0 16px;">Edit profile</h3>
      <div style="display:flex;align-items:center;gap:14px;margin-bottom:14px;">
        <img id="siEditAvatarPreview" src="${escapeHtml(getSafeAvatar(me.avatarUrl, me.username))}" style="width:60px;height:60px;border-radius:50%;object-fit:cover;" />
        <label class="si-btn-secondary" style="cursor:pointer;">
          Change Profile Photo
          <input type="file" id="siEditAvatarFile" accept="image/*" hidden />
        </label>
      </div>
      <form id="siEditProfForm" style="display:flex;flex-direction:column;gap:12px;">
        <label style="font-size:12px;color:var(--text-muted);">Display name
          <input id="siEditName" class="si-input" value="${escapeHtml(me.displayName)}" />
        </label>
        <label style="font-size:12px;color:var(--text-muted);">Website
          <input id="siEditWeb" class="si-input" value="${escapeHtml(me.websiteUrl)}" placeholder="https://..." />
        </label>
        <label style="font-size:12px;color:var(--text-muted);">Bio
          <textarea id="siEditBio" class="si-input" rows="3">${escapeHtml(me.bio)}</textarea>
        </label>
        <button type="submit" class="si-btn-primary">Save changes</button>
      </form>
    </div>
  `;

  backdrop.querySelector(".si-modal-close")?.addEventListener("click", close);
  backdrop.addEventListener("click", (e) => { if (e.target === backdrop) close(); });

  backdrop.querySelector("#siEditAvatarFile")?.addEventListener("change", async (e) => {
    const picked = e.target.files?.[0];
    if (!picked) return;
    showToast("Uploading profile photo...");
    try {
      newAvatarUrl = await uploadMediaBlob(picked, `avatars/${me.id}`, false);
      const img = backdrop.querySelector("#siEditAvatarPreview");
      if (img) img.src = newAvatarUrl;
      showToast("Photo uploaded! Click Save changes.");
    } catch (err) {
      showToast(err?.message || "Avatar upload failed.");
    }
  });

  backdrop.querySelector("#siEditProfForm")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
      await updateMyProfile(me.id, {
        displayName: backdrop.querySelector("#siEditName").value,
        websiteUrl: backdrop.querySelector("#siEditWeb").value,
        bio: backdrop.querySelector("#siEditBio").value,
        avatarUrl: newAvatarUrl
      });
      state.currentProfile = await getUserProfile(me.id, true);
      state.activeProfileUser = state.currentProfile;
      showToast("Profile updated!");
      close();
      render(true);
    } catch (err) {
      showToast(err?.message || "Failed to update profile.");
    }
  });
  document.body.appendChild(backdrop);
}

async function openUserProfile(uid) {
  if (!uid) return;
  state.drawer = null;
  state.route = "profile";
  state.activeProfileUid = uid;
  state.activeProfileTab = "posts";
  state.activeProfileUser = await getUserProfile(uid, true);
  render(true);
}

function attachGlobalDelegates() {
  document.addEventListener("click", async (e) => {
    const navBtn = e.target.closest("[data-nav]");
    if (navBtn) {
      e.preventDefault();
      state.drawer = null;
      state.route = navBtn.dataset.nav;
      if (state.route === "profile") {
        state.activeProfileUid = state.firebaseUser?.uid || "";
        state.activeProfileUser = state.currentProfile;
      }
      render(true);
      window.scrollTo({ top: 0, behavior: "smooth" });
      return;
    }

    const drawerBtn = e.target.closest("[data-drawer]");
    if (drawerBtn) {
      const target = drawerBtn.dataset.drawer;
      state.drawer = state.drawer === target ? null : target;
      renderNavRail();
      renderDrawer();
      return;
    }

    if (e.target.closest("[data-close-drawer]")) {
      state.drawer = null;
      renderNavRail();
      renderDrawer();
      return;
    }

    if (e.target.closest("[data-open-apk]")) return openApkModal();
    if (e.target.closest("[data-open-login]")) return openLoginModal();

    if (e.target.closest("[data-logout]")) {
      await logoutAccount();
      showToast("Signed out.");
      return;
    }

    if (e.target.closest("[data-toggle-theme]")) {
      applyTheme(state.theme === "dark" ? "light" : "dark");
      renderNavRail();
      return;
    }

    if (e.target.closest("[data-create-trigger]")) {
      openCreateModal({
        currentUid: state.firebaseUser?.uid || "",
        onCreated: () => render(true),
        showToast,
        openLoginModal
      });
      return;
    }

    if (e.target.closest("[data-open-edit-profile]")) return openEditProfileModal();

    if (e.target.closest("#siClaimDailyBtn")) {
      try {
        const res = await claimDailyCheckInWeb(state.firebaseUser?.uid || "");
        triggerWebCoinCelebration("collect", `+${res.coins} Coins Collected! (Day ${res.day})`);
      } catch (err) {
        showToast(err?.message || "Could not claim today's check-in.");
      }
      return;
    }

    const profBtn = e.target.closest("[data-open-profile]");
    if (profBtn) return openUserProfile(profBtn.dataset.openProfile);

    const profTab = e.target.closest("[data-profile-tab]");
    if (profTab) {
      state.activeProfileTab = profTab.dataset.profileTab;
      render(true);
      return;
    }

    const delPostBtn = e.target.closest("[data-delete-post]");
    if (delPostBtn) {
      const pid = delPostBtn.dataset.deletePost;
      if (confirm("Delete this post?")) {
        try {
          await deleteOwnPost(pid);
          showToast("Post deleted");
        } catch (err) {
          showToast(err?.message || "Could not delete post.");
        }
      }
      return;
    }

    const openPostBtn = e.target.closest("[data-open-post]");
    if (openPostBtn) return openPostDetailModal(openPostBtn.dataset.openPost);

    const storyBtn = e.target.closest("[data-open-story-idx]");
    if (storyBtn) return openStoryViewer(Number(storyBtn.dataset.openStoryIdx));

    const muteBtn = e.target.closest("[data-toggle-mute]");
    if (muteBtn) {
      e.stopPropagation();
      state.reelsMuted = !state.reelsMuted;
      document.querySelectorAll("video").forEach((v) => { v.muted = state.reelsMuted; });
      document.querySelectorAll("[data-toggle-mute]").forEach((b) => { b.textContent = state.reelsMuted ? "🔇" : "🔊"; });
      return;
    }

    const carBtn = e.target.closest("[data-carousel-dir]");
    if (carBtn) {
      const pid = carBtn.dataset.postId;
      const p = state.posts.find((x) => x.id === pid);
      if (p) {
        const cur = state.carouselIndices.get(pid) || 0;
        const next = (cur + Number(carBtn.dataset.carouselDir) + p.mediaUrls.length) % p.mediaUrls.length;
        state.carouselIndices.set(pid, next);
        render(true);
      }
      return;
    }

    const likeBtn = e.target.closest("[data-like-post]");
    if (likeBtn) {
      if (!state.firebaseUser) return openLoginModal();
      const post = state.posts.find((p) => p.id === likeBtn.dataset.likePost);
      if (post) {
        try { await toggleLikePost(post, state.firebaseUser.uid); } catch (err) { showToast(err.message); }
      }
      return;
    }

    const saveBtn = e.target.closest("[data-save-post]");
    if (saveBtn) {
      if (!state.firebaseUser) return openLoginModal();
      const post = state.posts.find((p) => p.id === saveBtn.dataset.savePost);
      if (post) {
        try {
          const cur = state.savedSet.has(post.id);
          const nowSaved = await toggleSavePost(post, state.firebaseUser.uid, cur);
          if (nowSaved) state.savedSet.add(post.id);
          else state.savedSet.delete(post.id);
          syncPostCountersInPlace();
          showToast(nowSaved ? "Saved to profile" : "Removed from saved");
        } catch (err) {
          showToast(err?.message || "Could not update saved state.");
        }
      }
      return;
    }

    const shareBtn = e.target.closest("[data-share-post]");
    if (shareBtn) {
      const pid = shareBtn.dataset.sharePost;
      const p = state.posts.find((x) => x.id === pid);
      const param = p && p.mediaType === "video" ? "video" : "post";
      const basePath = window.location.pathname.indexOf("/Socialindia-/") === 0 ? "/Socialindia-/" : "/";
      const url = `${window.location.origin}${basePath}?${param}=${encodeURIComponent(pid)}`;
      if (navigator.share) {
        navigator.share({ title: "Social India", text: p?.caption || "Watch on Social India", url }).catch(() => {});
      } else {
        navigator.clipboard?.writeText(url);
        showToast("Share link copied: " + url);
      }
      return;
    }

    const followBtn = e.target.closest("[data-follow-uid]");
    if (followBtn) {
      if (!state.firebaseUser) return openLoginModal();
      const targetUid = followBtn.dataset.followUid;
      try {
        const nowF = await toggleFollowUser(targetUid, state.firebaseUser.uid, state.followingSet.has(targetUid));
        if (nowF) state.followingSet.add(targetUid);
        else state.followingSet.delete(targetUid);
        if (state.activeProfileUid === targetUid) {
          state.activeProfileUser = await getUserProfile(targetUid, true);
        }
        render(true);
      } catch (err) {
        showToast(err?.message || "Follow action failed.");
      }
      return;
    }

    const chatSelect = e.target.closest("[data-select-chat]");
    if (chatSelect) {
      state.activeChatUid = chatSelect.dataset.selectChat;
      render(true);
      return;
    }

    const msgUidBtn = e.target.closest("[data-message-uid]");
    if (msgUidBtn) {
      state.route = "messages";
      state.activeChatUid = msgUidBtn.dataset.messageUid;
      render(true);
      return;
    }
  });

  // Double-tap heart on photos
  document.addEventListener("dblclick", async (e) => {
    const box = e.target.closest("[data-media-dblclick]");
    if (!box) return;
    if (!state.firebaseUser) return openLoginModal();
    const post = state.posts.find((p) => p.id === box.dataset.mediaDblclick);
    if (!post) return;
    const heart = document.createElement("div");
    heart.className = "si-doubletap-heart";
    heart.innerHTML = `<svg viewBox="0 0 24 24" width="84" height="84" fill="#fff"><path d="M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z"/></svg>`;
    box.appendChild(heart);
    setTimeout(() => heart.remove(), 750);
    if (!post.likedByUserIds.includes(state.firebaseUser.uid)) {
      try { await toggleLikePost(post, state.firebaseUser.uid); } catch (err) { showToast(err?.message || "Like failed."); }
    }
  });

  // Forms: inline comments, DMs, Withdrawals
  document.addEventListener("submit", async (e) => {
    const commentForm = e.target.closest("[data-inline-comment-form]");
    if (commentForm) {
      e.preventDefault();
      if (!state.firebaseUser) return openLoginModal();
      const input = commentForm.querySelector("input");
      const val = input?.value?.trim();
      const post = state.posts.find((p) => p.id === commentForm.dataset.inlineCommentForm);
      if (val && post) {
        input.value = "";
        try {
          await addPostComment(post, state.firebaseUser.uid, val);
          showToast("Comment posted");
        } catch (err) {
          showToast(err?.message || "Comment failed.");
        }
      }
      return;
    }

    if (e.target.id === "siDmForm") {
      e.preventDefault();
      const input = document.getElementById("siDmInput");
      const text = input?.value?.trim();
      if (text && state.firebaseUser && state.activeChatUid) {
        input.value = "";
        try {
          await sendChatMessage(state.firebaseUser.uid, state.activeChatUid, text);
        } catch (err) {
          showToast(err?.message || "Message send failed.");
        }
      }
      return;
    }

    if (e.target.id === "siWithdrawForm") {
      e.preventDefault();
      const upiId = document.getElementById("siWithdrawUpi")?.value || "";
      const amount = document.getElementById("siWithdrawAmt")?.value || "";
      try {
        const amt = await submitWithdrawalWeb(state.firebaseUser?.uid || "", { amount, upiId });
        triggerWebCoinCelebration("withdraw", `₹${amt} Withdrawal Submitted!`);
        showToast("Withdrawal request submitted!");
      } catch (err) {
        showToast(err?.message || "Withdrawal failed.");
      }
    }
  });

  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape") {
      document.querySelectorAll(".si-modal-backdrop").forEach((m) => m.remove());
      if (state.drawer) {
        state.drawer = null;
        renderNavRail();
        renderDrawer();
      }
    }
  });

  window.addEventListener("beforeinstallprompt", (ev) => {
    ev.preventDefault();
    state.deferredInstallPrompt = ev;
  });
}

let currentPostsUid = "__init__";
function resolveSharedLinkTarget() {
  const params = new URLSearchParams(window.location.search || "");
  const videoId = params.get("video") || params.get("reel");
  if (videoId) return { kind: "video", id: videoId };
  const postId = params.get("post") || params.get("p");
  if (postId) return { kind: "post", id: postId };
  const userHandle = params.get("u") || params.get("profile");
  if (userHandle) return { kind: "profile", id: userHandle };
  const hash = window.location.hash || "";
  if (hash.startsWith("#post=")) return { kind: "post", id: hash.slice(6) };
  if (hash.startsWith("#video=")) return { kind: "video", id: hash.slice(7) };
  const path = window.location.pathname.replace(/^\/Socialindia-\//, "/");
  const m = path.match(/^\/(?:post|p|reel|video|u|profile)\/([^/?#]+)/);
  if (m) {
    const kind = path.startsWith("/u/") || path.startsWith("/profile/") ? "profile" : (path.startsWith("/reel/") || path.startsWith("/video/") ? "video" : "post");
    return { kind, id: decodeURIComponent(m[1]) };
  }
  return null;
}

function showAppDownloadGateForSharedLink(target) {
  if (!target || !target.id) return;
  const apkUrl = state.apkInfo?.downloadUrl || "https://github.com/abhinandanqe/Socialindia-/releases/latest";
  const appSchemeUrl = target.kind === "profile"
    ? `socialindia://profile/${encodeURIComponent(target.id)}`
    : target.kind === "video"
      ? `socialindia://reel/${encodeURIComponent(target.id)}`
      : `socialindia://post/${encodeURIComponent(target.id)}`;
  const existing = document.getElementById("siSharedGateModal");
  if (existing) existing.remove();
  const modal = document.createElement("div");
  modal.id = "siSharedGateModal";
  modal.style.cssText = "position:fixed;inset:0;z-index:9999;background:rgba(6,8,16,0.92);backdrop-filter:blur(14px);display:flex;align-items:center;justify-content:center;padding:20px;";
  modal.innerHTML = `
    <div style="max-width:410px;width:100%;background:#111524;border:1px solid rgba(0,229,255,0.35);border-radius:22px;padding:24px;text-align:center;color:#fff;box-shadow:0 24px 60px rgba(0,0,0,0.6);">
      <div style="width:68px;height:68px;margin:0 auto 14px;border-radius:18px;background:linear-gradient(135deg,#ee1d52,#00e5ff);display:flex;align-items:center;justify-content:center;font-size:30px;">📲</div>
      <h2 style="margin:0 0 8px;font-size:20px;font-weight:800;">Social India App Required</h2>
      <p style="margin:0 0 18px;font-size:13.5px;line-height:1.5;color:#cbd5e1;">
        ${target.kind === "profile" ? `View creator @${escapeHtml(target.id)} & full reels inside Social India.` : `Download Social India app to watch this ${target.kind === "video" ? "full HD Video / Reel" : "Post"} cleanly and interact.`}
      </p>
      <a href="${escapeHtml(apkUrl)}" target="_blank" rel="noopener" style="display:block;width:100%;padding:13px 16px;border-radius:14px;background:linear-gradient(90deg,#ee1d52,#ff7a00);color:#fff;font-weight:800;font-size:14px;text-decoration:none;margin-bottom:10px;">
        ⬇ Download Social India APK
      </a>
      <a href="${escapeHtml(appSchemeUrl)}" style="display:block;width:100%;padding:12px 16px;border-radius:14px;background:rgba(0,229,255,0.14);border:1px solid #00e5ff;color:#00e5ff;font-weight:700;font-size:13.5px;text-decoration:none;margin-bottom:10px;">
        Already Installed? Open Directly in App ↗
      </a>
      <button type="button" id="siContinuePreviewBtn" style="background:none;border:none;color:#94a3b8;font-size:12.5px;cursor:pointer;padding:6px;">
        Preview on Web
      </button>
    </div>`;
  document.body.appendChild(modal);
  document.getElementById("siContinuePreviewBtn")?.addEventListener("click", () => {
    modal.remove();
    if (target.kind !== "profile") openPostDetailModal(target.id);
  });
}

function attachPostsListener(uid) {
  const cleanUid = uid || "";
  if (cleanUid === currentPostsUid && unsubPosts) return;
  currentPostsUid = cleanUid;
  unsubPosts?.();
  unsubPosts = subscribePublicPosts((posts) => {
    state.postsLoaded = true;
    state.posts = posts;
    render(false);
    const sharedTarget = resolveSharedLinkTarget();
    if (!state.handledDeepLink && sharedTarget) {
      state.handledDeepLink = true;
      showAppDownloadGateForSharedLink(sharedTarget);
    }
  }, 60, cleanUid);
}

function bootstrap() {
  applyTheme(state.theme);
  applyWebIcon(state.webIconId);
  attachGlobalDelegates();

  const hash = window.location.hash;
  const cleanPath = window.location.pathname.replace(/^\/Socialindia-\//, "/");
  if (hash === "#reels" || cleanPath === "/reels") state.route = "reels";
  else if (hash === "#explore" || cleanPath === "/explore") state.route = "explore";
  else if (hash === "#messages" || cleanPath === "/messages") state.route = "messages";
  else if (hash === "#wallet" || cleanPath === "/wallet") state.route = "wallet";

  const wantsDownloadModal =
    hash === "#download" ||
    cleanPath === "/download" ||
    cleanPath === "/apk" ||
    new URLSearchParams(window.location.search || "").get("download") === "1";

  render(true);
  if (wantsDownloadModal) openApkModal();

  fetchLatestApkRelease().then((info) => {
    state.apkInfo = info;
    render(false);
    if (wantsDownloadModal && !document.querySelector(".si-modal-backdrop")) openApkModal();
  });

  attachPostsListener("");

  unsubStories = subscribeActiveStories((stories) => {
    state.stories = stories;
    render(false);
  });

  fetchSuggestedUsers("", 30).then((users) => {
    state.suggestedUsers = users;
    render(false);
  });

  subscribeAuth(async (firebaseUser, profile) => {
    state.firebaseUser = firebaseUser;
    state.currentProfile = profile;
    unsubNotifs?.();
    unsubChats?.();
    unsubWallet?.();

    const uid = firebaseUser?.uid || "";
    attachPostsListener(uid);

    if (uid) {
      const [following, saved, suggested] = await Promise.all([
        fetchFollowingSet(uid),
        fetchSavedPostIds(uid),
        fetchSuggestedUsers(uid, 30)
      ]);
      state.followingSet = following;
      state.savedSet = saved;
      state.suggestedUsers = suggested;

      unsubNotifs = subscribeNotifications(uid, (list) => {
        state.notifications = list;
        renderNavRail();
        if (state.drawer === "notifications") renderDrawer();
      });
      unsubChats = subscribeAllChats(uid, (msgs) => {
        state.chats = msgs;
        if (state.route === "messages") render(true);
      });
      unsubWallet = subscribeMyWallet(uid, (w) => {
        state.wallet = w;
        renderNavRail();
        if (state.route === "wallet") render(true);
      });
    } else {
      state.followingSet = new Set();
      state.savedSet = new Set();
      state.notifications = [];
      state.chats = [];
      state.wallet = { coins: 0, walletBalance: 0, streakDay: 0, lastCheckInDate: "", withdrawals: [] };
    }
    render(true);
  });
}

bootstrap();
