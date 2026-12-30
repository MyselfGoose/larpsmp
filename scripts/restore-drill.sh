#!/usr/bin/env bash
# Restore drill: restores a backup into a throwaway database and compares row counts of the
# money/competition tables with the source. The source database is only read.
#
# Usage: ./scripts/restore-drill.sh [backup.dump]   (default: newest file in backups/)
# Same connection variables as backup-db.sh. The scratch DB (default larpsmp_restore_drill) is
# dropped and recreated; its name must end in _restore_drill so a typo can't hit a real DB.
set -euo pipefail

# shellcheck source=lib-pg.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib-pg.sh"
SCRATCH="${LARPSMP_RESTORE_DRILL_DB:-larpsmp_restore_drill}"

if [[ ! "${SCRATCH}" =~ ^[a-z0-9_]+_restore_drill$ ]]; then
  echo "ERROR: scratch database name must match [a-z0-9_]+_restore_drill." >&2
  exit 1
fi

DUMP="${1:-$(ls -1t "${ROOT}"/backups/*.dump 2>/dev/null | head -n1 || true)}"
if [[ -z "${DUMP}" || ! -f "${DUMP}" ]]; then
  echo "ERROR: no backup given and none found in backups/. Run backup-db.sh first." >&2
  exit 1
fi

psql_on() {
  pg_tool psql "${CONN[@]}" --no-psqlrc --set ON_ERROR_STOP=1 --quiet --tuples-only --no-align --dbname "$1" "${@:2}"
}

echo "Restoring ${DUMP} into ${SCRATCH} ..."
psql_on postgres -c "DROP DATABASE IF EXISTS ${SCRATCH}"
psql_on postgres -c "CREATE DATABASE ${SCRATCH}"
pg_tool pg_restore "${CONN[@]}" --dbname "${SCRATCH}" --no-owner --exit-on-error < "${DUMP}"

TABLES=(accounts wallets wallet_transactions economy_settlements teams team_memberships
        combat_kills schema_migrations)
COUNTS_SQL=""
for t in "${TABLES[@]}"; do
  COUNTS_SQL+="SELECT '${t}', COUNT(*) FROM ${t} UNION ALL "
done
COUNTS_SQL+="SELECT 'wallet_balance_sum', COALESCE(SUM(balance),0) FROM wallets"

SOURCE="$(psql_on "${DB}" -c "${COUNTS_SQL}")"
RESTORED="$(psql_on "${SCRATCH}" -c "${COUNTS_SQL}")"

status=0
if [[ "${SOURCE}" == "${RESTORED}" ]]; then
  echo "OK: restored copy matches the source:"
else
  echo "MISMATCH (expected if the source changed since the dump):" >&2
  diff <(echo "${SOURCE}") <(echo "${RESTORED}") >&2 || true
  status=2
fi
echo "${RESTORED}" | sed 's/|/: /'

if [[ "${KEEP_RESTORE_DRILL_DB:-0}" != "1" ]]; then
  psql_on postgres -c "DROP DATABASE ${SCRATCH}"
fi
exit "${status}"
