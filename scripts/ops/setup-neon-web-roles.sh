#!/usr/bin/env bash
# Creates or updates the three website database roles on the production Neon database and writes
# the website's secret environment variables to a chmod-600 file for pasting into Vercel.
# Run it yourself in a terminal, AFTER the new plugin has migrated the database (V033).
#
# You paste the neondb_owner connection string at a hidden prompt (Neon console -> Connect ->
# role neondb_owner, branch production, connection pooling OFF). Three new random role passwords
# and IP_HASH_SECRET are generated here; nothing is printed and the repo's .env is not used.
#
# Default: generates NEW passwords (first setup, or a deliberate rotation). From the moment the roles
# are updated until the new file is pasted into Vercel AND a production redeploy finishes, the live
# site cannot reach the database.
#
# --regrant: re-applies the grants (after a migration) keeping the passwords in the existing file,
# so nothing in Vercel changes and the site stays up.
set -euo pipefail

MODE="${1:-new}"
[[ "${MODE}" == new || "${MODE}" == --regrant ]] || { echo "usage: $0 [--regrant]" >&2; exit 2; }

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT_DIR="${HOME}/.config/larpsmp"
OUT="${OUT_DIR}/vercel-web.env"
mkdir -p "${OUT_DIR}"; chmod 700 "${OUT_DIR}"

read -r -s -p "neondb_owner connection string (input hidden): " url
echo
parsed=$(python3 -I - "${url}" <<'PY'
import sys, urllib.parse as u
p = u.urlsplit(sys.argv[1])
if p.scheme not in ("postgres", "postgresql") or not p.hostname or not p.password:
    sys.exit("not a postgresql://user:password@host/db URL")
db = p.path.lstrip("/") or "neondb"
print("\t".join([p.hostname, str(p.port or 5432), db, u.unquote(p.username), u.unquote(p.password)]))
PY
) || { echo "ERROR: could not parse that connection string." >&2; exit 1; }
IFS=$'\t' read -r host port db user pass <<<"${parsed}"
[[ "${host}" == *.neon.tech ]] || { echo "ERROR: ${host} is not a Neon host; refusing." >&2; exit 1; }
[[ "${host}" != *-pooler.* ]] || { echo "ERROR: use the direct (non-pooler) connection string." >&2; exit 1; }
first="${host%%.*}"; rest="${host#*.}"
pooler="${first}-pooler.${rest}"

if [[ "${MODE}" == --regrant ]]; then
  [[ -f "${OUT}" ]] || { echo "ERROR: ${OUT} not found; run without --regrant to create it." >&2; exit 1; }
  pw_of() { sed -n "s|^$1=postgresql://[^:]*:\([^@]*\)@.*|\1|p" "${OUT}"; }
  reader_pw=$(pw_of DATABASE_URL); auth_pw=$(pw_of AUTH_DATABASE_URL); app_pw=$(pw_of APP_DATABASE_URL)
  ip_secret=$(sed -n 's/^IP_HASH_SECRET=//p' "${OUT}")
  [[ -n "${reader_pw}" && -n "${auth_pw}" && -n "${app_pw}" && -n "${ip_secret}" ]] \
    || { echo "ERROR: could not read all values from ${OUT}." >&2; exit 1; }
else
  gen() { openssl rand -hex 24; }
  reader_pw=$(gen); auth_pw=$(gen); app_pw=$(gen); ip_secret=$(openssl rand -hex 32)
fi

echo "Creating roles on ${host} / ${db} ..."
PGSSLMODE=require \
LARPSMP_POSTGRES_HOST="${host}" LARPSMP_POSTGRES_PORT="${port}" LARPSMP_POSTGRES_DB="${db}" \
LARPSMP_DB_USER="${user}" LARPSMP_DB_PASSWORD="${pass}" \
LARPSMP_PUBLIC_READER_PASSWORD="${reader_pw}" LARPSMP_WEB_AUTH_PASSWORD="${auth_pw}" \
LARPSMP_WEB_APP_PASSWORD="${app_pw}" \
  "${SCRIPT_DIR}/../create-web-roles.sh"

if [[ "${MODE}" == --regrant ]]; then
  echo "Done. Grants re-applied with the existing passwords; nothing to change in Vercel."
  exit 0
fi
( umask 077
  cat > "${OUT}" <<EOF
DATABASE_URL=postgresql://larpsmp_public_reader:${reader_pw}@${pooler}/${db}?sslmode=verify-full
AUTH_DATABASE_URL=postgresql://larpsmp_web_auth:${auth_pw}@${pooler}/${db}?sslmode=verify-full
APP_DATABASE_URL=postgresql://larpsmp_web_app:${app_pw}@${pooler}/${db}?sslmode=verify-full
IP_HASH_SECRET=${ip_secret}
EOF
)
chmod 600 "${OUT}"
echo "Done. Roles created. Vercel values written to ${OUT} (mode 600)."
echo "Next: Vercel -> larpsmp -> Settings -> Environment Variables -> paste that file's contents,"
echo "environment Production, type Secret, Save. Then REDEPLOY production (Deployments -> latest -> Redeploy):"
echo "the site cannot reach the database until the redeploy with the new values is live."
