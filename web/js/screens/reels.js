import { state } from "../state.js";
import { ICONS, verifiedHtml } from "../icons.js";
import { renderStoryAvatarHtml } from "../nav.js";
import { escapeHtml } from "../apk-modal.js";
import { formatCompactCount } from "../api.js";
import { getFallbackVideoUrls, getVideoPreviewEmbedUrl } from "../media.js";

function renderCaptionRich(text) {
  if (!text) return "";
  return escapeHtml(text).replace(/(^|\s)([@#][A-Za-z0-9_.]+)/g, (_, lead, tok) => {
    if (tok.startsWith("@")) return `${lead}<button type="button" class="si-reel-tag-link" data-mention="${escapeHtml(tok.slice(1))}">${tok}</button>`;
    return `${lead}<button type="button" class="si-reel-tag-link" data-hashtag="${escapeHtml(tok)}">${tok}</button>`;
  });
}

export function renderReelsView() {
  const uid = state.firebaseUser?.uid || "";
  let reels = state.posts.filter((p) => p.isVideo && !state.hiddenPostIds.has(p.id));
  if (state.selectedReelId) {
    const idx = reels.findIndex((r) => r.id === state.selectedReelId);
    if (idx > 0) {
      const target = reels[idx];
      reels = [target, ...reels.slice(0, idx), ...reels.slice(idx + 1)];
    }
  }

  if (!reels.length) {
    return `
      <div class="si-reels-empty">
        <div style="font-size:44px;">🎬</div>
        <h3 style="margin:8px 0 4px;color:#fff;">No video reels yet</h3>
        <p style="color:#9ca3af;margin:0 0 14px;">Share the first short video reel on Social India!</p>
        <button type="button" class="si-btn-primary si-bounce" data-create-trigger>Create Reel</button>
      </div>
    `;
  }

  return `
    <div class="si-reels-shell">
    <div class="si-reels-desktop-nav" aria-label="Reels controls">
      <button type="button" class="si-reels-step-btn si-bounce" data-reel-step="-1" title="Previous Reel (↑)" aria-label="Previous Reel">↑</button>
      <button type="button" class="si-reels-step-btn si-bounce" data-reel-step="1" title="Next Reel (↓)" aria-label="Next Reel">↓</button>
      <div class="si-reels-kbd-hint">Space · M</div>
    </div>
    <div class="si-reels-snap-feed" id="siReelsFeed">
      ${reels.map((r, idx) => {
        const isLiked = Boolean(uid && r.likedByUserIds.includes(uid));
        const isSaved = Boolean(uid && state.savedSet.has(r.id));
        const isReposted = state.repostedSet.has(r.id);
        const repostNote = state.repostedSet.get(r.id) || "";
        const isMe = Boolean(uid && r.userId === uid);
        const isFollowing = state.followingSet.has(r.userId);
        const isLocked = r.isExclusive && !isMe && !state.unlockedExclusiveSet.has(r.id);
        const audioTitle = r.musicTrack ? (r.musicTrackArtist ? `${r.musicTrack} • ${r.musicTrackArtist}` : r.musicTrack) : `${r.username} • Original Audio`;
        const videoSrc = r.mediaUrls[0] || r.rawUrl || "";
        const embedUrl = getVideoPreviewEmbedUrl(r.rawUrl);

        return `
          <section class="si-reels-slide" data-reel-idx="${idx}" data-reel-id="${escapeHtml(r.id)}">
            <div class="si-reel-card" data-media-dblclick="${escapeHtml(r.id)}">
              ${isLocked ? `
                <div class="si-spoiler-lock-overlay" data-unlock-exclusive="${escapeHtml(r.id)}">
                  <canvas class="si-glitter-loader si-spoiler-canvas" data-palette="telegram" data-seed="${idx + 15}"></canvas>
                  <div class="si-spoiler-center">
                    <div class="si-spoiler-lock-circle">${ICONS.lock}</div>
                    <div class="si-spoiler-title">Exclusive Reel</div>
                    <div class="si-spoiler-sub">Unlock @${escapeHtml(r.username)}'s Reel</div>
                    <button type="button" class="si-spoiler-unlock-btn si-bounce" data-unlock-exclusive="${escapeHtml(r.id)}">
                      Unlock for ₹${Math.max(1, Math.round(r.exclusivePrice || 19))}
                    </button>
                  </div>
                </div>
              ` : `
                <video class="si-video-el si-reel-video" src="${escapeHtml(videoSrc)}" ${r.posterUrl ? `poster="${escapeHtml(r.posterUrl)}"` : ""}
                  playsinline loop ${state.reelsMuted ? "muted" : ""} ${idx === 0 ? "autoplay" : ""} preload="metadata"
                  data-raw-url="${escapeHtml(r.rawUrl)}" data-video-fallbacks="${escapeHtml(getFallbackVideoUrls(r.rawUrl).join("|"))}"
                  data-drive-embed="${escapeHtml(embedUrl)}"></video>
                <div class="si-video-loading-ring" aria-hidden="true"></div>
                ${r.posterUrl ? `<img class="si-reel-poster-underlay" src="${escapeHtml(r.posterUrl)}" alt="" referrerpolicy="no-referrer" onerror="this.remove()" />` : ""}

                <!-- Center Pause / Play (66dp) + Mute (38dp) shown when paused on tap -->
                <div class="si-reel-pause-hud" data-reel-pause-hud>
                  <button type="button" class="si-reel-mute-circle si-bounce" data-toggle-reel-mute aria-label="Toggle sound">
                    ${state.reelsMuted ? ICONS.volumeOff : ICONS.volumeUp}
                  </button>
                  <button type="button" class="si-reel-play-circle si-bounce" data-resume-reel aria-label="Play / Pause">
                    ${ICONS.play}
                  </button>
                </div>
              `}

              <div class="si-reel-bottom-gradient"></div>

              <!-- Bottom-Left Creator Row + Expandable Caption + Audio Chip (start 16dp, end 72dp) -->
              <div class="si-reel-overlay-bottom">
                ${isReposted ? `
                  <button type="button" class="si-repost-bubble inline si-bounce" data-open-repost-note="${escapeHtml(r.id)}">
                    <span>${escapeHtml(repostNote || "🔥")}</span>
                    <span style="font-size:11px;font-weight:700;">Reposted</span>
                  </button>
                ` : ""}

                <div class="si-reel-creator-row">
                  ${renderStoryAvatarHtml({ id: r.userId, username: r.username, avatarUrl: r.authorAvatar }, 44)}
                  <button type="button" class="si-reel-username si-bounce" data-open-profile="${escapeHtml(r.userId)}">
                    ${escapeHtml(r.username)}
                  </button>
                  ${verifiedHtml(r.isUserVerified)}
                  ${!isMe && r.userId ? `
                    <button type="button" class="si-reel-follow-btn si-bounce ${isFollowing ? "following" : ""}" data-follow-uid="${escapeHtml(r.userId)}">
                      ${isFollowing ? "Following" : "Follow"}
                    </button>
                  ` : ""}
                </div>

                ${r.caption ? `
                  <div class="si-reel-caption" data-expand-caption>${renderCaptionRich(r.caption)}</div>
                ` : ""}

                <div class="si-reel-chips-row">
                  <button type="button" class="si-reel-audio-chip si-bounce" data-open-audio="${escapeHtml(r.musicTrack || "Original Audio")}">
                    ${ICONS.musicNote}
                    <span class="si-marquee-text">${escapeHtml(audioTitle)}</span>
                  </button>
                  ${r.locationName ? `<span class="si-reel-loc-chip">📍 ${escapeHtml(r.locationName)}</span>` : ""}
                </div>
              </div>

              <!-- Right Action Rail (Like, Comment, Repost, Share, Save, More + Super Gift) -->
              <div class="si-reel-rail">
                <button type="button" class="si-reel-action si-bounce ${isLiked ? "liked" : ""}" data-like-post="${escapeHtml(r.id)}" aria-label="Like">
                  ${isLiked ? ICONS.heartFilled : ICONS.heart}
                  <span data-like-num="${escapeHtml(r.id)}">${formatCompactCount(r.likesCount)}</span>
                </button>

                <button type="button" class="si-reel-action si-bounce" data-open-comments="${escapeHtml(r.id)}" aria-label="Comment">
                  ${ICONS.comment}
                  <span>${formatCompactCount(r.commentsCount)}</span>
                </button>

                <button type="button" class="si-reel-action si-bounce ${isReposted ? "reposted" : ""}" data-toggle-repost="${escapeHtml(r.id)}" aria-label="Repost">
                  ${ICONS.repost}
                  <span data-repost-num="${escapeHtml(r.id)}">${formatCompactCount(r.repostsCount)}</span>
                </button>

                <button type="button" class="si-reel-action si-bounce" data-open-share="${escapeHtml(r.id)}" aria-label="Share">
                  ${ICONS.share}
                  <span>${formatCompactCount(r.sharesCount)}</span>
                </button>

                <button type="button" class="si-reel-action si-bounce" data-save-post="${escapeHtml(r.id)}" aria-label="Save">
                  ${isSaved ? ICONS.bookmarkFilled : ICONS.bookmark}
                  <span>${formatCompactCount(r.savesCount)}</span>
                </button>

                <button type="button" class="si-reel-action si-bounce" data-open-gift="${escapeHtml(r.id)}" aria-label="Super Gift" style="color:#FFD54F;">
                  ${ICONS.giftTip}
                </button>

                <button type="button" class="si-reel-action si-bounce" data-post-options="${escapeHtml(r.id)}" aria-label="More options">
                  ${ICONS.moreHoriz}
                </button>
              </div>

              <!-- 2dp playback progress bar on bottom edge -->
              <div class="si-reel-progress-track">
                <div class="si-reel-progress-fill"></div>
              </div>
            </div>
          </section>
        `;
      }).join("")}
    </div>
    </div>
  `;
}
