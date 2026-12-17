import { getActiveBrandLogoUrl, isReducedMotion } from "./state.js";

/**
 * 1:1 port of app/src/main/java/com/example/ui/SplashScreen.kt
 * Clean White 2027 Festive Opening Splash with spinning orbital gradient halo and pulsing dots.
 */
export function showSplash2027IfNeeded() {
  const host = document.getElementById("siSplashHost");
  if (!host) return;
  if (sessionStorage.getItem("si_splash_shown") === "1") return;
  sessionStorage.setItem("si_splash_shown", "1");

  const logoSrc = getActiveBrandLogoUrl();
  host.innerHTML = `
    <div class="si-splash-2027" id="siSplashOverlay" role="status" aria-label="Social India 2027">
      <div class="si-splash-ambient-glow"></div>
      <div class="si-splash-confetti">
        ${Array.from({ length: 14 }).map((_, i) => {
          const colors = ["#EE1D52", "#FF9933", "#0095F6", "#10B981", "#8B5CF6", "#F59E0B"];
          const angle = (i * (360 / 14)) * (Math.PI / 180);
          const r = 115 + (i % 3) * 24;
          const dx = Math.round(Math.cos(angle) * r);
          const dy = Math.round(Math.sin(angle) * r);
          const sz = i % 3 === 0 ? 9 : 6;
          return `<span class="si-splash-dot" style="--dx:${dx}px;--dy:${dy}px;width:${sz}px;height:${sz}px;background:${colors[i % colors.length]};animation-delay:${(i * 0.08).toFixed(2)}s;"></span>`;
        }).join("")}
      </div>

      <div class="si-splash-center">
        <div class="si-splash-edition-pill">✨ NEW YEAR 2027 EDITION ✨</div>

        <div class="si-splash-halo-box">
          <div class="si-splash-orbital-ring"></div>
          <img src="${logoSrc}" alt="Social India" class="si-splash-logo" />
        </div>

        <div class="si-splash-year">2027</div>
        <div class="si-splash-title">Social India</div>
        <div class="si-splash-tagline">Connect • Share • Earn Bonus in 2027</div>

        <div class="si-brand-dots" aria-hidden="true">
          <span style="background:#EE1D52;"></span>
          <span style="background:#FF9933;"></span>
          <span style="background:#0095F6;"></span>
        </div>
      </div>

      <div class="si-splash-footer">MADE IN INDIA • 1 JAN CREATOR BONUS</div>
    </div>
  `;

  const overlay = document.getElementById("siSplashOverlay");
  const dismiss = () => {
    if (!overlay || overlay.dataset.closing) return;
    overlay.dataset.closing = "1";
    overlay.classList.add("closing");
    setTimeout(() => { host.innerHTML = ""; }, 260);
  };
  overlay?.addEventListener("click", dismiss);
  setTimeout(dismiss, isReducedMotion() ? 250 : 950);
}
