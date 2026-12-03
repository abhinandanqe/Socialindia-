// Exact port of FilterConfig.kt + InstagramFilterPipeline.kt (30 Instagram Filters + Original)

export const FILTER_PRESETS = [
  { id: "normal", name: "Original", category: "Original", brightness: 0, contrast: 1, saturation: 1, warmth: 0, tintColorHex: 0, tintAlpha: 0, fade: 0, vignette: 0, grayscale: false },

  // Cool & bright (6)
  { id: "clarendon", name: "Clarendon", category: "Cool & Bright", brightness: 0.03, contrast: 1.24, saturation: 1.26, warmth: -0.10, tintColorHex: 0x4FC3F7, tintAlpha: 0.07, fade: 0, vignette: 0, grayscale: false },
  { id: "hudson", name: "Hudson", category: "Cool & Bright", brightness: 0.05, contrast: 1.14, saturation: 0.94, warmth: -0.24, tintColorHex: 0x81D4FA, tintAlpha: 0.11, fade: 0, vignette: 0.18, grayscale: false },
  { id: "lark", name: "Lark", category: "Cool & Bright", brightness: 0.08, contrast: 0.95, saturation: 1.14, warmth: -0.08, tintColorHex: 0xE0F7FA, tintAlpha: 0.05, fade: 0.06, vignette: 0, grayscale: false },
  { id: "aden", name: "Aden", category: "Cool & Bright", brightness: 0.06, contrast: 0.86, saturation: 0.82, warmth: 0.05, tintColorHex: 0xF48FB1, tintAlpha: 0.09, fade: 0.22, vignette: 0, grayscale: false },
  { id: "perpetua", name: "Perpetua", category: "Cool & Bright", brightness: 0.04, contrast: 1.04, saturation: 1.06, warmth: -0.14, tintColorHex: 0x4DB6AC, tintAlpha: 0.10, fade: 0.08, vignette: 0, grayscale: false },
  { id: "amaro", name: "Amaro", category: "Cool & Bright", brightness: 0.09, contrast: 0.96, saturation: 1.12, warmth: 0.06, tintColorHex: 0xFFF8E1, tintAlpha: 0.05, fade: 0.09, vignette: 0.22, grayscale: false },

  // Warm & golden (9)
  { id: "valencia", name: "Valencia", category: "Warm & Golden", brightness: 0.05, contrast: 1.06, saturation: 1.12, warmth: 0.24, tintColorHex: 0xFFE082, tintAlpha: 0.09, fade: 0.10, vignette: 0, grayscale: false },
  { id: "nashville", name: "Nashville", category: "Warm & Golden", brightness: 0.05, contrast: 1.10, saturation: 0.92, warmth: 0.22, tintColorHex: 0xF8BBD0, tintAlpha: 0.11, fade: 0.16, vignette: 0, grayscale: false },
  { id: "rise", name: "Rise", category: "Warm & Golden", brightness: 0.08, contrast: 0.96, saturation: 1.04, warmth: 0.26, tintColorHex: 0xFFCC80, tintAlpha: 0.08, fade: 0.12, vignette: 0.14, grayscale: false },
  { id: "kelvin", name: "Kelvin", category: "Warm & Golden", brightness: 0.03, contrast: 1.22, saturation: 1.34, warmth: 0.42, tintColorHex: 0xFFA726, tintAlpha: 0.12, fade: 0, vignette: 0, grayscale: false },
  { id: "toaster", name: "Toaster", category: "Warm & Golden", brightness: 0.02, contrast: 1.26, saturation: 1.12, warmth: 0.30, tintColorHex: 0xFF8A65, tintAlpha: 0.11, fade: 0.08, vignette: 0.48, grayscale: false },
  { id: "walden", name: "Walden", category: "Warm & Golden", brightness: 0.07, contrast: 0.94, saturation: 1.08, warmth: 0.18, tintColorHex: 0xFFF59D, tintAlpha: 0.08, fade: 0.14, vignette: 0.16, grayscale: false },
  { id: "juno", name: "Juno", category: "Warm & Golden", brightness: 0.04, contrast: 1.16, saturation: 1.32, warmth: 0.20, tintColorHex: 0xFFB74D, tintAlpha: 0.07, fade: 0, vignette: 0, grayscale: false },
  { id: "mayfair", name: "Mayfair", category: "Warm & Golden", brightness: 0.03, contrast: 1.12, saturation: 1.08, warmth: 0.18, tintColorHex: 0xF48FB1, tintAlpha: 0.07, fade: 0, vignette: 0.28, grayscale: false },
  { id: "earlybird", name: "Earlybird", category: "Warm & Golden", brightness: -0.02, contrast: 1.12, saturation: 0.88, warmth: 0.34, tintColorHex: 0xD7CCC8, tintAlpha: 0.11, fade: 0.15, vignette: 0.36, grayscale: false },

  // Faded vintage (6)
  { id: "gingham", name: "Gingham", category: "Faded Vintage", brightness: 0.04, contrast: 0.88, saturation: 0.80, warmth: -0.04, tintColorHex: 0xE1BEE7, tintAlpha: 0.08, fade: 0.26, vignette: 0, grayscale: false },
  { id: "reyes", name: "Reyes", category: "Faded Vintage", brightness: 0.07, contrast: 0.84, saturation: 0.76, warmth: 0.22, tintColorHex: 0xFFECB3, tintAlpha: 0.06, fade: 0.30, vignette: 0, grayscale: false },
  { id: "slumber", name: "Slumber", category: "Faded Vintage", brightness: -0.03, contrast: 0.90, saturation: 0.72, warmth: 0.14, tintColorHex: 0xCE93D8, tintAlpha: 0.09, fade: 0.24, vignette: 0.22, grayscale: false },
  { id: "crema", name: "Crema", category: "Faded Vintage", brightness: 0.02, contrast: 0.94, saturation: 0.84, warmth: 0.20, tintColorHex: 0xFFE0B2, tintAlpha: 0.07, fade: 0.18, vignette: 0, grayscale: false },
  { id: "1977", name: "1977", category: "Faded Vintage", brightness: 0.04, contrast: 1.04, saturation: 1.08, warmth: 0.18, tintColorHex: 0xF06292, tintAlpha: 0.12, fade: 0.22, vignette: 0, grayscale: false },
  { id: "sierra", name: "Sierra", category: "Faded Vintage", brightness: 0.02, contrast: 0.95, saturation: 0.88, warmth: 0.16, tintColorHex: 0xB3E5FC, tintAlpha: 0.06, fade: 0.20, vignette: 0.32, grayscale: false },

  // Black & white (3)
  { id: "moon", name: "Moon", category: "Black & White", brightness: 0.05, contrast: 1.20, saturation: 0, warmth: 0, tintColorHex: 0, tintAlpha: 0, fade: 0.14, vignette: 0, grayscale: true },
  { id: "inkwell", name: "Inkwell", category: "Black & White", brightness: 0.02, contrast: 1.34, saturation: 0, warmth: 0, tintColorHex: 0, tintAlpha: 0, fade: 0.02, vignette: 0, grayscale: true },
  { id: "willow", name: "Willow", category: "Black & White", brightness: 0.04, contrast: 0.96, saturation: 0, warmth: 0.12, tintColorHex: 0xD7CCC8, tintAlpha: 0.08, fade: 0.12, vignette: 0.22, grayscale: true },

  // Bold & moody (6)
  { id: "lofi", name: "Lo-Fi", category: "Bold & Moody", brightness: -0.02, contrast: 1.32, saturation: 1.38, warmth: 0.06, tintColorHex: 0, tintAlpha: 0, fade: 0, vignette: 0.30, grayscale: false },
  { id: "xpro2", name: "X-Pro II", category: "Bold & Moody", brightness: -0.01, contrast: 1.26, saturation: 1.22, warmth: 0.16, tintColorHex: 0xFFCA28, tintAlpha: 0.08, fade: 0, vignette: 0.42, grayscale: false },
  { id: "ludwig", name: "Ludwig", category: "Bold & Moody", brightness: 0.02, contrast: 1.14, saturation: 0.86, warmth: 0.12, tintColorHex: 0, tintAlpha: 0, fade: 0, vignette: 0.18, grayscale: false },
  { id: "brannan", name: "Brannan", category: "Bold & Moody", brightness: -0.02, contrast: 1.28, saturation: 0.74, warmth: 0.12, tintColorHex: 0xBCAAA4, tintAlpha: 0.11, fade: 0.12, vignette: 0, grayscale: false },
  { id: "sutro", name: "Sutro", category: "Bold & Moody", brightness: -0.06, contrast: 1.20, saturation: 0.78, warmth: -0.08, tintColorHex: 0x7E57C2, tintAlpha: 0.10, fade: 0, vignette: 0.52, grayscale: false },
  { id: "hefe", name: "Hefe", category: "Bold & Moody", brightness: 0.01, contrast: 1.24, saturation: 1.28, warmth: 0.22, tintColorHex: 0xFFB74D, tintAlpha: 0.08, fade: 0, vignette: 0.36, grayscale: false }
];

const LEGACY_ALIASES = {
  original: "normal",
  none: "normal",
  delhi_gold: "kelvin",
  "lo-fi": "lofi",
  "x-pro ii": "xpro2",
  warm: "valencia",
  cool: "hudson",
  vintage: "reyes",
  vivid: "juno",
  noir: "inkwell",
  glow: "amaro"
};

export function findFilterById(id) {
  if (!id) return FILTER_PRESETS[0];
  const key = String(id).trim().toLowerCase();
  const canonical = LEGACY_ALIASES[key] || key;
  return FILTER_PRESETS.find((p) => p.id === canonical) || FILTER_PRESETS[0];
}

function clamp(v, min, max) {
  return Math.max(min, Math.min(max, v));
}

export function interpolateFilter(preset, intensity = 1) {
  const k = clamp(Number.isFinite(intensity) ? intensity : 1, 0, 1);
  const targetSat = preset.grayscale ? 0 : preset.saturation;
  return {
    brightness: clamp(preset.brightness * k, -0.55, 0.55),
    contrast: clamp(1 + (preset.contrast - 1) * k, 0.4, 2.4),
    saturation: clamp(1 + (targetSat - 1) * k, 0, 2.5),
    warmth: clamp(preset.warmth * k, -1.2, 1.2),
    fade: clamp(preset.fade * k, 0, 1),
    vignette: clamp(preset.vignette * k, 0, 0.9),
    tintColorHex: preset.tintColorHex || 0,
    tintAlpha: clamp((preset.tintAlpha || 0) * k, 0, 0.45)
  };
}

function identityMatrix() {
  return [
    1, 0, 0, 0, 0,
    0, 1, 0, 0, 0,
    0, 0, 1, 0, 0,
    0, 0, 0, 1, 0
  ];
}

function multiplyColorMatrices(left, right) {
  // Computes (left * right) in 4x5 affine space (matches Android postConcat(left) -> left * existing)
  const out = new Array(20).fill(0);
  for (let row = 0; row < 4; row++) {
    for (let col = 0; col < 5; col++) {
      let sum = 0;
      for (let k = 0; k < 4; k++) {
        sum += left[row * 5 + k] * right[k * 5 + col];
      }
      if (col === 4) {
        sum += left[row * 5 + 4];
      }
      out[row * 5 + col] = sum;
    }
  }
  return out;
}

/**
 * Computes normalized SVG <feColorMatrix> 20 floats (offsets in 0..1 space).
 */
export function buildSvgColorMatrix(filterId, intensity = 1) {
  const preset = findFilterById(filterId);
  const v = interpolateFilter(preset, intensity);
  let mat = identityMatrix();

  if (Math.abs(v.saturation - 1) > 0.001) {
    const s = v.saturation;
    const inv = 1 - s;
    const R = 0.213 * inv;
    const G = 0.715 * inv;
    const B = 0.072 * inv;
    mat = multiplyColorMatrices([
      R + s, G, B, 0, 0,
      R, G + s, B, 0, 0,
      R, G, B + s, 0, 0,
      0, 0, 0, 1, 0
    ], mat);
  }

  const brightOffset = v.brightness + v.fade * (36 / 255);
  const contrastOffset = -0.5 * v.contrast + 0.5;
  const fadeScale = 1 - v.fade * 0.16;
  const finalScale = v.contrast * fadeScale;
  const finalOffset = contrastOffset * fadeScale + brightOffset;

  if (Math.abs(finalScale - 1) > 0.001 || Math.abs(finalOffset) > 0.0002) {
    mat = multiplyColorMatrices([
      finalScale, 0, 0, 0, finalOffset,
      0, finalScale, 0, 0, finalOffset,
      0, 0, finalScale, 0, finalOffset,
      0, 0, 0, 1, 0
    ], mat);
  }

  if (Math.abs(v.warmth) > 0.002) {
    const rScale = clamp(1 + v.warmth * 0.16, 0.68, 1.38);
    const gScale = clamp(1 + v.warmth * 0.03, 0.84, 1.16);
    const bScale = clamp(1 - v.warmth * 0.16, 0.68, 1.38);
    mat = multiplyColorMatrices([
      rScale, 0, 0, 0, 0,
      0, gScale, 0, 0, 0,
      0, 0, bScale, 0, 0,
      0, 0, 0, 1, 0
    ], mat);
  }

  if (v.tintAlpha > 0.002 && v.tintColorHex) {
    const a = v.tintAlpha;
    const invA = 1 - a;
    const tr = ((v.tintColorHex >> 16) & 0xff) / 255;
    const tg = ((v.tintColorHex >> 8) & 0xff) / 255;
    const tb = (v.tintColorHex & 0xff) / 255;
    mat = multiplyColorMatrices([
      invA, 0, 0, 0, tr * a,
      0, invA, 0, 0, tg * a,
      0, 0, invA, 0, tb * a,
      0, 0, 0, 1, 0
    ], mat);
  }

  return mat;
}

export function ensureSvgFilterFor(filterId, intensity = 1, isBaked = false) {
  const preset = findFilterById(filterId);
  if (isBaked || preset.id === "normal" || intensity <= 0.01) {
    return { cssFilter: "none", vignette: 0, preset };
  }
  const qInt = Math.round(clamp(intensity, 0, 1) * 100);
  const svgId = `si-flt-${preset.id}-${qInt}`;
  const vals = interpolateFilter(preset, intensity);

  if (typeof document !== "undefined") {
    let defs = document.getElementById("si-svg-filter-defs");
    if (!defs) {
      const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
      svg.setAttribute("width", "0");
      svg.setAttribute("height", "0");
      svg.setAttribute("aria-hidden", "true");
      svg.style.position = "absolute";
      svg.style.pointerEvents = "none";
      defs = document.createElementNS("http://www.w3.org/2000/svg", "defs");
      defs.id = "si-svg-filter-defs";
      svg.appendChild(defs);
      document.body.prepend(svg);
    }
    if (!document.getElementById(svgId)) {
      const matrix = buildSvgColorMatrix(preset.id, qInt / 100)
        .map((n) => n.toFixed(4))
        .join(" ");
      const flt = document.createElementNS("http://www.w3.org/2000/svg", "filter");
      flt.id = svgId;
      flt.setAttribute("color-interpolation-filters", "sRGB");
      const fe = document.createElementNS("http://www.w3.org/2000/svg", "feColorMatrix");
      fe.setAttribute("type", "matrix");
      fe.setAttribute("values", matrix);
      flt.appendChild(fe);
      defs.appendChild(flt);
    }
  }

  return {
    cssFilter: `url(#${svgId})`,
    vignette: vals.vignette,
    preset
  };
}

export function createVignetteStyle(vignette) {
  if (!vignette || vignette <= 0.01) return "";
  const alpha = (vignette * 0.72).toFixed(3);
  return `background: radial-gradient(circle at center, rgba(0,0,0,0) 42%, rgba(0,0,0,${alpha}) 100%);`;
}

/**
 * Generates a neutral default portrait SVG data URI so filter tiles always render
 * clearly even if assets/filter_preview_portrait.jpg is absent.
 */
export function neutralPortraitPlaceholderUri() {
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 150 150">
    <defs>
      <linearGradient id="bg" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0%" stop-color="#f6d365"/>
        <stop offset="50%" stop-color="#fda085"/>
        <stop offset="100%" stop-color="#a18cd1"/>
      </linearGradient>
      <radialGradient id="sun" cx="0.25" cy="0.25" r="0.65">
        <stop offset="0%" stop-color="#fff4d6" stop-opacity="0.95"/>
        <stop offset="100%" stop-color="#fff4d6" stop-opacity="0"/>
      </radialGradient>
    </defs>
    <rect width="150" height="150" fill="url(#bg)"/>
    <rect width="150" height="150" fill="url(#sun)"/>
    <ellipse cx="75" cy="145" rx="52" ry="38" fill="#2c3e50"/>
    <circle cx="75" cy="60" r="27" fill="#f3c6a5"/>
    <path d="M48 56c0-19 12-31 27-31s27 12 27 31c-6-10-16-14-27-14s-21 4-27 14z" fill="#241c18"/>
  </svg>`;
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
}
