# Sourced by backup-db.sh / restore-drill.sh. Loads connection settings and defines pg_tool,
# which runs a PostgreSQL client tool with the SERVER's version: inside the dev Docker container
# when it is running (host tools may be newer and emit SQL an older server rejects), otherwise
# the host binary. Connection flags are added by the caller.
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
# Variables already set in the environment win over .env (so a caller can point a script at a scratch DB).
declare -A __larp_preset=()
while IFS='=' read -r __k __v; do
  [[ "${__k}" == LARPSMP_* ]] && __larp_preset["${__k}"]="${__v}"
done < <(env)
if [[ -f "${ROOT}/.env" ]]; then
  # shellcheck disable=SC1091
  set -a; source "${ROOT}/.env"; set +a
fi
for __k in "${!__larp_preset[@]}"; do export "${__k}=${__larp_preset[${__k}]}"; done
unset __k __v

HOST="${LARPSMP_POSTGRES_HOST:-127.0.0.1}"
PORT="${LARPSMP_POSTGRES_PORT:-5433}"
DB="${LARPSMP_POSTGRES_DB:-larpsmp}"
USER_NAME="${LARPSMP_DB_USER:-larpsmp}"
export PGPASSWORD="${LARPSMP_DB_PASSWORD:-larpsmp}"
PG_CONTAINER="${LARPSMP_PG_CONTAINER:-larpsmp-postgres}"

if command -v docker > /dev/null 2>&1 \
    && [[ "$(docker inspect -f '{{.State.Running}}' "${PG_CONTAINER}" 2>/dev/null)" == "true" ]]; then
  PG_MODE=docker
  CONN=(--host 127.0.0.1 --port 5432 --username "${USER_NAME}" --no-password)
else
  PG_MODE=host
  CONN=(--host "${HOST}" --port "${PORT}" --username "${USER_NAME}" --no-password)
fi

pg_tool() {
  local tool="$1"; shift
  if [[ "${PG_MODE}" == docker ]]; then
    docker exec -i -e PGPASSWORD "${PG_CONTAINER}" "${tool}" "$@"
  else
    "${tool}" "$@"
  fi
}
