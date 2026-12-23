import { state } from "../state.js";
import { ICONS, verifiedHtml } from "../icons.js";
import { renderStoryAvatarHtml } from "../nav.js";
import { escapeHtml } from "../apk-modal.js";
import { timeAgo } from "../api.js";
import { avatarFallbackDataUri } from "../media.js";

export const chatUiState = {
  filterTab: "All", // All | Primary | General | Requests | Unread
  searchQuery: "",
  notesList: [],
  callHistory: [],
  peerTyping: false,
  sendAsSpoiler: false,
  revealedMsgIds: new Set(),
  showChatMenu: false,
  showCallHistory: false,
  activeCall: null // { peer, callType: "voice" | "video", status: "Ringing..." | "Connected", seconds: 0 }
};

function safeAvatar(url, name) {
  return url || avatarFallbackDataUri(name || "SI");
}

function getChatPairId(a, b) {
  return a < b ? `${a}_${b}` : `${b}_${a}`;
}

export { getChatPairId };

function renderNotesRowHtml() {
  const uid = state.firebaseUser?.uid || "";
  const me = state.currentProfile;
  const ownNote = chatUiState.notesList.find((n) => n.userId === uid);
  const friendNotes = chatUiState.notesList.filter((n) => n.userId !== uid);

  return `
    <div class="si-notes-strip">
      <button type="button" class="si-note-avatar-card si-bounce" data-open-note-composer="own">
        <div class="si-note-bubble ${ownNote ? "has-text" : ""}">
          ${ownNote ? escapeHtml(ownNote.text) : "Note…"}
        </div>
        <img src="${escapeHtml(safeAvatar(me?.avatarUrl, me?.username || "You"))}" alt="Your Note" onerror="window.__siImgErr(this)" />
        <span>Your note</span>
      </button>

      ${friendNotes.map((n) => `
        <button type="button" class="si-note-avatar-card si-bounce" data-open-note-reply="${escapeHtml(n.userId)}">
          <div class="si-note-bubble has-text">
            ${n.musicTrack ? `🎵 ` : ""}${escapeHtml(n.text)}
          </div>
          <img src="${escapeHtml(safeAvatar(n.avatarUrl, n.username))}" alt="${escapeHtml(n.username)}" onerror="window.__siImgErr(this)" />
          <span>${escapeHtml(n.username)}</span>
        </button>
      `).join("")}
    </div>
  `;
}

function renderMessageBubbleContent(m, isMe) {
  const isReelShare = m.mediaType === "reel" || Boolean(m.sharedReelId);
  const isPostShare = m.mediaType === "post" || Boolean(m.sharedPostId);
  let innerHtml = "";

  if (isReelShare || isPostShare) {
    const targetId = m.sharedReelId || m.sharedPostId || m.id;
    const sharedPost = state.posts.find((p) => p.id === targetId);
    const thumb = m.mediaUrl || sharedPost?.posterUrl || sharedPost?.mediaUrls?.[0] || "";
    const creator = sharedPost?.username || "Social India Creator";
    const creatorAvatar = sharedPost?.authorAvatar || "";
    innerHtml = `
      <button type="button" class="si-shared-reel-card si-bounce" ${isReelShare ? `data-open-reel-id="${escapeHtml(targetId)}"` : `data-open-post="${escapeHtml(targetId)}"`}>
        ${thumb ? `<img src="${escapeHtml(thumb)}" alt="" referrerpolicy="no-referrer" />` : `<div class="si-shared-reel-ph">🎬</div>`}
        <span class="si-shared-reel-icon">${isReelShare ? ICONS.reelsActive : "📷"}</span>
        <div class="si-shared-reel-footer">
          <img src="${escapeHtml(safeAvatar(creatorAvatar, creator))}" alt="" onerror="window.__siImgErr(this)" />
          <span>${escapeHtml(creator)}</span>
          ${verifiedHtml(sharedPost?.isUserVerified)}
        </div>
      </button>
    `;
  } else if (m.mediaType === "video" && m.mediaUrl) {
    innerHtml = `
      <video controls playsinline preload="metadata" src="${escapeHtml(m.mediaUrl)}" style="border-radius:12px;max-height:260px;max-width:240px;background:#000;margin-bottom:${m.message ? "6px" : "0"};"></video>
      ${m.message ? `<div>${escapeHtml(m.message)}</div>` : ""}
    `;
  } else if (m.mediaType === "audio" && m.mediaUrl) {
    innerHtml = `
      <div class="si-voice-bubble">
        <audio controls src="${escapeHtml(m.mediaUrl)}" style="height:34px;max-width:210px;"></audio>
      </div>
    `;
  } else if (m.mediaUrl) {
    innerHtml = `
      <img src="${escapeHtml(m.mediaUrl)}" alt="" referrerpolicy="no-referrer" style="border-radius:12px;max-height:240px;margin-bottom:${m.message ? "6px" : "0"};" />
      ${m.message ? `<div>${escapeHtml(m.message)}</div>` : ""}
    `;
  } else {
    innerHtml = `<div>${escapeHtml(m.message)}</div>`;
  }

  const lockedSpoiler = m.isSpoiler && !chatUiState.revealedMsgIds.has(m.id);
  if (lockedSpoiler) {
    return `
      <div class="si-msg-spoiler-wrap" data-reveal-msg-spoiler="${escapeHtml(m.id)}">
        <div class="si-msg-blurred">${innerHtml}</div>
        <canvas class="si-glitter-loader si-msg-spoiler-canvas" data-palette="gold" data-seed="7"></canvas>
      </div>
    `;
  }
  return innerHtml;
}

export function renderMessagesView() {
  const uid = state.firebaseUser?.uid || "";
  if (!uid) {
    return `
      <div class="si-empty-state" style="min-height:76vh;">
        <div style="font-size:52px;">💬</div>
        <h2>Your Messages</h2>
        <p>Sign in to chat live, send sparkling Gold Spoilers, Voice Notes &amp; share Reels.</p>
        <button type="button" class="si-btn-primary si-bounce" data-open-login>Sign in to Messages</button>
      </div>
    `;
  }

  if (chatUiState.showCallHistory) {
    return `
      <div class="si-container-wide" style="max-width:640px;">
        <div style="display:flex;align-items:center;gap:12px;margin-bottom:14px;">
          <button type="button" class="si-icon-btn si-bounce" data-close-call-history aria-label="Back">${ICONS.arrowBack}</button>
          <h2 style="margin:0;font-size:19px;">Call History</h2>
        </div>
        ${chatUiState.callHistory.length === 0 ? `
          <div class="si-empty-state"><p>No voice or video calls logged yet.</p></div>
        ` : chatUiState.callHistory.map((c) => `
          <div class="si-dm-user-row">
            <img class="si-avatar-sm" style="width:44px;height:44px;" src="${escapeHtml(safeAvatar(c.peerAvatar, c.peerUsername))}" alt="" onerror="window.__siImgErr(this)" />
            <div style="flex:1;">
              <div style="font-weight:700;">${escapeHtml(c.peerUsername || "User")}</div>
              <div style="font-size:12px;color:${c.result === "missed" ? "#EF4444" : "var(--text-muted)"};">
                ${c.direction === "outgoing" ? "↗ Outgoing" : c.result === "missed" ? "↙ Missed" : "↙ Incoming"} ${c.callType === "video" ? "Video" : "Voice"} Call • ${escapeHtml(timeAgo(c.startedAt))}
              </div>
            </div>
            <button type="button" class="si-icon-btn si-bounce" data-start-call="${escapeHtml(c.peerId)}" data-call-type="${c.callType || "voice"}">📞</button>
          </div>
        `).join("")}
      </div>
    `;
  }

  const peersMap = new Map();
  for (const m of state.chats) {
    const peerId = m.senderId === uid ? m.receiverId : m.senderId;
    if (!peerId || peerId === uid) continue;
    const prev = peersMap.get(peerId);
    const preview = (m.mediaType === "reel" || m.sharedReelId) ? "🎬 Shared a reel"
      : (m.mediaType === "audio") ? "🎤 Voice message"
      : m.isSpoiler ? "✨ Hidden message"
      : (m.message || "Attachment");
    const isUnread = m.receiverId === uid && !m.isRead;
    if (!prev || m.timestampMs > prev.lastTime) {
      peersMap.set(peerId, { peerId, lastMsg: preview, lastTime: m.timestampMs, unread: isUnread || Boolean(prev?.unread) });
    } else if (isUnread) {
      prev.unread = true;
    }
  }
  for (const u of state.suggestedUsers) {
    if (!peersMap.has(u.id)) {
      peersMap.set(u.id, { peerId: u.id, lastMsg: `@${u.username}`, lastTime: 0, user: u, unread: false });
    } else {
      peersMap.get(u.id).user = u;
    }
  }

  let peers = Array.from(peersMap.values()).sort((a, b) => b.lastTime - a.lastTime);
  const q = (chatUiState.searchQuery || "").trim().toLowerCase();
  if (q) {
    peers = peers.filter((p) =>
      String(p.user?.username || "").toLowerCase().includes(q) ||
      String(p.user?.displayName || "").toLowerCase().includes(q) ||
      String(p.lastMsg || "").toLowerCase().includes(q)
    );
  }
  if (chatUiState.filterTab === "Unread") {
    peers = peers.filter((p) => p.unread);
  } else if (chatUiState.filterTab === "Primary") {
    peers = peers.filter((p) => p.lastTime > 0 && state.followingSet.has(p.peerId));
  } else if (chatUiState.filterTab === "General") {
    peers = peers.filter((p) => p.lastTime > 0 && !state.followingSet.has(p.peerId));
  } else if (chatUiState.filterTab === "Requests") {
    peers = peers.filter((p) => p.lastTime > 0 && !state.followingSet.has(p.peerId) && p.unread);
  }

  const activePeerId = state.activeChatUid;
  const activePeer = peers.find((p) => p.peerId === activePeerId)?.user
    || state.suggestedUsers.find((u) => u.id === activePeerId)
    || { id: activePeerId, username: "Creator", avatarUrl: "" };

  const threadMsgs = activePeerId
    ? state.chats.filter((m) => (m.senderId === uid && m.receiverId === activePeerId) || (m.senderId === activePeerId && m.receiverId === uid))
    : [];

  return `
    <div class="si-dm-shell ${activePeerId ? "chat-active" : ""}">
      <section class="si-dm-list-pane">
        <div class="si-dm-inbox-header">
          <button type="button" class="si-dm-title-drop si-bounce" data-open-account-switcher>
            <b>${escapeHtml(state.currentProfile?.username || "Messages")}</b>
            ${ICONS.chevronDown}
          </button>
          <div style="display:flex;gap:8px;">
            <button type="button" class="si-icon-btn si-bounce" data-open-call-history title="Call History">📞</button>
            <button type="button" class="si-icon-btn si-bounce" data-focus-dm-search title="New Message">✏️</button>
          </div>
        </div>

        <div class="si-dm-search-wrap">
          <div class="si-search-pill si-dm-search-pill">
            ${ICONS.search}
            <input id="siDmSearchInput" type="search" value="${escapeHtml(chatUiState.searchQuery)}" placeholder="Search chats &amp; creators..." autocomplete="off" />
            ${chatUiState.searchQuery ? `<button type="button" id="siClearDmSearchBtn" aria-label="Clear">✕</button>` : ""}
          </div>
        </div>

        ${renderNotesRowHtml()}

        <div class="si-chips-scroll" style="padding:4px 14px 8px;">
          ${["All", "Primary", "General", "Requests", "Unread"].map((f) => `
            <button type="button" class="si-filter-chip si-bounce ${chatUiState.filterTab === f ? "active" : ""}" data-chat-filter="${f}">${f}</button>
          `).join("")}
        </div>

        <div class="si-dm-list-scroll">
          ${peers.map((p) => {
            const u = p.user || { id: p.peerId, username: p.peerId.slice(0, 8), avatarUrl: "" };
            return `
              <div class="si-dm-user-row si-bounce ${p.peerId === activePeerId ? "active" : ""}" data-select-chat="${escapeHtml(p.peerId)}">
                ${renderStoryAvatarHtml(u, 48)}
                <div style="min-width:0;flex:1;">
                  <div style="font-weight:${p.unread ? "800" : "600"};display:flex;align-items:center;gap:4px;">
                    ${escapeHtml(u.username)} ${verifiedHtml(u.isVerified)}
                  </div>
                  <div style="color:${p.unread ? "var(--text)" : "var(--text-muted)"};font-weight:${p.unread ? "600" : "400"};font-size:12.5px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">
                    ${escapeHtml(p.lastMsg)}
                  </div>
                </div>
                ${p.unread ? `<span class="si-unread-pill-dot"></span>` : ""}
              </div>
            `;
          }).join("")}
        </div>
      </section>

      <section class="si-dm-thread-pane">
        ${!activePeerId ? `
          <div class="si-empty-state" style="flex:1;">
            <div style="font-size:50px;">✉️</div>
            <h3>Your Messages</h3>
            <p>Select any creator to chat, send sparkling Gold Spoilers, Voice Notes &amp; Watch Parties.</p>
          </div>
        ` : `
          <header class="si-dm-thread-header">
            <div style="display:flex;align-items:center;gap:10px;min-width:0;">
              <button type="button" class="si-icon-btn si-bounce" data-select-chat="" aria-label="Back to Inbox">${ICONS.arrowBack}</button>
              <div style="display:flex;align-items:center;gap:10px;cursor:pointer;min-width:0;" data-open-profile="${escapeHtml(activePeerId)}">
                ${renderStoryAvatarHtml(activePeer, 36)}
                <div style="min-width:0;">
                  <div style="font-weight:700;display:flex;align-items:center;gap:4px;">
                    <span>${escapeHtml(activePeer.username)}</span>
                    ${verifiedHtml(activePeer.isVerified)}
                  </div>
                  <div style="font-size:11.5px;color:${activePeer.status === "online" ? "#22C55E" : "var(--text-muted)"};">
                    ${activePeer.status === "online" ? "Active now" : "Active on Social India"}
                  </div>
                </div>
              </div>
            </div>

            <div style="display:flex;align-items:center;gap:6px;position:relative;">
              <button type="button" class="si-icon-btn si-bounce" data-start-call="${escapeHtml(activePeerId)}" data-call-type="voice" title="Voice Call">📞</button>
              <button type="button" class="si-icon-btn si-bounce" data-start-call="${escapeHtml(activePeerId)}" data-call-type="video" title="Video Call">📹</button>
              <button type="button" class="si-icon-btn si-bounce" data-toggle-chat-menu title="More">${ICONS.moreVert}</button>
              ${chatUiState.showChatMenu ? `
                <div class="si-feed-dropdown right" role="menu">
                  <button type="button" class="si-dd-item" data-nav="watch_party"><span>📺 Watch Party</span></button>
                  <button type="button" class="si-dd-item" data-clear-chat-dust><span>✨ Clear Chat (Dust)</span></button>
                  <button type="button" class="si-dd-item" data-open-profile="${escapeHtml(activePeerId)}"><span>👤 View Profile</span></button>
                </div>
              ` : ""}
            </div>
          </header>

          <div class="si-dm-messages" id="siDmScroll">
            ${threadMsgs.length === 0 ? `<div class="si-empty-state"><p>Say hello to @${escapeHtml(activePeer.username)}!</p></div>` : ""}
            ${threadMsgs.map((m, i) => {
              const isMe = m.senderId === uid;
              const nextIsSame = threadMsgs[i + 1]?.senderId === m.senderId;
              return `
                <div class="si-msg-row ${isMe ? "me" : "them"}" data-msg-row="${escapeHtml(m.id)}">
                  ${!isMe ? (nextIsSame ? `<span class="si-msg-avatar-spacer"></span>` : `<img class="si-msg-peer-avatar" src="${escapeHtml(safeAvatar(activePeer.avatarUrl, activePeer.username))}" alt="" onerror="window.__siImgErr(this)" />`) : ""}
                  <div class="si-msg-bubble ${isMe ? "me" : "them"}">
                    ${renderMessageBubbleContent(m, isMe)}
                    <button type="button" class="si-msg-del-btn" data-delete-msg="${escapeHtml(m.id)}" title="Delete with dust dissolve">🗑</button>
                  </div>
                </div>
              `;
            }).join("")}

            ${chatUiState.peerTyping ? `
              <div class="si-msg-row them">
                <img class="si-msg-peer-avatar" src="${escapeHtml(safeAvatar(activePeer.avatarUrl, activePeer.username))}" alt="" onerror="window.__siImgErr(this)" />
                <div class="si-msg-bubble them si-typing-bubble">
                  <span></span><span></span><span></span>
                </div>
              </div>
            ` : ""}
          </div>

          <form class="si-dm-composer" id="siDmForm">
            <button type="button" class="si-spoiler-toggle-btn si-bounce ${chatUiState.sendAsSpoiler ? "active" : ""}" id="siSpoilerToggle" title="Gold Star Spoiler Blur">✨</button>
            <input type="text" id="siDmInput" placeholder="${chatUiState.sendAsSpoiler ? "Gold Spoiler message..." : "Message..."}" autocomplete="off" />
            <button type="button" class="si-icon-btn si-bounce" id="siVoiceRecordBtn" title="Record Voice Note">🎤</button>
            <button type="submit" class="si-inline-post-btn si-bounce">Send</button>
          </form>
        `}
      </section>
    </div>
  `;
}
