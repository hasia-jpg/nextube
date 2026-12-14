#!/usr/bin/env bash
# Checks that the installed yt-dlp (with Deno) can read one stable public video ("Me at the zoo").
# YouTube often refuses requests from cloud runners; that is reported as a warning, not a failure, because
# it says nothing about yt-dlp itself. Any other error fails.
set -u
URL="${1:-https://www.youtube.com/watch?v=jNQXAC9IWRw}"
echo "yt-dlp $(yt-dlp --version), $(deno --version 2>/dev/null | head -n 1)"
out=$(yt-dlp --ignore-config --skip-download --dump-json --no-warnings --no-playlist --socket-timeout 20 -- "$URL" 2>&1)
code=$?
if [ "$code" -eq 0 ] && echo "$out" | grep -q 'jNQXAC9IWRw'; then
  echo "OK: yt-dlp read the video"
  exit 0
fi
if echo "$out" | grep -qiE "confirm you.re not a bot|sign in to confirm|HTTP Error 429|Too Many Requests"; then
  echo "::warning::YouTube is refusing requests from this runner, so the check is inconclusive."
  exit 0
fi
echo "FAIL: yt-dlp could not read the video (exit $code):"
echo "$out" | tail -n 20
exit 1
