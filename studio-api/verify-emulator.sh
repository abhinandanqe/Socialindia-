#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
# Use only a temporary loopback emulator, with a dedicated demo project.
: "${FIRESTORE_EMULATOR_JAR:?Set FIRESTORE_EMULATOR_JAR to Firestore Emulator 1.19.8}"
echo "9d43599ed6151199e8d604dc87fac51218e49e5f3a48519b1ae560bbe5e3382d  $FIRESTORE_EMULATOR_JAR" | sha256sum -c -
export FIRESTORE_EMULATOR_HOST=127.0.0.1:8927
unset GOOGLE_APPLICATION_CREDENTIALS FIREBASE_CONFIG FIREBASE_AUTH_EMULATOR_HOST
export GOOGLE_CLOUD_PROJECT=demo-studio175
node node_modules/typescript/bin/tsc --noEmit
if (echo > /dev/tcp/127.0.0.1/8927) 2>/dev/null; then
  echo "Port 8927 is already occupied" >&2
  exit 1
fi
java -Xmx384m -XX:ActiveProcessorCount=2 -jar "$FIRESTORE_EMULATOR_JAR" --host 127.0.0.1 --port 8927 \
  --project_id "$GOOGLE_CLOUD_PROJECT" --single_project_mode --rules ../firestore.advanced.rules >studio-emulator.log 2>&1 &
emulator=$!
trap 'kill "$emulator" 2>/dev/null || true' EXIT
for attempt in {1..40}; do
  kill -0 "$emulator"
  if curl --silent --fail http://127.0.0.1:8927/ >/dev/null; then
    npm test
    exit 0
  fi
  sleep 1
done
echo 'Emulator did not start. Check studio-emulator.log.' >&2
exit 1
