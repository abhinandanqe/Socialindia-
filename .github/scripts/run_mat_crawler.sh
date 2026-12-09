#!/usr/bin/env bash
set -uo pipefail

PERSONA_NAME="${PERSONA:-malik}"
FONT_SCALE_VAL="${FONT_SCALE:-1.0}"
THEME_VAL="${THEME:-light}"
CONTRAST_VAL="${INCREASE_CONTRAST:-false}"

adb wait-for-device
pip install -q pillow
adb install -r -g SocialIndia-test.apk || adb install -r SocialIndia-test.apk

adb shell settings put system font_scale "$FONT_SCALE_VAL"
if [ "$THEME_VAL" = "dark" ]; then
  adb shell cmd uimode night yes || true
else
  adb shell cmd uimode night no || true
fi
if [ "$CONTRAST_VAL" = "true" ]; then
  adb shell settings put secure high_text_contrast_enabled 1 || true
fi
adb emu geo fix 77.2090 28.6139 >/dev/null 2>&1 || true
adb logcat -c

OUT_DIR="$PWD/mat-results/$PERSONA_NAME"
mkdir -p "$OUT_DIR"
cd mobile-agent-testers
ECR_REAL_ADB="$(command -v adb)"
export ECR_REAL_ADB
export PERSONA="$PERSONA_NAME"

PATH="$PWD/scripts/android/shim:$PATH" python3 scripts/android/crawl.py "$OUT_DIR" \
  --app-id com.socialindia \
  --persona "$PERSONA_NAME" \
  --taps 70 \
  --minutes 10 || true

python3 - <<'PY' "$OUT_DIR" > "$OUT_DIR/a11y_summary.txt"
import sys, re, subprocess, xml.etree.ElementTree as ET
from pathlib import Path
sys.path.insert(0, str(Path("scripts").resolve()))
import a11y
dpi_out = subprocess.check_output(["adb", "shell", "wm", "density"], text=True, errors="replace")
dpi = int((re.findall(r"\d+", dpi_out) or ["420"])[-1])
sz_out = subprocess.check_output(["adb", "shell", "wm", "size"], text=True, errors="replace")
wh = re.findall(r"(\d+)x(\d+)", sz_out)
w, h = (int(wh[-1][0]), int(wh[-1][1])) if wh else (1080, 2400)
out_dir = Path(sys.argv[1])
xmls = sorted(out_dir.glob("map-*/*.xml"))
print(f"Audited {len(xmls)} XML UI trees (screen={w}x{h}, density={dpi}dpi)")
for x in xmls:
    txt = x.read_text(encoding="utf-8", errors="replace")
    if "<" not in txt:
        continue
    root = ET.fromstring(txt[txt.find("<"):])
    res = a11y.android(root, dpi, w, h)
    if res:
        print(f"[{x.parent.name}/{x.name}] {res}")
PY

adb logcat -d -b crash > "$OUT_DIR/logcat_crash.txt" 2>&1 || true
adb logcat -d AndroidRuntime:E FATAL:E System.err:W "*:S" | tail -n 150 > "$OUT_DIR/logcat_errors.txt" 2>&1 || true

echo "===== REPORT ($PERSONA_NAME) ====="
cat "$OUT_DIR/report.md" || true
echo "===== FINDINGS JSON ====="
cat "$OUT_DIR/findings.json" || true
echo "===== A11Y AUDIT ====="
cat "$OUT_DIR/a11y_summary.txt" || true
echo "===== CRASH LOGS ====="
cat "$OUT_DIR/logcat_crash.txt" || true
echo "===== RUNTIME ERRORS ====="
cat "$OUT_DIR/logcat_errors.txt" || true
