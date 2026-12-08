import { GITHUB_RELEASES_PAGE } from "./firebase-config.js";

export const APP_ICON_EDITIONS = [
  { id: "classic", title: "Classic Original", src: "./assets/icon-classic.svg" },
  { id: "obsidian", title: "Obsidian Ice", src: "./assets/icon-obsidian.svg" },
  { id: "watercolor", title: "Aurora Mist", src: "./assets/icon-watercolor.svg" },
  { id: "gold", title: "Royal Gold", src: "./assets/icon-gold.svg" },
  { id: "tricolor", title: "Bharat Glass", src: "./assets/icon-tricolor.svg" },
  { id: "sunset", title: "Sunset Coral", src: "./assets/icon-sunset.svg" }
];

export function escapeHtml(str) {
  return String(str || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

export function renderApkDownloadModalContent(apkInfo, activeIconId = "classic", canInstallPwa = false) {
  const notesLines = String(apkInfo.notes || "")
    .split("\n")
    .map((line) => line.trim())
    .filter(Boolean)
    .map((line) => `<li>${escapeHtml(line.replace(/^[•\-*]\s*/, ""))}</li>`)
    .join("");

  const iconsGrid = APP_ICON_EDITIONS.map((ic) => `
    <button type="button" class="si-icon-pick ${ic.id === activeIconId ? "active" : ""}" data-select-web-icon="${ic.id}" title="${escapeHtml(ic.title)}">
      <img src="${ic.src}" alt="${escapeHtml(ic.title)}" />
      <span>${escapeHtml(ic.title)}</span>
    </button>
  `).join("");

  return `
    <div style="padding:26px 22px;">
      <div style="display:flex;align-items:center;gap:14px;margin-bottom:16px;">
        <img src="./assets/logo.svg" alt="Social India" style="width:62px;height:62px;border-radius:16px;flex-shrink:0;box-shadow:0 8px 24px rgba(255,30,86,0.35);" />
        <div style="min-width:0;flex:1;">
          <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">
            <span style="font-size:19px;font-weight:800;">Social India Android App</span>
            <span class="si-update-pill-badge">LATEST UPDATE</span>
          </div>
          <div style="color:var(--text-muted);font-size:13px;margin-top:2px;">
            Version <b>v${escapeHtml(apkInfo.versionName)}</b> • Build ${escapeHtml(apkInfo.versionCode)} • ${escapeHtml(apkInfo.fileSizeMb)} MB
          </div>
          <div style="color:var(--text-subtle);font-size:12px;">Released ${escapeHtml(apkInfo.releaseDate)} • Direct Official APK</div>
        </div>
      </div>

      ${apkInfo.popupBannerUrl ? `
        <div style="margin-bottom:16px;border-radius:14px;overflow:hidden;border:1px solid var(--border);background:var(--bg-surface);">
          <img src="${escapeHtml(apkInfo.popupBannerUrl)}" alt="Social India Banner" referrerpolicy="no-referrer" style="width:100%;max-height:190px;object-fit:cover;display:block;" />
        </div>
      ` : ""}

      <div style="background:var(--bg-surface);border:1px solid var(--border);border-radius:12px;padding:12px 14px;margin-bottom:14px;">
        <div style="font-weight:700;font-size:12px;text-transform:uppercase;letter-spacing:0.6px;color:var(--text-muted);margin-bottom:8px;">6 App Icon Editions Included (Tap to Theme Web Icon)</div>
        <div class="si-icon-editions-grid">${iconsGrid}</div>
      </div>

      <div style="background:var(--bg-surface);border:1px solid var(--border);border-radius:12px;padding:14px 16px;margin-bottom:16px;">
        <div style="font-weight:700;font-size:13px;margin-bottom:8px;">What's New in v${escapeHtml(apkInfo.versionName)}</div>
        <ul style="margin:0;padding-left:18px;color:var(--text-muted);font-size:13px;display:flex;flex-direction:column;gap:4px;">
          ${notesLines || "<li>200+ Real 3D AR &amp; AI Filters, Live 3D World Map, UPI Wallet &amp; Fast Reels</li>"}
        </ul>
      </div>

      <div style="display:flex;flex-direction:column;gap:10px;">
        <a href="${escapeHtml(apkInfo.downloadUrl)}" download="${escapeHtml(apkInfo.apkName || `SocialIndia-v${apkInfo.versionName}.apk`)}" target="_blank" rel="noopener" class="si-btn-primary si-btn-glow" style="padding:14px 18px;font-size:15px;">
          ⬇ Download Android APK v${escapeHtml(apkInfo.versionName)} (${escapeHtml(apkInfo.fileSizeMb)} MB)
        </a>
        ${canInstallPwa ? `
          <button type="button" id="siInstallPwaBtn" class="si-btn-secondary" style="padding:11px 16px;font-size:14px;">
            📲 Install Web App to Home Screen
          </button>
        ` : ""}
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:10px;">
          <button type="button" class="si-btn-secondary" data-copy-apk="${escapeHtml(apkInfo.downloadUrl)}">
            Copy Direct APK Link
          </button>
          <a href="${escapeHtml(apkInfo.releasePageUrl || GITHUB_RELEASES_PAGE)}" target="_blank" rel="noopener" class="si-btn-secondary">
            All GitHub Releases
          </a>
        </div>
      </div>

      <div style="margin-top:16px;padding-top:14px;border-top:1px solid var(--border);font-size:12px;color:var(--text-muted);line-height:1.5;">
        <b>Android Install Guide:</b> Download the <code>.apk</code> file on your Android phone → tap it → allow <b>"Install unknown apps"</b> if prompted → tap <b>Install / Update</b>.
      </div>
    </div>
  `;
}
