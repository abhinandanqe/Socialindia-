import {
  subscribeAuth,
  loginWithEmailOrUsername,
  signUpAccount,
  loginWithGoogle,
  resetPassword,
  logoutAccount,
  subscribePublicPosts,
  subscribeActiveStories,
  fetchSuggestedUsers,
  searchUsersLive,
  toggleLikePost,
  fetchSavedPostIds,
  toggleSavePost,
  subscribePostComments,
  addPostComment,
  fetchFollowingSet,
  toggleFollowUser,
  subscribeNotifications,
  subscribeAllChats,
  sendChatMessage,
  updateMyProfile,
  getUserProfile,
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
  apk: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 3v12m0 0-4-4m4 4 4-4"/><path d="M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"/></svg>`,
  comment: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><path d="M20.656 17.008a9.993 9.993 0 1 0-3.59 3.615L22 22Z"/></svg>`,
  share: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><line x1="22" y1="3" x2="9.2" y2="10"/><polygon points="11.7 20.3 22 3 2 3 9.2 10.1 11.7 20.3"/></svg>`,
  bookmark: `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2"><polygon points="20 21 12 13.44 4 21 4 3 20 3 20 21"/></svg>`,
  bookmarkFilled: `<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor"><polygon points="20 21 12 13.44 4 21 4 3 20 3 20 21"/></svg>`,
  verified: `<svg viewBox="0 0 40 40" width="14" height="14"><path fill="#0095F6" d="M19.998 3.094 14.638 0l-2.972 5.15H5.432v6.354L0 14.64 3.094 20 0 25.359l5.432 3.137v5.905h5.975L14.638 40l5.36-3.094L25.358 40l3.232-5.6h6.162v-6.01L40 25.359 36.905 20 40 14.641l-5.248-3.03v-6.46h-6.419L25.358 0l-5.36 3.094Zm7.415 11.225 2.254 2.287-11.43 11.5-6.835-6.93 2.244-2.258 4.587 4.581 9.18-9.18Z"/></svg>`,
  theme: `<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41"/></svg>`
};

const state = {
  route: "home", // home | explore | reels | messages | profile
  drawer: null, // null | search | notifications
  theme: localStorage.getItem("si_theme") || "dark",
  firebaseUser: null,
  currentProfile: null,
  posts: [],
  stories: [],
  suggestedUsers: [],
  notifications: [],
  chats: [],
  followingSet: new Set(),
  savedSet: new Set(),
  activeProfileUid: "",
  activeProfileTab: "posts",
  activeProfileUser: null,
  activeChatUid: "",
  activeReelIndex: 0,
  reelsMuted: true,
  carouselIndices: new Map(),
  apkInfo: {
    versionName: "10.9.0",
    versionCode: 109,
    fileSizeMb: 77.25,
    releaseDate: "2026-12-03",
    apkName: "SocialIndia-v10.9.0-code109.apk",
    downloadUrl: "https://github.com/abhinandanqe/Socialindia-/releases/latest",
    releasePageUrl: "https://github.com/abhinandanqe/Socialindia-/releases",
    notes: "Latest Official Android APK"
  }
};

let unsubPosts = null;
let unsubStories = null;
let unsubNotifs = null;
let unsubChats = null;
let toastTimer = null;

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
  toastTimer = setTimeout(() => {
    el.style.display = "none";
  }, 3200);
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
      img.style.opacity = "0.18";
    }
  }
}

window.__siImgErr = handleImgErrorChain;

function verifiedHtml(isVerified) {
  return isVerified ? `<span class="si-verified-badge" title="Verified">${ICONS.verified}</span>` : "";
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
        preload="metadata"
        style="${styleFilter}"
        data-drive-embed="${escapeHtml(driveEmbed)}"
      ></video>
      ${vStyle ? `<div class="si-vignette-overlay" style="${vStyle}"></div>` : ""}
      <button type="button" class="si-mute-pill" data-toggle-mute title="Mute / Unmute">
        ${state.reelsMuted ? "🔇" : "🔊"}
      </button>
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
  const cIdx = state.carouselIndices.get(post.id) || 0;
  const aspectClass = post.videoWidth > 0 && post.videoWidth > post.videoHeight ? "landscape" : "";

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
        ${post.userId && post.userId !== uid ? `
          <button type="button" class="si-follow-inline-btn ${isFollowing ? "following" : ""}" data-follow-uid="${escapeHtml(post.userId)}">
            ${isFollowing ? "Following" : "Follow"}
          </button>
        ` : ""}
      </div>

      <div class="si-post-media-box ${aspectClass}" data-media-dblclick="${escapeHtml(post.id)}">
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

        <div class="si-likes-count">${formatCompactCount(post.likesCount)} ${post.likesCount === 1 ? "like" : "likes"}${post.isVideo && post.viewsCount ? ` • ${formatCompactCount(post.viewsCount)} ${post.viewsCount === 1 ? "view" : "views"}` : ""}</div>
        ${post.caption ? `<div class="si-caption-line"><b data-open-profile="${escapeHtml(post.userId)}" style="cursor:pointer;">${escapeHtml(post.username)}</b> ${escapeHtml(post.caption)}</div>` : ""}
        <button type="button" class="si-comments-trigger" data-open-post="${escapeHtml(post.id)}">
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
              <div style="color:var(--text-muted);font-size:13px;">${escapeHtml(me.displayName)}</div>
            </div>
          </div>
          <button type="button" class="si-follow-inline-btn" data-logout>Log out</button>
        ` : `
          <div style="display:flex;align-items:center;gap:12px;">
            <img src="./assets/logo.svg" alt="Social India" style="width:44px;height:44px;border-radius:12px;" />
            <div>
              <div style="font-weight:700;">Social India Web</div>
              <div style="color:var(--text-muted);font-size:12px;">Sign in to like, chat & post</div>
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
          <img src="./assets/logo.svg" alt="APK" style="width:38px;height:38px;border-radius:10px;" />
          <div>
            <div style="font-weight:700;font-size:14px;">Get the Android App</div>
            <div style="color:var(--text-muted);font-size:12px;">v${escapeHtml(state.apkInfo.versionName)} • ${escapeHtml(state.apkInfo.fileSizeMb)} MB</div>
          </div>
        </div>
        <div style="font-size:12px;color:var(--text-muted);">Camera AR, Live Calls, Stories, Reels & instant auto-updates on Android.</div>
        <div style="display:flex;gap:8px;">
          <a href="${escapeHtml(state.apkInfo.downloadUrl)}" target="_blank" rel="noopener" class="si-btn-primary" style="flex:1;padding:8px 10px;font-size:12px;">Download APK</a>
          <button type="button" class="si-btn-secondary" data-open-apk style="font-size:12px;">Details</button>
        </div>
      </div>

      <div style="margin-top:18px;font-size:11px;color:var(--text-subtle);line-height:1.6;">
        Social India Desktop & Mobile Web • Real-time synced with Android App
      </div>
    </aside>
  `;
}

function renderHomeView() {
  if (!state.posts.length) {
    return `
      <div class="si-home-grid">
        <div class="si-feed-col">
          ${renderStoriesStrip()}
          <div style="padding:48px 20px;text-align:center;color:var(--text-muted);">Loading live Social India feed...</div>
        </div>
        ${renderRightSidebar()}
      </div>
    `;
  }
  return `
    <div class="si-home-grid">
      <div class="si-feed-col">
        ${renderStoriesStrip()}
        <div class="si-feed-stream">
          ${state.posts.map(renderPostCard).join("")}
        </div>
      </div>
      ${renderRightSidebar()}
    </div>
  `;
}

function renderExploreView() {
  return `
    <div class="si-container-wide">
      <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:16px;">
        <h2 style="margin:0;font-size:20px;">Explore Social India</h2>
        <span style="color:var(--text-muted);font-size:13px;">${state.posts.length} live posts & reels</span>
      </div>
      <div class="si-grid-3">
        ${state.posts.map((p) => {
          const thumb = p.posterUrl || p.mediaUrls[0] || "";
          const flt = ensureSvgFilterFor(p.filterId, p.filterIntensity, p.isFilterBaked);
          return `
            <div class="si-grid-tile" data-open-post="${escapeHtml(p.id)}">
              ${p.isVideo && !thumb
                ? `<video src="${escapeHtml(p.mediaUrls[0])}#t=0.1" muted playsinline preload="metadata" style="${flt.cssFilter !== "none" ? `filter:${flt.cssFilter};` : ""}"></video>`
                : `<img src="${escapeHtml(thumb)}" referrerpolicy="no-referrer" loading="lazy" data-raw-url="${escapeHtml(p.rawUrl)}" data-fallback-kind="media" onerror="window.__siImgErr(this)" style="${flt.cssFilter !== "none" ? `filter:${flt.cssFilter};` : ""}" />`
              }
              <span class="si-tile-type-icon">${p.isVideo ? "▶" : (p.mediaUrls.length > 1 ? "❏" : "")}</span>
              <div class="si-grid-hover">
                <span>♥ ${formatCompactCount(p.likesCount)}</span>
                <span>💬 ${formatCompactCount(p.commentsCount)}</span>
              </div>
            </div>
          `;
        }).join("")}
      </div>
    </div>
  `;
}

function renderReelsView() {
  const reels = state.posts.filter((p) => p.isVideo);
  if (!reels.length) {
    return `<div style="padding:80px 20px;text-align:center;color:var(--text-muted);">No video reels loaded yet.</div>`;
  }
  const idx = ((state.activeReelIndex % reels.length) + reels.length) % reels.length;
  state.activeReelIndex = idx;
  const r = reels[idx];
  const uid = state.firebaseUser?.uid || "";
  const isLiked = uid && r.likedByUserIds.includes(uid);
  const isSaved = uid && state.savedSet.has(r.id);

  return `
    <div class="si-reels-stage">
      <div class="si-reel-card">
        ${renderFilteredMediaHtml(r, 0, { autoplay: true, isReel: true })}
        <div class="si-reel-overlay-bottom">
          <div style="display:flex;align-items:center;gap:10px;margin-bottom:8px;">
            <img class="si-avatar-sm" src="${escapeHtml(getSafeAvatar(r.authorAvatar, r.username))}" alt="${escapeHtml(r.username)}" referrerpolicy="no-referrer" data-open-profile="${escapeHtml(r.userId)}" style="cursor:pointer;" />
            <b data-open-profile="${escapeHtml(r.userId)}" style="cursor:pointer;">${escapeHtml(r.username)}</b>
            ${verifiedHtml(r.isUserVerified)}
            ${r.userId !== uid ? `<button type="button" class="si-btn-secondary" style="padding:4px 10px;font-size:12px;background:rgba(255,255,255,0.2);color:#fff;" data-follow-uid="${escapeHtml(r.userId)}">${state.followingSet.has(r.userId) ? "Following" : "Follow"}</button>` : ""}
          </div>
          ${r.caption ? `<div style="font-size:13px;line-height:1.4;max-height:60px;overflow:hidden;">${escapeHtml(r.caption)}</div>` : ""}
          ${r.musicTrack ? `<div style="font-size:12px;opacity:0.88;margin-top:6px;">♫ ${escapeHtml(r.musicTrack)}</div>` : ""}
        </div>
      </div>

      <div class="si-reel-rail">
        <button type="button" class="si-reel-action" data-reel-step="-1" title="Previous Reel">⬆</button>
        <button type="button" class="si-reel-action" data-like-post="${escapeHtml(r.id)}">
          ${isLiked ? ICONS.heartFilled : ICONS.notifications}
          <span>${formatCompactCount(r.likesCount)}</span>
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
        <button type="button" class="si-reel-action" data-reel-step="1" title="Next Reel">⬇</button>
      </div>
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
        <div style="color:var(--text-muted);max-width:340px;">Sign in with your Social India account to message friends directly in real time across Android and Desktop Web.</div>
        <button type="button" class="si-btn-primary" data-open-login>Sign in to Messages</button>
      </div>
    `;
  }

  // Build peer list from active chats + suggested users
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
          <div style="display:flex;flex-wrap:wrap;align-items:center;gap:14px;">
            <span style="font-size:20px;font-weight:600;">${escapeHtml(u.username)}</span>
            ${verifiedHtml(u.isVerified)}
            ${isMe ? `
              <button type="button" class="si-btn-secondary" data-open-edit-profile>Edit profile</button>
              <button type="button" class="si-btn-secondary" data-open-apk>Get Android APK</button>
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
          ${shownList.map((p) => {
            const thumb = p.posterUrl || p.mediaUrls[0] || "";
            const flt = ensureSvgFilterFor(p.filterId, p.filterIntensity, p.isFilterBaked);
            return `
              <div class="si-grid-tile" data-open-post="${escapeHtml(p.id)}">
                ${p.isVideo && !thumb
                  ? `<video src="${escapeHtml(p.mediaUrls[0])}#t=0.1" muted playsinline preload="metadata" style="${flt.cssFilter !== "none" ? `filter:${flt.cssFilter};` : ""}"></video>`
                  : `<img src="${escapeHtml(thumb)}" referrerpolicy="no-referrer" loading="lazy" data-raw-url="${escapeHtml(p.rawUrl)}" data-fallback-kind="media" onerror="window.__siImgErr(this)" style="${flt.cssFilter !== "none" ? `filter:${flt.cssFilter};` : ""}" />`
                }
                <span class="si-tile-type-icon">${p.isVideo ? "▶" : ""}</span>
                <div class="si-grid-hover">
                  <span>♥ ${formatCompactCount(p.likesCount)}</span>
                  <span>💬 ${formatCompactCount(p.commentsCount)}</span>
                </div>
              </div>
            `;
          }).join("")}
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
          <input id="siSearchInput" type="search" class="si-search-input" placeholder="Search users or captions..." autofocus />
        </div>
      </div>
      <div class="si-drawer-body" id="siSearchResults">
        <div style="padding:12px 24px;font-weight:600;color:var(--text-muted);font-size:13px;">Suggested creators</div>
        ${state.suggestedUsers.slice(0, 12).map((u) => `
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
      if (!val) return;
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
    });
  } else if (state.drawer === "notifications") {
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
  if (!railEl) return;

  const isNav = (r) => !state.drawer && state.route === r;

  railEl.innerHTML = `
    <div>
      <a href="#home" class="si-brand-wrap" data-nav="home">
        <img class="si-brand-logo" src="./assets/logo.svg" alt="Social India" />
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

  const mTop = document.getElementById("siMobileTop");
  if (mTop) {
    mTop.innerHTML = `
      <div style="display:flex;align-items:center;gap:8px;" data-nav="home">
        <img src="./assets/logo.svg" alt="Social India" style="width:26px;height:26px;border-radius:6px;" />
        <span class="si-brand-wordmark" style="font-size:18px;">Social India</span>
      </div>
      <div style="display:flex;align-items:center;gap:8px;">
        <button type="button" class="si-btn-primary" style="padding:6px 10px;font-size:12px;" data-open-apk>Get APK</button>
        <button type="button" class="si-icon-btn" data-drawer="notifications">${ICONS.notifications}</button>
        <button type="button" class="si-icon-btn" data-nav="messages">${ICONS.messages}</button>
      </div>
    `;
  }

  const mBottom = document.getElementById("siMobileBottom");
  if (mBottom) {
    mBottom.innerHTML = `
      <button type="button" class="si-icon-btn" data-nav="home">${isNav("home") ? ICONS.homeActive : ICONS.home}</button>
      <button type="button" class="si-icon-btn" data-nav="explore">${ICONS.explore}</button>
      <button type="button" class="si-icon-btn" data-create-trigger>${ICONS.create}</button>
      <button type="button" class="si-icon-btn" data-nav="reels">${ICONS.reels}</button>
      <button type="button" class="si-icon-btn" data-nav="profile">
        <img class="si-nav-avatar" src="${escapeHtml(getSafeAvatar(me?.avatarUrl, me?.username || "SI"))}" alt="Me" referrerpolicy="no-referrer" />
      </button>
    `;
  }
}

function render() {
  renderNavRail();
  renderDrawer();

  const view = document.getElementById("siView");
  if (!view) return;
  if (state.route === "home") view.innerHTML = renderHomeView();
  else if (state.route === "explore") view.innerHTML = renderExploreView();
  else if (state.route === "reels") view.innerHTML = renderReelsView();
  else if (state.route === "messages") {
    view.innerHTML = renderMessagesView();
    const scroller = document.getElementById("siDmScroll");
    if (scroller) scroller.scrollTop = scroller.scrollHeight;
  } else if (state.route === "profile") {
    view.innerHTML = renderProfileView();
  }

  // Fallback video handling if a direct Google Drive stream hits CORS/binary restrictions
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
      }
    }, { once: true });
  });
}

function openPostDetailModal(postId) {
  const post = state.posts.find((p) => p.id === postId);
  if (!post) return;
  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";
  let unsubComments = null;

  const close = () => {
    unsubComments?.();
    backdrop.remove();
  };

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
          <div class="si-likes-count">${formatCompactCount(post.likesCount)} likes</div>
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
    const mLike = e.target.closest("[data-like-post]");
    if (mLike) {
      const likedNow = !(state.firebaseUser && post.likedByUserIds.includes(state.firebaseUser.uid));
      mLike.innerHTML = likedNow ? ICONS.heartFilled : ICONS.notifications;
      const likesLabel = backdrop.querySelector(".si-detail-sidebar .si-likes-count");
      if (likesLabel) {
        const nextCnt = Math.max(0, post.likesCount + (likedNow ? 1 : -1));
        likesLabel.textContent = `${formatCompactCount(nextCnt)} likes`;
      }
    }
    const mSave = e.target.closest("[data-save-post]");
    if (mSave) {
      const willSave = !state.savedSet.has(post.id);
      mSave.innerHTML = willSave ? ICONS.bookmarkFilled : ICONS.bookmark;
    }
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
    if (!state.firebaseUser) {
      openLoginModal();
      return;
    }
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

  const close = () => {
    clearTimeout(timer);
    backdrop.remove();
  };

  function showCurrent() {
    clearTimeout(timer);
    const group = state.stories[groupIdx];
    if (!group || !group.items.length) return close();
    const item = group.items[itemIdx] || group.items[0];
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
  backdrop.innerHTML = `
    <button type="button" class="si-modal-close" aria-label="Close">✕</button>
    <div class="si-card-modal">${renderApkDownloadModalContent(state.apkInfo)}</div>
  `;
  const close = () => backdrop.remove();
  backdrop.querySelector(".si-modal-close")?.addEventListener("click", close);
  backdrop.addEventListener("click", (e) => {
    if (e.target === backdrop) close();
    const copyBtn = e.target.closest("[data-copy-apk]");
    if (copyBtn) {
      navigator.clipboard?.writeText(copyBtn.dataset.copyApk);
      showToast("APK download link copied!");
    }
  });
  document.body.appendChild(backdrop);
}

function openLoginModal() {
  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";
  let mode = "login"; // login | signup | forgot

  const close = () => backdrop.remove();

  function renderAuth() {
    backdrop.innerHTML = `
      <button type="button" class="si-modal-close" aria-label="Close">✕</button>
      <div class="si-card-modal" style="max-width:400px;padding:30px 26px;">
        <div style="text-align:center;margin-bottom:18px;">
          <img src="./assets/logo.svg" alt="Social India" style="width:52px;height:52px;border-radius:14px;margin:0 auto 10px;" />
          <div class="si-brand-wordmark" style="font-size:24px;">Social India</div>
          <div style="color:var(--text-muted);font-size:13px;margin-top:4px;">
            ${mode === "signup" ? "Create an account synced with Android & Web" : mode === "forgot" ? "Reset your Social India password" : "Sign in to see photos, reels & chat"}
          </div>
        </div>

        <form id="siAuthForm" style="display:flex;flex-direction:column;gap:10px;">
          ${mode === "signup" ? `
            <input id="siAuthName" class="si-input" type="text" placeholder="Full name" required />
            <input id="siAuthUsername" class="si-input" type="text" placeholder="Username (e.g. rahul_sharma)" required />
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
      btn.addEventListener("click", () => {
        mode = btn.dataset.authMode;
        renderAuth();
      });
    });

    const errBox = backdrop.querySelector("#siAuthErr");
    const showErr = (m) => {
      errBox.textContent = m;
      errBox.style.display = "block";
    };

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
  backdrop.innerHTML = `
    <button type="button" class="si-modal-close" aria-label="Close">✕</button>
    <div class="si-card-modal" style="max-width:440px;padding:24px;">
      <h3 style="margin:0 0 16px;">Edit profile</h3>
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
  backdrop.querySelector("#siEditProfForm")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    await updateMyProfile(me.id, {
      displayName: backdrop.querySelector("#siEditName").value,
      websiteUrl: backdrop.querySelector("#siEditWeb").value,
      bio: backdrop.querySelector("#siEditBio").value
    });
    state.currentProfile = await getUserProfile(me.id);
    state.activeProfileUser = state.currentProfile;
    showToast("Profile updated!");
    close();
    render();
  });
  document.body.appendChild(backdrop);
}

async function openUserProfile(uid) {
  if (!uid) return;
  state.drawer = null;
  state.route = "profile";
  state.activeProfileUid = uid;
  state.activeProfileTab = "posts";
  state.activeProfileUser = await getUserProfile(uid);
  render();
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
      render();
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

    if (e.target.closest("[data-open-apk]")) {
      openApkModal();
      return;
    }

    if (e.target.closest("[data-open-login]")) {
      openLoginModal();
      return;
    }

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
        onCreated: () => render(),
        showToast,
        openLoginModal
      });
      return;
    }

    if (e.target.closest("[data-open-edit-profile]")) {
      openEditProfileModal();
      return;
    }

    const profBtn = e.target.closest("[data-open-profile]");
    if (profBtn) {
      openUserProfile(profBtn.dataset.openProfile);
      return;
    }

    const profTab = e.target.closest("[data-profile-tab]");
    if (profTab) {
      state.activeProfileTab = profTab.dataset.profileTab;
      render();
      return;
    }

    const openPostBtn = e.target.closest("[data-open-post]");
    if (openPostBtn) {
      openPostDetailModal(openPostBtn.dataset.openPost);
      return;
    }

    const storyBtn = e.target.closest("[data-open-story-idx]");
    if (storyBtn) {
      openStoryViewer(Number(storyBtn.dataset.openStoryIdx));
      return;
    }

    const muteBtn = e.target.closest("[data-toggle-mute]");
    if (muteBtn) {
      e.stopPropagation();
      state.reelsMuted = !state.reelsMuted;
      document.querySelectorAll("video").forEach((v) => { v.muted = state.reelsMuted; });
      muteBtn.textContent = state.reelsMuted ? "🔇" : "🔊";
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
        render();
      }
      return;
    }

    const likeBtn = e.target.closest("[data-like-post]");
    if (likeBtn) {
      if (!state.firebaseUser) return openLoginModal();
      const post = state.posts.find((p) => p.id === likeBtn.dataset.likePost);
      if (post) {
        try {
          await toggleLikePost(post, state.firebaseUser.uid);
        } catch (err) {
          showToast(err.message);
        }
      }
      return;
    }

    const saveBtn = e.target.closest("[data-save-post]");
    if (saveBtn) {
      if (!state.firebaseUser) return openLoginModal();
      const post = state.posts.find((p) => p.id === saveBtn.dataset.savePost);
      if (post) {
        const cur = state.savedSet.has(post.id);
        const nowSaved = await toggleSavePost(post, state.firebaseUser.uid, cur);
        if (nowSaved) state.savedSet.add(post.id);
        else state.savedSet.delete(post.id);
        render();
        showToast(nowSaved ? "Saved to profile" : "Removed from saved");
      }
      return;
    }

    const shareBtn = e.target.closest("[data-share-post]");
    if (shareBtn) {
      const url = `${window.location.origin}${window.location.pathname}#post=${shareBtn.dataset.sharePost}`;
      navigator.clipboard?.writeText(url);
      showToast("Post link copied!");
      return;
    }

    const followBtn = e.target.closest("[data-follow-uid]");
    if (followBtn) {
      if (!state.firebaseUser) return openLoginModal();
      const targetUid = followBtn.dataset.followUid;
      const nowF = await toggleFollowUser(targetUid, state.firebaseUser.uid, state.followingSet.has(targetUid));
      if (nowF) state.followingSet.add(targetUid);
      else state.followingSet.delete(targetUid);
      if (state.activeProfileUid === targetUid) {
        state.activeProfileUser = await getUserProfile(targetUid);
      }
      render();
      return;
    }

    const chatSelect = e.target.closest("[data-select-chat]");
    if (chatSelect) {
      state.activeChatUid = chatSelect.dataset.selectChat;
      render();
      return;
    }

    const msgUidBtn = e.target.closest("[data-message-uid]");
    if (msgUidBtn) {
      state.route = "messages";
      state.activeChatUid = msgUidBtn.dataset.messageUid;
      render();
      return;
    }

    const reelStep = e.target.closest("[data-reel-step]");
    if (reelStep) {
      state.activeReelIndex += Number(reelStep.dataset.reelStep);
      render();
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
      await toggleLikePost(post, state.firebaseUser.uid);
    }
  });

  // Inline comment & DM send forms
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
        await addPostComment(post, state.firebaseUser.uid, val);
        showToast("Comment posted");
      }
      return;
    }

    if (e.target.id === "siDmForm") {
      e.preventDefault();
      const input = document.getElementById("siDmInput");
      const text = input?.value?.trim();
      if (text && state.firebaseUser && state.activeChatUid) {
        input.value = "";
        await sendChatMessage(state.firebaseUser.uid, state.activeChatUid, text);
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
    } else if (state.route === "reels" && (e.key === "ArrowDown" || e.key === "ArrowUp")) {
      state.activeReelIndex += e.key === "ArrowDown" ? 1 : -1;
      render();
    }
  });
}

function bootstrap() {
  applyTheme(state.theme);
  attachGlobalDelegates();

  // Check hash / query links (e.g. #download, #reels, #post=...)
  const hash = window.location.hash;
  if (hash === "#reels") state.route = "reels";
  else if (hash === "#explore") state.route = "explore";
  else if (hash === "#messages") state.route = "messages";

  render();

  // Live GitHub Releases latest APK check
  fetchLatestApkRelease().then((info) => {
    state.apkInfo = info;
    render();
    if (hash === "#download") openApkModal();
  });

  // Live public feed & stories
  unsubPosts = subscribePublicPosts((posts) => {
    state.posts = posts;
    render();
    if (hash.startsWith("#post=")) {
      openPostDetailModal(hash.slice(6));
    }
  });
  unsubStories = subscribeActiveStories((stories) => {
    state.stories = stories;
    render();
  });
  fetchSuggestedUsers("", 24).then((users) => {
    state.suggestedUsers = users;
    render();
  });

  // Auth listener for personal likes, saves, DMs & notifications
  subscribeAuth(async (firebaseUser, profile) => {
    state.firebaseUser = firebaseUser;
    state.currentProfile = profile;
    unsubNotifs?.();
    unsubChats?.();

    if (firebaseUser) {
      const [following, saved, suggested] = await Promise.all([
        fetchFollowingSet(firebaseUser.uid),
        fetchSavedPostIds(firebaseUser.uid),
        fetchSuggestedUsers(firebaseUser.uid, 24)
      ]);
      state.followingSet = following;
      state.savedSet = saved;
      state.suggestedUsers = suggested;

      unsubNotifs = subscribeNotifications(firebaseUser.uid, (list) => {
        state.notifications = list;
        renderNavRail();
        if (state.drawer === "notifications") renderDrawer();
      });
      unsubChats = subscribeAllChats(firebaseUser.uid, (msgs) => {
        state.chats = msgs;
        if (state.route === "messages") render();
      });
    } else {
      state.followingSet = new Set();
      state.savedSet = new Set();
      state.notifications = [];
      state.chats = [];
    }
    render();
  });
}

bootstrap();
