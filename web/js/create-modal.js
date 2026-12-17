import {
  FILTER_PRESETS,
  ensureSvgFilterFor,
  createVignetteStyle,
  neutralPortraitPlaceholderUri
} from "./filters.js";
import { uploadMediaAndCreatePost } from "./api.js";
import { openAudioPickerSheet } from "./sheets.js";
import { escapeHtml } from "./apk-modal.js";

async function bakeImageBlob(imgEl, filterId, intensity) {
  const nw = imgEl.naturalWidth || 1080;
  const nh = imgEl.naturalHeight || 1080;
  const maxSide = Math.max(nw, nh);
  const scale = maxSide > 1440 ? (1440 / maxSide) : 1;
  const w = Math.max(1, Math.round(nw * scale));
  const h = Math.max(1, Math.round(nh * scale));
  const canvas = document.createElement("canvas");
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext("2d");
  const { cssFilter, vignette } = ensureSvgFilterFor(filterId, intensity, false);
  ctx.filter = cssFilter === "none" ? "none" : cssFilter;
  ctx.drawImage(imgEl, 0, 0, w, h);
  ctx.filter = "none";

  if (vignette > 0.01) {
    const grad = ctx.createRadialGradient(w / 2, h / 2, w * 0.25, w / 2, h / 2, Math.max(w, h) * 0.7);
    grad.addColorStop(0, "rgba(0,0,0,0)");
    grad.addColorStop(1, `rgba(0,0,0,${(vignette * 0.72).toFixed(3)})`);
    ctx.fillStyle = grad;
    ctx.fillRect(0, 0, w, h);
  }
  return new Promise((resolve) => canvas.toBlob((blob) => resolve(blob), "image/jpeg", 0.92));
}

export function openCreateModal({ currentUid, onCreated, showToast, openLoginModal }) {
  if (!currentUid) {
    openLoginModal();
    showToast("Sign in first to share posts, reels, or stories.");
    return;
  }

  const backdrop = document.createElement("div");
  backdrop.className = "si-modal-backdrop";

  let file = null;
  let objectUrl = "";
  let isVideo = false;
  let selectedFilterId = "normal";
  let filterIntensity = 1;
  let publishMode = "post"; // post | reel | story
  let visibility = "PUBLIC";
  let musicTrack = "";
  let musicArtist = "";
  let locationName = "";
  let previewImgEl = null;
  let previewVideoEl = null;

  function cleanup() {
    if (objectUrl) URL.revokeObjectURL(objectUrl);
    backdrop.remove();
  }

  function render() {
    const filterVisual = ensureSvgFilterFor(selectedFilterId, filterIntensity, false);
    const tileSampleSrc = (!isVideo && objectUrl) ? objectUrl : neutralPortraitPlaceholderUri();

    backdrop.innerHTML = `
      <div class="si-card-modal si-create-modal">
        <button type="button" class="si-modal-close" aria-label="Close">✕</button>
        <div style="display:flex;align-items:center;justify-content:space-between;padding:14px 18px;border-bottom:1px solid var(--border);gap:8px;flex-wrap:wrap;">
          <div style="display:flex;gap:6px;">
            <button type="button" class="si-filter-chip si-bounce ${publishMode === "post" ? "active" : ""}" data-mode="post">Post</button>
            <button type="button" class="si-filter-chip si-bounce ${publishMode === "reel" ? "active" : ""}" data-mode="reel">Reel</button>
            <button type="button" class="si-filter-chip si-bounce ${publishMode === "story" ? "active" : ""}" data-mode="story">Story (24h)</button>
          </div>
          <button type="button" class="si-inline-post-btn si-bounce" id="siCreateSubmit" ${file ? "" : "disabled style='opacity:0.4;cursor:not-allowed;'"}>Share</button>
        </div>

        ${!file ? `
          <div style="padding:52px 24px;text-align:center;display:flex;flex-direction:column;align-items:center;gap:14px;">
            <div style="font-size:48px;">📸</div>
            <div style="font-size:20px;font-weight:700;">Select Photo or Video</div>
            <div style="color:var(--text-muted);font-size:13px;max-width:340px;">Applies 30 Instagram filters, music &amp; uploads seamlessly to Social India Storage.</div>
            <label class="si-btn-primary si-bounce" style="cursor:pointer;">
              Choose from Device
              <input type="file" id="siCreateFileInput" accept="image/*,video/*" hidden />
            </label>
          </div>
        ` : `
          <div class="si-create-body-grid">
            <div style="background:#000;position:relative;display:flex;align-items:center;justify-content:center;min-height:280px;max-height:420px;overflow:hidden;">
              ${isVideo
                ? `<video id="siCreatePreviewVideo" src="${objectUrl}" controls autoplay loop muted playsinline style="width:100%;height:100%;max-height:420px;object-fit:contain;filter:${filterVisual.cssFilter};"></video>`
                : `<img id="siCreatePreviewImg" src="${objectUrl}" alt="Preview" style="width:100%;height:100%;max-height:420px;object-fit:contain;filter:${filterVisual.cssFilter};" />`
              }
              ${filterVisual.vignette > 0.01 ? `<div class="si-vignette-overlay" style="${createVignetteStyle(filterVisual.vignette)}"></div>` : ""}
              <label style="position:absolute;top:10px;left:10px;background:rgba(0,0,0,0.7);color:#fff;padding:6px 10px;border-radius:8px;font-size:12px;cursor:pointer;">
                Change media
                <input type="file" id="siCreateFileInput" accept="image/*,video/*" hidden />
              </label>
            </div>

            <div style="padding:14px 16px;display:flex;flex-direction:column;gap:10px;border-left:1px solid var(--border);min-width:0;">
              <div>
                <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:4px;">
                  <span style="font-size:11.5px;font-weight:700;color:var(--text-muted);text-transform:uppercase;">Filters</span>
                  <span style="font-size:12px;color:var(--accent);font-weight:700;">${escapeHtml(filterVisual.preset.name)}</span>
                </div>
                <div class="si-filter-strip" id="siFilterStrip">
                  ${FILTER_PRESETS.map((f) => {
                    const tileFlt = ensureSvgFilterFor(f.id, 1, false);
                    return `
                      <div class="si-filter-tile si-bounce ${f.id === selectedFilterId ? "selected" : ""}" data-filter="${f.id}">
                        <div class="si-filter-thumb-wrap">
                          <img src="${tileSampleSrc}" alt="${escapeHtml(f.name)}" style="filter:${tileFlt.cssFilter};" />
                        </div>
                        <span class="si-filter-name">${escapeHtml(f.name)}</span>
                      </div>
                    `;
                  }).join("")}
                </div>
              </div>

              <textarea id="siCreateCaption" class="si-input" rows="2" placeholder="${publishMode === "story" ? "Story overlay text..." : "Write a caption with #hashtags & @mentions..."}"></textarea>

              <div style="display:flex;gap:8px;flex-wrap:wrap;">
                <button type="button" class="si-btn-secondary si-bounce" id="siPickCreateMusic" style="flex:1;font-size:12px;">
                  🎵 ${musicTrack ? escapeHtml(musicTrack) : "Add Music"}
                </button>
                <input id="siCreateLoc" class="si-input" style="flex:1;min-width:120px;" value="${escapeHtml(locationName)}" placeholder="📍 Location" />
              </div>

              ${publishMode !== "story" ? `
                <select id="siCreateVis" class="si-input">
                  <option value="PUBLIC" ${visibility === "PUBLIC" ? "selected" : ""}>Visibility: Public</option>
                  <option value="FOLLOWERS_ONLY" ${visibility === "FOLLOWERS_ONLY" ? "selected" : ""}>Visibility: Followers only</option>
                  <option value="PRIVATE" ${visibility === "PRIVATE" ? "selected" : ""}>Visibility: Only me (Private)</option>
                </select>
              ` : ""}

              <div id="siUploadProgress" style="display:none;">
                <div style="font-size:12px;color:var(--accent);font-weight:700;margin-bottom:4px;" id="siUploadStatusText">Uploading...</div>
                <div style="height:6px;background:var(--bg-input);border-radius:99px;overflow:hidden;">
                  <div id="siUploadBar" style="height:100%;width:10%;background:linear-gradient(90deg,#FF3366,#FF8C42);transition:width 0.2s;"></div>
                </div>
              </div>
            </div>
          </div>
        `}
      </div>
    `;

    backdrop.querySelector(".si-modal-close")?.addEventListener("click", cleanup);
    backdrop.querySelectorAll("[data-mode]").forEach((btn) => {
      btn.addEventListener("click", () => { publishMode = btn.dataset.mode; render(); });
    });

    backdrop.querySelector("#siCreateFileInput")?.addEventListener("change", (e) => {
      const f = e.target.files?.[0];
      if (!f) return;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
      file = f;
      isVideo = f.type.startsWith("video/");
      if (isVideo && publishMode === "post") publishMode = "reel";
      objectUrl = URL.createObjectURL(f);
      render();
    });

    previewImgEl = backdrop.querySelector("#siCreatePreviewImg");
    previewVideoEl = backdrop.querySelector("#siCreatePreviewVideo");

    backdrop.querySelectorAll(".si-filter-tile").forEach((tile) => {
      tile.addEventListener("click", () => {
        selectedFilterId = tile.dataset.filter;
        const fv = ensureSvgFilterFor(selectedFilterId, filterIntensity, false);
        if (previewImgEl) previewImgEl.style.filter = fv.cssFilter;
        if (previewVideoEl) previewVideoEl.style.filter = fv.cssFilter;
        backdrop.querySelectorAll(".si-filter-tile").forEach((t) => t.classList.toggle("selected", t === tile));
      });
    });

    backdrop.querySelector("#siPickCreateMusic")?.addEventListener("click", () => {
      openAudioPickerSheet({
        showToast,
        onSelectTrack: (tr) => {
          musicTrack = tr.title;
          musicArtist = tr.artist || "";
          const b = backdrop.querySelector("#siPickCreateMusic");
          if (b) b.textContent = `🎵 ${musicTrack}`;
        }
      });
    });

    backdrop.querySelector("#siCreateSubmit")?.addEventListener("click", async () => {
      if (!file) return;
      const btn = backdrop.querySelector("#siCreateSubmit");
      btn.disabled = true;
      btn.textContent = "Sharing...";
      const progWrap = backdrop.querySelector("#siUploadProgress");
      const progBar = backdrop.querySelector("#siUploadBar");
      const progTxt = backdrop.querySelector("#siUploadStatusText");
      if (progWrap) progWrap.style.display = "block";

      try {
        let uploadBlob = file;
        let baked = false;
        let mw = 0;
        let mh = 0;

        if (!isVideo && previewImgEl && previewImgEl.naturalWidth > 0) {
          mw = previewImgEl.naturalWidth;
          mh = previewImgEl.naturalHeight;
          const b = await bakeImageBlob(previewImgEl, selectedFilterId, filterIntensity);
          if (b) { uploadBlob = b; baked = true; }
        } else if (isVideo && previewVideoEl && previewVideoEl.videoWidth > 0) {
          mw = previewVideoEl.videoWidth;
          mh = previewVideoEl.videoHeight;
        }

        const caption = backdrop.querySelector("#siCreateCaption")?.value || "";
        const vis = backdrop.querySelector("#siCreateVis")?.value || visibility;
        locationName = backdrop.querySelector("#siCreateLoc")?.value || "";

        await uploadMediaAndCreatePost({
          currentUid,
          fileBlob: uploadBlob,
          isVideo,
          caption,
          filterId: selectedFilterId,
          filterIntensity,
          isFilterBaked: baked,
          publishAsStory: publishMode === "story",
          visibility: vis,
          musicTrack,
          musicTrackArtist: musicArtist,
          locationName,
          mediaWidth: mw,
          mediaHeight: mh,
          aspectRatio: mw > 0 && mh > 0 ? mw / mh : 0,
          onProgress: (pct) => {
            if (progBar) progBar.style.width = `${Math.max(8, pct)}%`;
            if (progTxt) progTxt.textContent = pct >= 95 ? "Publishing..." : `Uploading ${pct}%`;
          }
        });

        cleanup();
        showToast(publishMode === "story" ? "Story shared for 24 hours!" : "Published to Social India!");
        onCreated?.();
      } catch (err) {
        btn.disabled = false;
        btn.textContent = "Share";
        if (progTxt) progTxt.textContent = err?.message || "Upload failed";
        showToast(err?.message || "Upload failed.");
      }
    });
  }

  backdrop.addEventListener("click", (e) => { if (e.target === backdrop) cleanup(); });
  document.body.appendChild(backdrop);
  render();
}
