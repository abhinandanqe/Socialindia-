import { state } from "../state.js";
import { ICONS } from "../icons.js";
import { escapeHtml } from "../apk-modal.js";
import { DAILY_STREAK_REWARDS, formatCompactCount, timeAgo, todayDateKey } from "../api.js";

export const proSuiteState = {
  luckyBoxes: [],
  products: [],
  leaderboard: [],
  adminWithdrawals: [],
  adminDrives: [],
  spinAngleDeg: 0,
  isSpinning: false,
  lastSpinResult: null
};

export function renderWalletView() {
  const uid = state.firebaseUser?.uid || "";
  if (!uid) {
    return `
      <div class="si-empty-state" style="min-height:74vh;">
        <div style="font-size:52px;">🪙</div>
        <h2>Social India Creator Wallet</h2>
        <p>Sign in to manage Coins, Cash balance, UPI/Bank linking, Daily Spin &amp; Withdrawals.</p>
        <button type="button" class="si-btn-primary si-bounce" data-open-login>Sign in to Wallet</button>
      </div>
    `;
  }
  const w = state.wallet;
  const monActive = w.isMonetized || ["ACTIVE", "APPROVED"].includes(String(w.monetizationStatus).toUpperCase());
  const monPending = !monActive && ["PENDING", "REQUESTED", "UNDER REVIEW"].includes(String(w.monetizationStatus).toUpperCase());
  const canClaimToday = w.lastCheckInDate !== todayDateKey();

  return `
    <div class="si-container-wide" style="max-width:700px;">
      ${w.walletLocked ? `
        <div class="si-alert-danger">
          <b>🔒 Wallet Locked by Admin</b>
          <div>${escapeHtml(w.walletLockReason || "Withdrawals & spending are paused until Admin unlocks your wallet.")}</div>
        </div>
      ` : ""}

      <!-- TikTok-Style Dark Creator Studio & Wallet Hero -->
      <section class="si-tiktok-wallet-hero">
        <div class="si-tw-top-row">
          <div>
            <span class="si-tw-label">CREATOR STUDIO WALLET</span>
            <div class="si-tw-inr">₹${Number(w.walletBalance || 0).toFixed(2)}</div>
            <div class="si-tw-pending">Pending review: ₹${Number(w.pendingBalance || 0).toFixed(2)}</div>
          </div>
          <div class="si-tw-coin-pill">
            <span style="font-size:20px;">🪙</span>
            <div>
              <div style="font-weight:900;font-size:18px;color:#FFD54F;">${formatCompactCount(w.coins)}</div>
              <div style="font-size:10px;opacity:0.75;">Coins Balance</div>
            </div>
          </div>
        </div>

        <div class="si-tw-actions-grid">
          <button type="button" class="si-tw-action-btn si-bounce" data-nav="daily_rewards">🎁 Daily Spin &amp; Streak</button>
          <button type="button" class="si-tw-action-btn si-bounce" data-open-convert-dialog>⇄ Convert Coins / ₹</button>
          <button type="button" class="si-tw-action-btn si-bounce" data-open-bank-link>🏦 Link UPI / Bank</button>
          <button type="button" class="si-tw-action-btn si-bounce" id="siQuickCheckInBtn" ${canClaimToday ? "" : "disabled"}>
            ${canClaimToday ? `✓ Claim Day ${w.streakDay >= 7 ? 1 : w.streakDay + 1}` : "✓ Checked In"}
          </button>
        </div>
      </section>

      <!-- Monetisation Card (Never shows Apply button once Active!) -->
      <section class="si-monetization-card">
        <div>
          <div style="font-weight:800;font-size:15px;">Creator Monetisation</div>
          <div style="color:var(--text-muted);font-size:12.5px;margin-top:2px;">
            ${monActive
              ? "Active Monetisation — Earn from Super Gifts, Exclusive Content & Reels views."
              : monPending
                ? "Your Monetisation application is under Admin review."
                : "Apply once to unlock paid Exclusive Content & Super Gift payouts."}
          </div>
        </div>
        ${monActive
          ? `<span class="si-mon-active-badge">✓ Active Monetisation</span>`
          : monPending
            ? `<span class="si-mon-pending-badge">⏳ Under Review</span>`
            : `<button type="button" class="si-btn-primary si-bounce" id="siApplyMonBtn">Apply Now</button>`
        }
      </section>

      <!-- Withdraw Money Form -->
      <section class="si-surface-card">
        <div style="font-weight:800;font-size:16px;">Withdraw to UPI</div>
        <div style="color:var(--text-muted);font-size:12px;margin:4px 0 12px;">Minimum withdrawal ₹100 • Processed securely on server</div>
        <form id="siWithdrawForm" style="display:flex;flex-direction:column;gap:10px;">
          <input id="siWithdrawUpi" class="si-input" type="text" value="${escapeHtml(state.currentProfile?.creatorUpiId || "")}" placeholder="Your UPI ID (e.g. name@okaxis)" ${w.walletLocked ? "disabled" : ""} required />
          <input id="siWithdrawAmt" class="si-input" type="number" min="100" step="1" placeholder="Amount in INR (₹100+)" ${w.walletLocked ? "disabled" : ""} required />
          <button type="submit" class="si-btn-primary si-bounce" style="background:${w.walletLocked ? "#475569" : "#FE2C55"};" ${w.walletLocked ? "disabled" : ""}>
            ${w.walletLocked ? "🔒 Wallet Locked by Admin" : "Request UPI Withdrawal 🪙"}
          </button>
        </form>
      </section>

      ${w.withdrawals.length ? `
        <section class="si-surface-card">
          <div style="font-weight:800;margin-bottom:10px;">Withdrawal History</div>
          ${w.withdrawals.map((row) => `
            <div class="si-ledger-row">
              <div>
                <div style="font-weight:700;">₹${Number(row.amount || 0).toFixed(0)} • ${escapeHtml(row.upiId || row.accountNumber || "UPI")}</div>
                <div style="font-size:12px;color:var(--text-muted);">${escapeHtml(timeAgo(Number(row.timestamp || 0)))}</div>
              </div>
              <span class="si-status-pill ${row.status === "Completed" || row.status === "Paid" ? "ok" : row.status === "Rejected" ? "bad" : "pend"}">
                ${escapeHtml(row.status || "Pending")}
              </span>
            </div>
          `).join("")}
        </section>
      ` : ""}
    </div>
  `;
}

export function renderDailyRewardsView() {
  const w = state.wallet;
  const canClaimToday = w.lastCheckInDate !== todayDateKey();
  const segments = ["+5 🪙", "+10 🪙", "+25 🪙", "+50 🪙", "+15 🪙", "+100 🪙", "Try Again", "+200 🪙"];

  return `
    <div class="si-container-wide" style="max-width:680px;">
      <section class="si-wallet-card">
        <div style="font-weight:800;font-size:16px;margin-bottom:8px;">🔥 7-Day Daily Check-In Streak (Day ${w.streakDay}/7)</div>
        <div class="si-streak-grid">
          ${DAILY_STREAK_REWARDS.map((rew, i) => {
            const d = i + 1;
            return `
              <div class="si-streak-day ${d <= w.streakDay ? "claimed" : ""}">
                <div>D${d}</div>
                <div style="font-weight:800;color:#FFD54F;">+${rew}</div>
              </div>
            `;
          }).join("")}
        </div>
        <button type="button" id="siClaimDailyBtn" class="si-btn-primary si-bounce" style="width:100%;background:${canClaimToday ? "#FF6D00" : "#27272A"};" ${canClaimToday ? "" : "disabled"}>
          ${canClaimToday ? `Claim Day ${w.streakDay >= 7 ? 1 : w.streakDay + 1} Coins 🪙` : "Checked In Today ✓ Come Back Tomorrow"}
        </button>
      </section>

      ${state.spinEnabled ? `
        <section class="si-surface-card" style="text-align:center;">
          <h3 style="margin:0 0 6px;">🎡 Lucky Spin Wheel</h3>
          <p style="margin:0 0 14px;color:var(--text-muted);font-size:12.5px;">Server-verified daily spin • Win up to +200 Coins instantly</p>
          <div class="si-spin-wheel-wrap">
            <div class="si-spin-pointer">▼</div>
            <div class="si-spin-wheel" id="siSpinWheel" style="transform:rotate(${proSuiteState.spinAngleDeg}deg);">
              ${segments.map((lbl, idx) => `
                <span class="si-spin-seg" style="--i:${idx};">${lbl}</span>
              `).join("")}
            </div>
          </div>
          <button type="button" id="siSpinBtn" class="si-btn-primary si-bounce" style="margin-top:16px;min-width:200px;" ${proSuiteState.isSpinning ? "disabled" : ""}>
            ${proSuiteState.isSpinning ? "Spinning..." : "Spin Now 🪙"}
          </button>
        </section>
      ` : `
        <section class="si-surface-card" style="text-align:center;">
          <div style="font-size:28px;">🚫</div>
          <div style="font-weight:700;margin-top:6px;">Lucky Spin Wheel is currently OFF by Admin</div>
        </section>
      `}

      <section class="si-surface-card">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:10px;">
          <b>🎁 Lucky Coin Boxes</b>
          <button type="button" class="si-btn-secondary si-bounce" id="siDropLuckyBoxBtn">+ Drop Lucky Box</button>
        </div>
        ${proSuiteState.luckyBoxes.length === 0 ? `
          <div style="color:var(--text-muted);font-size:13px;">No active Lucky Boxes right now. Drop one or check back soon!</div>
        ` : proSuiteState.luckyBoxes.map((box) => `
          <div class="si-ledger-row">
            <div>
              <div style="font-weight:700;">${escapeHtml(box.title || "Lucky Coin Box")}</div>
              <div style="font-size:12px;color:var(--text-muted);">🪙 ${Number(box.remainingCoins || 0)} coins left • by @${escapeHtml(box.dropperUsername || "Creator")}</div>
            </div>
            <button type="button" class="si-btn-primary si-bounce" data-grab-lucky-box="${escapeHtml(box.id)}">Grab 🪙</button>
          </div>
        `).join("")}
      </section>
    </div>
  `;
}

export function renderStoreView() {
  const fallbackItems = [
    { id: "p1", name: "Social India Creator Ring Light", priceInr: 999, category: "Studio Gear", badge: "Trending" },
    { id: "p2", name: "Bharat Glass Tee — Limited 2027", priceInr: 699, category: "Merch", badge: "New" },
    { id: "p3", name: "Pro Wireless Lav Mic", priceInr: 1499, category: "Audio", badge: "Creator Pick" }
  ];
  const items = proSuiteState.products.length ? proSuiteState.products : fallbackItems;
  return `
    <div class="si-container-wide">
      <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:14px;">
        <h2 style="margin:0;">🛍️ Social India Store</h2>
        <button type="button" class="si-btn-secondary si-bounce" data-nav="cosmetics_store">🎨 Avatar Frames</button>
      </div>
      <div class="si-store-grid">
        ${items.map((it) => `
          <article class="si-store-card">
            <div class="si-store-thumb">${it.imageUrl ? `<img src="${escapeHtml(it.imageUrl)}" alt="" />` : "🛍️"}</div>
            <div style="padding:12px;">
              <div style="font-size:11px;color:var(--accent);font-weight:700;">${escapeHtml(it.category || "Featured")}</div>
              <div style="font-weight:800;margin:2px 0 6px;">${escapeHtml(it.name || it.title || "Product")}</div>
              <div style="display:flex;justify-content:space-between;align-items:center;">
                <b>₹${Number(it.priceInr || it.price || 499)}</b>
                <button type="button" class="si-btn-primary si-bounce" data-buy-store="${escapeHtml(it.id)}">Buy Now</button>
              </div>
            </div>
          </article>
        `).join("")}
      </div>
    </div>
  `;
}

export function renderLeaderboardView() {
  const list = proSuiteState.leaderboard.length ? proSuiteState.leaderboard : state.suggestedUsers;
  return `
    <div class="si-container-wide" style="max-width:680px;">
      <h2 style="margin:0 0 14px;">🏆 Creator Leaderboard</h2>
      <div class="si-surface-card">
        ${list.slice(0, 20).map((u, idx) => `
          <div class="si-dm-user-row si-bounce" data-open-profile="${escapeHtml(u.id)}">
            <span class="si-rank-num">${idx === 0 ? "🥇" : idx === 1 ? "🥈" : idx === 2 ? "🥉" : `#${idx + 1}`}</span>
            <div style="flex:1;">
              <b>${escapeHtml(u.username || "Creator")}</b>
              <div style="font-size:12px;color:var(--text-muted);">${formatCompactCount(u.followerCount || 0)} followers • 🪙 ${formatCompactCount(u.coins || 0)}</div>
            </div>
            <span style="color:var(--accent);font-weight:700;font-size:12px;">View ›</span>
          </div>
        `).join("")}
      </div>
    </div>
  `;
}

export function renderWorldMapView() {
  const pins = state.posts.filter((p) => p.locationName || (p.lat && p.lon)).slice(0, 12);
  return `
    <div class="si-world-map-page">
      <div class="si-map-top-overlay">
        <button type="button" class="si-icon-btn si-bounce" data-go-back style="background:rgba(15,23,42,0.8);color:#fff;border-radius:50%;">${ICONS.arrowBack}</button>
        <div class="si-map-title-pill">🌍 Live 3D World Map • India &amp; Global</div>
      </div>
      <iframe title="Social India Live Map" class="si-map-frame"
        src="https://www.openstreetmap.org/export/embed.html?bbox=67.5%2C6.5%2C97.5%2C36.0&amp;layer=mapnik"
        loading="lazy"></iframe>
      <div class="si-map-bottom-strip">
        ${pins.length ? pins.map((p) => `
          <button type="button" class="si-map-pin-card si-bounce" ${p.isVideo ? `data-open-reel-id="${escapeHtml(p.id)}"` : `data-open-post="${escapeHtml(p.id)}"`}>
            <b>📍 ${escapeHtml(p.locationName || "India")}</b>
            <span>@${escapeHtml(p.username)}</span>
          </button>
        `).join("") : `
          <div class="si-map-pin-card"><b>🇮🇳 Social India Live</b><span>Tag a location on your Post/Reel to appear here!</span></div>
        `}
      </div>
    </div>
  `;
}

export function renderProToolPlaceholderOrRoute(route) {
  if (route === "templates") {
    const tpls = [
      { id: "t1", title: "2027 Cinematic Beat Sync", clips: "4 clips • 15s", tag: "Trending" },
      { id: "t2", title: "Travel Vlog Fast Cut", clips: "6 clips • 24s", tag: "Popular" },
      { id: "t3", title: "Desi Swag Transition", clips: "3 clips • 12s", tag: "Reels" }
    ];
    return `
      <div class="si-container-wide">
        <h2>🎬 Reels Templates</h2>
        <div class="si-store-grid">
          ${tpls.map((t) => `
            <div class="si-surface-card">
              <div style="font-size:11px;color:var(--accent);font-weight:700;">${t.tag}</div>
              <h4 style="margin:6px 0;">${t.title}</h4>
              <div style="color:var(--text-muted);font-size:12px;margin-bottom:12px;">${t.clips}</div>
              <button type="button" class="si-btn-primary si-bounce" data-create-trigger>Use Template</button>
            </div>
          `).join("")}
        </div>
      </div>
    `;
  }
  if (route === "brand_collabs") {
    return `
      <div class="si-container-wide" style="max-width:680px;">
        <h2>🤝 Brand Collabs Marketplace</h2>
        <div class="si-surface-card">
          <h4>Create &amp; Earn with Indian Brands</h4>
          <p style="color:var(--text-muted);">Connect your creator profile for sponsored Reels campaigns, paid product mentions &amp; affiliate drops.</p>
          <button type="button" class="si-btn-primary si-bounce" data-nav="wallet">Check Creator Eligibility</button>
        </div>
      </div>
    `;
  }
  if (route === "cosmetics_store") {
    const frames = [
      { id: "frame_saffron", name: "Bharat Tricolor Aura Frame", coins: 50 },
      { id: "frame_gold", name: "Royal 2027 Gold Halo", coins: 120 },
      { id: "frame_neon", name: "Electric Violet Pulse", coins: 80 }
    ];
    return `
      <div class="si-container-wide" style="max-width:680px;">
        <h2>🎨 Avatar Frames &amp; Themes</h2>
        ${frames.map((f) => `
          <div class="si-surface-card" style="display:flex;justify-content:space-between;align-items:center;">
            <div><b>${f.name}</b><div style="font-size:12px;color:var(--text-muted);">🪙 ${f.coins} Coins</div></div>
            <button type="button" class="si-btn-primary si-bounce" data-purchase-cosmetic="${f.id}">Unlock</button>
          </div>
        `).join("")}
      </div>
    `;
  }
  if (route === "ai_hub") {
    return `
      <div class="si-container-wide" style="max-width:680px;">
        <h2>🤖 Social India AI Hub</h2>
        <div class="si-surface-card">
          <h4>Caption &amp; Hashtag Generator</h4>
          <textarea id="siAiPromptInput" class="si-input" rows="2" placeholder="Describe your photo or reel topic..."></textarea>
          <button type="button" class="si-btn-primary si-bounce" id="siRunAiHashtagBtn" style="margin-top:10px;">Generate Viral Tags ✨</button>
          <div id="siAiOutputBox" style="margin-top:12px;font-size:13px;color:var(--text-muted);"></div>
        </div>
      </div>
    `;
  }
  if (route === "watch_party") {
    const firstReel = state.posts.find((p) => p.isVideo);
    return `
      <div class="si-container-wide" style="max-width:680px;">
        <h2>📺 Watch Party Room</h2>
        <div class="si-surface-card">
          ${firstReel ? `
            <video src="${escapeHtml(firstReel.mediaUrls[0] || "")}" controls playsinline style="width:100%;max-height:380px;border-radius:14px;background:#000;"></video>
            <div style="margin-top:10px;display:flex;justify-content:space-between;align-items:center;">
              <span>Watching @${escapeHtml(firstReel.username)}</span>
              <button type="button" class="si-btn-secondary si-bounce" data-open-share="${escapeHtml(firstReel.id)}">Invite Friends</button>
            </div>
          ` : `<p>No videos available for Watch Party yet.</p>`}
        </div>
      </div>
    `;
  }
  if (route === "admin_panel") {
    return renderAdminPanelWebView();
  }
  return "";
}

export function renderAdminPanelWebView() {
  if (!state.currentProfile?.isAdmin) {
    return `<div class="si-empty-state"><h3>Admin Access Only</h3><p>This panel is protected by server-side Admin checks.</p></div>`;
  }
  return `
    <div class="si-container-wide" style="max-width:820px;">
      <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:14px;">
        <h2 style="margin:0;">🛡️ Social India Admin Panel</h2>
        <button type="button" class="si-btn-secondary si-bounce" id="siRefreshAdminBtn">🔄 Refresh</button>
      </div>

      <section class="si-surface-card">
        <div style="display:flex;justify-content:space-between;align-items:center;">
          <div>
            <b>🎡 Lucky Spin Wheel Control</b>
            <div style="font-size:12px;color:var(--text-muted);">Enable or disable Spin Wheel for all Android &amp; Web users in real time</div>
          </div>
          <button type="button" class="si-btn-primary si-bounce" id="siAdminToggleSpinBtn">
            ${state.spinEnabled ? "Spin: ON (Tap to Disable)" : "Spin: OFF (Tap to Enable)"}
          </button>
        </div>
      </section>

      <section class="si-surface-card">
        <b>☁️ Multi-Drive Storage Pool (${proSuiteState.adminDrives.length} / 100 Linked)</b>
        <div style="font-size:12px;color:var(--text-muted);margin:4px 0 10px;">
          Public users upload seamlessly via server Cloud Functions rotating across these active Admin Google Drives.
        </div>
        ${proSuiteState.adminDrives.map((d) => `
          <div class="si-ledger-row">
            <div>
              <b>${escapeHtml(d.email || d.displayName || d.id)}</b>
              <div style="font-size:11.5px;color:var(--text-muted);">${d.isActive !== false ? "Active" : "Paused"} • ${d.isFull ? "Full" : "Available"}</div>
            </div>
            <span class="si-status-pill ${d.isActive !== false ? "ok" : "pend"}">Priority #${Number(d.priorityOrder || 0)}</span>
          </div>
        `).join("")}
      </section>

      <section class="si-surface-card">
        <b>💸 Recent Withdrawal Requests (${proSuiteState.adminWithdrawals.length})</b>
        ${proSuiteState.adminWithdrawals.slice(0, 15).map((w) => `
          <div class="si-ledger-row">
            <div>
              <b>₹${Number(w.amount || 0).toFixed(0)} • ${escapeHtml(w.upiId || w.userId || "")}</b>
              <div style="font-size:11.5px;color:var(--text-muted);">Status: ${escapeHtml(w.status || "Pending")}</div>
            </div>
            ${String(w.status || "Pending").toLowerCase() === "pending" ? `
              <div style="display:flex;gap:6px;">
                <button type="button" class="si-btn-primary si-bounce" data-admin-wdr="${escapeHtml(w.id)}" data-wdr-act="Completed" style="padding:6px 10px;font-size:12px;">Approve</button>
                <button type="button" class="si-btn-secondary si-bounce" data-admin-wdr="${escapeHtml(w.id)}" data-wdr-act="Rejected" style="padding:6px 10px;font-size:12px;color:#EF4444;">Reject</button>
              </div>
            ` : `<span class="si-status-pill ok">${escapeHtml(w.status)}</span>`}
          </div>
        `).join("")}
      </section>
    </div>
  `;
}
