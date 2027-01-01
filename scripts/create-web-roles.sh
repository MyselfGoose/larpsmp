#!/usr/bin/env bash
# Creates / updates the two web application PostgreSQL roles and the existing public reader.
#
# Roles:
#   larpsmp_web_auth  — login/session resolution only: reads password hashes, manages sessions
#   larpsmp_web_app   — authenticated reads and command insertion: never sees hashes or verifiers
#   larpsmp_public_reader — public views only (unchanged from create-public-reader.sh)
#
# Usage:
#   LARPSMP_WEB_AUTH_PASSWORD='...' LARPSMP_WEB_APP_PASSWORD='...' \
#   LARPSMP_PUBLIC_READER_PASSWORD='...' ./scripts/create-web-roles.sh
#
# Connection settings come from .env (sourced if present) or environment.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# Source lib-pg.sh for connection helpers
source "${SCRIPT_DIR}/lib-pg.sh"

WEB_AUTH_ROLE="${LARPSMP_WEB_AUTH_ROLE:-larpsmp_web_auth}"
WEB_APP_ROLE="${LARPSMP_WEB_APP_ROLE:-larpsmp_web_app}"
PUBLIC_READER_ROLE="${LARPSMP_PUBLIC_READER_ROLE:-larpsmp_public_reader}"

WEB_AUTH_PASSWORD="${LARPSMP_WEB_AUTH_PASSWORD:-}"
WEB_APP_PASSWORD="${LARPSMP_WEB_APP_PASSWORD:-}"
PUBLIC_READER_PASSWORD="${LARPSMP_PUBLIC_READER_PASSWORD:-}"

if [[ -z "${WEB_AUTH_PASSWORD}" || -z "${WEB_APP_PASSWORD}" || -z "${PUBLIC_READER_PASSWORD}" ]]; then
  echo "ERROR: set LARPSMP_WEB_AUTH_PASSWORD, LARPSMP_WEB_APP_PASSWORD and LARPSMP_PUBLIC_READER_PASSWORD." >&2
  exit 1
fi

run_sql() {
  PGPASSWORD="${PGPASSWORD}" psql \
    --host "${HOST}" --port "${PORT}" --username "${USER_NAME}" --dbname "${DB}" \
    --no-psqlrc --set ON_ERROR_STOP=1 --quiet "$@"
}

create_role() {
  local role_name="$1" role_password="$2"
  run_sql --set role="${role_name}" --set pw="${role_password}" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN', :'role')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'role')
\gexec
SELECT format('ALTER ROLE %I LOGIN PASSWORD %L', :'role', :'pw')
\gexec
SQL
  run_sql --set role="${role_name}" <<SQL
GRANT CONNECT ON DATABASE "${DB}" TO :"role";
GRANT USAGE ON SCHEMA public TO :"role";
SQL
}

echo "Creating/updating roles on ${HOST}:${PORT}/${DB} ..."

# --- larpsmp_web_auth: login and session management ---
create_role "${WEB_AUTH_ROLE}" "${WEB_AUTH_PASSWORD}"
run_sql --set role="${WEB_AUTH_ROLE}" <<SQL
-- Column-scoped SELECT on accounts: only what login needs, never the full row.
REVOKE ALL ON TABLE accounts FROM :"role";
GRANT SELECT (id, username, email, email_verified, password_hash) ON TABLE accounts TO :"role";

-- web_sessions: INSERT on explicit columns (never mfa_verified_at or step_up_at),
-- SELECT excluding command_verifier, UPDATE only touchable columns.
REVOKE ALL ON TABLE web_sessions FROM :"role";
GRANT INSERT (account_id, token_hash, command_verifier, idle_expires_at, absolute_expires_at, ua_summary, ip_hash)
    ON TABLE web_sessions TO :"role";
GRANT SELECT (id, account_id, token_hash, created_at, last_seen_at, idle_expires_at,
    absolute_expires_at, mfa_verified_at, step_up_at, revoked_at, revoke_reason, ua_summary, ip_hash)
    ON TABLE web_sessions TO :"role";
GRANT UPDATE (last_seen_at, idle_expires_at, revoked_at, revoke_reason)
    ON TABLE web_sessions TO :"role";

-- Session resolution and login decide admin / operator status (session TTLs differ for admins).
GRANT SELECT ON TABLE account_plugin_admins, account_server_operators TO :"role";

-- Rate limiting
REVOKE ALL ON TABLE web_auth_attempts FROM :"role";
GRANT SELECT, INSERT, DELETE ON TABLE web_auth_attempts TO :"role";
SQL
echo "  ${WEB_AUTH_ROLE}: accounts(columns), web_sessions(restricted), web_auth_attempts, admin/operator flags"

# --- larpsmp_web_app: authenticated reads and command insert ---
create_role "${WEB_APP_ROLE}" "${WEB_APP_PASSWORD}"
run_sql --set role="${WEB_APP_ROLE}" <<SQL
-- Public views (same as the public reader)
GRANT SELECT ON TABLE public_team_standings TO :"role";
GRANT SELECT ON TABLE public_player_standings TO :"role";
GRANT SELECT ON TABLE public_kill_standings TO :"role";
GRANT SELECT ON TABLE public_team_roster TO :"role";
GRANT SELECT ON TABLE public_capture_history TO :"role";
GRANT SELECT ON TABLE public_ace_hunt_results TO :"role";
GRANT SELECT ON TABLE public_gladiator_results TO :"role";
GRANT SELECT ON TABLE public_auction_lots TO :"role";
GRANT SELECT ON TABLE public_recent_activity TO :"role";
GRANT SELECT ON TABLE public_finale_live TO :"role";
GRANT SELECT ON TABLE public_competitors TO :"role";
GRANT SELECT ON TABLE public_live TO :"role";
GRANT SELECT ON TABLE public_schedule TO :"role";
GRANT SELECT ON TABLE public_wealth_history TO :"role";
GRANT SELECT ON TABLE public_results TO :"role";

-- Column-scoped reads on game tables for the authenticated DAL (no hashes, no verifiers).
GRANT SELECT (id, username, email_verified, created_at, updated_at, last_login_at) ON TABLE accounts TO :"role";
GRANT SELECT ON TABLE account_participation TO :"role";
GRANT SELECT ON TABLE team_memberships TO :"role";
GRANT SELECT ON TABLE teams TO :"role";
GRANT SELECT ON TABLE account_plugin_admins TO :"role";
GRANT SELECT ON TABLE account_server_operators TO :"role";
GRANT SELECT ON TABLE wallet_transactions TO :"role";
GRANT SELECT ON TABLE wallets TO :"role";
GRANT SELECT ON TABLE economy_settings TO :"role";
GRANT SELECT ON TABLE hidden_balance_accounts TO :"role";
GRANT SELECT ON TABLE platform_policy TO :"role";
GRANT SELECT ON TABLE combat_kills TO :"role";
GRANT SELECT ON TABLE economy_kill_money_player_overrides TO :"role";
GRANT SELECT ON TABLE economy_kill_money_events TO :"role";
GRANT SELECT ON TABLE competitor_tiers TO :"role";
GRANT SELECT ON TABLE account_minecraft_identities TO :"role";
GRANT SELECT ON TABLE auction_representatives TO :"role";
GRANT SELECT ON TABLE auction_sessions TO :"role";

-- web_sessions: read-only for session validation (no token_hash needed here, but useful for
-- listing the user's own sessions; command_verifier is excluded).
GRANT SELECT (id, account_id, created_at, last_seen_at, idle_expires_at,
    absolute_expires_at, mfa_verified_at, step_up_at, revoked_at, revoke_reason, ua_summary, ip_hash)
    ON TABLE web_sessions TO :"role";

-- web_commands: INSERT on explicit column list (web cannot set status, timestamps or results),
-- SELECT on everything except session_proof and secret_payload, UPDATE only cancel_requested_at.
GRANT INSERT (idempotency_key, type, version, payload, payload_hash, secret_payload, session_proof,
    actor_account_id, actor_session_id, reason, preconditions, requested_ttl_seconds)
    ON TABLE web_commands TO :"role";
GRANT SELECT (id, idempotency_key, type, version, payload, payload_hash,
    actor_account_id, actor_session_id, reason, preconditions, requested_ttl_seconds,
    submitted_at, cancel_requested_at, status, claimed_by, claimed_at, lease_until,
    dispatched_at, finished_at, result, error_code, error_detail)
    ON TABLE web_commands TO :"role";
GRANT UPDATE (cancel_requested_at)
    ON TABLE web_commands TO :"role";

-- Plugin heartbeat: read-only for ops status page.
GRANT SELECT ON TABLE plugin_heartbeat TO :"role";

-- Admin audit: read-only for ops audit page.
GRANT SELECT ON TABLE admin_audit_events TO :"role";

-- Intel reveals: read-only for break-glass checks.
GRANT SELECT ON TABLE intel_reveals TO :"role";

-- Private views from V028.
GRANT SELECT ON TABLE private_audit TO :"role";
GRANT SELECT ON TABLE private_accounts TO :"role";

-- V029: competition lifecycle.
GRANT SELECT ON TABLE standings_snapshots TO :"role";
GRANT SELECT ON TABLE player_balance_snapshots TO :"role";
GRANT SELECT ON TABLE competition_schedule TO :"role";
GRANT SELECT ON TABLE competition_state TO :"role";
GRANT SELECT ON TABLE competition_results TO :"role";
SQL
echo "  ${WEB_APP_ROLE}: public views, game tables(columns), web_sessions(read)"

# --- larpsmp_public_reader: unchanged from before ---
create_role "${PUBLIC_READER_ROLE}" "${PUBLIC_READER_PASSWORD}"

PUBLIC_VIEWS=(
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

GRANTS=""
for view in "${PUBLIC_VIEWS[@]}"; do
  GRANTS+="GRANT SELECT ON TABLE ${view} TO :\"role\";"$'\n'
done
run_sql --set role="${PUBLIC_READER_ROLE}" <<SQL
${GRANTS}
SQL
echo "  ${PUBLIC_READER_ROLE}: ${#PUBLIC_VIEWS[@]} public views"

echo "Done. All three web roles configured."
