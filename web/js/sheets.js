import { state, getActiveBrandLogoUrl } from "./state.js";
import { ICONS, verifiedHtml } from "./icons.js";
import { escapeHtml } from "./apk-modal.js";
import { renderNavChrome, renderStoryAvatarHtml } from "./nav.js";
import { avatarFallbackDataUri, getVideoPreviewEmbedUrl } from "./media.js";
import { ensureSvgFilterFor } from "./filters.js";
import {
  formatCompactCount,
  timeAgo,
  subscribePostComments,
  addPostComment,
  checkUsernameAvailable,
  loginWithEmailOrUsername,
  signUpAccount,
  loginWithGoogle,
  resetPassword,
  updateMyProfile,
  getUserProfile,
  markStoryViewed
} from "./api.js";
import {
  REPOST_EMOJIS,
  markOwnerStorySeen,
  saveUserNote,
  deleteUserNote,
  sendSuperGiftWeb,
  sendRichChatMessage,
  toggleStrictDbRepost,
  updateRepostNote,
  submitExclusiveOrderWeb,
  uploadMediaSecureDriveOrStorage
} from "./api-ext.js";
import { chatUiState } from "./screens/messages.js";
import { triggerWebCoinCelebration } from "./effects.js";

function safeAvatar(url, name) {
  return url || avatarFallbackDataUri(name || "SI");
}

function pushOverlay() {
  state.overlayDepth++;
  renderNavChrome();
}
function popOverlay() {
  state.overlayDepth = Math.max(0, state.overlayDepth - 1);
  renderNavChrome();
}

// =========================================================================
// 1. COMMENTS BOTTOM SHEET (Shrunk 219x291 Reel Preview + Top/Newest + Tip)
// =========================================================================
export function openCommentsSheet(postId, { showToast, openLoginModal, onGiftOpened }) {
  const post = state.posts.find((p) => p.id === postId);
  if (!post) return;
  let unsub = null;
  let sortMode = "Top";
  let replyToName = "";

  const backdrop = document.createElement("div");
  backdrop.className = "si-sheet-backdrop";
  pushOverlay();

  const close = () => {
    unsub?.();
    backdrop.remove();
    popOverlay();
  };

  const quickEmojis = ["❤️", "🙌", "🔥", "👏", "😢", "😍", "😮", "😂"];
  backdrop.innerHTML = `
    ${post.isVideo ? `
      <div class="si-comments-mini-video-card">
        ${post.posterUrl ? `<img class="si-reel-poster-underlay" src="${escapeHtml(post.posterUrl)}" alt="" referrerpolicy="no-referrer" onerror="this.remove()" />` : ""}
        <video class="si-reel-video" src="${escapeHtml(post.mediaUrls[0] || "")}" ${post.posterUrl ? `poster="${escapeHtml(post.posterUrl)}"` : ""} data-drive-embed="${escapeHtml(getVideoPreviewEmbedUrl(post.rawUrl))}" autoplay loop muted playsinline></video>
      </div>
    ` : ""}
    <div class="si-bottom-sheet si-comments-sheet" role="dialog" aria-label="Comments">
      <div class="si-sheet-grabber"></div>
      <div class="si-sheet-header">
        <span style="font-weight:800;font-size:15px;">Comments</span>
        <div style="display:flex;gap:8px;align-items:center;">
          <button type="button" class="si-filter-chip active" id="siCommentSortBtn">↗ ${sortMode}</button>
          <button type="button" class="si-icon-btn" id="siCommentTipBtn" title="Send Super Gift">🎁</button>
          <button type="button" class="si-icon-btn" data-close-sheet>✕</button>
        </div>
      </div>

      <div class="si-comments-scroll" id="siCommentsList">
        ${post.caption ? `
          <div class="si-comment-row">
            <img class="si-comment-av" src="${escapeHtml(safeAvatar(post.authorAvatar, post.username))}" alt="" onerror="window.__siImgErr(this)" />
            <div style="flex:1;">
              <div><b>${escapeHtml(post.username)}</b> ${verifiedHtml(post.isUserVerified)} <span class="si-author-pill">Author</span></div>
              <div style="margin-top:2px;">${escapeHtml(post.caption)}</div>
            </div>
          </div>
        ` : ""}
        <div style="color:var(--text-muted);text-align:center;padding:24px;">Loading comments...</div>
      </div>

      <div class="si-comment-sticky-footer">
        <div class="si-emoji-quick-row">
          ${quickEmojis.map((em) => `<button type="button" class="si-emoji-quick-btn si-bounce" data-ins-emoji="${em}">${em}</button>`).join("")}
        </div>
        <form id="siSheetCommentForm" class="si-comment-input-bar">
          <img class="si-comment-av" src="${escapeHtml(safeAvatar(state.currentProfile?.avatarUrl, state.currentProfile?.username || "SI"))}" alt="" onerror="window.__siImgErr(this)" />
          <div class="si-comment-pill-input">
            <input type="text" id="siSheetCommentInput" placeholder="Add a comment for ${escapeHtml(post.username)}…" maxlength="500" autocomplete="off" />
            <button type="submit" class="si-comment-post-btn" id="siSheetCommentPostBtn">Post</button>
          </div>
        </form>
      </div>
    </div>
  `;

  let latestComments = [];
  function drawComments() {
    const box = backdrop.querySelector("#siCommentsList");
    if (!box) return;
    const capHtml = post.caption ? `
      <div class="si-comment-row">
        <img class="si-comment-av" src="${escapeHtml(safeAvatar(post.authorAvatar, post.username))}" alt="" onerror="window.__siImgErr(this)" />
        <div style="flex:1;">
          <div><b>${escapeHtml(post.username)}</b> ${verifiedHtml(post.isUserVerified)} <span class="si-author-pill">Author</span></div>
          <div style="margin-top:2px;">${escapeHtml(post.caption)}</div>
        </div>
      </div>
    ` : "";
    const sorted = [...latestComments];
    if (sortMode === "Newest") sorted.sort((a, b) => b.timestampMs - a.timestampMs);
    box.innerHTML = capHtml + (sorted.length ? sorted.map((c) => `
      <div class="si-comment-row">
        <img class="si-comment-av" src="${escapeHtml(safeAvatar(c.avatarUrl, c.username))}" alt="" onerror="window.__siImgErr(this)" />
        <div style="flex:1;min-width:0;">
          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
            <b>${escapeHtml(c.username)}</b>
            ${verifiedHtml(c.isVerified)}
            ${c.userId === post.userId ? `<span class="si-author-pill">Author</span>` : ""}
            <span style="font-size:12px;color:var(--text-muted);">${escapeHtml(timeAgo(c.timestampMs))}</span>
          </div>
          <div style="margin-top:3px;font-size:14px;">${escapeHtml(c.text)}</div>
          <button type="button" class="si-reply-link" data-reply-to="${escapeHtml(c.username)}">Reply</button>
        </div>
      </div>
    `).join("") : `<div style="color:var(--text-muted);text-align:center;padding:24px;">No comments yet. Be the first!</div>`);
  }

  unsub = subscribePostComments(post.id, (rows) => {
    latestComments = rows;
    drawComments();
  });

  backdrop.addEventListener("click", (e) => {
    if (e.target === backdrop || e.target.closest("[data-close-sheet]")) return close();
    const em = e.target.closest("[data-ins-emoji]");
    if (em) {
      const inp = backdrop.querySelector("#siSheetCommentInput");
      if (inp) {
        inp.value += em.dataset.insEmoji;
        inp.focus();
      }
    }
    const rep = e.target.closest("[data-reply-to]");
    if (rep) {
      replyToName = rep.dataset.replyTo;
      const inp = backdrop.querySelector("#siSheetCommentInput");
      if (inp) {
        inp.value = `@${replyToName} `;
        inp.focus();
      }
    }
  });

  backdrop.querySelector("#siCommentSortBtn")?.addEventListener("click", () => {
    sortMode = sortMode === "Top" ? "Newest" : "Top";
    backdrop.querySelector("#siCommentSortBtn").textContent = `↗ ${sortMode}`;
    drawComments();
  });
  backdrop.querySelector("#siCommentTipBtn")?.addEventListener("click", () => {
    close();
    onGiftOpened?.(post);
  });
  backdrop.querySelector("#siSheetCommentForm")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    if (!state.firebaseUser) return openLoginModal();
    const inp = backdrop.querySelector("#siSheetCommentInput");
    const txt = inp?.value?.trim();
    if (!txt) return;
    inp.value = "";
    try {
      await addPostComment(post, state.firebaseUser.uid, txt);
      showToast("Comment posted");
    } catch (err) {
      showToast(err?.message || "Could not post comment.");
    }
  });

  const miniVid = backdrop.querySelector(".si-comments-mini-video-card video");
  if (miniVid) {
    miniVid.addEventListener("error", () => {
      const embed = miniVid.dataset.driveEmbed;
      if (embed && miniVid.parentElement && !miniVid.parentElement.querySelector("iframe")) {
        const iframe = document.createElement("iframe");
        iframe.className = "si-drive-iframe";
        iframe.src = embed;
        iframe.allow = "autoplay; fullscreen; encrypted-media";
        miniVid.replaceWith(iframe);
      } else {
        miniVid.style.display = "none";
      }
    }, { once: true });
  }

  document.body.appendChild(backdrop);
}

// =========================================================================
// 2. SUPER GIFT BOTTOM SHEET (Cloud Function `sendGiftOrTip`)
// =========================================================================
export function openSuperGiftSheet(post, { showToast, openLoginModal }) {
  if (!state.firebaseUser) {
    openLoginModal();
    return;
  }
  const gifts = [
    { id: "rose", emoji: "🌹", name: "Rose", coins: 1 },
    { id: "sparkle_heart", emoji: "💖", name: "Sparkle Heart", coins: 5 },
    { id: "clap", emoji: "👏", name: "Clap & Cheer", coins: 10 },
    { id: "popper", emoji: "🎉", name: "Party Popper", coins: 25 },
    { id: "diamond", emoji: "💎", name: "3D Diamond", coins: 50 },
    { id: "crown", emoji: "👑", name: "Royal Crown", coins: 100 },
    { id: "rocket", emoji: "🚀", name: "Galaxy Rocket", coins: 250 },
    { id: "fire", emoji: "🔥", name: "Super Fire", coins: 500 }
  ];
  let selected = gifts[0];
  let busy = false;
  const backdrop = document.createElement("div");
  backdrop.className = "si-sheet-backdrop";
  pushOverlay();
  const close = () => { backdrop.remove(); popOverlay(); };

  function render() {
    backdrop.innerHTML = `
      <div class="si-bottom-sheet" role="dialog" aria-label="Send Super Gift">
        <div class="si-sheet-grabber"></div>
        <div style="padding:10px 18px 18px;">
          <div style="display:flex;justify-content:space-between;align-items:center;">
            <div>
              <div style="font-weight:800;font-size:17px;">Send Super Gift 🎁</div>
              <div style="font-size:12px;color:var(--text-muted);">Support @${escapeHtml(post.username)} • Balance: 🪙 ${formatCompactCount(state.wallet.coins)}</div>
            </div>
            <button type="button" class="si-icon-btn" data-close-sheet>✕</button>
          </div>

          <div class="si-gift-grid">
            ${gifts.map((g) => `
              <button type="button" class="si-gift-card si-bounce ${selected.id === g.id ? "selected" : ""}" data-pick-gift="${g.id}">
                <div style="font-size:28px;">${g.emoji}</div>
                <div style="font-size:12px;font-weight:700;margin-top:4px;">${g.name}</div>
                <div style="font-size:11.5px;color:#F59E0B;font-weight:800;">🪙 ${g.coins}</div>
              </button>
            `).join("")}
          </div>

          <button type="button" id="siSendGiftConfirmBtn" class="si-btn-primary si-bounce" style="width:100%;margin-top:14px;background:linear-gradient(90deg,#FF3366,#FF8C42);" ${busy ? "disabled" : ""}>
            ${busy ? "Sending..." : `Send ${selected.emoji} ${selected.name} (${selected.coins} Coins)`}
          </button>
        </div>
      </div>
    `;
  }

  backdrop.addEventListener("click", async (e) => {
    if (e.target === backdrop || e.target.closest("[data-close-sheet]")) return close();
    const pick = e.target.closest("[data-pick-gift]");
    if (pick) {
      selected = gifts.find((g) => g.id === pick.dataset.pickGift) || gifts[0];
      render();
      return;
    }
    if (e.target.closest("#siSendGiftConfirmBtn") && !busy) {
      if (state.wallet.coins < selected.coins) {
        showToast("Not enough coins! Claim daily coins or convert INR in Wallet.");
        return;
      }
      busy = true;
      render();
      try {
        await sendSuperGiftWeb({
          creatorId: post.userId,
          coins: selected.coins,
          giftId: selected.id,
          giftName: selected.name,
          emoji: selected.emoji,
          contentId: post.id,
          contentType: post.isVideo ? "REEL" : "POST"
        });
        close();
        triggerWebCoinCelebration("collect", `${selected.emoji} Sent ${selected.coins} Coins to @${post.username}!`);
      } catch (err) {
        busy = false;
        render();
        const msg = String(err?.message || "");
        showToast(msg.includes("Insufficient") ? "Not enough coins" : "Could not send the gift, please try again");
      }
    }
  });
  document.body.appendChild(backdrop);
  render();
}

// =========================================================================
// 3. STRICT DB REPOST THOUGHT NOTE OVERLAY
// =========================================================================
export function openRepostNoteOverlay(post, { onChanged, showToast }) {
  const uid = state.firebaseUser?.uid || "";
  if (!uid) return;
  const currentNote = state.repostedSet.get(post.id) || "🔥";
  const backdrop = document.createElement("div");
  backdrop.className = "si-sheet-backdrop";
  pushOverlay();
  const close = () => { backdrop.remove(); popOverlay(); };

  backdrop.innerHTML = `
    <div class="si-bottom-sheet" role="dialog" aria-label="Repost Thought">
      <div class="si-sheet-grabber"></div>
      <div style="padding:12px 18px 20px;">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:12px;">
          <b>Add a thought to your Repost</b>
          <button type="button" class="si-btn-secondary" id="siDeleteRepostBtn" style="color:#EF4444;padding:6px 12px;">Undo Repost</button>
        </div>
        <div class="si-emoji-quick-row">
          ${REPOST_EMOJIS.map((em) => `<button type="button" class="si-emoji-quick-btn si-bounce" data-repost-emoji="${em}">${em}</button>`).join("")}
        </div>
        <form id="siRepostNoteForm" style="display:flex;gap:8px;margin-top:12px;">
          <input id="siRepostNoteInput" class="si-input" value="${escapeHtml(currentNote)}" maxlength="80" placeholder="Write a quick note..." />
          <button type="submit" class="si-btn-primary si-bounce">Save</button>
        </form>
      </div>
    </div>
  `;

  backdrop.addEventListener("click", async (e) => {
    if (e.target === backdrop) return close();
    const emBtn = e.target.closest("[data-repost-emoji]");
    if (emBtn) {
      const em = emBtn.dataset.repostEmoji;
      await updateRepostNote(post.id, uid, em);
      state.repostedSet.set(post.id, em);
      onChanged?.();
      close();
      showToast(`Repost updated ${em}`);
    }
    if (e.target.closest("#siDeleteRepostBtn")) {
      await toggleStrictDbRepost({ contentId: post.id, ownerUid: post.userId, contentType: post.isVideo ? "reel" : "post", uid });
      state.repostedSet.delete(post.id);
      onChanged?.();
      close();
      showToast("Repost removed");
    }
  });
  backdrop.querySelector("#siRepostNoteForm")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const val = backdrop.querySelector("#siRepostNoteInput")?.value?.trim() || currentNote;
    await updateRepostNote(post.id, uid, val);
    state.repostedSet.set(post.id, val);
    onChanged?.();
    close();
    showToast("Repost thought saved!");
  });
  document.body.appendChild(backdrop);
}

// =========================================================================
// 4. AUDIO PICKER & AUDIO DETAILS SHEET (`AudioPickerSheet.kt`)
// =========================================================================
export function openAudioPickerSheet({ initialQuery = "", onSelectTrack, showToast }) {
  const catalog = [
    { id: "tr1", title: "Bharat Rising Beats", artist: "Social India Studio", dur: "0:30", trending: true },
    { id: "tr2", title: "Midnight Drive (Lo-Fi)", artist: "Aarav Verma", dur: "0:28", trending: true },
    { id: "tr3", title: "Monsoon Strings 2027", artist: "Riya & Kabir", dur: "0:32", trending: false },
    { id: "tr4", title: "Desi Swag Anthem", artist: "MC Vikrant", dur: "0:25", trending: true }
  ];
  state.posts.filter((p) => p.musicTrack).forEach((p, idx) => {
    if (!catalog.some((t) => t.title.toLowerCase() === p.musicTrack.toLowerCase())) {
      catalog.push({
        id: `p_${idx}`,
        title: p.musicTrack,
        artist: p.musicTrackArtist || p.username || "Creator",
        dur: "0:30",
        trending: idx < 3,
        url: p.musicTrackUrl || ""
      });
    }
  });

  let activeChip = "For you";
  let q = initialQuery;
  const backdrop = document.createElement("div");
  backdrop.className = "si-sheet-backdrop";
  pushOverlay();
  const close = () => { backdrop.remove(); popOverlay(); };

  function draw() {
    const filtered = catalog.filter((t) => {
      if (activeChip === "Trending" && !t.trending) return false;
      if (!q.trim()) return true;
      return t.title.toLowerCase().includes(q.toLowerCase()) || t.artist.toLowerCase().includes(q.toLowerCase());
    });
    backdrop.innerHTML = `
      <div class="si-bottom-sheet tall" role="dialog" aria-label="Audio & Music">
        <div class="si-sheet-grabber"></div>
        <div class="si-sheet-header">
          <b>Audio &amp; Music</b>
          <button type="button" class="si-icon-btn" data-close-sheet>✕</button>
        </div>
        <div style="padding:0 16px 8px;">
          <div class="si-search-pill">
            ${ICONS.search}
            <input id="siAudioSearch" type="search" value="${escapeHtml(q)}" placeholder="Search..." />
          </div>
          <div class="si-chips-scroll" style="margin-top:10px;">
            ${["For you", "Trending", "Saved", "Original audio"].map((c) => `
              <button type="button" class="si-filter-chip si-bounce ${activeChip === c ? "active" : ""}" data-audio-chip="${c}">${c}</button>
            `).join("")}
          </div>
        </div>
        <div class="si-audio-list">
          ${filtered.map((t) => `
            <div class="si-audio-row si-bounce" data-pick-audio="${escapeHtml(t.title)}" data-pick-artist="${escapeHtml(t.artist)}">
              <div class="si-audio-cover">🎵</div>
              <div style="flex:1;min-width:0;">
                <div style="font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${escapeHtml(t.title)}</div>
                <div style="font-size:12.5px;color:var(--text-muted);">${t.trending ? "📈 " : ""}${escapeHtml(t.artist)} • ${t.dur}</div>
              </div>
              <span class="si-btn-secondary" style="padding:5px 10px;font-size:12px;">Use Audio</span>
            </div>
          `).join("")}
        </div>
      </div>
    `;
    const sInp = backdrop.querySelector("#siAudioSearch");
    sInp?.addEventListener("input", () => { q = sInp.value; draw(); backdrop.querySelector("#siAudioSearch")?.focus(); });
  }

  backdrop.addEventListener("click", (e) => {
    if (e.target === backdrop || e.target.closest("[data-close-sheet]")) return close();
    const ch = e.target.closest("[data-audio-chip]");
    if (ch) { activeChip = ch.dataset.audioChip; draw(); return; }
    const pick = e.target.closest("[data-pick-audio]");
    if (pick) {
      const tr = { title: pick.dataset.pickAudio, artist: pick.dataset.pickArtist };
      onSelectTrack?.(tr);
      showToast(`Selected audio: ${tr.title}`);
      close();
    }
  });
  document.body.appendChild(backdrop);
  draw();
}

// =========================================================================
// 5. NOTE COMPOSER & REPLY SHEET (60-char Bubble + Separate Tap Target)
// =========================================================================
export function openNoteModal({ mode = "own", targetUid = "", onChanged, showToast, openLoginModal }) {
  const uid = state.firebaseUser?.uid || "";
  if (!uid) return openLoginModal();
  const existingNote = chatUiState.notesList.find((n) => n.userId === (mode === "own" ? uid : targetUid));
  const backdrop = document.createElement("div");
  backdrop.className = "si-sheet-backdrop";
  pushOverlay();
  const close = () => { backdrop.remove(); popOverlay(); };

  if (mode === "reply" && existingNote) {
    backdrop.innerHTML = `
      <div class="si-bottom-sheet">
        <div class="si-sheet-grabber"></div>
        <div style="padding:14px 18px 20px;">
          <b>Reply to @${escapeHtml(existingNote.username)}'s Note</b>
          <div style="margin:10px 0;padding:12px;border-radius:14px;background:var(--bg-surface);border:1px solid var(--border);">
            "${escapeHtml(existingNote.text)}"
          </div>
          <form id="siReplyNoteForm" style="display:flex;gap:8px;">
            <input id="siReplyNoteInp" class="si-input" placeholder="Send reply to DM..." required />
            <button type="submit" class="si-btn-primary si-bounce">Send</button>
          </form>
        </div>
      </div>
    `;
    backdrop.addEventListener("click", (e) => { if (e.target === backdrop) close(); });
    backdrop.querySelector("#siReplyNoteForm")?.addEventListener("submit", async (e) => {
      e.preventDefault();
      const replyTxt = backdrop.querySelector("#siReplyNoteInp")?.value?.trim();
      if (!replyTxt) return;
      await sendRichChatMessage({
        senderId: uid,
        receiverId: targetUid,
        message: `Replied to your note "${existingNote.text}": ${replyTxt}`
      });
      close();
      showToast("Reply sent to DMs!");
    });
    document.body.appendChild(backdrop);
    return;
  }

  let selectedMusic = "";
  backdrop.innerHTML = `
    <div class="si-bottom-sheet">
      <div class="si-sheet-grabber"></div>
      <div style="padding:12px 18px 22px;">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:10px;">
          <b>${existingNote ? "Update Your Note (24h)" : "Share a Note"}</b>
          ${existingNote ? `<button type="button" class="si-btn-secondary" id="siDelNoteBtn" style="color:#EF4444;padding:5px 10px;">Delete note</button>` : ""}
        </div>
        <form id="siOwnNoteForm" style="display:flex;flex-direction:column;gap:10px;">
          <input id="siNoteTextInp" class="si-input" maxlength="60" value="${escapeHtml(existingNote?.text || "")}" placeholder="Share a thought (max 60 chars)..." required />
          <div style="display:flex;justify-content:space-between;align-items:center;font-size:12px;color:var(--text-muted);">
            <button type="button" class="si-btn-secondary si-bounce" id="siNoteMusicBtn">🎵 Add Music</button>
            <span id="siNoteCount">0/60</span>
          </div>
          <button type="submit" class="si-btn-primary si-bounce">Share Note</button>
        </form>
      </div>
    </div>
  `;
  const inp = backdrop.querySelector("#siNoteTextInp");
  const cnt = backdrop.querySelector("#siNoteCount");
  if (inp && cnt) {
    cnt.textContent = `${inp.value.length}/60`;
    inp.addEventListener("input", () => { cnt.textContent = `${inp.value.length}/60`; });
  }
  backdrop.addEventListener("click", async (e) => {
    if (e.target === backdrop) return close();
    if (e.target.closest("#siDelNoteBtn")) {
      await deleteUserNote(uid);
      onChanged?.();
      close();
      showToast("Note deleted");
    }
    if (e.target.closest("#siNoteMusicBtn")) {
      openAudioPickerSheet({
        showToast,
        onSelectTrack: (tr) => {
          selectedMusic = tr.title;
          const b = backdrop.querySelector("#siNoteMusicBtn");
          if (b) b.textContent = `🎵 ${tr.title}`;
        }
      });
    }
  });
  backdrop.querySelector("#siOwnNoteForm")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    await saveUserNote(uid, { text: inp.value, musicTrack: selectedMusic });
    onChanged?.();
    close();
    showToast("Note shared for 24h!");
  });
  document.body.appendChild(backdrop);
}

// =========================================================================
// 6. STORY VIEWER (Progress bars, Reply DM, Seen Sync, Hold Pause)
// =========================================================================
export function openStoryViewerModal(startGroupIdx, { showToast, openLoginModal, onChanged }) {
  let groupIdx = Math.max(0, startGroupIdx);
  let itemIdx = 0;
  let timer = null;
  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";
  pushOverlay();
  const close = () => { clearTimeout(timer); backdrop.remove(); popOverlay(); };

  function showCurrent() {
    clearTimeout(timer);
    const group = state.stories[groupIdx];
    if (!group || !group.items.length) return close();
    const item = group.items[itemIdx] || group.items[0];
    const uid = state.firebaseUser?.uid || "";
    if (uid) {
      markStoryViewed(item.id, uid);
      markOwnerStorySeen(uid, group.user.id, item.timestampMs || Date.now());
      state.storySeenMap.set(group.user.id, Date.now());
    }
    const flt = ensureSvgFilterFor(item.filterId, item.filterIntensity, item.isFilterBaked);
    backdrop.innerHTML = `
      <div class="si-story-viewer-card">
        <div class="si-story-prog-row">
          ${group.items.map((_, i) => `<div class="si-story-prog-seg ${i <= itemIdx ? "done" : ""}"></div>`).join("")}
        </div>
        <div class="si-story-viewer-head">
          <div style="display:flex;align-items:center;gap:10px;" data-open-profile="${escapeHtml(group.user.id)}">
            <img class="si-avatar-sm" src="${escapeHtml(safeAvatar(group.user.avatarUrl, group.user.username))}" alt="" />
            <b>${escapeHtml(group.user.username)}</b>
            <span style="opacity:0.8;font-size:12px;">${escapeHtml(timeAgo(item.timestampMs))}</span>
          </div>
          <button type="button" class="si-icon-btn" style="color:#fff;" data-close-story>✕</button>
        </div>

        ${item.isVideo
          ? `<video src="${escapeHtml(item.mediaUrl)}" autoplay playsinline controls class="si-story-media" style="filter:${flt.cssFilter};"></video>`
          : `<img src="${escapeHtml(item.mediaUrl)}" referrerpolicy="no-referrer" class="si-story-media" style="filter:${flt.cssFilter};" />`
        }
        ${item.textOverlay ? `<div class="si-story-caption">${escapeHtml(item.textOverlay)}</div>` : ""}

        <button type="button" class="si-story-tap-zone left" data-st-prev aria-label="Previous"></button>
        <button type="button" class="si-story-tap-zone right" data-st-next aria-label="Next"></button>

        <form id="siStoryReplyForm" class="si-story-reply-bar">
          <input id="siStoryReplyInput" type="text" placeholder="Reply to @${escapeHtml(group.user.username)}..." />
          <button type="button" class="si-bounce" data-story-react="🔥">🔥</button>
          <button type="button" class="si-bounce" data-story-react="❤️">❤️</button>
          <button type="submit" class="si-inline-post-btn">Send</button>
        </form>
      </div>
    `;

    const next = () => {
      if (itemIdx + 1 < group.items.length) itemIdx++;
      else if (groupIdx + 1 < state.stories.length) { groupIdx++; itemIdx = 0; }
      else return close();
      showCurrent();
    };
    backdrop.querySelector("[data-close-story]")?.addEventListener("click", close);
    backdrop.querySelector("[data-st-prev]")?.addEventListener("click", () => {
      if (itemIdx > 0) itemIdx--;
      else if (groupIdx > 0) { groupIdx--; itemIdx = 0; }
      showCurrent();
    });
    backdrop.querySelector("[data-st-next]")?.addEventListener("click", next);
    backdrop.querySelectorAll("[data-story-react]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        if (!state.firebaseUser) return openLoginModal();
        await sendRichChatMessage({
          senderId: state.firebaseUser.uid,
          receiverId: group.user.id,
          message: `Reacted ${btn.dataset.storyReact} to your story`
        });
        showToast(`Sent ${btn.dataset.storyReact}`);
      });
    });
    backdrop.querySelector("#siStoryReplyForm")?.addEventListener("submit", async (e) => {
      e.preventDefault();
      if (!state.firebaseUser) return openLoginModal();
      const inp = backdrop.querySelector("#siStoryReplyInput");
      const val = inp?.value?.trim();
      if (!val) return;
      await sendRichChatMessage({
        senderId: state.firebaseUser.uid,
        receiverId: group.user.id,
        message: `Story reply: ${val}`
      });
      inp.value = "";
      showToast("Reply sent!");
    });
    if (!item.isVideo) timer = setTimeout(next, 5500);
  }

  backdrop.addEventListener("click", (e) => { if (e.target === backdrop) close(); });
  document.body.appendChild(backdrop);
  showCurrent();
}

// =========================================================================
// 7. EXCLUSIVE UNLOCK, SHARE, OPTIONS, QR & ACCOUNT SWITCHER SHEETS
// =========================================================================
export function openExclusiveUnlockSheet(post, { showToast, openLoginModal }) {
  if (!state.firebaseUser) return openLoginModal();
  const price = Math.max(1, Math.round(post.exclusivePrice || 19));
  const backdrop = document.createElement("div");
  backdrop.className = "si-sheet-backdrop";
  pushOverlay();
  const close = () => { backdrop.remove(); popOverlay(); };

  backdrop.innerHTML = `
    <div class="si-bottom-sheet">
      <div class="si-sheet-grabber"></div>
      <div style="padding:14px 18px 22px;">
        <h3 style="margin:0 0 6px;">🔒 Unlock Exclusive ${post.isVideo ? "Reel" : "Post"}</h3>
        <div style="color:var(--text-muted);font-size:13px;margin-bottom:14px;">
          Creator: <b>@${escapeHtml(post.username)}</b> • Amount: <b>₹${price}</b><br/>
          Pay via UPI and submit UTR for Admin approval &amp; server unlock.
        </div>
        <form id="siExcUnlockForm" style="display:flex;flex-direction:column;gap:10px;">
          <input id="siExcUtr" class="si-input" placeholder="12-digit UPI UTR / Reference ID" minlength="6" required />
          <button type="submit" class="si-btn-primary si-bounce">Submit ₹${price} Unlock Order</button>
        </form>
      </div>
    </div>
  `;
  backdrop.addEventListener("click", (e) => { if (e.target === backdrop) close(); });
  backdrop.querySelector("#siExcUnlockForm")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const utr = backdrop.querySelector("#siExcUtr").value;
    await submitExclusiveOrderWeb({ contentId: post.id, creatorId: post.userId, amountRupees: price, utrNumber: utr });
    close();
    showToast("Order submitted! Content unlocks automatically after Admin approval.");
  });
  document.body.appendChild(backdrop);
}

export function openShareSheet(post, { showToast }) {
  const uid = state.firebaseUser?.uid || "";
  const param = post.isVideo ? "video" : "post";
  const link = `${window.location.origin}/?${param}=${encodeURIComponent(post.id)}`;
  const backdrop = document.createElement("div");
  backdrop.className = "si-sheet-backdrop";
  pushOverlay();
  const close = () => { backdrop.remove(); popOverlay(); };

  backdrop.innerHTML = `
    <div class="si-bottom-sheet">
      <div class="si-sheet-grabber"></div>
      <div style="padding:12px 18px 20px;">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:12px;">
          <b>Share to Social India</b>
          <button type="button" class="si-icon-btn" data-close-sheet>✕</button>
        </div>
        ${uid && state.suggestedUsers.length ? `
          <div style="font-size:12px;color:var(--text-muted);margin-bottom:8px;">Send via Direct Message (as preview card)</div>
          <div class="si-share-contacts-grid">
            ${state.suggestedUsers.slice(0, 8).map((u) => `
              <button type="button" class="si-share-user-btn si-bounce" data-send-dm-uid="${escapeHtml(u.id)}">
                <img src="${escapeHtml(safeAvatar(u.avatarUrl, u.username))}" alt="" onerror="window.__siImgErr(this)" />
                <span>${escapeHtml(u.username)}</span>
              </button>
            `).join("")}
          </div>
        ` : ""}
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:10px;margin-top:14px;">
          <button type="button" class="si-btn-secondary si-bounce" id="siCopyShareLinkBtn">🔗 Copy Link</button>
          <button type="button" class="si-btn-primary si-bounce" id="siSystemShareBtn">📤 Share App</button>
        </div>
      </div>
    </div>
  `;
  backdrop.addEventListener("click", async (e) => {
    if (e.target === backdrop || e.target.closest("[data-close-sheet]")) return close();
    const dmBtn = e.target.closest("[data-send-dm-uid]");
    if (dmBtn && uid) {
      await sendRichChatMessage({
        senderId: uid,
        receiverId: dmBtn.dataset.sendDmUid,
        mediaUrl: post.posterUrl || post.mediaUrls[0] || "",
        mediaType: post.isVideo ? "reel" : "post",
        sharedReelId: post.isVideo ? post.id : "",
        sharedPostId: post.isVideo ? "" : post.id
      });
      close();
      showToast("Sent preview card to DM!");
    }
  });
  backdrop.querySelector("#siCopyShareLinkBtn")?.addEventListener("click", () => {
    navigator.clipboard?.writeText(link);
    showToast("Link copied!");
    close();
  });
  backdrop.querySelector("#siSystemShareBtn")?.addEventListener("click", () => {
    if (navigator.share) navigator.share({ title: "Social India", text: post.caption || "Watch on Social India", url: link }).catch(() => {});
    else { navigator.clipboard?.writeText(link); showToast("Link copied!"); }
    close();
  });
  document.body.appendChild(backdrop);
}

export function openPostOptionsSheet(post, { showToast, onChanged, onSave }) {
  const uid = state.firebaseUser?.uid || "";
  const isMe = uid && post.userId === uid;
  const backdrop = document.createElement("div");
  backdrop.className = "si-sheet-backdrop";
  pushOverlay();
  const close = () => { backdrop.remove(); popOverlay(); };

  backdrop.innerHTML = `
    <div class="si-bottom-sheet">
      <div class="si-sheet-grabber"></div>
      <div class="si-options-list">
        <button type="button" class="si-opt-row si-bounce" data-opt="save">🔖 ${state.savedSet.has(post.id) ? "Remove from Saved" : "Save Post"}</button>
        <button type="button" class="si-opt-row si-bounce" data-opt="fav">⭐ ${state.favoriteCreatorSet.has(post.userId) ? "Remove from Favorites" : "Add Creator to Favorites"}</button>
        <button type="button" class="si-opt-row si-bounce" data-opt="copy">🔗 Copy Link</button>
        ${!isMe ? `
          <button type="button" class="si-opt-row si-bounce" data-opt="hide">👁️‍🗨️ Hide / Not Interested</button>
          <button type="button" class="si-opt-row si-bounce" data-opt="mute">🔇 Mute @${escapeHtml(post.username)}</button>
          <button type="button" class="si-opt-row si-bounce danger" data-opt="report">🚩 Report Post</button>
        ` : `
          <button type="button" class="si-opt-row si-bounce danger" data-opt="delete">🗑️ Delete Post</button>
        `}
      </div>
    </div>
  `;
  backdrop.addEventListener("click", async (e) => {
    if (e.target === backdrop) return close();
    const row = e.target.closest("[data-opt]");
    if (!row) return;
    const act = row.dataset.opt;
    if (act === "save") { onSave?.(post); }
    else if (act === "fav") {
      if (state.favoriteCreatorSet.has(post.userId)) state.favoriteCreatorSet.delete(post.userId);
      else state.favoriteCreatorSet.add(post.userId);
      localStorage.setItem("si_favorite_creators", JSON.stringify(Array.from(state.favoriteCreatorSet)));
      showToast("Favorites updated");
    } else if (act === "copy") {
      navigator.clipboard?.writeText(`${window.location.origin}/?post=${encodeURIComponent(post.id)}`);
      showToast("Link copied!");
    } else if (act === "hide") {
      state.hiddenPostIds.add(post.id);
      onChanged?.();
      showToast("Post hidden from feed");
    } else if (act === "mute") {
      state.mutedUserIds.add(post.userId);
      onChanged?.();
      showToast(`Muted @${post.username}`);
    } else if (act === "report") {
      showToast("Report submitted. Thank you for keeping Social India safe.");
    } else if (act === "delete") {
      backdrop.dispatchEvent(new CustomEvent("delete-requested"));
      if (confirm("Delete this post permanently?")) {
        await import("./api.js").then((m) => m.deleteOwnPost(post.id));
        showToast("Post deleted");
      }
    }
    close();
  });
  document.body.appendChild(backdrop);
}

export function openQrAndScannerModal(profileUid, { onOpenProfile, showToast }) {
  const user = profileUid === state.currentProfile?.id ? state.currentProfile : (state.activeProfileUser || { id: profileUid, username: "creator" });
  const qrUrl = `${window.location.origin}/?u=${encodeURIComponent(user.username || profileUid)}`;
  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";
  pushOverlay();
  const close = () => { backdrop.remove(); popOverlay(); };

  backdrop.innerHTML = `
    <div class="si-card-modal" style="max-width:360px;padding:26px;text-align:center;">
      <button type="button" class="si-modal-close" data-close-qr>✕</button>
      <div class="si-cursive-brand" style="font-size:28px;">Social India</div>
      <div style="margin:14px auto;background:#fff;padding:14px;border-radius:18px;display:inline-block;">
        <img src="https://api.qrserver.com/v1/create-qr-code/?size=200x200&data=${encodeURIComponent(qrUrl)}" alt="Profile QR" style="width:180px;height:180px;border-radius:8px;" />
      </div>
      <div style="font-weight:800;font-size:17px;">@${escapeHtml(user.username || "socialindia")}</div>
      <div style="color:var(--text-muted);font-size:12px;margin:4px 0 14px;">Scan with Social India App or Camera</div>
      <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
        <button type="button" class="si-btn-secondary si-bounce" id="siCopyQrLink">Copy Profile Link</button>
        <label class="si-btn-primary si-bounce" style="cursor:pointer;">
          Scan QR Image
          <input type="file" id="siScanQrFile" accept="image/*" hidden />
        </label>
      </div>
    </div>
  `;
  backdrop.addEventListener("click", (e) => {
    if (e.target === backdrop || e.target.closest("[data-close-qr]")) return close();
  });
  backdrop.querySelector("#siCopyQrLink")?.addEventListener("click", () => {
    navigator.clipboard?.writeText(qrUrl);
    showToast("Profile link copied!");
  });
  backdrop.querySelector("#siScanQrFile")?.addEventListener("change", async (e) => {
    const f = e.target.files?.[0];
    if (!f) return;
    if ("BarcodeDetector" in window) {
      try {
        const detector = new window.BarcodeDetector({ formats: ["qr_code"] });
        const bmp = await createImageBitmap(f);
        const codes = await detector.detect(bmp);
        const raw = codes?.[0]?.rawValue || "";
        if (raw) {
          const uMatch = raw.match(/[?&]u=([^&]+)/);
          close();
          if (uMatch) onOpenProfile?.(decodeURIComponent(uMatch[1]));
          else showToast(`QR decoded: ${raw}`);
          return;
        }
      } catch {}
    }
    showToast("Use phone camera or paste profile username in Search.");
  });
  document.body.appendChild(backdrop);
}

export function openLoginModal({ showToast }) {
  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";
  pushOverlay();
  let mode = "login";
  let timer = null;
  const close = () => { backdrop.remove(); popOverlay(); };

  function draw() {
    backdrop.innerHTML = `
      <div class="si-card-modal" style="max-width:400px;padding:28px 24px;">
        <button type="button" class="si-modal-close" data-close-auth>✕</button>
        <div style="text-align:center;margin-bottom:18px;">
          <img src="${escapeHtml(getActiveBrandLogoUrl())}" alt="Social India" style="width:54px;height:54px;border-radius:14px;margin:0 auto 10px;" />
          <div class="si-cursive-brand" style="font-size:32px;">Social India</div>
          <div style="color:var(--text-muted);font-size:13px;margin-top:4px;">
            ${mode === "signup" ? "Create an account synced with Android & Web" : mode === "forgot" ? "Reset password" : "Log in with your Social India account"}
          </div>
        </div>
        <form id="siAuthForm" style="display:flex;flex-direction:column;gap:10px;">
          ${mode === "signup" ? `
            <input id="siAuthName" class="si-input" type="text" placeholder="Full name" required />
            <input id="siAuthUsername" class="si-input" type="text" placeholder="Unique username" required />
            <div id="siUnameHint" style="font-size:11.5px;min-height:14px;color:var(--text-muted);"></div>
            <input id="siAuthEmail" class="si-input" type="email" placeholder="Email address" required />
            <input id="siAuthPass" class="si-input" type="password" placeholder="Password (6+ chars)" minlength="6" required />
          ` : mode === "forgot" ? `
            <input id="siAuthEmail" class="si-input" type="email" placeholder="Registered email" required />
          ` : `
            <input id="siAuthId" class="si-input" type="text" placeholder="Username or email" required />
            <input id="siAuthPass" class="si-input" type="password" placeholder="Password" required />
          `}
          <div id="siAuthErr" style="color:#EF4444;font-size:12px;display:none;"></div>
          <button type="submit" class="si-btn-primary si-bounce">${mode === "signup" ? "Sign up" : mode === "forgot" ? "Send Reset Email" : "Log in"}</button>
        </form>
        ${mode === "login" ? `<button type="button" id="siGoogleBtn" class="si-btn-secondary si-bounce" style="width:100%;margin-top:10px;">Continue with Google</button>` : ""}
        <div style="margin-top:14px;text-align:center;font-size:13px;color:var(--text-muted);display:flex;flex-direction:column;gap:8px;">
          ${mode === "login"
            ? `<button type="button" data-auth-mode="forgot">Forgot password?</button><div>Don't have an account? <button type="button" data-auth-mode="signup" style="color:var(--accent);font-weight:700;">Sign up</button></div>`
            : `<div>Already have an account? <button type="button" data-auth-mode="login" style="color:var(--accent);font-weight:700;">Log in</button></div>`
          }
        </div>
      </div>
    `;
    const uInp = backdrop.querySelector("#siAuthUsername");
    const uHint = backdrop.querySelector("#siUnameHint");
    uInp?.addEventListener("input", () => {
      clearTimeout(timer);
      uHint.textContent = "Checking...";
      timer = setTimeout(async () => {
        const res = await checkUsernameAvailable(uInp.value);
        uHint.textContent = res.reason;
        uHint.style.color = res.available ? "#10B981" : "#EF4444";
      }, 320);
    });
    const errBox = backdrop.querySelector("#siAuthErr");
    const showErr = (m) => { errBox.textContent = m; errBox.style.display = "block"; };
    backdrop.querySelector("#siGoogleBtn")?.addEventListener("click", async () => {
      try { await loginWithGoogle(); close(); showToast("Signed in!"); } catch (e) { showErr(e.message); }
    });
    backdrop.querySelector("#siAuthForm")?.addEventListener("submit", async (e) => {
      e.preventDefault();
      try {
        if (mode === "login") {
          await loginWithEmailOrUsername(backdrop.querySelector("#siAuthId").value, backdrop.querySelector("#siAuthPass").value);
          close(); showToast("Welcome back!");
        } else if (mode === "signup") {
          await signUpAccount({
            fullName: backdrop.querySelector("#siAuthName").value,
            username: backdrop.querySelector("#siAuthUsername").value,
            email: backdrop.querySelector("#siAuthEmail").value,
            password: backdrop.querySelector("#siAuthPass").value
          });
          close(); showToast("Account created!");
        } else {
          await resetPassword(backdrop.querySelector("#siAuthEmail").value);
          showToast("Reset link sent!");
          mode = "login"; draw();
        }
      } catch (e) { showErr(e.message || "Auth error"); }
    });
  }
  backdrop.addEventListener("click", (e) => {
    if (e.target === backdrop || e.target.closest("[data-close-auth]")) return close();
    const m = e.target.closest("[data-auth-mode]");
    if (m) { mode = m.dataset.authMode; draw(); }
  });
  document.body.appendChild(backdrop);
  draw();
}

export function openEditProfileModal({ showToast, onSaved }) {
  const me = state.currentProfile;
  if (!me) return;
  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";
  pushOverlay();
  let newAvatarUrl = "";
  const close = () => { backdrop.remove(); popOverlay(); };

  backdrop.innerHTML = `
    <div class="si-card-modal" style="max-width:440px;padding:24px;">
      <button type="button" class="si-modal-close" data-close-ep>✕</button>
      <h3 style="margin:0 0 16px;">Edit Profile</h3>
      <div style="display:flex;align-items:center;gap:14px;margin-bottom:14px;">
        <img id="siEditAvatarPreview" src="${escapeHtml(safeAvatar(me.avatarUrl, me.username))}" style="width:62px;height:62px;border-radius:50%;object-fit:cover;" />
        <label class="si-btn-secondary si-bounce" style="cursor:pointer;">
          Change Photo
          <input type="file" id="siEditAvatarFile" accept="image/*" hidden />
        </label>
      </div>
      <form id="siEditProfForm" style="display:flex;flex-direction:column;gap:10px;">
        <input id="siEditName" class="si-input" value="${escapeHtml(me.displayName)}" placeholder="Name" />
        <input id="siEditWeb" class="si-input" value="${escapeHtml(me.websiteUrl)}" placeholder="Website URL" />
        <textarea id="siEditBio" class="si-input" rows="3" placeholder="Bio">${escapeHtml(me.bio)}</textarea>
        <button type="submit" class="si-btn-primary si-bounce">Save Changes</button>
      </form>
    </div>
  `;
  backdrop.addEventListener("click", (e) => { if (e.target === backdrop || e.target.closest("[data-close-ep]")) close(); });
  backdrop.querySelector("#siEditAvatarFile")?.addEventListener("change", async (e) => {
    const f = e.target.files?.[0];
    if (!f) return;
    showToast("Uploading profile photo...");
    newAvatarUrl = await uploadMediaSecureDriveOrStorage(f, `avatars/${me.id}`, false);
    backdrop.querySelector("#siEditAvatarPreview").src = newAvatarUrl;
    showToast("Photo ready! Tap Save Changes.");
  });
  backdrop.querySelector("#siEditProfForm")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    await updateMyProfile(me.id, {
      displayName: backdrop.querySelector("#siEditName").value,
      websiteUrl: backdrop.querySelector("#siEditWeb").value,
      bio: backdrop.querySelector("#siEditBio").value,
      avatarUrl: newAvatarUrl
    });
    state.currentProfile = await getUserProfile(me.id, true);
    state.activeProfileUser = state.currentProfile;
    close();
    showToast("Profile updated!");
    onSaved?.();
  });
  document.body.appendChild(backdrop);
}

export function openAccountSwitcherSheet({ showToast }) {
  const me = state.currentProfile;
  const backdrop = document.createElement("div");
  backdrop.className = "si-sheet-backdrop";
  pushOverlay();
  const close = () => { backdrop.remove(); popOverlay(); };

  backdrop.innerHTML = `
    <div class="si-bottom-sheet">
      <div class="si-sheet-grabber"></div>
      <div style="padding:12px 18px 20px;">
        <b style="font-size:15px;">Accounts Center</b>
        ${me ? `
          <div class="si-dm-user-row" style="margin-top:10px;border-radius:12px;background:var(--bg-surface);">
            <img class="si-avatar-sm" style="width:42px;height:42px;" src="${escapeHtml(safeAvatar(me.avatarUrl, me.username))}" alt="" />
            <div style="flex:1;"><b>${escapeHtml(me.username)}</b><div style="font-size:12px;color:#10B981;">Active</div></div>
            <span>✓</span>
          </div>
        ` : ""}
        <div style="display:flex;gap:10px;margin-top:14px;">
          <button type="button" class="si-btn-primary si-bounce" style="flex:1;" id="siSwitchOtherBtn">+ Add / Switch Account</button>
          ${me ? `<button type="button" class="si-btn-secondary si-bounce" id="siLogoutAccBtn" style="color:#EF4444;">Log out</button>` : ""}
        </div>
      </div>
    </div>
  `;
  backdrop.addEventListener("click", (e) => { if (e.target === backdrop) close(); });
  backdrop.querySelector("#siSwitchOtherBtn")?.addEventListener("click", () => { close(); openLoginModal({ showToast }); });
  backdrop.querySelector("#siLogoutAccBtn")?.addEventListener("click", async () => {
    const { logoutAccount } = await import("./api.js");
    await logoutAccount();
    close();
    showToast("Signed out");
  });
  document.body.appendChild(backdrop);
}
