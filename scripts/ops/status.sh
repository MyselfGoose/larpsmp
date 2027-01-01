#!/usr/bin/env bash
# One-shot production health check: website, live plugin heartbeat (through the public API) and,
# when PebbleHost access is set up, the game server's power state and recent log errors.
# Read-only. Database checks beyond the heartbeat go through the Neon connector (see the runbook).
#
#   scripts/ops/status.sh [site origin]      default: $LARPSMP_SITE or https://larpsmp.vercel.app
set -uo pipefail

SITE="${1:-${LARPSMP_SITE:-https://larpsmp.vercel.app}}"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
fail=0
ok()  { printf '  ok    %s\n' "$*"; }
bad() { printf '  FAIL  %s\n' "$*"; fail=1; }

echo "Website (${SITE})"
for path in /healthz / /leaderboards/teams /teams /activity /updates /login; do
  code=$(curl -sS -o /dev/null -w '%{http_code}' --max-time 20 "${SITE}${path}" 2>/dev/null || echo 000)
  [[ "${code}" == 200 ]] && ok "${path} ${code}" || bad "${path} ${code}"
done

echo "Plugin heartbeat (public live API)"
live=$(curl -sS --max-time 20 "${SITE}/api/live" 2>/dev/null || true)
state=$(jq -r '.state // empty' <<<"${live}" 2>/dev/null)
beat=$(jq -r '.beatAt // empty' <<<"${live}" 2>/dev/null)
if [[ -n "${beat}" ]]; then
  age=$(( $(date +%s) - $(date -d "${beat}" +%s) ))
  (( age < 120 )) && ok "state=${state} last beat ${age}s ago" || bad "state=${state} last beat ${age}s ago"
else
  bad "no heartbeat in /api/live (state=${state:-unknown})"
fi

echo "Game server (PebbleHost)"
if [[ -f "${PEBBLE_ENV_FILE:-${HOME}/.config/larpsmp/pebblehost.env}" ]]; then
  s=$("${HERE}/pebble.sh" status 2>&1) && { [[ "${s}" == state=running* ]] && ok "${s}" || bad "${s}"; } || bad "${s}"
  errs=$("${HERE}/pebble.sh" log 400 2>/dev/null | grep -c -E '/(ERROR|SEVERE)\]' || true)
  [[ "${errs}" == 0 ]] && ok "no ERROR/SEVERE in the last 400 log lines" || bad "${errs} ERROR/SEVERE lines in the last 400 log lines (scripts/ops/pebble.sh log 400)"
else
  echo "  skip  no PebbleHost access file (scripts/ops/setup-pebblehost.sh)"
fi

exit "${fail}"
