#!/usr/bin/env bash
# Loads scripts/seed-dev-fixtures.sql (labelled, idempotent dev fixtures) into a LOCAL database.
#
# Refuses unless the database is on localhost and either its name ends in _dev or you confirm it
# by name:   LARPSMP_FIXTURES_CONFIRM_DB=larpsmp ./scripts/seed-dev-fixtures.sh
# Take a backup first (./scripts/backup-db.sh pre-fixtures).
set -euo pipefail
# shellcheck source=lib-pg.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib-pg.sh"

if [[ "${HOST}" != "127.0.0.1" && "${HOST}" != "localhost" ]]; then
  echo "REFUSING: fixtures only load into a local database (host is ${HOST})." >&2
  exit 1
fi
CONFIRM="${LARPSMP_FIXTURES_CONFIRM_DB:-}"
if [[ ! "${DB}" =~ _dev$ && "${CONFIRM}" != "${DB}" ]]; then
  echo "REFUSING: '${DB}' does not end in _dev. Re-run with LARPSMP_FIXTURES_CONFIRM_DB=${DB} to confirm." >&2
  exit 1
fi

pg_tool psql "${CONN[@]}" --dbname "${DB}" --no-psqlrc --set ON_ERROR_STOP=1 \
  --set allow_db="${CONFIRM:-__none__}" < "$(dirname "${BASH_SOURCE[0]}")/seed-dev-fixtures.sql"
