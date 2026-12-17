import { state, getActiveBrandLogoUrl, hasActiveUnseenStory } from "./state.js";
import { ICONS } from "./icons.js";
import { escapeHtml } from "./apk-modal.js";
import { avatarFallbackDataUri } from "./media.js";
import { formatCompactCount } from "./api.js";

function safeAvatar(url, name) {
  return url || avatarFallbackDataUri(name || "SI");
}

export function renderStoryAvatarHtml(user, sizePx = 36, extraAttrs = "") {
  const uid = user?.id || "";
  const st = hasActiveUnseenStory(uid);
  const ringClass = st.isLive
    ? "si-ring-live"
    : st.hasStory
      ? (st.closeFriends ? "si-ring-cf" : st.seen ? "si-ring-seen" : "si-ring-unseen")
      : "";
  const innerSize = Math.max(20, sizePx - (st.hasStory || st.isLive ? 5 : 0));
  return `
    <span class="si-story-avatar-wrap ${ringClass}" style="width:${sizePx}px;height:${sizePx}px;" ${st.hasStory ? `data-open-story-uid="${escapeHtml(uid)}"` : ""} ${extraAttrs}>
      <img class="si-story-avatar-img" style="width:${innerSize}px;height:${innerSize}px;" src="${escapeHtml(safeAvatar(user?.avatarUrl, user?.username || "SI"))}" alt="${escapeHtml(user?.username || "User")}" referrerpolicy="no-referrer" onerror="window.__siImgErr(this)" />
      ${st.isLive ? `<span class="si-live-chip">LIVE</span>` : ""}
    </span>
  `;
}

export function renderTopHeader() {
  const mTop = document.getElementById("siMobileTop");
  if (!mTop) return;

  // Hide mobile header cleanly on full-screen routes (Reels, Active Chat, Admin, 3D Map) just like Android
  const hideHeader =
    state.route === "reels" ||
    (state.route === "messages" && Boolean(state.activeChatUid)) ||
    state.route === "world_map" ||
    state.route === "daily_rewards" ||
    state.route === "admin_panel";

  mTop.style.display = hideHeader ? "none" : "";
  if (hideHeader) return;

  if (state.route !== "home") {
    const titleMap = {
      discover: "Explore & Search",
      messages: state.currentProfile?.username || "Messages",
      profile: state.activeProfileUser?.username || state.currentProfile?.username || "Profile",
      wallet: "Creator Wallet & Coins",
      store: "Social India Store",
      leaderboard: "Creator Leaderboard",
      brand_collabs: "Brand Collabs",
      ai_hub: "AI Studio & Hub",
      templates: "Reels Templates",
      cosmetics_store: "Frames & Themes"
    };
    const showBack = !["home", "reels", "messages", "discover", "profile"].includes(state.route);
    mTop.innerHTML = `
      <div class="si-mobile-top-row">
        <div class="si-top-left-group">
          ${showBack ? `<button type="button" class="si-icon-btn si-bounce" data-go-back aria-label="Back">${ICONS.arrowBack}</button>` : `<button type="button" class="si-icon-btn si-bounce" data-create-trigger aria-label="Create">${ICONS.add}</button>`}
        </div>
        <div class="si-top-subpage-title">${escapeHtml(titleMap[state.route] || "Social India")}</div>
        <div class="si-top-right-group">
          <button type="button" class="si-icon-btn si-bounce" data-nav="wallet" aria-label="Wallet" title="Wallet">${ICONS.wallet}</button>
          <button type="button" class="si-icon-btn si-bounce" data-open-apk aria-label="Get APK" title="Download APK">${ICONS.apk}</button>
        </div>
      </div>
    `;
    return;
  }

  const unreadNotifs = state.notifications.filter((n) => !n.isRead).length;
  const modePill = state.feedMode === "FOR_YOU" ? "" : `<span class="si-feed-mode-pill">${state.feedMode === "FOLLOWING" ? "Following" : "Favorites"}</span>`;

  mTop.innerHTML = `
    <div class="si-mobile-top-row">
      <button type="button" class="si-icon-btn si-bounce" data-create-trigger aria-label="Create">${ICONS.add}</button>

      <div class="si-wordmark-wrap">
        <button type="button" class="si-wordmark-trigger si-bounce" id="siFeedModeBtn" aria-expanded="${state.showFeedMenu}">
          <span class="si-cursive-brand">Social India</span>
          ${modePill}
          <span class="si-chevron-icon">${ICONS.chevronDown}</span>
        </button>

        ${state.showFeedMenu ? `
          <div class="si-feed-dropdown" id="siFeedDropdown" role="menu">
            <button type="button" class="si-dd-item ${state.feedMode === "FOR_YOU" ? "selected" : ""}" data-feed-mode="FOR_YOU">
              <span>✨ For You</span>${state.feedMode === "FOR_YOU" ? ICONS.check : ""}
            </button>
            <button type="button" class="si-dd-item ${state.feedMode === "FOLLOWING" ? "selected" : ""}" data-feed-mode="FOLLOWING">
              <span>👥 Following</span>${state.feedMode === "FOLLOWING" ? ICONS.check : ""}
            </button>
            <button type="button" class="si-dd-item ${state.feedMode === "FAVORITES" ? "selected" : ""}" data-feed-mode="FAVORITES">
              <span>⭐ Favorites</span>${state.feedMode === "FAVORITES" ? ICONS.check : ""}
            </button>
            <div class="si-dd-divider"></div>
            <button type="button" class="si-dd-item" data-nav="store">
              <span>🛍️ Social India Store</span>
            </button>
            <button type="button" class="si-dd-item" data-refresh-feed>
              <span>🔄 Refresh Realtime Feed</span>
            </button>
            <button type="button" class="si-dd-item" data-open-account-switcher>
              <span>👤 Switch Account</span>
            </button>
            <button type="button" class="si-dd-item" data-nav="discover">
              <span>🧭 Explore Creators</span>
            </button>
            <button type="button" class="si-dd-item" data-nav="ai_hub">
              <span>🤖 AI Studio &amp; Hub</span>
            </button>
            <button type="button" class="si-dd-item" data-nav="leaderboard">
              <span>🏆 Creator Leaderboard</span>
            </button>
            <button type="button" class="si-dd-item" data-nav="world_map">
              <span>🌍 Live 3D World Map</span>
            </button>
            <div class="si-dd-divider"></div>
            <button type="button" class="si-dd-item" data-toggle-datasaver>
              <span>⚡ ${state.dataSaver ? "Data Saver / Lite Mode: ON" : "Data Saver / Lite Mode"}</span>
            </button>
          </div>
        ` : ""}
      </div>

      <button type="button" class="si-icon-btn si-bounce si-notif-btn" data-drawer="notifications" aria-label="Activity">
        ${ICONS.heart}
        ${unreadNotifs > 0 ? `<span class="si-badge-dot">${Math.min(unreadNotifs, 99)}</span>` : ""}
      </button>
    </div>
  `;
}

export function renderNavChrome() {
  renderTopHeader();

  const uid = state.firebaseUser?.uid || "";
  const me = state.currentProfile;
  const unreadNotifs = state.notifications.filter((n) => !n.isRead).length;
  const unreadMsgs = state.chats.filter((m) => m.receiverId === uid && !m.isRead).length;
  const logoSrc = getActiveBrandLogoUrl();
  const isNav = (r) => !state.drawer && state.route === r;

  // Desktop / Tablet Instagram-aligned Left Rail
  const railEl = document.getElementById("siRail");
  if (railEl) {
    railEl.innerHTML = `
      <div>
        <a href="#home" class="si-brand-wrap si-bounce" data-nav="home">
          <img class="si-brand-logo" src="${escapeHtml(logoSrc)}" alt="Social India" />
          <span class="si-cursive-brand" style="font-size:24px;">Social India</span>
        </a>

        <nav class="si-nav-list">
          <button type="button" class="si-nav-item si-bounce ${isNav("home") ? "active" : ""}" data-nav="home">
            <span class="si-nav-icon">${isNav("home") ? ICONS.homeActive : ICONS.home}</span>
            <span class="si-nav-label">Home</span>
          </button>
          <button type="button" class="si-nav-item si-bounce ${isNav("reels") ? "active" : ""}" data-nav="reels">
            <span class="si-nav-icon">${isNav("reels") ? ICONS.reelsActive : ICONS.reels}</span>
            <span class="si-nav-label">Reels</span>
          </button>
          <button type="button" class="si-nav-item si-bounce ${isNav("messages") ? "active" : ""}" data-nav="messages">
            <span class="si-nav-icon">${isNav("messages") ? ICONS.messagesActive : ICONS.messages}${unreadMsgs > 0 ? `<span class="si-unread-dot"></span>` : ""}</span>
            <span class="si-nav-label">Messages</span>
          </button>
          <button type="button" class="si-nav-item si-bounce ${isNav("discover") ? "active" : ""}" data-nav="discover">
            <span class="si-nav-icon">${isNav("discover") ? ICONS.searchActive : ICONS.search}</span>
            <span class="si-nav-label">Search &amp; Explore</span>
          </button>
          <button type="button" class="si-nav-item si-bounce ${state.drawer === "notifications" ? "active" : ""}" data-drawer="notifications">
            <span class="si-nav-icon">${ICONS.heart}${unreadNotifs > 0 ? `<span class="si-badge-dot">${Math.min(unreadNotifs, 99)}</span>` : ""}</span>
            <span class="si-nav-label">Notifications</span>
          </button>
          <button type="button" class="si-nav-item si-bounce" data-create-trigger>
            <span class="si-nav-icon">${ICONS.createBox}</span>
            <span class="si-nav-label">Create</span>
          </button>
          <button type="button" class="si-nav-item si-bounce ${isNav("wallet") ? "active" : ""}" data-nav="wallet">
            <span class="si-nav-icon">${ICONS.wallet}</span>
            <span class="si-nav-label">Wallet &amp; Coins</span>
          </button>
          <button type="button" class="si-nav-item si-bounce ${isNav("world_map") ? "active" : ""}" data-nav="world_map">
            <span class="si-nav-icon">${ICONS.globe}</span>
            <span class="si-nav-label">3D World Map</span>
          </button>
          ${me?.isAdmin ? `
            <button type="button" class="si-nav-item si-bounce ${isNav("admin_panel") ? "active" : ""}" data-nav="admin_panel">
              <span class="si-nav-icon">${ICONS.sparkles}</span>
              <span class="si-nav-label">Admin Panel</span>
            </button>
          ` : ""}
          <button type="button" class="si-nav-item si-bounce ${isNav("profile") ? "active" : ""}" data-nav="profile">
            <span class="si-nav-icon">${renderStoryAvatarHtml(me || { id: uid, username: "SI" }, 26)}</span>
            <span class="si-nav-label">Profile</span>
          </button>
        </nav>
      </div>

      <div class="si-rail-footer">
        <button type="button" class="si-nav-item si-apk-pill si-bounce" data-open-apk>
          <span class="si-nav-icon">${ICONS.apk}</span>
          <span class="si-nav-label">Get Android APK</span>
        </button>
        <button type="button" class="si-nav-item si-bounce" data-toggle-theme>
          <span class="si-nav-icon">${ICONS.theme}</span>
          <span class="si-nav-label">${state.theme === "dark" ? "Light mode" : "Dark mode"}</span>
        </button>
        ${uid ? `
          <button type="button" class="si-nav-item si-bounce" data-open-account-switcher>
            <span class="si-nav-icon">⇄</span>
            <span class="si-nav-label">Switch Account</span>
          </button>
        ` : `
          <button type="button" class="si-nav-item si-bounce" data-open-login>
            <span class="si-nav-icon">→</span>
            <span class="si-nav-label" style="color:var(--accent);font-weight:700;">Log in / Sign up</span>
          </button>
        `}
      </div>
    `;
  }

  // Exact 5-Tab Floating Liquid Glass Pill Bottom Nav (ShortsApp.kt:2305-2460)
  // Hides dynamically when inside an active chat thread, comments sheet, story viewer, or overlay!
  const hideBottom =
    state.overlayDepth > 0 ||
    (state.route === "messages" && Boolean(state.activeChatUid)) ||
    state.route === "admin_panel";

  const mBottom = document.getElementById("siMobileBottom");
  const mFade = document.getElementById("siNavFade");
  if (mBottom) {
    mBottom.classList.toggle("hidden", hideBottom);
    mBottom.classList.toggle("reels-glass", state.route === "reels");
    if (!hideBottom) {
      const myAvatarUrl = safeAvatar(me?.avatarUrl, me?.username || "SI");
      const myStory = hasActiveUnseenStory(uid);
      const profileRingCls = myStory.hasStory
        ? (myStory.seen ? "si-ring-seen" : "si-ring-unseen")
        : (isNav("profile") ? "si-profile-selected-ring" : "");

      mBottom.innerHTML = `
        <button type="button" class="si-dock-btn si-bounce ${isNav("home") ? "active" : ""}" data-nav="home" aria-label="Home">
          ${isNav("home") ? ICONS.homeActive : ICONS.home}
        </button>
        <button type="button" class="si-dock-btn si-bounce ${isNav("reels") ? "active" : ""}" data-nav="reels" aria-label="Reels">
          <span class="si-dock-pill-wrap ${isNav("reels") ? "selected" : ""}">${isNav("reels") ? ICONS.reelsActive : ICONS.reels}</span>
        </button>
        <button type="button" class="si-dock-btn si-bounce ${isNav("messages") ? "active" : ""}" data-nav="messages" aria-label="Messages">
          <span style="position:relative;display:inline-flex;">
            ${isNav("messages") ? ICONS.messagesActive : ICONS.messages}
            ${unreadMsgs > 0 ? `<span class="si-unread-dot"></span>` : ""}
          </span>
        </button>
        <button type="button" class="si-dock-btn si-bounce ${isNav("discover") ? "active" : ""}" data-nav="discover" aria-label="Search">
          ${isNav("discover") ? ICONS.searchActive : ICONS.search}
        </button>
        <button type="button" class="si-dock-btn si-bounce ${isNav("profile") ? "active" : ""}" data-nav="profile" id="siBottomProfileBtn" aria-label="Profile (hold to switch account)">
          <span class="si-dock-avatar-ring ${profileRingCls}">
            <img src="${escapeHtml(myAvatarUrl)}" alt="Profile" referrerpolicy="no-referrer" onerror="window.__siImgErr(this)" />
          </span>
        </button>
      `;
    }
  }
  if (mFade) {
    mFade.classList.toggle("hidden", hideBottom);
    mFade.classList.toggle("reels-glass", state.route === "reels");
  }
}
