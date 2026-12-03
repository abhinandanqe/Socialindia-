import { GITHUB_RELEASES_PAGE } from "./firebase-config.js";

export function escapeHtml(str) {
  return String(str || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

export function renderApkDownloadModalContent(apkInfo) {
  const notesLines = String(apkInfo.notes || "")
    .split("\n")
    .map((line) => line.trim())
    .filter(Boolean)
    .map((line) => `<li>${escapeHtml(line.replace(/^[•\-*]\s*/, ""))}</li>`)
    .join("");

  return `
    <div style="padding:28px 24px;">
      <div style="display:flex;align-items:center;gap:14px;margin-bottom:18px;">
        <img src="./assets/logo.svg" alt="Social India" style="width:58px;height:58px;border-radius:14px;flex-shrink:0;" />
        <div>
          <div style="font-size:20px;font-weight:800;">Social India Android App</div>
          <div style="color:var(--text-muted);font-size:13px;">
            Version <b>v${escapeHtml(apkInfo.versionName)}</b> • Build ${escapeHtml(apkInfo.versionCode)} • ${escapeHtml(apkInfo.fileSizeMb)} MB
          </div>
          <div style="color:var(--text-subtle);font-size:12px;">Released ${escapeHtml(apkInfo.releaseDate)} via GitHub Releases</div>
        </div>
      </div>

      <div style="background:var(--bg-surface);border:1px solid var(--border);border-radius:12px;padding:14px 16px;margin-bottom:18px;">
        <div style="font-weight:700;font-size:13px;margin-bottom:8px;">What's New in v${escapeHtml(apkInfo.versionName)}</div>
        <ul style="margin:0;padding-left:18px;color:var(--text-muted);font-size:13px;display:flex;flex-direction:column;gap:4px;">
          ${notesLines || "<li>Latest features, 30 Photo & Video Filters, Reels, Stories & real-time DMs</li>"}
        </ul>
      </div>

      <div style="display:flex;flex-direction:column;gap:10px;">
        <a href="${escapeHtml(apkInfo.downloadUrl)}" target="_blank" rel="noopener" class="si-btn-primary" style="padding:13px 18px;font-size:15px;">
          ⬇ Download APK (${escapeHtml(apkInfo.fileSizeMb)} MB)
        </a>
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:10px;">
          <button type="button" class="si-btn-secondary" data-copy-apk="${escapeHtml(apkInfo.downloadUrl)}">
            Copy Direct APK Link
          </button>
          <a href="${escapeHtml(apkInfo.releasePageUrl || GITHUB_RELEASES_PAGE)}" target="_blank" rel="noopener" class="si-btn-secondary">
            All GitHub Releases
          </a>
        </div>
      </div>

      <div style="margin-top:18px;padding-top:14px;border-top:1px solid var(--border);font-size:12px;color:var(--text-muted);line-height:1.5;">
        <b>Android Install Guide:</b> Download the <code>.apk</code> file on your Android phone → tap it → allow <b>"Install unknown apps"</b> if prompted → tap <b>Install / Update</b>. Existing users also get automatic in-app update popups on launch.
      </div>
    </div>
  `;
}
