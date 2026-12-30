#!/usr/bin/env bash
# Takes a consistent pg_dump (custom format) of the LarpSMP database into backups/.
# Run before every migration against real data and on the event-day schedule.
#
# Usage: ./scripts/backup-db.sh [label]
#   -> backups/<db>-<UTC timestamp>[-label].dump  (mode 0600; backups/ is gitignored)
#
# Connection settings use the same variables (and .env) as create-public-reader.sh:
#   LARPSMP_POSTGRES_HOST/PORT/DB, LARPSMP_DB_USER/PASSWORD. Nothing is printed except the path.
set -euo pipefail

# shellcheck source=lib-pg.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib-pg.sh"

LABEL="${1:-}"
if [[ -n "${LABEL}" && ! "${LABEL}" =~ ^[A-Za-z0-9_-]+$ ]]; then
  echo "ERROR: label may contain only letters, digits, '_' and '-'." >&2
  exit 1
fi

OUT_DIR="${LARPSMP_BACKUP_DIR:-${ROOT}/backups}"
mkdir -p "${OUT_DIR}"
chmod 700 "${OUT_DIR}"
STAMP="$(date -u +%Y%m%dT%H%M%SZ)"
OUT="${OUT_DIR}/${DB}-${STAMP}${LABEL:+-${LABEL}}.dump"

umask 077
TMP="${OUT}.partial"
pg_tool pg_dump "${CONN[@]}" --dbname "${DB}" --format=custom > "${TMP}"
# A dump is only kept if pg_restore can read its table of contents.
pg_tool pg_restore --list < "${TMP}" > /dev/null
mv "${TMP}" "${OUT}"
echo "${OUT} (pg tools: ${PG_MODE})"
