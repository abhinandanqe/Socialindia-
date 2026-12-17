import { isReducedMotion } from "./state.js";

const RAINBOW = ["#FF3B30", "#FF9500", "#FFD60A", "#34C759", "#0A84FF", "#5E5CE6", "#BF5AF2"];
const GOLD_SPARKS = ["#FFD700", "#FFE55C", "#FFA800", "#FFF4B8", "#FFCA28"];
const TELEGRAM_SPOILER = ["#FFFFFF", "#E2E8F0", "#CBD5E1", "#94A3B8", "#F8FAFC"];

let rainbowRafId = 0;
let dustRafId = 0;
const dustParticles = [];

/**
 * Renders animated Rainbow Glitter Dust loaders inside all visible `.si-glitter-loader` canvases
 * (replacing grey skeleton bars identically to Android `RainbowGlitterLoader`).
 */
export function startRainbowGlitterLoops() {
  if (rainbowRafId) return;
  const startMs = performance.now();

  function tick(now) {
    const canvases = document.querySelectorAll("canvas.si-glitter-loader");
    if (!canvases.length || document.hidden) {
      rainbowRafId = 0;
      return;
    }
    const t = (now - startMs) / 1000;
    const reduced = isReducedMotion();

    canvases.forEach((canvas) => {
      const rect = canvas.getBoundingClientRect();
      if (rect.width < 4 || rect.height < 4) return;
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const cw = Math.round(rect.width * dpr);
      const ch = Math.round(rect.height * dpr);
      if (canvas.width !== cw || canvas.height !== ch) {
        canvas.width = cw;
        canvas.height = ch;
      }
      const ctx = canvas.getContext("2d");
      if (!ctx) return;
      ctx.save();
      ctx.scale(dpr, dpr);
      ctx.clearRect(0, 0, rect.width, rect.height);

      const mode = canvas.dataset.palette || "rainbow";
      const palette = mode === "gold" ? GOLD_SPARKS : mode === "telegram" ? TELEGRAM_SPOILER : RAINBOW;
      const count = Math.min(480, Math.max(140, Math.round((rect.width * rect.height) / 360)));
      const seedOffset = Number(canvas.dataset.seed || "17");

      for (let i = 0; i < count; i++) {
        const s1 = ((i * 2654435761 + seedOffset * 97) >>> 0) / 4294967295;
        const s2 = (((i + 37) * 2246822519 + seedOffset * 53) >>> 0) / 4294967295;
        const s3 = (((i + 91) * 3266489917) >>> 0) / 4294967295;
        const driftX = reduced ? 0 : (t * (0.025 + s1 * 0.055));
        const driftY = reduced ? 0 : (t * (0.02 + s2 * 0.05));
        const x = ((s1 + driftX) % 1) * rect.width;
        const y = ((s2 + driftY) % 1) * rect.height;

        const period = 0.65 + s3 * 0.85;
        const phase = (t + s1 * 2) % period;
        const rawAlpha = reduced ? 0.5 : Math.sin((phase / period) * Math.PI);
        if (rawAlpha <= 0.04) continue;

        const cycle = Math.floor((t + s1 * 2) / period);
        const colIdx = (i + cycle + seedOffset) % palette.length;
        const isStar = s3 > 0.72;
        const radius = 1.1 + s2 * 1.4;

        ctx.globalAlpha = Math.max(0.05, Math.min(0.95, rawAlpha));
        ctx.fillStyle = palette[colIdx];
        if (isStar) {
          const rOuter = radius * 1.5;
          ctx.beginPath();
          ctx.moveTo(x, y - rOuter);
          ctx.lineTo(x + rOuter * 0.35, y - rOuter * 0.35);
          ctx.lineTo(x + rOuter, y);
          ctx.lineTo(x + rOuter * 0.35, y + rOuter * 0.35);
          ctx.lineTo(x, y + rOuter);
          ctx.lineTo(x - rOuter * 0.35, y + rOuter * 0.35);
          ctx.lineTo(x - rOuter, y);
          ctx.lineTo(x - rOuter * 0.35, y - rOuter * 0.35);
          ctx.closePath();
          ctx.fill();
        } else {
          ctx.beginPath();
          ctx.arc(x, y, radius, 0, Math.PI * 2);
          ctx.fill();
        }
      }
      ctx.restore();
    });

    rainbowRafId = requestAnimationFrame(tick);
  }

  rainbowRafId = requestAnimationFrame(tick);
}

/**
 * Telegram-style pixel dust dissolve when deleting a message or conversation row.
 */
export function emitDustDissolveFromElement(el) {
  const canvas = document.getElementById("siParticleCanvas");
  if (!canvas || !el || isReducedMotion()) return;
  const rect = el.getBoundingClientRect();
  if (rect.width < 8 || rect.height < 8) return;

  const palette = ["#8B5CF6", "#FF3366", "#38BDF8", "#F8FAFC", "#FF8C42"];
  const stepX = Math.max(4, Math.round(rect.width / 44));
  const stepY = Math.max(4, Math.round(rect.height / 14));
  const now = performance.now() / 1000;

  for (let gx = 0; gx < rect.width; gx += stepX) {
    for (let gy = 0; gy < rect.height; gy += stepY) {
      if (dustParticles.length >= 4200) break;
      const nx = gx / rect.width;
      dustParticles.push({
        x: rect.left + gx + (Math.random() - 0.5) * 3,
        y: rect.top + gy + (Math.random() - 0.5) * 3,
        vx: 45 + Math.random() * 140,
        vy: -16 + Math.random() * 52,
        size: 1.5 + Math.random() * 1.4,
        color: palette[(Math.random() * palette.length) | 0],
        born: now + nx * 0.38,
        life: 0.9 + Math.random() * 0.45
      });
    }
  }
  runDustLoop();
}

function runDustLoop() {
  if (dustRafId) return;
  const canvas = document.getElementById("siParticleCanvas");
  if (!canvas) return;
  let last = performance.now() / 1000;

  function step() {
    const now = performance.now() / 1000;
    const dt = Math.min(0.05, now - last);
    last = now;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const w = window.innerWidth;
    const h = window.innerHeight;
    if (canvas.width !== w * dpr || canvas.height !== h * dpr) {
      canvas.width = w * dpr;
      canvas.height = h * dpr;
    }
    const ctx = canvas.getContext("2d");
    ctx.save();
    ctx.scale(dpr, dpr);
    ctx.clearRect(0, 0, w, h);

    for (let i = dustParticles.length - 1; i >= 0; i--) {
      const p = dustParticles[i];
      if (now < p.born) continue;
      const age = now - p.born;
      if (age >= p.life) {
        dustParticles.splice(i, 1);
        continue;
      }
      const prog = age / p.life;
      p.x += p.vx * dt;
      p.y += p.vy * dt;
      p.vy += 18 * dt;
      ctx.globalAlpha = Math.max(0, 1 - prog);
      ctx.fillStyle = p.color;
      ctx.fillRect(p.x, p.y, p.size * (1 - prog * 0.45), p.size * (1 - prog * 0.45));
    }
    ctx.restore();

    if (dustParticles.length > 0) {
      dustRafId = requestAnimationFrame(step);
    } else {
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      dustRafId = 0;
    }
  }
  dustRafId = requestAnimationFrame(step);
}

export function spawnDoubleTapHeart(container) {
  if (!container) return;
  const heart = document.createElement("div");
  heart.className = "si-doubletap-heart";
  heart.innerHTML = `<svg viewBox="0 0 24 24" width="88" height="88" fill="#FF3040" style="filter:drop-shadow(0 8px 24px rgba(255,48,64,0.45));"><path d="M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z"/></svg>`;
  container.appendChild(heart);
  setTimeout(() => heart.remove(), 820);
}

export function playWebCoinSound(kind = "collect") {
  try {
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return;
    const ctx = new AudioCtx();
    const notes = kind === "withdraw"
      ? [[1046.5, 0], [1318.5, 0.06], [1567.98, 0.12], [2093.0, 0.18], [2637.0, 0.25]]
      : [[1318.5, 0], [1760.0, 0.07], [2637.0, 0.14]];
    notes.forEach(([freq, delay]) => {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = "triangle";
      osc.frequency.setValueAtTime(freq, ctx.currentTime + delay);
      gain.gain.setValueAtTime(0.001, ctx.currentTime + delay);
      gain.gain.exponentialRampToValueAtTime(0.16, ctx.currentTime + delay + 0.01);
      gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + delay + 0.24);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(ctx.currentTime + delay);
      osc.stop(ctx.currentTime + delay + 0.26);
    });
    setTimeout(() => ctx.close().catch(() => {}), 750);
  } catch {}
}

export function triggerWebCoinCelebration(kind = "collect", titleText = "+Coins Collected!") {
  playWebCoinSound(kind);
  const overlay = document.getElementById("siCoinOverlay");
  if (!overlay) return;
  overlay.innerHTML = "";
  const isWithdraw = kind === "withdraw";
  for (let i = 0; i < 24; i++) {
    const coin = document.createElement("div");
    coin.className = "si-coin-particle";
    coin.textContent = "🪙";
    const leftPct = 6 + ((i / 24) * 86) + (Math.random() - 0.5) * 4;
    const dur = (1.15 + Math.random() * 0.55).toFixed(2);
    const delay = (Math.random() * 0.25).toFixed(2);
    coin.style.left = `${leftPct}%`;
    coin.style.animation = `${isWithdraw ? "siCoinRise" : "siCoinFall"} ${dur}s ease-in-out ${delay}s forwards`;
    overlay.appendChild(coin);
  }
  const banner = document.createElement("div");
  banner.className = "si-coin-banner";
  banner.textContent = `🪙 ${titleText}`;
  overlay.appendChild(banner);
  setTimeout(() => { overlay.innerHTML = ""; }, 2100);
}
