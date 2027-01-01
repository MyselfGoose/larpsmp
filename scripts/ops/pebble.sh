#!/usr/bin/env bash
# PebbleHost game server control through the Pterodactyl client API.
# Access comes from ~/.config/larpsmp/pebblehost.env (created by setup-pebblehost.sh); the key is
# passed to curl on stdin, never on the command line, and is never printed.
#
#   pebble.sh status                       power state, CPU, memory, uptime
#   pebble.sh wait <running|offline> [s]   wait for a power state (default 180 s)
#   pebble.sh power <start|stop|restart|kill>
#   pebble.sh cmd '<console command>'      e.g. cmd 'larp serverops'
#   pebble.sh log [lines]                  tail of logs/latest.log (default 80)
#   pebble.sh ls <dir>                     list a directory, e.g. ls /plugins
#   pebble.sh mkdir <parent> <name>
#   pebble.sh mv <dir> <from> <to>         rename/move inside <dir> (<to> may be ../other/name)
#   pebble.sh cp <file> <destination>      copy a file (absolute destination path)
#   pebble.sh rm <dir> <name>...
#   pebble.sh upload <local file> <dir>
#   pebble.sh sha256 <file>                download a file and hash it locally
#   pebble.sh keys <file> <yaml key>...    print only the named keys' lines (refuses secret-looking keys)
set -euo pipefail

ENV_FILE="${PEBBLE_ENV_FILE:-${HOME}/.config/larpsmp/pebblehost.env}"
[[ -f "${ENV_FILE}" ]] || { echo "No ${ENV_FILE}. Run scripts/ops/setup-pebblehost.sh first." >&2; exit 2; }
# shellcheck disable=SC1090
source "${ENV_FILE}"
: "${PEBBLE_PANEL_URL:?}" "${PEBBLE_SERVER_ID:?}" "${PEBBLE_API_KEY:?}"
[[ "${PEBBLE_PANEL_URL}" =~ ^https://[^/]+ ]] || { echo "PEBBLE_PANEL_URL must start with https://" >&2; exit 2; }
BASE="${BASH_REMATCH[0]}/api/client/servers/${PEBBLE_SERVER_ID}"

api() { # api METHOD PATH [json-body]
  local method="$1" path="$2" body="${3:-}"
  local args=(-sS --fail-with-body -X "${method}" -H "Accept: application/json")
  [[ -n "${body}" ]] && args+=(-H "Content-Type: application/json" --data "${body}")
  printf 'header = "Authorization: Bearer %s"\n' "${PEBBLE_API_KEY}" \
    | curl -K - "${args[@]}" "${BASE}${path}"
}
urlenc() { jq -rn --arg v "$1" '$v|@uri'; }

cmd="${1:-status}"; shift || true
case "${cmd}" in
  status)
    api GET /resources | jq -r '.attributes | "state=\(.current_state // .state) cpu=\(.resources.cpu_absolute)% mem=\((.resources.memory_bytes/1048576)|floor)MiB uptime=\((.resources.uptime/1000)|floor)s suspended=\(.is_suspended)"' ;;
  wait)
    want="${1:?state}"; limit="${2:-180}"; t=0
    while :; do
      s=$(api GET /resources | jq -r ".attributes.current_state // .attributes.state")
      [[ "${s}" == "${want}" ]] && { echo "state=${s} after ${t}s"; break; }
      (( t >= limit )) && { echo "timeout: state=${s} after ${t}s" >&2; exit 1; }
      sleep 5; t=$((t + 5))
    done ;;
  power)
    sig="${1:?start|stop|restart|kill}"
    api POST /power "$(jq -cn --arg s "${sig}" '{signal:$s}')" >/dev/null && echo "sent ${sig}" ;;
  cmd)
    api POST /command "$(jq -cn --arg c "${1:?command}" '{command:$c}')" >/dev/null && echo "sent: ${1}" ;;
  log)
    api GET "/files/contents?file=$(urlenc /logs/latest.log)" | tail -n "${1:-80}" ;;
  ls)
    api GET "/files/list?directory=$(urlenc "${1:-/}")" \
      | jq -r '.data[].attributes | "\(if (.mime // .mimetype) == "inode/directory" then "d" else "f" end) \(.size)\t\(.modified // .modified_at)\t\(.name)"' ;;
  mkdir)
    api POST /files/create-folder "$(jq -cn --arg r "${1:?parent}" --arg n "${2:?name}" '{root:$r,name:$n}')" >/dev/null && echo ok ;;
  mv)
    api PUT /files/rename "$(jq -cn --arg r "${1:?dir}" --arg f "${2:?from}" --arg t "${3:?to}" '{root:$r,files:[{from:$f,to:$t}]}')" >/dev/null && echo ok ;;
  cp)
    # PebbleHost's panel requires a destination ("to"); stock Pterodactyl ignores it.
    api POST /files/copy "$(jq -cn --arg l "${1:?file}" --arg t "${2:?destination path}" '{location:$l,to:$t}')" >/dev/null && echo ok ;;
  rm)
    root="${1:?dir}"; shift
    api POST /files/delete "$(jq -cn --arg r "${root}" '{root:$r,files:$ARGS.positional}' --args "$@")" >/dev/null && echo ok ;;
  upload)
    f="${1:?local file}"; dir="${2:?remote dir}"
    url=$(api GET /files/upload | jq -r .attributes.url)
    curl -sS --fail-with-body -F "files=@${f}" "${url}&directory=$(urlenc "${dir}")" >/dev/null && echo "uploaded $(basename "${f}") to ${dir}" ;;
  sha256)
    url=$(api GET "/files/download?file=$(urlenc "${1:?file}")&file_path=$(urlenc "${1}")" | jq -r .attributes.url)
    curl -sS --fail "${url}" | sha256sum | cut -d' ' -f1 ;;
  keys)
    file="${1:?file}"; shift
    for k in "$@"; do
      if [[ "${k,,}" =~ (pass|secret|token|key|jdbc|url|api|user) ]]; then
        echo "refused: ${k} looks like a secret" >&2; exit 1
      fi
    done
    content=$(api GET "/files/contents?file=$(urlenc "${file}")")
    for k in "$@"; do
      printf '%s\n' "${content}" | grep -n -E "^[[:space:]]*${k}:" || echo "${k}: (missing; the plugin default applies)"
    done ;;
  *) sed -n '2,20p' "$0"; exit 2 ;;
esac
