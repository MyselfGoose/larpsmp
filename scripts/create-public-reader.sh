#!/usr/bin/env bash
# Creates / updates the read-only PostgreSQL role the public website uses.
#
# The role (default name: larpsmp_public_reader) may SELECT ONLY the public_* views created by
# migration V019 — never base tables, so emails, password hashes, and email challenges stay
# unreachable. Safe to run repeatedly (idempotent).
#
# Usage:
#   LARPSMP_PUBLIC_READER_PASSWORD='choose-a-strong-password' ./scripts/create-public-reader.sh
#
# Connection settings come from the environment (project-root .env is sourced if present),
# using the SAME admin/owner credentials the plugin uses to run migrations:
#   LARPSMP_POSTGRES_HOST (default 127.0.0.1)
#   LARPSMP_POSTGRES_PORT (default 5433)
#   LARPSMP_POSTGRES_DB   (default larpsmp)
#   LARPSMP_DB_USER       (default larpsmp)   owner / superuser used to GRANT
#   LARPSMP_DB_PASSWORD   (default larpsmp)
#   LARPSMP_PUBLIC_READER_ROLE     (default larpsmp_public_reader)
#   LARPSMP_PUBLIC_READER_PASSWORD (REQUIRED)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ENV_FILE="${SCRIPT_DIR}/../.env"
if [[ -f "${ENV_FILE}" ]]; then
  # shellcheck disable=SC1090
  set -a; source "${ENV_FILE}"; set +a
fi

HOST="${LARPSMP_POSTGRES_HOST:-127.0.0.1}"
PORT="${LARPSMP_POSTGRES_PORT:-5433}"
DB="${LARPSMP_POSTGRES_DB:-larpsmp}"
ADMIN_USER="${LARPSMP_DB_USER:-larpsmp}"
ADMIN_PASSWORD="${LARPSMP_DB_PASSWORD:-larpsmp}"
ROLE="${LARPSMP_PUBLIC_READER_ROLE:-larpsmp_public_reader}"
READER_PASSWORD="${LARPSMP_PUBLIC_READER_PASSWORD:-}"

if [[ -z "${READER_PASSWORD}" ]]; then
  echo "ERROR: set LARPSMP_PUBLIC_READER_PASSWORD to the reader role's password." >&2
  exit 1
fi

# The list of views the reader may read. Keep in sync with V019, V025 (finale) and V026 (competitors).
VIEWS=(
  public_team_standings
  public_player_standings
  public_kill_standings
  public_team_roster
  public_capture_history
  public_ace_hunt_results
  public_gladiator_results
  public_auction_lots
  public_recent_activity
  public_finale_live
  public_competitors
  public_live
  public_schedule
  public_wealth_history
  public_results
)

run_sql() {
  PGPASSWORD="${ADMIN_PASSWORD}" psql \
    --host "${HOST}" --port "${PORT}" --username "${ADMIN_USER}" --dbname "${DB}" \
    --no-psqlrc --set ON_ERROR_STOP=1 --quiet "$@"
}

echo "Creating/updating role '${ROLE}' on ${HOST}:${PORT}/${DB} ..."

# Create the login role if missing, then always set its password. psql substitutes :'role'
# and :'pw' as string literals, and format(%I,%L) does the SQL-safe identifier/literal quoting;
# this avoids a dollar-quoted DO block (psql does not interpolate :vars inside $$...$$).
run_sql \
  --set role="${ROLE}" \
  --set pw="${READER_PASSWORD}" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN', :'role')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'role')
\gexec
SELECT format('ALTER ROLE %I LOGIN PASSWORD %L', :'role', :'pw')
\gexec
SQL

# Baseline grants. CONNECT + schema USAGE are required to resolve the views.
run_sql --set role="${ROLE}" <<SQL
GRANT CONNECT ON DATABASE "${DB}" TO :"role";
GRANT USAGE ON SCHEMA public TO :"role";
SQL

# Grant SELECT only on the public_* views. No base-table access is ever granted.
# View names are fixed constants (safe as identifiers); the role is interpolated via :"role".
GRANTS=""
for view in "${VIEWS[@]}"; do
  GRANTS+="GRANT SELECT ON TABLE ${view} TO :\"role\";"$'\n'
done
run_sql --set role="${ROLE}" <<SQL
${GRANTS}
SQL

echo "Done. '${ROLE}' can SELECT ${#VIEWS[@]} public views and nothing else."
echo "Point the website's reader connection at a URL authenticating as '${ROLE}'."
