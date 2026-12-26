#!/usr/bin/env bash
# Starts the backend image, waits until it is healthy, and checks that yt-dlp, ffmpeg, Deno and Tesseract are ready and
# that the API answers. Usage: scripts/smoke-container.sh [image]   (default image: nextube-server)
set -u
IMAGE="${1:-nextube-server}"
NAME="nextube-smoke-$$"
PORT="${SMOKE_PORT:-18080}"

NAME2="nextube-smoke-gate-$$"
PORT2="${SMOKE_PORT2:-18081}"

cleanup() { docker rm -f "$NAME" "$NAME2" >/dev/null 2>&1; }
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
for key in ytDlpReady ffmpegReady denoReady tesseractReady; do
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

# ---- the access code: a second copy of the image, closed with a code ----------------------------------------
docker run -d --init --name "$NAME2" -p "$PORT2:8080" -e NEXTUBE_DOWNLOAD_SECRET=smoke-test-secret-0123456789 \
  -e NEXTUBE_ACCESS_CODE=smoke-access-code-9876 "$IMAGE" >/dev/null || { echo "FAIL: could not start the closed copy"; exit 1; }
echo "Waiting for the closed copy to become healthy..."
for i in $(seq 1 60); do
  if curl -fsS "http://localhost:$PORT2/actuator/health" 2>/dev/null | grep -q '"status":"UP"'; then
    break
  fi
  if [ "$i" -eq 60 ]; then
    echo "FAIL: the closed copy did not become healthy in 120 s. Log:"
    docker logs "$NAME2" | tail -n 50
    exit 1
  fi
  sleep 2
done

SESSION='X-Nextube-Session: 00000000-0000-4000-8000-000000000000'
BASE="http://localhost:$PORT2"

# a call without the code is refused in the documented shape
code=$(curl -s -o /tmp/nextube-smoke-body -w '%{http_code}' -H "$SESSION" "$BASE/api/jobs")
[ "$code" = "401" ] || { echo "FAIL: no access code returned HTTP $code (expected 401)"; fail=1; }
grep -q '"code":"access_required"' /tmp/nextube-smoke-body || { echo "FAIL: 401 body is not access_required"; fail=1; }

# the right code works, a wrong one does not
code=$(curl -s -o /dev/null -w '%{http_code}' -H "$SESSION" -H 'X-Nextube-Access: smoke-access-code-9876' "$BASE/api/jobs")
[ "$code" = "200" ] || { echo "FAIL: right access code returned HTTP $code (expected 200)"; fail=1; }
code=$(curl -s -o /dev/null -w '%{http_code}' -H "$SESSION" -H 'X-Nextube-Access: not-the-code' "$BASE/api/jobs")
[ "$code" = "401" ] || { echo "FAIL: wrong access code returned HTTP $code (expected 401)"; fail=1; }

# the status endpoint needs no code and says whether the one sent is accepted
curl -fsS "$BASE/api/access" | grep -q '"required":true' || { echo "FAIL: /api/access did not report required=true"; fail=1; }
curl -fsS "$BASE/api/access" | grep -q '"granted":false' || { echo "FAIL: /api/access without a code did not report granted=false"; fail=1; }
curl -fsS -H 'X-Nextube-Access: smoke-access-code-9876' "$BASE/api/access" | grep -q '"granted":true' \
  || { echo "FAIL: /api/access with the right code did not report granted=true"; fail=1; }

# the health check stays open, and the open copy reports that no code is needed
curl -fsS "$BASE/actuator/health" | grep -q '"status":"UP"' || { echo "FAIL: health check is not open on the closed copy"; fail=1; }
curl -fsS "http://localhost:$PORT/api/access" | grep -q '"required":false' || { echo "FAIL: the open copy reports required=true"; fail=1; }

[ "$fail" -eq 0 ] && echo "OK: container smoke test passed"
exit "$fail"
