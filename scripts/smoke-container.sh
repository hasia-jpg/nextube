#!/usr/bin/env bash
# Starts the backend image, waits until it is healthy, and checks that yt-dlp, ffmpeg and Deno are ready and
# that the API answers. Usage: scripts/smoke-container.sh [image]   (default image: nextube-server)
set -u
IMAGE="${1:-nextube-server}"
NAME="nextube-smoke-$$"
PORT="${SMOKE_PORT:-18080}"

cleanup() { docker rm -f "$NAME" >/dev/null 2>&1; }
trap cleanup EXIT

docker run -d --init --name "$NAME" -p "$PORT:8080" -e NEXTUBE_DOWNLOAD_SECRET=smoke-test-secret-0123456789 "$IMAGE" >/dev/null || exit 1

echo "Waiting for the server to become healthy..."
for i in $(seq 1 60); do
  if curl -fsS "http://localhost:$PORT/actuator/health" 2>/dev/null | grep -q '"status":"UP"'; then
    break
  fi
  if [ "$i" -eq 60 ]; then
    echo "FAIL: the server did not become healthy in 120 s. Log:"
    docker logs "$NAME" | tail -n 50
    exit 1
  fi
  sleep 2
done

fail=0
status=$(curl -fsS "http://localhost:$PORT/api/system/status") || { echo "FAIL: /api/system/status did not answer"; exit 1; }
echo "status: $status"
for key in ytDlpReady ffmpegReady denoReady; do
  if ! echo "$status" | grep -q "\"$key\":true"; then
    echo "FAIL: $key is not true"
    fail=1
  fi
done

# The API must refuse a request without a session id, with the documented error shape.
code=$(curl -s -o /tmp/nextube-smoke-body -w '%{http_code}' "http://localhost:$PORT/api/jobs")
if [ "$code" != "400" ] && [ "$code" != "401" ]; then
  echo "FAIL: GET /api/jobs without a session returned HTTP $code (expected 400)"
  fail=1
fi
grep -q '"code"' /tmp/nextube-smoke-body || { echo "FAIL: error body has no \"code\""; fail=1; }

# A session can ask about its cookies; nothing is stored yet.
if ! curl -fsS -H 'X-Nextube-Session: 00000000-0000-4000-8000-000000000000' "http://localhost:$PORT/api/cookies" | grep -q '"present":false'; then
  echo "FAIL: /api/cookies did not report present=false"
  fail=1
fi

[ "$fail" -eq 0 ] && echo "OK: container smoke test passed"
exit "$fail"
