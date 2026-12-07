import {
  FILTER_PRESETS,
  ensureSvgFilterFor,
  createVignetteStyle,
  neutralPortraitPlaceholderUri
} from "./filters.js";
import { uploadMediaAndCreatePost } from "./api.js";

/**
 * Bakes selected filter onto an image Blob via an offscreen Canvas preserving
 * exact natural aspect ratio without unwanted cropping.
 */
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

  return new Promise((resolve) => {
    canvas.toBlob((blob) => resolve(blob), "image/jpeg", 0.92);
  });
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
  let showIntensity = false;
  let publishMode = "post"; // "post" | "story"
  let visibility = "PUBLIC";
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
      <button type="button" class="si-modal-close" aria-label="Close">✕</button>
      <div class="si-card-modal si-create-modal">
        <div style="display:flex;align-items:center;justify-content:space-between;padding:14px 18px;border-bottom:1px solid var(--border);gap:8px;flex-wrap:wrap;">
          <div style="display:flex;gap:8px;">
            <button type="button" class="si-btn-secondary" data-mode="post" style="${publishMode === "post" ? "background:var(--accent);color:#fff;" : ""}">Post / Reel</button>
            <button type="button" class="si-btn-secondary" data-mode="story" style="${publishMode === "story" ? "background:var(--accent);color:#fff;" : ""}">Story (24h)</button>
          </div>
          <span style="font-weight:700;font-size:15px;">Create ${publishMode === "story" ? "Story" : "Post"}</span>
          <button type="button" class="si-inline-post-btn" id="siCreateSubmit" ${file ? "" : "disabled style='opacity:0.4;cursor:not-allowed;'"}>Share</button>
        </div>

        ${!file ? `
          <div style="padding:56px 24px;text-align:center;display:flex;flex-direction:column;align-items:center;gap:14px;">
            <div style="font-size:48px;">📸</div>
            <div style="font-size:20px;font-weight:500;">Select photo or video</div>
            <div style="color:var(--text-muted);font-size:13px;">Supports exact aspect ratio + 30 Instagram Filters live before sharing to Feed, Reels, or Stories.</div>
            <label class="si-btn-primary" style="cursor:pointer;">
              Select from device
              <input type="file" id="siCreateFileInput" accept="image/*,video/*" hidden />
            </label>
          </div>
        ` : `
          <div class="si-create-body-grid">
            <div style="background:#000;position:relative;display:flex;align-items:center;justify-content:center;min-height:300px;max-height:460px;overflow:hidden;">
              ${isVideo
                ? `<video id="siCreatePreviewVideo" src="${objectUrl}" controls autoplay loop muted playsinline style="width:100%;height:100%;max-height:460px;object-fit:contain;filter:${filterVisual.cssFilter};"></video>`
                : `<img id="siCreatePreviewImg" src="${objectUrl}" alt="Preview" style="width:100%;height:100%;max-height:460px;object-fit:contain;filter:${filterVisual.cssFilter};" />`
              }
              ${filterVisual.vignette > 0.01 ? `<div class="si-vignette-overlay" style="${createVignetteStyle(filterVisual.vignette)}"></div>` : ""}
              <label style="position:absolute;top:10px;left:10px;background:rgba(0,0,0,0.68);color:#fff;padding:6px 10px;border-radius:8px;font-size:12px;cursor:pointer;">
                Change media
                <input type="file" id="siCreateFileInput" accept="image/*,video/*" hidden />
              </label>
            </div>

            <div style="padding:14px 16px;display:flex;flex-direction:column;gap:12px;border-left:1px solid var(--border);min-width:0;">
              <div>
                <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:4px;">
                  <span style="font-size:12px;font-weight:700;color:var(--text-muted);text-transform:uppercase;">Instagram Filters (30)</span>
                  <span style="font-size:12px;color:var(--accent);">${filterVisual.preset.name} (${Math.round(filterIntensity * 100)}%)</span>
                </div>
                <div class="si-filter-strip" id="siFilterStrip">
                  ${FILTER_PRESETS.map((f) => {
                    const tileFlt = ensureSvgFilterFor(f.id, 1, false);
                    return `
                      <div class="si-filter-tile ${f.id === selectedFilterId ? "selected" : ""}" data-filter="${f.id}">
                        <div class="si-filter-thumb-wrap">
                          <img src="${tileSampleSrc}" alt="${f.name}" style="filter:${tileFlt.cssFilter};" />
                          ${tileFlt.vignette > 0.01 ? `<div class="si-vignette-overlay" style="${createVignetteStyle(tileFlt.vignette)}"></div>` : ""}
                        </div>
                        <span class="si-filter-name">${f.name}</span>
                      </div>
                    `;
                  }).join("")}
                </div>
              </div>

              ${showIntensity && selectedFilterId !== "normal" ? `
                <div style="background:var(--bg-surface);padding:10px 12px;border-radius:8px;border:1px solid var(--border);">
                  <div style="display:flex;justify-content:space-between;font-size:12px;margin-bottom:4px;">
                    <span>Filter Strength</span>
                    <span>${Math.round(filterIntensity * 100)}%</span>
                  </div>
                  <input type="range" id="siFilterRange" min="0" max="100" value="${Math.round(filterIntensity * 100)}" style="width:100%;" />
                </div>
              ` : `<div style="font-size:11px;color:var(--text-subtle);">Tip: Tap any selected filter again to adjust 0–100% strength.</div>`}

              <textarea id="siCreateCaption" rows="3" class="si-input" placeholder="Write a caption..." style="resize:none;"></textarea>

              ${publishMode === "post" ? `
                <select id="siCreateVisibility" class="si-input">
                  <option value="PUBLIC">Public (Everyone)</option>
                  <option value="FOLLOWERS_ONLY">Followers only</option>
                  <option value="PRIVATE">Only me</option>
                </select>
              ` : ""}

              <div id="siUploadProgress" style="display:none;font-size:12px;color:var(--accent);font-weight:600;"></div>
            </div>
          </div>
        `}
      </div>
    `;

    backdrop.querySelector(".si-modal-close")?.addEventListener("click", cleanup);
    backdrop.addEventListener("click", (e) => {
      if (e.target === backdrop) cleanup();
    });

    backdrop.querySelectorAll("[data-mode]").forEach((btn) => {
      btn.addEventListener("click", () => {
        publishMode = btn.dataset.mode;
        render();
      });
    });

    const input = backdrop.querySelector("#siCreateFileInput");
    if (input) {
      input.addEventListener("change", () => {
        const picked = input.files?.[0];
        if (!picked) return;
        if (objectUrl) URL.revokeObjectURL(objectUrl);
        file = picked;
        isVideo = picked.type.startsWith("video/");
        objectUrl = URL.createObjectURL(picked);
        selectedFilterId = "normal";
        filterIntensity = 1;
        showIntensity = false;
        render();
      });
    }

    backdrop.querySelectorAll("[data-filter]").forEach((tile) => {
      tile.addEventListener("click", () => {
        const fid = tile.dataset.filter;
        if (fid === selectedFilterId && fid !== "normal") {
          showIntensity = !showIntensity;
        } else {
          selectedFilterId = fid;
          filterIntensity = 1;
          showIntensity = false;
        }
        render();
      });
    });

    const range = backdrop.querySelector("#siFilterRange");
    if (range) {
      range.addEventListener("input", () => {
        filterIntensity = Number(range.value) / 100;
        const fv = ensureSvgFilterFor(selectedFilterId, filterIntensity, false);
        const mediaEl = backdrop.querySelector("#siCreatePreviewImg") || backdrop.querySelector("#siCreatePreviewVideo");
        if (mediaEl) mediaEl.style.filter = fv.cssFilter;
      });
    }

    previewImgEl = backdrop.querySelector("#siCreatePreviewImg");
    previewVideoEl = backdrop.querySelector("#siCreatePreviewVideo");

    const submitBtn = backdrop.querySelector("#siCreateSubmit");
    if (submitBtn && file) {
      submitBtn.addEventListener("click", async () => {
        const caption = backdrop.querySelector("#siCreateCaption")?.value || "";
        const visEl = backdrop.querySelector("#siCreateVisibility");
        if (visEl) visibility = visEl.value;
        const progressEl = backdrop.querySelector("#siUploadProgress");
        submitBtn.disabled = true;
        submitBtn.textContent = "Sharing...";
        if (progressEl) {
          progressEl.style.display = "block";
          progressEl.textContent = "Preparing upload...";
        }

        try {
          const mediaW = isVideo ? (previewVideoEl?.videoWidth || 0) : (previewImgEl?.naturalWidth || 0);
          const mediaH = isVideo ? (previewVideoEl?.videoHeight || 0) : (previewImgEl?.naturalHeight || 0);
          const mediaRatio = mediaW > 0 && mediaH > 0 ? mediaW / mediaH : 0;

          let blobToUpload = file;
          let baked = false;
          if (!isVideo && selectedFilterId !== "normal" && filterIntensity > 0.01 && previewImgEl) {
            const outBlob = await bakeImageBlob(previewImgEl, selectedFilterId, filterIntensity);
            if (outBlob) {
              blobToUpload = outBlob;
              baked = true;
            }
          }
          await uploadMediaAndCreatePost({
            currentUid,
            fileBlob: blobToUpload,
            isVideo,
            caption,
            filterId: selectedFilterId,
            filterIntensity,
            isFilterBaked: baked,
            publishAsStory: publishMode === "story",
            visibility,
            mediaWidth: mediaW,
            mediaHeight: mediaH,
            aspectRatio: mediaRatio,
            onProgress: (pct) => {
              if (progressEl) progressEl.textContent = `Uploading ${pct}%...`;
            }
          });
          showToast(publishMode === "story" ? "Story shared!" : "Post shared to Social India!");
          cleanup();
          onCreated?.();
        } catch (err) {
          showToast(err?.message || "Upload failed. Check connection and retry.");
          submitBtn.disabled = false;
          submitBtn.textContent = "Share";
        }
      });
    }
  }

  document.body.appendChild(backdrop);
  render();
}
