import { state } from "../state.js";
import { ICONS, verifiedHtml } from "../icons.js";
import { renderStoryAvatarHtml } from "../nav.js";
import { renderGridTileHtml } from "./discover.js";
import { chatUiState } from "./messages.js";
import { escapeHtml } from "../apk-modal.js";
import { formatCompactCount } from "../api.js";

function formatCaptionRich(text) {
  if (!text) return "";
  return escapeHtml(text).replace(/(^|\s)([@#][A-Za-z0-9_.]+)/g, (_, lead, tok) => {
    if (tok.startsWith("@")) return `${lead}<button type="button" class="si-caption-link" data-mention="${escapeHtml(tok.slice(1))}">${tok}</button>`;
    return `${lead}<button type="button" class="si-caption-link" data-hashtag="${escapeHtml(tok)}">${tok}</button>`;
  });
}

export function renderProfileView() {
  const uid = state.firebaseUser?.uid || "";
  const targetUid = state.activeProfileUid || uid;
  const user = state.activeProfileUser || (targetUid === uid ? state.currentProfile : null);

  if (!targetUid && !user) {
    return `
      <div class="si-empty-state" style="min-height:74vh;">
        <div style="font-size:48px;">👤</div>
        <h2>Log in to your Social India Profile</h2>
        <p>Sync your posts, reels, stories, wallet coins &amp; followers seamlessly across Android and Web.</p>
        <button type="button" class="si-btn-primary si-bounce" data-open-login>Log in / Sign up</button>
      </div>
    `;
  }

  const u = user || {
    id: targetUid,
    username: "user",
    displayName: "",
    avatarUrl: "",
    followerCount: 0,
    followingCount: 0,
    bio: ""
  };
  const isMe = Boolean(uid && u.id === uid);
  const allPosts = state.posts;
  const userPosts = allPosts.filter((p) => p.userId === u.id && !state.hiddenPostIds.has(p.id));
  const userNote = chatUiState.notesList.find((n) => n.userId === u.id);

  let shownList = userPosts;
  if (state.activeProfileTab === "reels") {
    shownList = userPosts.filter((p) => p.isVideo);
  } else if (state.activeProfileTab === "reposts") {
    shownList = isMe ? allPosts.filter((p) => state.repostedSet.has(p.id)) : [];
  } else if (state.activeProfileTab === "saved" && isMe) {
    shownList = allPosts.filter((p) => state.savedSet.has(p.id));
  }

  const monActive = state.wallet.isMonetized || ["ACTIVE", "APPROVED"].includes(String(state.wallet.monetizationStatus).toUpperCase());

  return `
    <div class="si-profile-single-scroll">
      <div class="si-profile-top-strip">
        <button type="button" class="si-dm-title-drop si-bounce" ${isMe ? "data-open-account-switcher" : ""}>
          <b>${escapeHtml(u.username)}</b>
          ${verifiedHtml(u.isVerified)}
          ${isMe ? ICONS.chevronDown : ""}
        </button>
        <div style="display:flex;align-items:center;gap:6px;">
          ${isMe ? `<button type="button" class="si-icon-btn si-bounce" data-create-trigger title="Create">${ICONS.createBox}</button>` : ""}
          <button type="button" class="si-icon-btn si-bounce" data-open-qr="${escapeHtml(u.id)}" title="QR Code &amp; Scanner">⊞</button>
          ${isMe ? `<button type="button" class="si-icon-btn si-bounce" data-open-settings title="Settings &amp; Theme">☰</button>` : ""}
        </div>
      </div>

      <header class="si-profile-header">
        <div class="si-profile-avatar-note-anchor">
          ${isMe || userNote ? `
            <button type="button" class="si-profile-floating-note si-bounce" ${isMe ? `data-open-note-composer="own"` : `data-open-note-reply="${escapeHtml(u.id)}"`}>
              ${userNote ? `${userNote.musicTrack ? "🎵 " : ""}${escapeHtml(userNote.text)}` : "Note…"}
            </button>
          ` : ""}
          <div class="si-profile-avatar-circle">
            ${renderStoryAvatarHtml(u, 86)}
          </div>
        </div>

        <div class="si-profile-meta-col">
          <div class="si-profile-display-name">${escapeHtml(u.displayName || u.username)}</div>

          <div class="si-profile-stats">
            <div class="si-stat-item">
              <b>${userPosts.length}</b>
              <span>posts</span>
            </div>
            <button type="button" class="si-stat-item si-bounce" data-open-follows="${escapeHtml(u.id)}" data-follow-tab="followers">
              <b>${formatCompactCount(u.followerCount)}</b>
              <span>followers</span>
            </button>
            <button type="button" class="si-stat-item si-bounce" data-open-follows="${escapeHtml(u.id)}" data-follow-tab="following">
              <b>${formatCompactCount(u.followingCount)}</b>
              <span>following</span>
            </button>
          </div>
        </div>
      </header>

      <section class="si-profile-bio-block">
        ${u.bio ? `<div class="si-profile-bio-text">${formatCaptionRich(u.bio)}</div>` : ""}
        ${u.websiteUrl ? `<a class="si-profile-link" href="${escapeHtml(u.websiteUrl)}" target="_blank" rel="noopener">🔗 ${escapeHtml(u.websiteUrl)}</a>` : ""}
        ${userNote?.musicTrack ? `
          <div class="si-profile-music-card si-bounce" data-open-audio="${escapeHtml(userNote.musicTrack)}">
            <span>🎵</span>
            <div>
              <b>${escapeHtml(userNote.musicTrack)}</b>
              <div style="font-size:11px;color:var(--text-muted);">${escapeHtml(userNote.musicTrackArtist || "Profile Music")}</div>
            </div>
          </div>
        ` : ""}
      </section>

      ${isMe ? `
        <button type="button" class="si-pro-dashboard-card si-bounce" data-nav="wallet">
          <div>
            <b>Professional Dashboard &amp; Wallet</b>
            <div style="font-size:12px;color:var(--text-muted);">
              🪙 ${formatCompactCount(state.wallet.coins)} Coins • ₹${Number(state.wallet.walletBalance || 0).toFixed(2)} • ${monActive ? "✅ Active Monetisation" : "Tap to Earn &amp; Withdraw"}
            </div>
          </div>
          <span>›</span>
        </button>
      ` : ""}

      <div class="si-profile-actions-row">
        ${isMe ? `
          <button type="button" class="si-btn-secondary si-bounce" data-open-edit-profile>Edit profile</button>
          <button type="button" class="si-btn-secondary si-bounce" data-open-qr="${escapeHtml(u.id)}">Share profile</button>
          <button type="button" class="si-btn-secondary si-bounce" data-nav="daily_rewards">🎁 Rewards</button>
        ` : `
          <button type="button" class="si-btn-primary si-bounce" data-follow-uid="${escapeHtml(u.id)}">${state.followingSet.has(u.id) ? "Following" : "Follow"}</button>
          <button type="button" class="si-btn-secondary si-bounce" data-message-uid="${escapeHtml(u.id)}">Message</button>
          <button type="button" class="si-btn-secondary si-bounce" data-open-qr="${escapeHtml(u.id)}">QR</button>
        `}
      </div>

      <div class="si-profile-tabs sticky">
        <button type="button" class="si-profile-tab si-bounce ${state.activeProfileTab === "posts" ? "active" : ""}" data-profile-tab="posts">▦ Posts</button>
        <button type="button" class="si-profile-tab si-bounce ${state.activeProfileTab === "reels" ? "active" : ""}" data-profile-tab="reels">▶ Reels</button>
        ${isMe ? `<button type="button" class="si-profile-tab si-bounce ${state.activeProfileTab === "reposts" ? "active" : ""}" data-profile-tab="reposts">↻ Reposts</button>` : ""}
        ${isMe ? `<button type="button" class="si-profile-tab si-bounce ${state.activeProfileTab === "saved" ? "active" : ""}" data-profile-tab="saved">🔖 Saved</button>` : ""}
      </div>

      ${shownList.length === 0 ? `
        <div class="si-empty-state"><p>No items in ${escapeHtml(state.activeProfileTab)} yet.</p></div>
      ` : `
        <div class="si-grid-3 profile-3x4">
          ${shownList.map((p) => renderGridTileHtml(p, false)).join("")}
        </div>
      `}
    </div>
  `;
}
