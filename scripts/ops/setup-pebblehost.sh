#!/usr/bin/env bash
# One-time: stores PebbleHost (Pterodactyl client API) access for scripts/ops/pebble.sh.
# Run it yourself in a terminal: the API key is typed at a hidden prompt, written to a
# chmod-600 file outside the repo, and never printed. Safe to re-run (it overwrites the file).
set -euo pipefail

DIR="${HOME}/.config/larpsmp"
FILE="${DIR}/pebblehost.env"
mkdir -p "${DIR}"
chmod 700 "${DIR}"

echo "Open your server in the PebbleHost game panel and look at the browser address bar:"
echo "  https://<panel host>/server/<server id>"
read -r -p "Panel address (e.g. https://panel.example.com, or paste the whole server URL): " panel
# Keep only scheme://host; if a /server/<id> URL was pasted, take the id from it.
if [[ "${panel}" =~ ^(https://[^/]+)(/server/([A-Za-z0-9-]+))? ]]; then
  pasted_id="${BASH_REMATCH[3]}"; panel="${BASH_REMATCH[1]}"
fi
read -r -p "Server id (the part after /server/)${pasted_id:+ [${pasted_id}]}: " server
server="${server:-${pasted_id:-}}"
read -r -s -p "Client API key (starts with ptlc_, input hidden): " key
echo

[[ "${panel}" == https://* ]] || { echo "ERROR: the panel address must start with https://" >&2; exit 1; }
[[ "${server}" =~ ^[A-Za-z0-9-]+$ ]] || { echo "ERROR: the server id looks wrong" >&2; exit 1; }
[[ -n "${key}" ]] || { echo "ERROR: no key entered" >&2; exit 1; }

( umask 077
  printf 'PEBBLE_PANEL_URL=%s\nPEBBLE_SERVER_ID=%s\nPEBBLE_API_KEY=%s\n' "${panel}" "${server}" "${key}" > "${FILE}" )
chmod 600 "${FILE}"
echo "Saved to ${FILE} (mode 600)."

# A 200 alone proves nothing (the panel serves its web page for unknown paths): require the API's JSON.
state=$(printf 'header = "Authorization: Bearer %s"\n' "${key}" \
  | curl -K - -sS -H "Accept: application/json" "${panel}/api/client/servers/${server}/resources" 2>/dev/null \
  | jq -r '.attributes.current_state // .attributes.state // empty' 2>/dev/null || true)
if [[ -n "${state}" ]]; then
  echo "Connection test: OK (server power state: ${state})."
else
  echo "Connection test FAILED: the API did not return this server's state. Check the address, server id and key, then re-run." >&2
  exit 1
fi
