import { state, applyTheme, getActiveBrandLogoUrl } from "./state.js";
import { ICONS } from "./icons.js";
import { renderNavChrome, renderTopHeader } from "./nav.js";
import { showSplash2027IfNeeded } from "./splash.js";
import {
  startRainbowGlitterLoops,
  emitDustDissolveFromElement,
  spawnDoubleTapHeart,
  triggerWebCoinCelebration
} from "./effects.js";
import { renderHomeView } from "./screens/home.js";
import { renderReelsView } from "./screens/reels.js";
import { renderDiscoverView, discoverState } from "./screens/discover.js";
import { renderMessagesView, chatUiState, getChatPairId } from "./screens/messages.js";
import { renderProfileView } from "./screens/profile.js";
import {
  proSuiteState,
  renderWalletView,
  renderDailyRewardsView,
  renderStoreView,
  renderLeaderboardView,
  renderWorldMapView,
  renderProToolPlaceholderOrRoute
} from "./screens/wallet.js";
import {
  openCommentsSheet,
  openSuperGiftSheet,
  openRepostNoteOverlay,
  openAudioPickerSheet,
  openNoteModal,
  openStoryViewerModal,
  openExclusiveUnlockSheet,
  openShareSheet,
  openPostOptionsSheet,
  openQrAndScannerModal,
  openLoginModal,
  openEditProfileModal,
  openAccountSwitcherSheet
} from "./sheets.js";
import {
  APP_ICON_EDITIONS,
  escapeHtml,
  renderApkDownloadModalContent
} from "./apk-modal.js";
import { openCreateModal } from "./create-modal.js";
import {
  subscribeAuth,
  subscribePublicPosts,
  subscribeActiveStories,
  fetchSuggestedUsers,
  searchUsersLive,
  toggleLikePost,
  toggleSavePost,
  addPostComment,
  fetchFollowingSet,
  fetchSavedPostIds,
  toggleFollowUser,
  subscribeNotifications,
  markAllNotificationsRead,
  subscribeAllChats,
  getUserProfile,
  subscribeMyWallet,
  claimDailyCheckInWeb,
  submitWithdrawalWeb,
  fetchLatestApkRelease,
  formatCompactCount,
  timeAgo
} from "./api.js";
import {
  subscribeStoryIndexAndSeen,
  subscribeActiveNotes,
  fetchUserRepostIds,
  toggleStrictDbRepost,
  subscribeSpinConfig,
  subscribeActiveLuckyBoxes,
  spinWheelWeb,
  dropLuckyBoxWeb,
  grabLuckyBoxWeb,
  convertCoinsToInrWeb,
  convertInrToCoinsWeb,
  saveBankOrUpiWeb,
  applyMonetizationWeb,
  sendRichChatMessage,
  deleteChatMessageForMe,
  subscribeTypingIndicator,
  setTypingIndicator,
  subscribeCallHistory,
  logCallRecord,
  fetchStoreProducts,
  fetchLeaderboardCreators,
  fetchAdminPendingWithdrawals,
  fetchAdminDrivePool,
  callCloudFn,
  uploadMediaSecureDriveOrStorage
} from "./api-ext.js";
import { avatarFallbackDataUri, getFallbackImageUrls } from "./media.js";

let unsubPosts = null;
let unsubStories = null;
let unsubStoryIdx = null;
let unsubNotes = null;
let unsubNotifs = null;
let unsubChats = null;
let unsubWallet = null;
let unsubSpin = null;
let unsubBoxes = null;
let unsubCalls = null;
let unsubTyping = null;
let reelsObserver = null;
let toastTimer = null;
const routeHistory = [];

function showToast(msg) {
  let el = document.getElementById("siToast");
  if (!el) {
    el = document.createElement("div");
    el.id = "siToast";
    el.className = "si-toast";
    document.body.appendChild(el);
  }
  el.textContent = msg;
  el.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove("show"), 3100);
}

window.__siImgErr = function (img) {
  const raw = img.dataset.rawUrl || "";
  const step = Number(img.dataset.errStep || "0");
  const list = getFallbackImageUrls(raw);
  if (step + 1 < list.length) {
    img.dataset.errStep = String(step + 1);
    img.src = list[step + 1];
  } else if ((img.dataset.fallbackKind || "avatar") === "avatar") {
    img.src = avatarFallbackDataUri(img.alt || "SI");
  } else {
    img.style.display = "none";
  }
};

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

function navigateTo(route, { pushHist = true } = {}) {
  if (state.route !== route && pushHist) {
    routeHistory.push(state.route);
  }
  state.drawer = null;
  state.showFeedMenu = false;
  state.route = route;
  if (route === "profile" && !state.activeProfileUid) {
    state.activeProfileUid = state.firebaseUser?.uid || "";
    state.activeProfileUser = state.currentProfile;
  }
  if (route === "store") fetchStoreProducts().then((p) => { proSuiteState.products = p; render(true); });
  if (route === "leaderboard") fetchLeaderboardCreators().then((l) => { proSuiteState.leaderboard = l; render(true); });
  if (route === "admin_panel" && state.currentProfile?.isAdmin) {
    Promise.all([fetchAdminPendingWithdrawals(), fetchAdminDrivePool()]).then(([w, d]) => {
      proSuiteState.adminWithdrawals = w;
      proSuiteState.adminDrives = d;
      render(true);
    });
  }
  applyTheme(state.theme);
  render(true);
  window.scrollTo({ top: 0, behavior: "smooth" });
}

function goBack() {
  const prev = routeHistory.pop() || "home";
  navigateTo(prev, { pushHist: false });
}

function renderDrawer() {
  const drawerEl = document.getElementById("siDrawer");
  if (!drawerEl) return;
  if (!state.drawer) {
    drawerEl.classList.remove("open");
    return;
  }
  drawerEl.classList.add("open");

  if (state.firebaseUser?.uid) markAllNotificationsRead(state.firebaseUser.uid, state.notifications);
  drawerEl.innerHTML = `
    <div class="si-drawer-header">
      <div style="display:flex;justify-content:space-between;align-items:center;">
        <h3 style="margin:0;font-size:18px;">Notifications</h3>
        <button type="button" data-close-drawer class="si-icon-btn">✕</button>
      </div>
    </div>
    <div class="si-drawer-body">
      ${!state.firebaseUser ? `
        <div class="si-empty-state"><p>Sign in to see likes, comments &amp; follows.</p><button type="button" class="si-btn-primary si-bounce" data-open-login>Log in</button></div>
      ` : state.notifications.length === 0 ? `
        <div class="si-empty-state"><p>No notifications yet.</p></div>
      ` : state.notifications.map((n) => `
        <div class="si-dm-user-row si-bounce" ${n.postId ? `data-open-comments="${escapeHtml(n.postId)}"` : `data-open-profile="${escapeHtml(n.actorId)}"`}>
          <img class="si-avatar-sm" style="width:40px;height:40px;" src="${escapeHtml(n.actorAvatar || avatarFallbackDataUri(n.actorUsername))}" alt="" onerror="window.__siImgErr(this)" />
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

function openApkModal() {
  state.overlayDepth++;
  renderNavChrome();
  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";
  const close = () => { backdrop.remove(); state.overlayDepth = Math.max(0, state.overlayDepth - 1); renderNavChrome(); };

  function drawModal() {
    backdrop.innerHTML = `
      <div class="si-card-modal">
        <button type="button" class="si-modal-close" aria-label="Close">✕</button>
        ${renderApkDownloadModalContent(state.apkInfo, state.webIconId, Boolean(state.deferredInstallPrompt))}
      </div>
    `;
    backdrop.querySelector(".si-modal-close")?.addEventListener("click", close);
    backdrop.querySelector("#siInstallPwaBtn")?.addEventListener("click", async () => {
      if (!state.deferredInstallPrompt) return;
      state.deferredInstallPrompt.prompt();
      await state.deferredInstallPrompt.userChoice;
      state.deferredInstallPrompt = null;
      drawModal();
    });
  }
  backdrop.addEventListener("click", (e) => {
    if (e.target === backdrop) return close();
    const copyBtn = e.target.closest("[data-copy-apk]");
    if (copyBtn) { navigator.clipboard?.writeText(copyBtn.dataset.copyApk); showToast("APK link copied!"); }
    const pick = e.target.closest("[data-select-web-icon]");
    if (pick) {
      const found = APP_ICON_EDITIONS.find((x) => x.id === pick.dataset.selectWebIcon);
      if (found) {
        state.webIconId = found.id;
        localStorage.setItem("si_web_icon", found.id);
        const fav = document.getElementById("siFavicon");
        if (fav) fav.href = found.src;
        renderNavChrome();
        drawModal();
        showToast("Icon updated!");
      }
    }
  });
  document.body.appendChild(backdrop);
  drawModal();
}

function openSettingsModal() {
  state.overlayDepth++;
  renderNavChrome();
  const backdrop = document.createElement("div");
  backdrop.className = "si-sheet-backdrop";
  const close = () => { backdrop.remove(); state.overlayDepth = Math.max(0, state.overlayDepth - 1); renderNavChrome(); };
  backdrop.innerHTML = `
    <div class="si-bottom-sheet">
      <div class="si-sheet-grabber"></div>
      <div class="si-options-list">
        <button type="button" class="si-opt-row si-bounce" data-toggle-theme>🎨 Switch to ${state.theme === "dark" ? "Light Theme" : "Dark Theme"}</button>
        <button type="button" class="si-opt-row si-bounce" data-toggle-datasaver>⚡ Data Saver: ${state.dataSaver ? "ON" : "OFF"}</button>
        <button type="button" class="si-opt-row si-bounce" data-nav="wallet">🪙 Creator Wallet &amp; Monetisation</button>
        <button type="button" class="si-opt-row si-bounce" data-open-apk>⬇ Download Social India APK</button>
        ${state.currentProfile?.isAdmin ? `<button type="button" class="si-opt-row si-bounce" data-nav="admin_panel">🛡️ Open Admin Panel</button>` : ""}
        <button type="button" class="si-opt-row si-bounce danger" data-open-account-switcher>⇄ Switch / Log out Account</button>
      </div>
    </div>
  `;
  backdrop.addEventListener("click", (e) => {
    if (e.target === backdrop || e.target.closest("button")) close();
  });
  document.body.appendChild(backdrop);
}

function openCallOverlay(peer, callType = "voice") {
  const uid = state.firebaseUser?.uid || "";
  if (!uid || !peer?.id) return;
  const startedMs = Date.now();
  let sec = 0;
  let connected = false;
  let muted = false;
  let timerId = null;

  const overlay = document.createElement("div");
  overlay.className = "si-call-overlay";
  state.overlayDepth++;
  renderNavChrome();

  function draw() {
    const mm = String(Math.floor(sec / 60)).padStart(2, "0");
    const ss = String(sec % 60).padStart(2, "0");
    overlay.innerHTML = `
      <div class="si-call-top-bar">
        <span></span>
        <b>${callType === "video" ? "Video Call" : "Voice Call"}</b>
        <span></span>
      </div>
      <div class="si-call-center">
        <div class="si-call-avatar-halo ${connected ? "connected" : "ringing"}">
          <img src="${escapeHtml(peer.avatarUrl || avatarFallbackDataUri(peer.username))}" alt="" />
        </div>
        <h2>${escapeHtml(peer.username || "Creator")}</h2>
        <div class="si-call-status">${connected ? `${mm}:${ss}` : "Ringing... (WebRTC preview)"}</div>
      </div>
      <div class="si-call-controls">
        <button type="button" class="si-call-btn si-bounce" id="siCallMuteBtn">${muted ? "🔇" : "🎙️"}<span>${muted ? "Unmute" : "Mute"}</span></button>
        <button type="button" class="si-call-btn end si-bounce" id="siCallEndBtn">📵<span>End</span></button>
      </div>
    `;
  }
  draw();
  timerId = setInterval(() => {
    sec++;
    if (sec >= 2) connected = true;
    const st = overlay.querySelector(".si-call-status");
    if (st && connected) {
      const mm = String(Math.floor(sec / 60)).padStart(2, "0");
      const ss = String(sec % 60).padStart(2, "0");
      st.textContent = `${mm}:${ss}`;
    }
  }, 1000);

  overlay.addEventListener("click", async (e) => {
    if (e.target.closest("#siCallMuteBtn")) { muted = !muted; draw(); }
    if (e.target.closest("#siCallEndBtn")) {
      clearInterval(timerId);
      overlay.remove();
      state.overlayDepth = Math.max(0, state.overlayDepth - 1);
      renderNavChrome();
      await logCallRecord({
        callerUid: uid,
        calleeUid: peer.id,
        callType,
        result: connected ? "completed" : "canceled",
        durationSec: Math.max(0, Math.round((Date.now() - startedMs) / 1000))
      });
    }
  });
  document.body.appendChild(overlay);
}

function wireAfterViewRender(view) {
  startRainbowGlitterLoops();

  // Feed + Reels single active video playback + lazy Drive/unavailable fallback
  reelsObserver?.disconnect();
  const activateVideoFallback = (vid) => {
    const parent = vid.parentElement;
    if (!parent) return;
    const embed = vid.dataset.driveEmbed;
    if (embed) {
      if (!parent.querySelector("iframe")) {
        const iframe = document.createElement("iframe");
        iframe.className = "si-drive-iframe";
        iframe.src = embed;
        iframe.allow = "autoplay; fullscreen; encrypted-media";
        iframe.allowFullscreen = true;
        vid.closest(".si-reel-card")?.classList.add("is-drive-iframe");
        vid.replaceWith(iframe);
      }
      return;
    }
    // Non-Drive video failed (e.g., expired tmpfiles link): keep poster visible and hide broken element
    vid.style.display = "none";
    const poster = vid.getAttribute("poster");
    if (poster && !parent.querySelector("img.si-reel-poster-underlay, img.si-video-poster-fallback")) {
      const img = document.createElement("img");
      img.className = "si-video-poster-fallback si-reel-poster-underlay";
      img.src = poster;
      img.referrerPolicy = "no-referrer";
      img.onerror = () => img.remove();
      parent.prepend(img);
    }
    if (!parent.querySelector(".si-video-unavail-pill")) {
      const pill = document.createElement("div");
      pill.className = "si-video-unavail-pill";
      pill.textContent = "Video preview unavailable";
      parent.appendChild(pill);
    }
  };

  const videos = view.querySelectorAll("video.si-video-el");
  if (videos.length) {
    reelsObserver = new IntersectionObserver((entries) => {
      entries.forEach((entry) => {
        const vid = entry.target;
        if (entry.isIntersecting && entry.intersectionRatio >= 0.6) {
          vid.dataset.inView = "1";
          if (vid.dataset.needsFallback === "1") {
            activateVideoFallback(vid);
            return;
          }
          vid.play().catch(() => {});
        } else {
          vid.dataset.inView = "0";
          vid.pause();
        }
      });
    }, { threshold: [0.25, 0.6] });

    videos.forEach((vid) => {
      reelsObserver.observe(vid);
      vid.addEventListener("timeupdate", () => {
        const bar = vid.closest(".si-reel-card")?.querySelector(".si-reel-progress-fill");
        if (bar && vid.duration > 0) {
          bar.style.width = `${Math.min(100, (vid.currentTime / vid.duration) * 100)}%`;
        }
      });
      vid.addEventListener("error", () => {
        if (vid.dataset.inView === "1") {
          activateVideoFallback(vid);
        } else {
          vid.dataset.needsFallback = "1";
        }
      }, { once: true });
    });
  }

  // Search input live handler on Discover screen
  const dInp = view.querySelector("#siDiscoverInput");
  if (dInp) {
    let deb = null;
    dInp.addEventListener("input", () => {
      discoverState.query = dInp.value;
      clearTimeout(deb);
      deb = setTimeout(async () => {
        if (discoverState.query.trim()) {
          discoverState.userResults = await searchUsersLive(discoverState.query.trim()).catch(() => []);
        } else {
          discoverState.userResults = [];
        }
        render(true);
        const f = document.getElementById("siDiscoverInput");
        if (f) { f.focus(); f.setSelectionRange(f.value.length, f.value.length); }
      }, 250);
    });
    view.querySelector("#siClearSearchBtn")?.addEventListener("click", () => {
      discoverState.query = "";
      discoverState.userResults = [];
      render(true);
    });
  }

  // DM scroll bottom & typing sync
  const dmScroll = view.querySelector("#siDmScroll");
  if (dmScroll) dmScroll.scrollTop = dmScroll.scrollHeight;
  const dmInp = view.querySelector("#siDmInput");
  if (dmInp && state.firebaseUser?.uid && state.activeChatUid) {
    const pair = getChatPairId(state.firebaseUser.uid, state.activeChatUid);
    let typTimer = null;
    dmInp.addEventListener("input", () => {
      setTypingIndicator(pair, state.firebaseUser.uid, true);
      clearTimeout(typTimer);
      typTimer = setTimeout(() => setTypingIndicator(pair, state.firebaseUser.uid, false), 1800);
    });
  }
}

function render(forceFull = false) {
  renderNavChrome();
  renderDrawer();

  const view = document.getElementById("siView");
  if (!view) return;
  const curKey = `${state.route}:${state.activeProfileUid}:${state.activeProfileTab}:${state.activeChatUid}:${state.firebaseUser?.uid || ""}:${state.posts.length}:${state.stories.length}:${state.wallet.coins}:${state.wallet.walletBalance}:${state.wallet.streakDay}:${discoverState.activeTab}:${discoverState.activeTopic}:${discoverState.query}:${chatUiState.filterTab}:${chatUiState.showCallHistory}:${chatUiState.sendAsSpoiler}:${state.feedMode}:${state.selectedReelId}`;

  if (!forceFull && state.renderedKey === curKey) return;
  state.renderedKey = curKey;

  if (state.route === "home") view.innerHTML = renderHomeView();
  else if (state.route === "reels") view.innerHTML = renderReelsView();
  else if (state.route === "discover") view.innerHTML = renderDiscoverView();
  else if (state.route === "messages") view.innerHTML = renderMessagesView();
  else if (state.route === "profile") view.innerHTML = renderProfileView();
  else if (state.route === "wallet") view.innerHTML = renderWalletView();
  else if (state.route === "daily_rewards") view.innerHTML = renderDailyRewardsView();
  else if (state.route === "store") view.innerHTML = renderStoreView();
  else if (state.route === "leaderboard") view.innerHTML = renderLeaderboardView();
  else if (state.route === "world_map") view.innerHTML = renderWorldMapView();
  else view.innerHTML = renderProToolPlaceholderOrRoute(state.route);

  wireAfterViewRender(view);
}

async function openUserProfile(uidOrHandle) {
  if (!uidOrHandle) return;
  let targetUid = uidOrHandle;
  if (uidOrHandle.startsWith("@")) targetUid = uidOrHandle.slice(1);
  let profile = await getUserProfile(targetUid, true);
  if (!profile) {
    const matches = await searchUsersLive(targetUid).catch(() => []);
    if (matches.length) profile = matches[0];
  }
  state.activeProfileUid = profile?.id || targetUid;
  state.activeProfileUser = profile;
  state.activeProfileTab = "posts";
  navigateTo("profile");
}

function attachGlobalListeners() {
  // Home feed topbar hide-on-scroll-down / show-on-scroll-up (matching HomeFeedScreen.kt)
  let lastY = 0;
  window.addEventListener("scroll", () => {
    const mTop = document.getElementById("siMobileTop");
    if (!mTop || state.route !== "home") {
      mTop?.classList.remove("header-hidden");
      lastY = window.scrollY;
      return;
    }
    const y = window.scrollY;
    if (y < 60) mTop.classList.remove("header-hidden");
    else if (y > lastY + 14) mTop.classList.add("header-hidden");
    else if (y < lastY - 10) mTop.classList.remove("header-hidden");
    lastY = y;
  }, { passive: true });

  // Global delegated click actions
  document.addEventListener("click", async (e) => {
    const navBtn = e.target.closest("[data-nav]");
    if (navBtn) {
      e.preventDefault();
      if (navBtn.dataset.nav === "profile") {
        state.activeProfileUid = state.firebaseUser?.uid || "";
        state.activeProfileUser = state.currentProfile;
      }
      navigateTo(navBtn.dataset.nav);
      return;
    }
    if (e.target.closest("[data-go-back]")) return goBack();

    if (e.target.closest("#siFeedModeBtn")) {
      state.showFeedMenu = !state.showFeedMenu;
      renderTopHeader();
      return;
    }
    const fMode = e.target.closest("[data-feed-mode]");
    if (fMode) {
      state.feedMode = fMode.dataset.feedMode;
      localStorage.setItem("si_feed_mode", state.feedMode);
      state.showFeedMenu = false;
      render(true);
      return;
    }
    if (e.target.closest("[data-refresh-feed]")) {
      state.showFeedMenu = false;
      render(true);
      showToast("Feed refreshed");
      return;
    }
    if (e.target.closest("[data-toggle-datasaver]")) {
      state.dataSaver = !state.dataSaver;
      localStorage.setItem("si_data_saver", state.dataSaver ? "1" : "0");
      state.showFeedMenu = false;
      renderTopHeader();
      showToast(state.dataSaver ? "Data Saver ON ⚡" : "Full HD Mode ON");
      return;
    }
    if (!e.target.closest(".si-wordmark-wrap") && state.showFeedMenu) {
      state.showFeedMenu = false;
      renderTopHeader();
    }

    const drawerBtn = e.target.closest("[data-drawer]");
    if (drawerBtn) {
      state.drawer = state.drawer === drawerBtn.dataset.drawer ? null : drawerBtn.dataset.drawer;
      renderNavChrome();
      renderDrawer();
      return;
    }
    if (e.target.closest("[data-close-drawer]")) {
      state.drawer = null;
      renderNavChrome();
      renderDrawer();
      return;
    }

    if (e.target.closest("[data-open-apk]")) return openApkModal();
    if (e.target.closest("[data-open-login]")) return openLoginModal({ showToast });
    if (e.target.closest("[data-open-edit-profile]")) return openEditProfileModal({ showToast, onSaved: () => render(true) });
    if (e.target.closest("[data-open-account-switcher]")) return openAccountSwitcherSheet({ showToast });
    if (e.target.closest("[data-open-settings]")) return openSettingsModal();
    if (e.target.closest("[data-toggle-theme]")) {
      applyTheme(state.theme === "dark" ? "light" : "dark");
      renderNavChrome();
      return;
    }
    if (e.target.closest("[data-create-trigger]") || e.target.closest("[data-create-story]")) {
      return openCreateModal({
        currentUid: state.firebaseUser?.uid || "",
        onCreated: () => render(true),
        showToast,
        openLoginModal: () => openLoginModal({ showToast })
      });
    }

    const reelOpen = e.target.closest("[data-open-reel-id]");
    if (reelOpen) {
      state.selectedReelId = reelOpen.dataset.openReelId;
      navigateTo("reels");
      return;
    }

    const commBtn = e.target.closest("[data-open-comments]") || e.target.closest("[data-open-post]");
    if (commBtn) {
      const pid = commBtn.dataset.openComments || commBtn.dataset.openPost;
      return openCommentsSheet(pid, {
        showToast,
        openLoginModal: () => openLoginModal({ showToast }),
        onGiftOpened: (p) => openSuperGiftSheet(p, { showToast, openLoginModal: () => openLoginModal({ showToast }) })
      });
    }

    const giftBtn = e.target.closest("[data-open-gift]");
    if (giftBtn) {
      const p = state.posts.find((x) => x.id === giftBtn.dataset.openGift);
      if (p) return openSuperGiftSheet(p, { showToast, openLoginModal: () => openLoginModal({ showToast }) });
    }

    const repBtn = e.target.closest("[data-toggle-repost]");
    if (repBtn) {
      if (!state.firebaseUser) return openLoginModal({ showToast });
      const pid = repBtn.dataset.toggleRepost;
      const p = state.posts.find((x) => x.id === pid);
      if (!p) return;
      repBtn.disabled = true;
      try {
        const res = await toggleStrictDbRepost({
          contentId: pid,
          ownerUid: p.userId,
          contentType: p.isVideo ? "reel" : "post",
          uid: state.firebaseUser.uid
        });
        if (res.action === "REMOVED") {
          state.repostedSet.delete(pid);
          p.repostsCount = Math.max(0, (p.repostsCount || 1) - 1);
          showToast("Repost removed");
        } else {
          state.repostedSet.set(pid, res.note);
          p.repostsCount = (p.repostsCount || 0) + 1;
          openRepostNoteOverlay(p, { onChanged: () => render(true), showToast });
        }
        render(true);
      } catch (err) {
        showToast(err?.message || "Repost failed");
      } finally {
        repBtn.disabled = false;
      }
      return;
    }

    const repBubble = e.target.closest("[data-open-repost-note]");
    if (repBubble) {
      const p = state.posts.find((x) => x.id === repBubble.dataset.openRepostNote);
      if (p && state.repostedSet.has(p.id)) openRepostNoteOverlay(p, { onChanged: () => render(true), showToast });
      return;
    }

    const audioBtn = e.target.closest("[data-open-audio]");
    if (audioBtn) return openAudioPickerSheet({ initialQuery: audioBtn.dataset.openAudio === "Original Audio" ? "" : audioBtn.dataset.openAudio, showToast });

    const noteComp = e.target.closest("[data-open-note-composer]");
    if (noteComp) return openNoteModal({ mode: "own", onChanged: () => render(true), showToast, openLoginModal: () => openLoginModal({ showToast }) });

    const noteRep = e.target.closest("[data-open-note-reply]");
    if (noteRep) return openNoteModal({ mode: "reply", targetUid: noteRep.dataset.openNoteReply, showToast, openLoginModal: () => openLoginModal({ showToast }) });

    const storyNode = e.target.closest("[data-open-story-idx]");
    if (storyNode) return openStoryViewerModal(Number(storyNode.dataset.openStoryIdx), { showToast, openLoginModal: () => openLoginModal({ showToast }) });

    const storyUid = e.target.closest("[data-open-story-uid]");
    if (storyUid) {
      const idx = state.stories.findIndex((g) => g.user?.id === storyUid.dataset.openStoryUid);
      if (idx >= 0) {
        e.stopPropagation();
        return openStoryViewerModal(idx, { showToast, openLoginModal: () => openLoginModal({ showToast }) });
      }
    }

    const excBtn = e.target.closest("[data-unlock-exclusive]");
    if (excBtn) {
      const p = state.posts.find((x) => x.id === excBtn.dataset.unlockExclusive);
      if (p) return openExclusiveUnlockSheet(p, { showToast, openLoginModal: () => openLoginModal({ showToast }) });
    }

    const shareBtn = e.target.closest("[data-open-share]");
    if (shareBtn) {
      const p = state.posts.find((x) => x.id === shareBtn.dataset.openShare);
      if (p) return openShareSheet(p, { showToast });
    }

    const optBtn = e.target.closest("[data-post-options]");
    if (optBtn) {
      const p = state.posts.find((x) => x.id === optBtn.dataset.postOptions);
      if (p) return openPostOptionsSheet(p, {
        showToast,
        onChanged: () => render(true),
        onSave: async (targetP) => {
          const cur = state.savedSet.has(targetP.id);
          const now = await toggleSavePost(targetP, state.firebaseUser?.uid || "", cur);
          if (now) state.savedSet.add(targetP.id); else state.savedSet.delete(targetP.id);
          render(true);
        }
      });
    }

    const qrBtn = e.target.closest("[data-open-qr]");
    if (qrBtn) return openQrAndScannerModal(qrBtn.dataset.openQr, { onOpenProfile: openUserProfile, showToast });

    const tagBtn = e.target.closest("[data-hashtag]");
    if (tagBtn) {
      discoverState.query = tagBtn.dataset.hashtag;
      discoverState.activeTab = "Top";
      navigateTo("discover");
      return;
    }

    const mentionBtn = e.target.closest("[data-mention]");
    if (mentionBtn) return openUserProfile(mentionBtn.dataset.mention);

    const profBtn = e.target.closest("[data-open-profile]");
    if (profBtn) return openUserProfile(profBtn.dataset.openProfile);

    const sTab = e.target.closest("[data-search-tab]");
    if (sTab) { discoverState.activeTab = sTab.dataset.searchTab; render(true); return; }

    const tChip = e.target.closest("[data-topic-chip]");
    if (tChip) { discoverState.activeTopic = tChip.dataset.topicChip; render(true); return; }

    const pTab = e.target.closest("[data-profile-tab]");
    if (pTab) { state.activeProfileTab = pTab.dataset.profileTab; render(true); return; }

    const aspBtn = e.target.closest("[data-cycle-aspect]");
    if (aspBtn) {
      const pid = aspBtn.dataset.cycleAspect;
      const order = ["Original", "4:5", "1:1", "16:9"];
      const cur = state.aspectOverrides.get(pid) || "Original";
      state.aspectOverrides.set(pid, order[(order.indexOf(cur) + 1) % order.length]);
      render(true);
      return;
    }

    if (e.target.closest("[data-toggle-feed-mute]")) {
      state.feedMuted = !state.feedMuted;
      document.querySelectorAll("video.si-video-el:not(.si-reel-video)").forEach((v) => { v.muted = state.feedMuted; });
      document.querySelectorAll("[data-toggle-feed-mute]").forEach((b) => { b.innerHTML = state.feedMuted ? ICONS.volumeOff : ICONS.volumeUp; });
      return;
    }

    if (e.target.closest("[data-toggle-reel-mute]")) {
      e.stopPropagation();
      state.reelsMuted = !state.reelsMuted;
      document.querySelectorAll("video.si-reel-video").forEach((v) => { v.muted = state.reelsMuted; });
      document.querySelectorAll("[data-toggle-reel-mute]").forEach((b) => { b.innerHTML = state.reelsMuted ? ICONS.volumeOff : ICONS.volumeUp; });
      return;
    }

    // Reel tap -> Pause/Play + show centered Play & Mute circles
    const reelVid = e.target.closest(".si-reel-video") || e.target.closest("[data-resume-reel]");
    if (reelVid) {
      const card = reelVid.closest(".si-reel-card");
      const v = card?.querySelector("video.si-reel-video");
      if (v) {
        if (v.paused) { v.play().catch(() => {}); card.classList.remove("is-paused"); }
        else { v.pause(); card.classList.add("is-paused"); }
      }
      return;
    }

    const expCap = e.target.closest("[data-expand-caption]");
    if (expCap) { expCap.classList.toggle("expanded"); return; }

    const carBtn = e.target.closest("[data-carousel-dir]");
    if (carBtn) {
      const pid = carBtn.dataset.postId;
      const p = state.posts.find((x) => x.id === pid);
      if (p) {
        const cur = state.carouselIndices.get(pid) || 0;
        state.carouselIndices.set(pid, (cur + Number(carBtn.dataset.carouselDir) + p.mediaUrls.length) % p.mediaUrls.length);
        render(true);
      }
      return;
    }

    const likeBtn = e.target.closest("[data-like-post]");
    if (likeBtn) {
      if (!state.firebaseUser) return openLoginModal({ showToast });
      const p = state.posts.find((x) => x.id === likeBtn.dataset.likePost);
      if (p) { try { await toggleLikePost(p, state.firebaseUser.uid); } catch (err) { showToast(err.message); } }
      return;
    }

    const saveBtn = e.target.closest("[data-save-post]");
    if (saveBtn) {
      if (!state.firebaseUser) return openLoginModal({ showToast });
      const p = state.posts.find((x) => x.id === saveBtn.dataset.savePost);
      if (p) {
        const now = await toggleSavePost(p, state.firebaseUser.uid, state.savedSet.has(p.id));
        if (now) state.savedSet.add(p.id); else state.savedSet.delete(p.id);
        render(true);
        showToast(now ? "Saved" : "Removed from Saved");
      }
      return;
    }

    const followBtn = e.target.closest("[data-follow-uid]");
    if (followBtn) {
      if (!state.firebaseUser) return openLoginModal({ showToast });
      const tUid = followBtn.dataset.followUid;
      const nowF = await toggleFollowUser(tUid, state.firebaseUser.uid, state.followingSet.has(tUid));
      if (nowF) state.followingSet.add(tUid); else state.followingSet.delete(tUid);
      if (state.activeProfileUid === tUid) state.activeProfileUser = await getUserProfile(tUid, true);
      render(true);
      return;
    }

    // Chat / Messages delegates
    const chatFlt = e.target.closest("[data-chat-filter]");
    if (chatFlt) { chatUiState.filterTab = chatFlt.dataset.chatFilter; render(true); return; }

    const chatSel = e.target.closest("[data-select-chat]");
    if (chatSel) {
      state.activeChatUid = chatSel.dataset.selectChat;
      chatUiState.showChatMenu = false;
      chatUiState.peerTyping = false;
      unsubTyping?.();
      if (state.activeChatUid && state.firebaseUser?.uid) {
        unsubTyping = subscribeTypingIndicator(getChatPairId(state.firebaseUser.uid, state.activeChatUid), state.activeChatUid, (t) => {
          chatUiState.peerTyping = t;
          if (state.route === "messages") render(true);
        });
      }
      render(true);
      return;
    }

    const msgUidBtn = e.target.closest("[data-message-uid]");
    if (msgUidBtn) {
      state.activeChatUid = msgUidBtn.dataset.messageUid;
      navigateTo("messages");
      return;
    }

    if (e.target.closest("#siSpoilerToggle")) {
      chatUiState.sendAsSpoiler = !chatUiState.sendAsSpoiler;
      render(true);
      return;
    }

    const revSpoiler = e.target.closest("[data-reveal-msg-spoiler]");
    if (revSpoiler) {
      chatUiState.revealedMsgIds.add(revSpoiler.dataset.revealMsgSpoiler);
      render(true);
      return;
    }

    const delMsgBtn = e.target.closest("[data-delete-msg]");
    if (delMsgBtn && state.firebaseUser?.uid) {
      const mid = delMsgBtn.dataset.deleteMsg;
      const rowEl = delMsgBtn.closest(".si-msg-row");
      emitDustDissolveFromElement(rowEl);
      if (rowEl) rowEl.style.opacity = "0";
      setTimeout(() => deleteChatMessageForMe(mid, state.firebaseUser.uid), 220);
      return;
    }

    if (e.target.closest("[data-toggle-chat-menu]")) {
      chatUiState.showChatMenu = !chatUiState.showChatMenu;
      render(true);
      return;
    }

    if (e.target.closest("[data-clear-chat-dust]") && state.firebaseUser?.uid && state.activeChatUid) {
      chatUiState.showChatMenu = false;
      document.querySelectorAll(".si-msg-row").forEach((r, i) => setTimeout(() => emitDustDissolveFromElement(r), i * 35));
      const thread = state.chats.filter((m) => (m.senderId === state.firebaseUser.uid && m.receiverId === state.activeChatUid) || (m.senderId === state.activeChatUid && m.receiverId === state.firebaseUser.uid));
      await Promise.all(thread.map((m) => deleteChatMessageForMe(m.id, state.firebaseUser.uid)));
      showToast("Chat cleared with dust dissolve ✨");
      return;
    }

    if (e.target.closest("[data-open-call-history]")) { chatUiState.showCallHistory = true; render(true); return; }
    if (e.target.closest("[data-close-call-history]")) { chatUiState.showCallHistory = false; render(true); return; }

    const startCallBtn = e.target.closest("[data-start-call]");
    if (startCallBtn) {
      const peer = state.suggestedUsers.find((u) => u.id === startCallBtn.dataset.startCall) || { id: startCallBtn.dataset.startCall, username: "Creator" };
      openCallOverlay(peer, startCallBtn.dataset.callType || "voice");
      return;
    }

    // Wallet / Spin / Lucky Box / Admin delegates
    if (e.target.closest("#siClaimDailyBtn") || e.target.closest("#siQuickCheckInBtn")) {
      try {
        const res = await claimDailyCheckInWeb(state.firebaseUser?.uid || "");
        triggerWebCoinCelebration("collect", `+${res.coins} Coins (Day ${res.day})`);
      } catch (err) { showToast(err?.message || "Already claimed today"); }
      return;
    }

    if (e.target.closest("#siSpinBtn") && !proSuiteState.isSpinning) {
      proSuiteState.isSpinning = true;
      render(true);
      try {
        const res = await spinWheelWeb();
        const prize = Number(res?.coinsAwarded || res?.prize || 10);
        proSuiteState.spinAngleDeg += 1440 + Math.floor(Math.random() * 320);
        render(true);
        setTimeout(() => {
          proSuiteState.isSpinning = false;
          triggerWebCoinCelebration("collect", `Spin Won +${prize} Coins!`);
          render(true);
        }, 2100);
      } catch (err) {
        proSuiteState.isSpinning = false;
        render(true);
        showToast(err?.message || "Spin unavailable right now.");
      }
      return;
    }

    if (e.target.closest("#siDropLuckyBoxBtn")) {
      const amt = Number(prompt("Total Coins for Lucky Box (e.g. 50):", "50") || "0");
      if (amt >= 10) {
        try {
          await dropLuckyBoxWeb({ totalCoins: amt, maxClaimants: 10 });
          triggerWebCoinCelebration("collect", `Dropped ${amt} Coins Lucky Box!`);
        } catch (err) { showToast(err?.message || "Could not drop box"); }
      }
      return;
    }

    const grabBtn = e.target.closest("[data-grab-lucky-box]");
    if (grabBtn) {
      try {
        const res = await grabLuckyBoxWeb(grabBtn.dataset.grabLuckyBox);
        triggerWebCoinCelebration("collect", `Grabbed +${Number(res?.coinsAwarded || res?.coins || 5)} Coins!`);
      } catch (err) { showToast(err?.message || "Already grabbed or empty"); }
      return;
    }

    if (e.target.closest("[data-open-convert-dialog]")) {
      const coins = Number(prompt("Coins to convert to INR (e.g. 100):", "100") || "0");
      if (coins > 0) {
        try {
          await convertCoinsToInrWeb(coins);
          triggerWebCoinCelebration("collect", `Converted ${coins} Coins!`);
        } catch (err) { showToast(err?.message || "Conversion failed"); }
      }
      return;
    }

    if (e.target.closest("[data-open-bank-link]")) {
      const upi = prompt("Enter Creator UPI ID (e.g. name@okaxis):", state.currentProfile?.creatorUpiId || "");
      if (upi && upi.includes("@") && state.firebaseUser?.uid) {
        await saveBankOrUpiWeb(state.firebaseUser.uid, { upiId: upi });
        showToast("UPI saved cleanly!");
      }
      return;
    }

    if (e.target.closest("#siApplyMonBtn") && state.firebaseUser?.uid) {
      await applyMonetizationWeb(state.firebaseUser.uid);
      state.wallet.monetizationStatus = "PENDING";
      render(true);
      showToast("Monetisation request sent for Admin review!");
      return;
    }

    if (e.target.closest("#siAdminToggleSpinBtn")) {
      await callCloudFn("adminSetSpinEnabled", { enabled: !state.spinEnabled }).catch((err) => showToast(err.message));
      showToast("Spin status updated!");
      return;
    }

    const admWdr = e.target.closest("[data-admin-wdr]");
    if (admWdr) {
      try {
        await callCloudFn("adminProcessWithdrawal", {
          withdrawalId: admWdr.dataset.adminWdr,
          status: admWdr.dataset.wdrAct
        });
        proSuiteState.adminWithdrawals = await fetchAdminPendingWithdrawals();
        render(true);
        showToast(`Withdrawal ${admWdr.dataset.wdrAct}`);
      } catch (err) { showToast(err.message); }
      return;
    }

    if (e.target.closest("#siRunAiHashtagBtn")) {
      const topic = document.getElementById("siAiPromptInput")?.value?.trim() || "Social India Reels";
      const slug = topic.toLowerCase().replace(/[^a-z0-9]+/g, "");
      const out = document.getElementById("siAiOutputBox");
      if (out) out.innerHTML = `<b>Suggested Tags:</b> #${slug} #SocialIndia #Trending2027 #ViralReels #BharatCreators`;
    }
  });

  // Double-tap heart burst
  document.addEventListener("dblclick", async (e) => {
    const box = e.target.closest("[data-media-dblclick]");
    if (!box) return;
    if (!state.firebaseUser) return openLoginModal({ showToast });
    spawnDoubleTapHeart(box);
    const p = state.posts.find((x) => x.id === box.dataset.mediaDblclick);
    if (p && !p.likedByUserIds.includes(state.firebaseUser.uid)) {
      try { await toggleLikePost(p, state.firebaseUser.uid); } catch {}
    }
  });

  // Global form submits
  document.addEventListener("submit", async (e) => {
    const cForm = e.target.closest("[data-inline-comment-form]");
    if (cForm) {
      e.preventDefault();
      if (!state.firebaseUser) return openLoginModal({ showToast });
      const inp = cForm.querySelector("input");
      const val = inp?.value?.trim();
      const p = state.posts.find((x) => x.id === cForm.dataset.inlineCommentForm);
      if (val && p) {
        inp.value = "";
        await addPostComment(p, state.firebaseUser.uid, val);
        showToast("Comment posted");
      }
      return;
    }

    if (e.target.id === "siDmForm") {
      e.preventDefault();
      const inp = document.getElementById("siDmInput");
      const text = inp?.value?.trim();
      if (text && state.firebaseUser && state.activeChatUid) {
        inp.value = "";
        await sendRichChatMessage({
          senderId: state.firebaseUser.uid,
          receiverId: state.activeChatUid,
          message: text,
          isSpoiler: chatUiState.sendAsSpoiler
        });
        setTypingIndicator(getChatPairId(state.firebaseUser.uid, state.activeChatUid), state.firebaseUser.uid, false);
      }
      return;
    }

    if (e.target.id === "siWithdrawForm") {
      e.preventDefault();
      const upi = document.getElementById("siWithdrawUpi")?.value?.trim();
      const amt = Number(document.getElementById("siWithdrawAmt")?.value || 0);
      try {
        await submitWithdrawalWeb(state.firebaseUser?.uid || "", {
          amount: amt,
          upiId: upi,
          holderName: state.currentProfile?.displayName || ""
        });
        triggerWebCoinCelebration("withdraw", `₹${amt} Withdrawal Submitted!`);
      } catch (err) { showToast(err?.message || "Withdrawal failed"); }
    }
  });
}

function handleDeepLinks() {
  if (state.handledDeepLink || !state.posts.length) return;
  const params = new URLSearchParams(window.location.search);
  const videoId = params.get("video") || params.get("reel");
  const postId = params.get("post");
  const userHandle = params.get("u") || params.get("profile");
  state.handledDeepLink = true;
  if (videoId) {
    state.selectedReelId = videoId;
    navigateTo("reels", { pushHist: false });
  } else if (postId) {
    openCommentsSheet(postId, {
      showToast,
      openLoginModal: () => openLoginModal({ showToast }),
      onGiftOpened: (p) => openSuperGiftSheet(p, { showToast, openLoginModal: () => openLoginModal({ showToast }) })
    });
  } else if (userHandle) {
    openUserProfile(userHandle);
  } else if (window.location.hash === "#reels") navigateTo("reels", { pushHist: false });
  else if (window.location.hash === "#explore") navigateTo("discover", { pushHist: false });
  else if (window.location.hash === "#messages") navigateTo("messages", { pushHist: false });
  else if (window.location.hash === "#wallet") navigateTo("wallet", { pushHist: false });
}

function registerServiceWorkerAndPwa() {
  if ("serviceWorker" in navigator) {
    navigator.serviceWorker.register("./sw.js").catch(() => {});
  }
  window.addEventListener("beforeinstallprompt", (ev) => {
    ev.preventDefault();
    state.deferredInstallPrompt = ev;
  });
}

function startApp() {
  applyTheme(state.theme);
  registerServiceWorkerAndPwa();
  showSplash2027IfNeeded();
  attachGlobalListeners();
  render(true);

  fetchLatestApkRelease().then((info) => {
    if (info) { state.apkInfo = info; renderNavChrome(); }
  }).catch(() => {});

  unsubSpin = subscribeSpinConfig((enabled) => {
    state.spinEnabled = enabled;
    render(true);
  });

  unsubBoxes = subscribeActiveLuckyBoxes((boxes) => {
    proSuiteState.luckyBoxes = boxes;
    if (state.route === "daily_rewards") render(true);
  });

  unsubNotes = subscribeActiveNotes((notes) => {
    chatUiState.notesList = notes;
    if (state.route === "messages" || state.route === "profile") render(true);
  });

  subscribeAuth(async (fbUser, profile) => {
    state.firebaseUser = fbUser;
    state.currentProfile = profile;
    const uid = fbUser?.uid || "";

    if (profile?.isBanned) {
      alert("Ye account ban ho chuka hai.");
    }

    unsubPosts?.();
    unsubStories?.();
    unsubStoryIdx?.();
    unsubNotifs?.();
    unsubChats?.();
    unsubWallet?.();
    unsubCalls?.();

    if (uid) {
      state.followingSet = await fetchFollowingSet(uid);
      state.savedSet = await fetchSavedPostIds(uid);
      state.repostedSet = await fetchUserRepostIds(uid);
      unsubNotifs = subscribeNotifications(uid, (rows) => { state.notifications = rows; renderNavChrome(); });
      unsubChats = subscribeAllChats(uid, (msgs) => { state.chats = msgs; render(true); });
      unsubCalls = subscribeCallHistory(uid, (rows) => { chatUiState.callHistory = rows; });
    } else {
      state.followingSet = new Set();
      state.savedSet = new Set();
      state.repostedSet = new Map();
      state.notifications = [];
      state.chats = [];
    }

    unsubStoryIdx = subscribeStoryIndexAndSeen(
      uid,
      (idxMap) => { state.storyIndexMap = idxMap; render(true); },
      (seenMap) => { state.storySeenMap = seenMap; render(true); }
    );

    unsubWallet = subscribeMyWallet(uid, (w) => {
      state.wallet = { ...state.wallet, ...w };
      render(true);
    });

    unsubPosts = subscribePublicPosts((list) => {
      state.posts = list;
      state.postsLoaded = true;
      render(true);
      handleDeepLinks();
    }, 60, uid);

    unsubStories = subscribeActiveStories((groups) => {
      state.stories = groups;
      render(true);
    });

    state.suggestedUsers = await fetchSuggestedUsers(uid, 30).catch(() => []);
    render(true);
  });
}

startApp();
