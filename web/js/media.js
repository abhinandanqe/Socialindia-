// Direct port of app/src/main/java/com/example/utils/MediaResolver.kt for Desktop & Mobile Web

const DUMMY_VIDEO_PATTERNS = [
  "mov_bbb",
  "w3schools.com",
  "gtv-videos-bucket",
  "bigbuckbunny",
  "forbigger",
  "elephantsdream",
  "sintel",
  "tearsofsteel",
  "subaruoutback",
  "wearegoingonbullrun",
  "whatcarcanyougetforagrand",
  "sample-videos.com",
  "test-videos.co.uk"
];

export function isDummyOrSampleUrl(url) {
  if (!url) return false;
  const lower = String(url).toLowerCase().trim();
  return DUMMY_VIDEO_PATTERNS.some((p) => lower.includes(p));
}

export function stripExtParam(url) {
  return String(url || "")
    .trim()
    .replace(/([?&])ext=\.?[a-zA-Z0-9]+(&|$)/g, "$1")
    .replace(/[?&]+$/, "");
}

export function extractGoogleDriveFileId(url) {
  if (!url) return null;
  const clean = String(url).trim().split("#")[0];
  if (!clean) return null;
  // Support bare Google Drive file IDs stored directly in Firestore/RTDB
  if (!clean.includes("/") && !clean.includes(":") && /^[a-zA-Z0-9_-]{24,52}$/.test(clean)) {
    return clean;
  }
  try {
    if (clean.includes("drive.google.com/file/d/")) {
      const part = clean.split("drive.google.com/file/d/")[1];
      return part.split(/[?&#/]/)[0] || null;
    }
    if (clean.includes("docs.google.com/file/d/")) {
      const part = clean.split("docs.google.com/file/d/")[1];
      return part.split(/[?&#/]/)[0] || null;
    }
    if (clean.includes("googleapis.com/drive/v3/files/")) {
      const part = clean.split("googleapis.com/drive/v3/files/")[1];
      return part.split(/[?&#/]/)[0] || null;
    }
    if (clean.includes("lh3.googleusercontent.com/d/")) {
      const part = clean.split("lh3.googleusercontent.com/d/")[1];
      return part.split(/[=?&#/]/)[0] || null;
    }
    if (
      clean.includes("drive.google.com/open") ||
      clean.includes("drive.google.com/thumbnail") ||
      clean.includes("drive.google.com/uc") ||
      clean.includes("drive.usercontent.google.com")
    ) {
      const match = clean.match(/[?&]id=([a-zA-Z0-9_-]+)/);
      return match ? match[1] : null;
    }
  } catch {
    return null;
  }
  return null;
}

export function isLocalDevicePath(url) {
  const s = String(url || "").trim();
  return (
    s.startsWith("file://") ||
    s.startsWith("content://") ||
    s.startsWith("/data/") ||
    s.startsWith("/storage/")
  );
}

export function isVideoUrl(url, explicitMediaType = "") {
  const m = String(explicitMediaType || "").toLowerCase().trim();
  if (m === "video" || m === "reel") return true;
  if (m === "image" || m === "photo") return false;
  if (!url) return false;
  const lower = String(url).toLowerCase().trim();
  return (
    lower.includes("ext=.mp4") ||
    lower.includes(".mp4") ||
    lower.includes(".mov") ||
    lower.includes(".mkv") ||
    lower.includes(".webm") ||
    lower.includes(".3gp") ||
    lower.includes(".m4v") ||
    lower.includes("video/") ||
    lower.includes("type=video")
  );
}

export function resolveImageUrl(url, size = "w1080") {
  if (!url) return "";
  const cleaned = String(url)
    .trim()
    .replace(/([?&])ext=\.(mp4|jpg|jpeg|png|webp)/gi, "");
  if (!cleaned || isLocalDevicePath(cleaned)) return "";
  const driveId = extractGoogleDriveFileId(cleaned);
  if (driveId) {
    return `https://drive.google.com/thumbnail?id=${driveId}&sz=${size}`;
  }
  return cleaned;
}

export function getFallbackImageUrls(url) {
  if (!url) return [];
  const primary = resolveImageUrl(url);
  const driveId = extractGoogleDriveFileId(url);
  if (driveId) {
    return Array.from(
      new Set([
        `https://drive.google.com/thumbnail?id=${driveId}&sz=w1080`,
        `https://lh3.googleusercontent.com/d/${driveId}=w1080`,
        `https://drive.usercontent.google.com/download?id=${driveId}&export=view`
      ])
    );
  }
  return primary ? [primary] : [];
}

export function resolveVideoUrl(url) {
  if (!url || isDummyOrSampleUrl(url)) return "";
  let clean = stripExtParam(url);
  if (!clean || isLocalDevicePath(clean)) return "";

  if (clean.includes("tmpfiles.org") && !clean.includes("/dl/")) {
    clean = clean
      .replace("https://tmpfiles.org/", "https://tmpfiles.org/dl/")
      .replace("http://tmpfiles.org/", "https://tmpfiles.org/dl/");
  }

  const driveId = extractGoogleDriveFileId(clean);
  if (driveId) {
    return `https://drive.usercontent.google.com/download?id=${driveId}&export=download&confirm=t`;
  }

  if (clean.includes("drive.google.com/uc") && !clean.includes("confirm=t")) {
    return clean.includes("?") ? `${clean}&confirm=t` : `${clean}?confirm=t`;
  }

  return clean;
}

export function getFallbackVideoUrls(url) {
  if (!url || isDummyOrSampleUrl(url)) return [];
  const clean = stripExtParam(url);
  if (!clean || isLocalDevicePath(clean)) return [];
  const driveId = extractGoogleDriveFileId(clean);
  if (driveId) {
    return Array.from(new Set([
      `https://drive.usercontent.google.com/download?id=${driveId}&export=download&confirm=t`,
      `https://drive.google.com/uc?export=download&confirm=t&id=${driveId}`
    ]));
  }
  const primary = resolveVideoUrl(clean);
  return primary ? [primary] : [];
}

export function getVideoPreviewEmbedUrl(url) {
  const driveId = extractGoogleDriveFileId(url);
  return driveId ? `https://drive.google.com/file/d/${driveId}/preview` : "";
}

export function resolveVideoPosterUrl(videoUrl, thumbnailUrl) {
  const cleanThumb = String(thumbnailUrl || "").trim();
  const cleanVideo = String(videoUrl || "").trim();
  const driveId =
    extractGoogleDriveFileId(cleanThumb) || extractGoogleDriveFileId(cleanVideo);
  if (driveId) {
    return `https://drive.google.com/thumbnail?id=${driveId}&sz=w1080`;
  }
  if (cleanVideo.includes("res.cloudinary.com") && cleanVideo.includes("/video/upload/")) {
    return cleanVideo
      .split("?")[0]
      .replace(/\.(mp4|mov|webm|mkv|m4v|3gp)$/i, ".jpg");
  }
  if (cleanThumb && !isVideoUrl(cleanThumb)) {
    return resolveImageUrl(cleanThumb);
  }
  return "";
}

const _avatarCache = new Map();

export function avatarFallbackDataUri(name = "SI") {
  const initial = (String(name || "S").trim().charAt(0) || "S").toUpperCase();
  if (_avatarCache.has(initial)) return _avatarCache.get(initial);
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 128 128"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#833AB4"/><stop offset="50%" stop-color="#FD1D1D"/><stop offset="100%" stop-color="#FCAF45"/></linearGradient></defs><rect width="128" height="128" rx="64" fill="url(#g)"/><text x="64" y="80" text-anchor="middle" fill="#fff" font-family="system-ui,sans-serif" font-weight="700" font-size="54">${initial}</text></svg>`;
  const uri = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
  _avatarCache.set(initial, uri);
  return uri;
}
