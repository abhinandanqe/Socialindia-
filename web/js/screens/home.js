import { state, hasActiveUnseenStory } from "../state.js";
import { ICONS, verifiedHtml } from "../icons.js";
import { renderStoryAvatarHtml } from "../nav.js";
import { escapeHtml } from "../apk-modal.js";
import { formatCompactCount, timeAgo } from "../api.js";
import { avatarFallbackDataUri, getFallbackImageUrls, getFallbackVideoUrls, getVideoPreviewEmbedUrl } from "../media.js";
import { ensureSvgFilterFor, createVignetteStyle } from "../filters.js";

function safeAvatar(url, name) {
  return url || avatarFallbackDataUri(name || "SI");
}

function formatCaptionRichHtml(caption) {
  if (!caption) return "";
  return escapeHtml(caption).replace(/(^|\s)([@#][A-Za-z0-9_.]+)/g, (_, lead, token) => {
    if (token.startsWith("@")) {
      return `${lead}<button type="button" class="si-caption-link" data-mention="${escapeHtml(token.slice(1))}">${token}</button>`;
    }
    return `${lead}<button type="button" class="si-caption-link" data-hashtag="${escapeHtml(token)}">${token}</button>`;
  });
}

function getDisplayedHomePosts() {
  const uid = state.firebaseUser?.uid || "";
  let list = state.posts.filter((p) => !state.hiddenPostIds.has(p.id) && !state.mutedUserIds.has(p.userId));
  if (state.feedMode === "FOLLOWING") {
    const f = list.filter((p) => state.followingSet.has(p.userId) || (uid && p.userId === uid));
    if (f.length) list = f;
  } else if (state.feedMode === "FAVORITES") {
    const fav = list.filter(
      (p) => state.favoriteCreatorSet.has(p.userId) || state.savedSet.has(p.id) || (uid && p.likedByUserIds.includes(uid))
    );
    if (fav.length) list = fav;
  }
  return list;
}

export function renderStoriesTray() {
  const uid = state.firebaseUser?.uid || "";
  const me = state.currentProfile;
  const mySt = hasActiveUnseenStory(uid);
  const myGroupIdx = state.stories.findIndex((g) => g.user?.id === uid);
  const others = state.stories
    .map((g, idx) => ({ g, idx }))
    .filter(({ g }) => g.user?.id && g.user.id !== uid);

  return `
    <section class="si-stories-tray" aria-label="Stories">
      <div class="si-story-node si-bounce" ${myGroupIdx >= 0 ? `data-open-story-idx="${myGroupIdx}"` : `data-create-story="1"`}>
        <div class="si-story-circle-outer ${mySt.hasStory ? (mySt.seen ? "si-ring-seen" : "si-ring-unseen") : "si-ring-empty"}">
          <div class="si-story-circle-inner">
            <img src="${escapeHtml(safeAvatar(me?.avatarUrl, me?.username || "You"))}" alt="Your story" referrerpolicy="no-referrer" onerror="window.__siImgErr(this)" />
          </div>
          ${!mySt.hasStory ? `<span class="si-story-plus-badge" data-create-story="1" title="Add story">+</span>` : ""}
        </div>
        <span class="si-story-label">Your story</span>
      </div>

      ${others.map(({ g, idx }) => {
        const st = hasActiveUnseenStory(g.user.id);
        const ringCls = st.isLive ? "si-ring-live" : st.closeFriends ? "si-ring-cf" : st.seen ? "si-ring-seen" : "si-ring-unseen";
        return `
          <div class="si-story-node si-bounce" data-open-story-idx="${idx}">
            <div class="si-story-circle-outer ${ringCls}">
              <div class="si-story-circle-inner">
                <img src="${escapeHtml(safeAvatar(g.user.avatarUrl, g.user.username))}" alt="${escapeHtml(g.user.username)}" referrerpolicy="no-referrer" onerror="window.__siImgErr(this)" />
              </div>
              ${st.isLive ? `<span class="si-live-chip">LIVE</span>` : ""}
            </div>
            <span class="si-story-label">${escapeHtml(g.user.username)}</span>
          </div>
        `;
      }).join("")}
    </section>
  `;
}

function renderProSuiteStrip() {
  const chips = [
    { label: "Leaderboard", route: "leaderboard", color: "#FFB300", emoji: "🏆" },
    { label: state.spinEnabled ? "Daily Spin & Box" : "Lucky Boxes", route: "daily_rewards", color: "#FF2A6D", emoji: "🎁" },
    { label: "Frames & Themes", route: "cosmetics_store", color: "#9C27B0", emoji: "🎨" },
    { label: "Brand Collabs", route: "brand_collabs", color: "#10B981", emoji: "🤝" },
    { label: "Watch Party", route: "watch_party", color: "#00BCD4", emoji: "📺" },
    { label: "Templates", route: "templates", color: "#EE1D52", emoji: "🎬" }
  ];

  return `
    <div class="si-pro-strip" aria-label="Creator Pro Suite">
      ${chips.map((c) => `
        <button type="button" class="si-pro-chip si-bounce" data-nav="${c.route}" style="--chip-accent:${c.color};">
          <span class="si-pro-chip-dot">${c.emoji}</span>
          <span>${c.label}</span>
        </button>
      `).join("")}
    </div>
  `;
}

function renderQuickReelsStrip(posts) {
  const quickReels = posts.filter((p) => p.isVideo && !p.isExclusive && p.mediaUrls.length > 0).slice(0, 10);
  if (!quickReels.length) return "";
  return `
    <section class="si-quick-reels-sec">
      <div class="si-quick-reels-head">
        <span>Quick Reels</span>
        <button type="button" class="si-see-all-btn si-bounce" data-nav="reels">See all →</button>
      </div>
      <div class="si-quick-reels-row">
        ${quickReels.map((r) => `
          <button type="button" class="si-quick-reel-card si-bounce" data-open-reel-id="${escapeHtml(r.id)}">
            ${r.posterUrl
              ? `<img class="si-quick-reel-media" src="${escapeHtml(r.posterUrl)}" alt="" loading="lazy" referrerpolicy="no-referrer" data-video-src="${escapeHtml(r.mediaUrls[0] || "")}" data-raw-url="${escapeHtml(r.rawUrl)}" onerror="window.__siTileImgErr(this)" />`
              : `<video class="si-quick-reel-media" src="${escapeHtml(r.mediaUrls[0] || "")}#t=0.2" muted playsinline preload="metadata"></video>`
            }
            <div class="si-quick-reel-scrim"></div>
            <span class="si-quick-reel-play-pill">${ICONS.play}</span>
            <div class="si-quick-reel-meta">
              ${r.caption ? `<div class="si-quick-reel-cap">${escapeHtml(r.caption)}</div>` : ""}
              <div class="si-quick-reel-user">
                <img src="${escapeHtml(safeAvatar(r.authorAvatar, r.username))}" alt="" referrerpolicy="no-referrer" onerror="window.__siImgErr(this)" />
                <span>${escapeHtml(r.username)}</span>
                ${verifiedHtml(r.isUserVerified)}
              </div>
            </div>
          </button>
        `).join("")}
      </div>
    </section>
  `;
}

export function renderPostMediaHtml(post, mediaIndex = 0, { autoplay = false, isReel = false } = {}) {
  const urls = post.mediaUrls.length ? post.mediaUrls : [post.rawUrl].filter(Boolean);
  const idx = Math.max(0, Math.min(mediaIndex, urls.length - 1));
  const url = urls[idx] || "";
  const flt = ensureSvgFilterFor(post.filterId, post.filterIntensity, post.isFilterBaked);
  const filterCss = flt.cssFilter && flt.cssFilter !== "none" ? `filter:${flt.cssFilter};` : "";
  const uid = state.firebaseUser?.uid || "";
  const isOwner = uid && post.userId === uid;
  const isLocked = post.isExclusive && !isOwner && !state.unlockedExclusiveSet.has(post.id);

  const aspectOverride = state.aspectOverrides.get(post.id);
  const ratioStyle = aspectOverride === "1:1"
    ? "aspect-ratio:1/1;"
    : aspectOverride === "16:9"
      ? "aspect-ratio:16/9;"
      : aspectOverride === "4:5"
        ? "aspect-ratio:4/5;"
        : (post.aspectRatio > 0 ? `aspect-ratio:${Math.max(0.5, Math.min(2.2, post.aspectRatio)).toFixed(4)};` : "aspect-ratio:4/5;");

  const embedFallback = getVideoPreviewEmbedUrl(post.rawUrl);
  const lockedOverlay = isLocked ? `
    <div class="si-spoiler-lock-overlay" data-unlock-exclusive="${escapeHtml(post.id)}">
      <canvas class="si-glitter-loader si-spoiler-canvas" data-palette="telegram" data-seed="${idx + 9}"></canvas>
      <div class="si-spoiler-center">
        <div class="si-spoiler-lock-circle">${ICONS.lock}</div>
        <div class="si-spoiler-title">Exclusive Content</div>
        <div class="si-spoiler-sub">Unlock @${escapeHtml(post.username)}'s ${post.isVideo ? "Reel" : "Post"}</div>
        <button type="button" class="si-spoiler-unlock-btn si-bounce" data-unlock-exclusive="${escapeHtml(post.id)}">
          Unlock for ₹${Math.max(1, Math.round(post.exclusivePrice || 19))}
        </button>
      </div>
    </div>
  ` : "";

  if (post.isVideo && !isLocked) {
    const fallbackList = getFallbackVideoUrls(post.rawUrl).join("|");
    return `
      <div class="si-post-media-box ${isReel ? "is-reel" : ""}" style="${isReel ? "" : ratioStyle}" data-media-dblclick="${escapeHtml(post.id)}">
        <video class="si-video-el" src="${escapeHtml(url)}" ${post.posterUrl ? `poster="${escapeHtml(post.posterUrl)}"` : ""}
          playsinline loop ${state.feedMuted ? "muted" : ""} ${autoplay ? "autoplay" : ""} preload="metadata"
          data-raw-url="${escapeHtml(post.rawUrl)}" data-video-fallbacks="${escapeHtml(fallbackList)}"
          data-drive-embed="${escapeHtml(embedFallback)}" style="${filterCss}"></video>
        <div class="si-video-loading-ring" aria-hidden="true"></div>
        ${!isReel ? `<button type="button" class="si-reel-badge-pill si-bounce" data-open-reel-id="${escapeHtml(post.id)}">${ICONS.play} <span>Reel</span></button>` : ""}
        ${!isReel ? `<button type="button" class="si-mute-circle si-bounce" data-toggle-feed-mute aria-label="Toggle sound">${state.feedMuted ? ICONS.volumeOff : ICONS.volumeUp}</button>` : ""}
      </div>
    `;
  }

  return `
    <div class="si-post-media-box ${isReel ? "is-reel" : ""} ${isLocked ? "is-locked" : ""}" style="${isReel ? "" : ratioStyle}" data-media-dblclick="${escapeHtml(post.id)}">
      <img class="si-post-img" src="${escapeHtml(url || post.posterUrl)}" alt="" loading="lazy" referrerpolicy="no-referrer"
        data-raw-url="${escapeHtml(post.rawUrl)}" data-fallback-kind="media" onerror="window.__siImgErr(this)"
        style="${filterCss}" />
      ${flt.vignette > 0.01 ? `<div class="si-vignette-overlay" style="${createVignetteStyle(flt.vignette)}"></div>` : ""}
      ${urls.length > 1 && !isLocked ? `
        <span class="si-carousel-counter">${idx + 1}/${urls.length}</span>
        ${idx > 0 ? `<button type="button" class="si-carousel-arrow prev si-bounce" data-carousel-dir="-1" data-post-id="${escapeHtml(post.id)}" aria-label="Previous">‹</button>` : ""}
        ${idx < urls.length - 1 ? `<button type="button" class="si-carousel-arrow next si-bounce" data-carousel-dir="1" data-post-id="${escapeHtml(post.id)}" aria-label="Next">›</button>` : ""}
        <div class="si-carousel-dots-pill">
          ${urls.map((_, i) => `<span class="si-carousel-dot ${i === idx ? "active" : ""}"></span>`).join("")}
        </div>
      ` : ""}
      ${!isLocked && !isReel ? `
        <button type="button" class="si-aspect-pill si-bounce" data-cycle-aspect="${escapeHtml(post.id)}">
          ${escapeHtml(aspectOverride || "Original")}
        </button>
      ` : ""}
      ${lockedOverlay}
    </div>
  `;
}

export function renderPostCard(post) {
  const uid = state.firebaseUser?.uid || "";
  const isLiked = Boolean(uid && post.likedByUserIds.includes(uid));
  const isSaved = Boolean(uid && state.savedSet.has(post.id));
  const isReposted = state.repostedSet.has(post.id);
  const repostThought = state.repostedSet.get(post.id) || "";
  const isMe = Boolean(uid && post.userId === uid);
  const isFollowing = state.followingSet.has(post.userId);
  const mediaIdx = state.carouselIndices.get(post.id) || 0;
  const audioTitle = post.musicTrack ? (post.musicTrackArtist ? `${post.musicTrack} • ${post.musicTrackArtist}` : post.musicTrack) : "Original Audio";

  return `
    <article class="si-post-card" data-post-card="${escapeHtml(post.id)}">
      <header class="si-post-header">
        <div class="si-post-author">
          ${renderStoryAvatarHtml({ id: post.userId, username: post.username, avatarUrl: post.authorAvatar }, 36)}
          <div class="si-post-author-meta">
            <div class="si-post-username-row">
              <button type="button" class="si-post-username si-bounce" data-open-profile="${escapeHtml(post.userId)}">
                ${escapeHtml(post.username)}
              </button>
              ${verifiedHtml(post.isUserVerified)}
              <span class="si-post-time">• ${escapeHtml(timeAgo(post.createdAtMillis))}</span>
            </div>
            <button type="button" class="si-post-audio-row si-bounce" data-open-audio="${escapeHtml(post.musicTrack || "Original Audio")}">
              ${ICONS.musicNote}
              <span>${escapeHtml(audioTitle)}</span>
            </button>
          </div>
        </div>

        <div class="si-post-header-right">
          ${!isMe && post.userId ? `
            <button type="button" class="si-follow-pill si-bounce ${isFollowing ? "following" : ""}" data-follow-uid="${escapeHtml(post.userId)}">
              ${isFollowing ? "Following" : "Follow"}
            </button>
          ` : ""}
          <button type="button" class="si-icon-btn si-bounce" data-post-options="${escapeHtml(post.id)}" aria-label="More options">
            ${ICONS.moreVert}
          </button>
        </div>
      </header>

      <div class="si-post-media-wrap">
        ${renderPostMediaHtml(post, mediaIdx, { autoplay: post.isVideo })}
        ${isReposted ? `
          <button type="button" class="si-repost-bubble si-bounce" data-open-repost-note="${escapeHtml(post.id)}">
            <img src="${escapeHtml(safeAvatar(state.currentProfile?.avatarUrl, state.currentProfile?.username))}" alt="" onerror="window.__siImgErr(this)" />
            <span>${escapeHtml(repostThought || "🔥")}</span>
          </button>
        ` : ""}
      </div>

      <div class="si-post-actions">
        <div class="si-post-actions-left">
          <button type="button" class="si-act-btn si-bounce ${isLiked ? "liked" : ""}" data-like-post="${escapeHtml(post.id)}" aria-label="Like">
            ${isLiked ? ICONS.heartFilled : ICONS.heart}
            <span class="si-act-count" data-like-num="${escapeHtml(post.id)}">${post.likesCount > 0 ? formatCompactCount(post.likesCount) : ""}</span>
          </button>

          <button type="button" class="si-act-btn si-bounce" data-open-comments="${escapeHtml(post.id)}" aria-label="Comment">
            ${ICONS.comment}
            <span class="si-act-count">${post.commentsCount > 0 ? formatCompactCount(post.commentsCount) : ""}</span>
          </button>

          <button type="button" class="si-act-btn si-bounce ${isReposted ? "reposted" : ""}" data-toggle-repost="${escapeHtml(post.id)}" aria-label="Repost">
            ${ICONS.repost}
            <span class="si-act-count" data-repost-num="${escapeHtml(post.id)}">${post.repostsCount > 0 ? formatCompactCount(post.repostsCount) : ""}</span>
          </button>

          <button type="button" class="si-act-btn si-bounce si-tip-btn" data-open-gift="${escapeHtml(post.id)}" aria-label="Send Super Gift">
            ${ICONS.giftTip}
          </button>

          <button type="button" class="si-act-btn si-bounce" data-open-share="${escapeHtml(post.id)}" aria-label="Share">
            ${ICONS.share}
            <span class="si-act-count">${post.sharesCount > 0 ? formatCompactCount(post.sharesCount) : ""}</span>
          </button>
        </div>

        <button type="button" class="si-act-btn si-bounce" data-save-post="${escapeHtml(post.id)}" aria-label="Save">
          ${isSaved ? ICONS.bookmarkFilled : ICONS.bookmark}
        </button>
      </div>

      ${post.likesCount > 0 ? `
        <div class="si-likes-line" data-like-count="${escapeHtml(post.id)}">
          Liked by <b>${formatCompactCount(post.likesCount)}</b> ${post.likesCount === 1 ? "person" : "people"}${post.isVideo && post.viewsCount > 0 ? ` • ${formatCompactCount(post.viewsCount)} views` : ""}
        </div>
      ` : ""}

      ${post.caption ? `
        <div class="si-post-caption">
          <button type="button" class="si-caption-author si-bounce" data-open-profile="${escapeHtml(post.userId)}">${escapeHtml(post.username)}</button>
          <span class="si-caption-text" data-caption-id="${escapeHtml(post.id)}">${formatCaptionRichHtml(post.caption)}</span>
          <div>
            <button type="button" class="si-translate-link si-bounce" data-translate-post="${escapeHtml(post.id)}">
              ${ICONS.translate} <span>See Hindi Translation (अ/A)</span>
            </button>
          </div>
        </div>
      ` : ""}

      ${post.commentsCount > 0 ? `
        <button type="button" class="si-view-comments-btn si-bounce" data-open-comments="${escapeHtml(post.id)}" data-comment-trigger="${escapeHtml(post.id)}">
          View all ${post.commentsCount} comments
        </button>
      ` : ""}

      <form class="si-inline-comment-row" data-inline-comment-form="${escapeHtml(post.id)}">
        <img class="si-comment-mini-avatar" src="${escapeHtml(safeAvatar(state.currentProfile?.avatarUrl, state.currentProfile?.username || "SI"))}" alt="" onerror="window.__siImgErr(this)" />
        <input type="text" class="si-inline-comment-input" placeholder="Add a comment..." maxlength="500" />
        <button type="submit" class="si-inline-post-btn si-bounce">Post</button>
      </form>
    </article>
  `;
}

function renderTrendingHashtagsCard() {
  const counts = new Map();
  state.posts.forEach((p) => {
    const matches = String(p.caption || "").match(/#[A-Za-z0-9_]+/g) || [];
    matches.forEach((t) => counts.set(t, (counts.get(t) || 0) + 1));
  });
  const top = Array.from(counts.entries()).sort((a, b) => b[1] - a[1]).slice(0, 6);
  if (!top.length) return "";
  return `
    <section class="si-trending-card">
      <div class="si-trending-head">
        <span>Trending in India</span>
        <button type="button" class="si-text-link si-bounce" data-nav="discover">Explore</button>
      </div>
      <div class="si-trending-pills">
        ${top.map(([tag, n]) => `
          <button type="button" class="si-trend-pill si-bounce" data-hashtag="${escapeHtml(tag)}">
            <b>${escapeHtml(tag)}</b>
            <span>${n}</span>
          </button>
        `).join("")}
      </div>
    </section>
  `;
}

function renderRightSidebar() {
  const me = state.currentProfile;
  const uid = state.firebaseUser?.uid || "";

  return `
    <aside class="si-right-sidebar">
      <div class="si-sidebar-me">
        <div class="si-sidebar-me-left" ${uid ? `data-open-profile="${escapeHtml(uid)}"` : `data-open-login`}>
          ${renderStoryAvatarHtml(me || { id: uid, username: "Guest" }, 44)}
          <div style="min-width:0;">
            <div style="font-weight:700;display:flex;align-items:center;gap:4px;">${escapeHtml(me?.username || "Guest User")} ${verifiedHtml(me?.isVerified)}</div>
            <div style="color:var(--text-muted);font-size:12.5px;">${escapeHtml(me?.displayName || (uid ? "Social India Creator" : "Tap to sign in"))}</div>
          </div>
        </div>
        <button type="button" class="si-text-link si-bounce" ${uid ? `data-open-account-switcher` : `data-open-login`}>
          ${uid ? "Switch" : "Log in"}
        </button>
      </div>

      <section class="si-apk-sidebar-card">
        <div style="display:flex;align-items:center;justify-content:space-between;gap:10px;">
          <div style="font-weight:800;font-size:14.5px;">Social India App</div>
          <span class="si-apk-ver-pill">v${escapeHtml(state.apkInfo.versionName)}</span>
        </div>
        <div style="color:var(--text-muted);font-size:12.5px;margin-top:4px;line-height:1.45;">
          Download the official Android APK (${escapeHtml(state.apkInfo.fileSizeMb)} MB) or install this Web App fullscreen on mobile &amp; desktop.
        </div>
        <div style="display:flex;gap:8px;margin-top:10px;">
          <button type="button" class="si-btn-primary si-bounce" style="flex:1;padding:9px 12px;font-size:13px;" data-open-apk>Get APK</button>
          <button type="button" class="si-btn-secondary si-bounce" style="padding:9px 12px;font-size:13px;" data-nav="wallet">🪙 ${formatCompactCount(state.wallet.coins)}</button>
        </div>
      </section>

      <div class="si-suggestions-head">
        <span>Suggested for you</span>
        <button type="button" class="si-text-link si-bounce" data-nav="discover">See All</button>
      </div>

      <div class="si-suggestions-list">
        ${state.suggestedUsers.slice(0, 5).map((u) => `
          <div class="si-suggestion-row">
            <div class="si-suggestion-left" data-open-profile="${escapeHtml(u.id)}">
              ${renderStoryAvatarHtml(u, 36)}
              <div style="min-width:0;">
                <div style="font-weight:700;font-size:13px;display:flex;align-items:center;gap:4px;">
                  ${escapeHtml(u.username)} ${verifiedHtml(u.isUserVerified || u.isVerified)}
                </div>
                <div style="font-size:11.5px;color:var(--text-muted);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">
                  ${escapeHtml(u.displayName || "Creator on Social India")}
                </div>
              </div>
            </div>
            <button type="button" class="si-text-link si-bounce" data-follow-uid="${escapeHtml(u.id)}">
              ${state.followingSet.has(u.id) ? "Following" : "Follow"}
            </button>
          </div>
        `).join("")}
      </div>

      ${renderTrendingHashtagsCard()}

      <footer class="si-sidebar-footer">
        <a href="./privacy.html" target="_blank" rel="noopener">Privacy</a> •
        <a href="./apk.html" target="_blank" rel="noopener">Download APK</a> •
        <button type="button" data-nav="wallet">Wallet</button> •
        <button type="button" data-nav="leaderboard">Leaderboard</button>
        <div style="margin-top:6px;">© ${new Date().getFullYear()} SOCIAL INDIA</div>
      </footer>
    </aside>
  `;
}

export function renderHomeView() {
  const posts = getDisplayedHomePosts();
  const loadingHtml = `
    <div class="si-feed-stream">
      ${[1, 2].map((seed) => `
        <div class="si-post-skeleton-card">
          <div class="si-sk-head">
            <div class="si-sk-circle"><canvas class="si-glitter-loader" data-seed="${seed}"></canvas></div>
            <div class="si-sk-lines">
              <div class="si-sk-bar"><canvas class="si-glitter-loader" data-seed="${seed + 10}"></canvas></div>
              <div class="si-sk-bar short"><canvas class="si-glitter-loader" data-seed="${seed + 20}"></canvas></div>
            </div>
          </div>
          <div class="si-sk-media"><canvas class="si-glitter-loader" data-seed="${seed + 30}"></canvas></div>
        </div>
      `).join("")}
    </div>
  `;

  const guestHeroHtml = !state.firebaseUser ? `
    <section class="si-guest-hero-card">
      <div class="si-guest-hero-glow" aria-hidden="true"></div>
      <div class="si-guest-hero-content">
        <span class="si-guest-hero-badge">SOCIAL INDIA • WEB &amp; ANDROID</span>
        <h2>Share Moments. Watch Reels. Earn Real Rewards.</h2>
        <p>Join Indian creators across Reels, Stories, Live Chat &amp; Coins Wallet — synced instantaneously with the Android app.</p>
        <div class="si-guest-hero-actions">
          <button type="button" class="si-btn-primary si-btn-glow si-bounce" data-open-login>Sign in / Join Free</button>
          <button type="button" class="si-btn-secondary si-bounce" data-nav="reels">Watch Reels</button>
          <button type="button" class="si-btn-secondary si-bounce" data-open-apk>Get APK</button>
        </div>
      </div>
    </section>
  ` : "";

  return `
    <div class="si-home-grid">
      <div class="si-feed-col">
        ${guestHeroHtml}
        ${renderStoriesTray()}
        ${renderProSuiteStrip()}
        ${renderQuickReelsStrip(posts)}
        ${!state.postsLoaded && !posts.length ? loadingHtml : posts.length === 0 ? `
          <div class="si-empty-state">
            <div style="font-size:44px;">📸</div>
            <h3>No posts in this feed yet</h3>
            <p>Follow creators or switch feed mode above, or share the first photo &amp; reel.</p>
            <button type="button" class="si-btn-primary si-bounce" data-create-trigger>Create Post</button>
          </div>
        ` : `
          <div class="si-feed-stream">
            ${posts.map(renderPostCard).join("")}
          </div>
          <div class="si-caught-up-card">
            <div class="si-caught-up-ring">${ICONS.check}</div>
            <div style="font-weight:700;font-size:15px;">You're all caught up</div>
            <div style="color:var(--text-muted);font-size:12.5px;">You've seen all recent posts from Social India creators.</div>
          </div>
        `}
      </div>
      ${renderRightSidebar()}
    </div>
  `;
}
