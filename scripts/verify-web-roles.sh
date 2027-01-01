#!/usr/bin/env bash
# Builds a scratch database from the migrations only, runs create-web-roles.sh against it with
# scratch role names, then exercises every statement the website's auth and app roles rely on.
# Catches grants that work on a hand-tuned dev database but not on a fresh one. Never touches the
# real database or the real roles. Needs the dev Postgres container (LARPSMP_PG_CONTAINER).
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
C="${LARPSMP_PG_CONTAINER:-larpsmp-postgres}"
ADMIN_USER="${LARPSMP_DB_USER:-larpsmp}"
DB="larpsmp_roles_check"
AUTH=rolescheck_web_auth; APP=rolescheck_web_app; PUB=rolescheck_public_reader
psql_admin() { docker exec -i "${C}" psql -U "${ADMIN_USER}" --no-psqlrc -v ON_ERROR_STOP=1 -q "$@"; }
cleanup() {
  psql_admin -d postgres -c "DROP DATABASE IF EXISTS ${DB}" >/dev/null 2>&1 || true
  for r in "${AUTH}" "${APP}" "${PUB}"; do psql_admin -d postgres -c "DROP ROLE IF EXISTS ${r}" >/dev/null 2>&1 || true; done
}
trap cleanup EXIT
cleanup
psql_admin -d postgres -c "CREATE DATABASE ${DB}"
for f in "${ROOT}"/src/main/resources/db/migrations/V*.sql; do psql_admin -d "${DB}" < "${f}" >/dev/null; done

LARPSMP_POSTGRES_DB="${DB}" LARPSMP_WEB_AUTH_ROLE="${AUTH}" LARPSMP_WEB_APP_ROLE="${APP}" \
LARPSMP_PUBLIC_READER_ROLE="${PUB}" LARPSMP_WEB_AUTH_PASSWORD=scratch-a LARPSMP_WEB_APP_PASSWORD=scratch-b \
LARPSMP_PUBLIC_READER_PASSWORD=scratch-c "${ROOT}/scripts/create-web-roles.sh" >/dev/null

check() { # role, description, sql: must succeed under that role
  if ! psql_admin -d "${DB}" -c "SET ROLE ${1}; ${3}" >/dev/null 2>&1; then echo "FAIL (${1}): ${2}"; FAILED=1; fi
}
refuse() { # role, description, sql: must be refused
  if psql_admin -d "${DB}" -c "SET ROLE ${1}; ${3}" >/dev/null 2>&1; then echo "FAIL (${1}): should be refused: ${2}"; FAILED=1; fi
}
FAILED=0
check "${AUTH}" "read password hash at login"        "SELECT id, username, email_verified, password_hash FROM accounts LIMIT 1"
check "${AUTH}" "resolve admin status"               "SELECT 1 FROM account_plugin_admins LIMIT 1"
check "${AUTH}" "resolve operator status"            "SELECT 1 FROM account_server_operators LIMIT 1"
check "${AUTH}" "read a session"                     "SELECT id, idle_expires_at, mfa_verified_at FROM web_sessions LIMIT 1"
check "${AUTH}" "slide idle expiry and last seen"    "UPDATE web_sessions SET last_seen_at = now(), idle_expires_at = now() WHERE false"
check "${AUTH}" "revoke a session"                   "UPDATE web_sessions SET revoked_at = now(), revoke_reason = 'logout' WHERE false"
check "${AUTH}" "record a login attempt"             "INSERT INTO web_auth_attempts (identifier, ip_hash, success) VALUES ('x', 'y', false)"
check "${APP}"  "read team and wallet data"          "SELECT 1 FROM wallets LIMIT 1; SELECT 1 FROM teams LIMIT 1"
check "${APP}"  "read the platform policy"          "SELECT key, value FROM platform_policy LIMIT 1"
refuse "${APP}" "write the platform policy"          "INSERT INTO platform_policy (key, value) VALUES ('admin.self.money', 'allow')"
check "${PUB}"  "read the public read model"         "SELECT 1 FROM public_team_standings LIMIT 1"
refuse "${AUTH}" "set the MFA time"                  "UPDATE web_sessions SET mfa_verified_at = now() WHERE false"
refuse "${AUTH}" "read the command verifier"         "SELECT command_verifier FROM web_sessions LIMIT 1"
refuse "${APP}"  "read password hashes"              "SELECT password_hash FROM accounts LIMIT 1"
refuse "${PUB}"  "read accounts"                     "SELECT 1 FROM accounts LIMIT 1"
if [[ "${FAILED}" == 0 ]]; then echo "web roles OK on a fresh database"; else exit 1; fi
