import { state } from "../state.js";
import { ICONS, verifiedHtml } from "../icons.js";
import { renderStoryAvatarHtml } from "../nav.js";
import { escapeHtml } from "../apk-modal.js";
import { formatCompactCount } from "../api.js";

const SEARCH_TABS = ["Top", "Accounts", "Audio", "Tags", "Places", "Reels"];
const EXPLORE_TOPICS = ["For you", "Comedy", "Music", "Tech", "Travel", "Food", "Fitness", "Art"];

export const discoverState = {
  query: "",
  activeTab: "Top",
  activeTopic: "For you",
  userResults: []
};

export function renderGridTileHtml(p, isLarge = false) {
  const poster = p.posterUrl || "";
  const mediaHtml = p.isVideo
    ? (poster
        ? `<img src="${escapeHtml(poster)}" referrerpolicy="no-referrer" loading="lazy" data-video-src="${escapeHtml(p.mediaUrls[0] || "")}" data-raw-url="${escapeHtml(p.rawUrl)}" onerror="window.__siTileImgErr(this)" />`
        : `<video src="${escapeHtml(p.mediaUrls[0] || "")}#t=0.2" muted playsinline preload="metadata"></video>`)
    : `<img src="${escapeHtml(poster || p.mediaUrls[0] || "")}" referrerpolicy="no-referrer" loading="lazy" data-raw-url="${escapeHtml(p.rawUrl)}" data-fallback-kind="media" onerror="window.__siImgErr(this)" />`;

  const fallbackBg = !poster && p.authorAvatar
    ? `<img class="si-tile-ambient" src="${escapeHtml(p.authorAvatar)}" alt="" referrerpolicy="no-referrer" onerror="this.remove()" />`
    : `<span class="si-tile-fallback-char">${escapeHtml((p.username || "S").slice(0, 1).toUpperCase())}</span>`;
  return `
    <div class="si-grid-tile ${isLarge ? "is-tall" : ""} si-bounce" ${p.isVideo ? `data-open-reel-id="${escapeHtml(p.id)}"` : `data-open-post="${escapeHtml(p.id)}"`}>
      ${fallbackBg}
      ${mediaHtml}
      <span class="si-tile-type-icon">${p.isVideo ? "▶" : (p.mediaUrls.length > 1 ? "❏" : "")}</span>
      ${p.isExclusive ? `<span class="si-tile-lock-badge">💎</span>` : ""}
      <div class="si-grid-hover">
        <span>♥ ${formatCompactCount(p.likesCount)}</span>
        <span>💬 ${formatCompactCount(p.commentsCount)}</span>
      </div>
    </div>
  `;
}

export function renderDiscoverView() {
  const q = discoverState.query.trim().toLowerCase();
  const topic = discoverState.activeTopic;
  let posts = state.posts.filter((p) => !state.hiddenPostIds.has(p.id));
  if (q) {
    const cleanQ = q.replace(/^#/, "");
    posts = posts.filter((p) =>
      p.caption.toLowerCase().includes(cleanQ) ||
      p.username.toLowerCase().includes(cleanQ) ||
      p.musicTrack.toLowerCase().includes(cleanQ) ||
      p.locationName.toLowerCase().includes(cleanQ)
    );
  } else if (topic !== "For you") {
    const topicFiltered = posts.filter((p) => p.caption.toLowerCase().includes(topic.toLowerCase()));
    if (topicFiltered.length) posts = topicFiltered;
  }

  const users = q
    ? (discoverState.userResults.length
        ? discoverState.userResults
        : state.suggestedUsers.filter((u) => u.username.toLowerCase().includes(q) || u.displayName.toLowerCase().includes(q)))
    : state.suggestedUsers;

  const uniqueAudio = Array.from(
    new Map(
      state.posts
        .filter((p) => p.musicTrack)
        .map((p) => [p.musicTrack.toLowerCase(), { title: p.musicTrack, artist: p.musicTrackArtist || p.username, count: 1 }])
    ).values()
  ).filter((a) => !q || a.title.toLowerCase().includes(q));

  const tagCounts = new Map();
  state.posts.forEach((p) => {
    const matches = String(p.caption || "").match(/#[A-Za-z0-9_]+/g) || [];
    matches.forEach((t) => tagCounts.set(t, (tagCounts.get(t) || 0) + 1));
  });
  const tags = Array.from(tagCounts.entries())
    .sort((a, b) => b[1] - a[1])
    .filter(([t]) => !q || t.toLowerCase().includes(q));

  const places = Array.from(new Set(state.posts.map((p) => p.locationName).filter(Boolean)))
    .filter((pl) => !q || pl.toLowerCase().includes(q));

  let bodyHtml = "";
  if (discoverState.activeTab === "Accounts") {
    bodyHtml = `
      <div class="si-search-users-list">
        ${users.length ? users.map((u) => `
          <div class="si-suggestion-row">
            <div class="si-suggestion-left" data-open-profile="${escapeHtml(u.id)}">
              ${renderStoryAvatarHtml(u, 44)}
              <div>
                <div style="font-weight:700;display:flex;align-items:center;gap:4px;">${escapeHtml(u.username)} ${verifiedHtml(u.isVerified)}</div>
                <div style="color:var(--text-muted);font-size:12px;">${escapeHtml(u.displayName)} • ${formatCompactCount(u.followerCount)} followers</div>
              </div>
            </div>
            <button type="button" class="si-follow-pill si-bounce ${state.followingSet.has(u.id) ? "following" : ""}" data-follow-uid="${escapeHtml(u.id)}">
              ${state.followingSet.has(u.id) ? "Following" : "Follow"}
            </button>
          </div>
        `).join("") : `<div class="si-empty-state"><p>No accounts found.</p></div>`}
      </div>
    `;
  } else if (discoverState.activeTab === "Audio") {
    bodyHtml = `
      <div class="si-search-users-list">
        ${uniqueAudio.length ? uniqueAudio.map((a) => `
          <div class="si-suggestion-row si-bounce" data-open-audio="${escapeHtml(a.title)}">
            <div style="display:flex;align-items:center;gap:12px;">
              <div class="si-audio-thumb-box">🎵</div>
              <div>
                <div style="font-weight:700;">${escapeHtml(a.title)}</div>
                <div style="color:var(--text-muted);font-size:12px;">${escapeHtml(a.artist)}</div>
              </div>
            </div>
            <span style="color:var(--accent);font-weight:700;font-size:12.5px;">Open →</span>
          </div>
        `).join("") : `<div class="si-empty-state"><p>No audio tracks match.</p></div>`}
      </div>
    `;
  } else if (discoverState.activeTab === "Tags") {
    bodyHtml = `
      <div class="si-search-users-list">
        ${tags.length ? tags.map(([tag, cnt]) => `
          <div class="si-suggestion-row si-bounce" data-hashtag="${escapeHtml(tag)}">
            <div style="display:flex;align-items:center;gap:12px;">
              <div class="si-audio-thumb-box">#</div>
              <div>
                <div style="font-weight:700;">${escapeHtml(tag)}</div>
                <div style="color:var(--text-muted);font-size:12px;">${cnt} posts &amp; reels</div>
              </div>
            </div>
            <span style="color:var(--text-muted);font-size:13px;">View ›</span>
          </div>
        `).join("") : `<div class="si-empty-state"><p>No hashtags found yet.</p></div>`}
      </div>
    `;
  } else if (discoverState.activeTab === "Places") {
    bodyHtml = `
      <div class="si-search-users-list">
        <div class="si-suggestion-row si-bounce" data-nav="world_map">
          <div style="display:flex;align-items:center;gap:12px;">
            <div class="si-audio-thumb-box">🌍</div>
            <div>
              <div style="font-weight:700;">Open Interactive 3D World Map</div>
              <div style="color:var(--text-muted);font-size:12px;">See creator pins around India &amp; the world</div>
            </div>
          </div>
          <span style="color:var(--accent);font-weight:700;font-size:12.5px;">Explore →</span>
        </div>
        ${places.map((pl) => `
          <div class="si-suggestion-row si-bounce" data-place-filter="${escapeHtml(pl)}">
            <div style="display:flex;align-items:center;gap:12px;">
              <div class="si-audio-thumb-box">📍</div>
              <div style="font-weight:700;">${escapeHtml(pl)}</div>
            </div>
          </div>
        `).join("")}
      </div>
    `;
  } else {
    const shown = discoverState.activeTab === "Reels" ? posts.filter((p) => p.isVideo) : posts;
    bodyHtml = `
      ${!q && users.length && discoverState.activeTab === "Top" ? `
        <div class="si-search-people-strip">
          ${users.slice(0, 8).map((u) => `
            <div class="si-people-mini-card">
              <div class="si-bounce" data-open-profile="${escapeHtml(u.id)}">
                ${renderStoryAvatarHtml(u, 54)}
                <div class="si-people-mini-name">${escapeHtml(u.username)} ${verifiedHtml(u.isVerified)}</div>
              </div>
              <button type="button" class="si-follow-pill si-bounce ${state.followingSet.has(u.id) ? "following" : ""}" data-follow-uid="${escapeHtml(u.id)}">
                ${state.followingSet.has(u.id) ? "Following" : "Follow"}
              </button>
            </div>
          `).join("")}
        </div>
      ` : ""}
      <div class="si-explore-grid">
        ${shown.map((p, idx) => renderGridTileHtml(p, idx % 5 === 2 && p.isVideo)).join("")}
      </div>
      ${!shown.length ? `<div class="si-empty-state"><p>No matching posts or reels found.</p></div>` : ""}
    `;
  }

  return `
    <div class="si-container-wide">
      <div class="si-search-bar-row">
        <div class="si-search-pill">
          ${ICONS.search}
          <input id="siDiscoverInput" type="search" value="${escapeHtml(discoverState.query)}" placeholder="Search..." autocomplete="off" />
          ${discoverState.query ? `<button type="button" id="siClearSearchBtn" aria-label="Clear">✕</button>` : ""}
        </div>
        <button type="button" class="si-map-launch-btn si-bounce" data-nav="world_map" title="3D World Map">${ICONS.globe}</button>
      </div>

      <div class="si-chips-scroll">
        ${SEARCH_TABS.map((t) => `
          <button type="button" class="si-filter-chip si-bounce ${discoverState.activeTab === t ? "active" : ""}" data-search-tab="${t}">
            ${t}
          </button>
        `).join("")}
      </div>

      ${!q && discoverState.activeTab === "Top" ? `
        <div class="si-chips-scroll" style="margin-top:6px;">
          ${EXPLORE_TOPICS.map((tp) => `
            <button type="button" class="si-topic-chip si-bounce ${discoverState.activeTopic === tp ? "active" : ""}" data-topic-chip="${tp}">
              ${tp}
            </button>
          `).join("")}
        </div>
      ` : ""}

      ${bodyHtml}
    </div>
  `;
}
