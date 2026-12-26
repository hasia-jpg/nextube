#!/usr/bin/env bash
# Checks that the installed yt-dlp (with Deno) can read a public video. It tries two videos from Blender's
# official channel and passes when either works, so one removed video does not look like a broken yt-dlp.
# YouTube often refuses requests from cloud runners; that is reported as a warning, not a failure, because
# it says nothing about yt-dlp itself. Any other error fails.
# Usage: scripts/smoke-ytdlp.sh [video id ...]
set -u
[ "$#" -gt 0 ] || set -- aqz-KE-bpKQ eRsGyueVLvQ      # Big Buck Bunny, Sintel
echo "yt-dlp $(yt-dlp --version), $(deno --version 2>/dev/null | head -n 1)"
refused=0
for id in "$@"; do
  out=$(yt-dlp --ignore-config --skip-download --dump-json --no-warnings --no-playlist --socket-timeout 20 \
    -- "https://www.youtube.com/watch?v=$id" 2>&1)
  code=$?
  if [ "$code" -eq 0 ] && grep -qF -- "\"id\": \"$id\"" <<<"$out"; then
    echo "OK: yt-dlp read the video $id"
    exit 0
  fi
  if grep -qiE "confirm you.re not a bot|sign in to confirm|HTTP Error 429|Too Many Requests" <<<"$out"; then
    refused=1
    echo "YouTube refused the request for $id"
  else
    echo "yt-dlp could not read $id (exit $code):"
    tail -n 20 <<<"$out" | cut -c1-500
  fi
done
if [ "$refused" -eq 1 ]; then
  echo "::warning::YouTube is refusing requests from this runner, so the check is inconclusive."
  exit 0
fi
echo "FAIL: yt-dlp could not read any of the test videos"
exit 1
