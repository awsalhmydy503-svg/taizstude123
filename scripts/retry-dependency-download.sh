#!/usr/bin/env bash
# Retry only explicit upstream HTTP 429 responses, respecting a bounded cooldown.
set -euo pipefail
log="$(mktemp)"
trap 'rm -f "$log"' EXIT
for attempt in 1 2 3; do
  set +e
  "$@" 2>&1 | tee "$log"
  code=${PIPESTATUS[0]}
  set -e
  if [[ "$code" == 0 ]]; then exit 0; fi
  if [[ "$attempt" == 3 ]] || ! grep -Eiq '429.*Too Many Requests|Too Many Requests.*429|status code[: ]+429' "$log"; then
    exit "$code"
  fi
  delay=$((attempt * 90))
  echo "Dependency repository rate-limited the build. Waiting ${delay}s before bounded retry."
  sleep "$delay"
done
