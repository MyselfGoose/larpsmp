#!/usr/bin/env bash
# Creates or updates the three website database roles on the production Neon database and writes
# the website's secret environment variables to a chmod-600 file for pasting into Vercel.
# Run it yourself in a terminal, AFTER the new plugin has migrated the database (V033).
#
# You paste the neondb_owner connection string at a hidden prompt (Neon console -> Connect ->
# role neondb_owner, branch production, connection pooling OFF). Three new random role passwords
# and IP_HASH_SECRET are generated here; nothing is printed and the repo's .env is not used.
#
# Re-running rotates the three passwords: paste the new file into Vercel again and redeploy.
set -euo pipefail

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

gen() { openssl rand -hex 24; }
reader_pw=$(gen); auth_pw=$(gen); app_pw=$(gen); ip_secret=$(openssl rand -hex 32)

echo "Creating roles on ${host} / ${db} ..."
PGSSLMODE=require \
LARPSMP_POSTGRES_HOST="${host}" LARPSMP_POSTGRES_PORT="${port}" LARPSMP_POSTGRES_DB="${db}" \
LARPSMP_DB_USER="${user}" LARPSMP_DB_PASSWORD="${pass}" \
LARPSMP_PUBLIC_READER_PASSWORD="${reader_pw}" LARPSMP_WEB_AUTH_PASSWORD="${auth_pw}" \
LARPSMP_WEB_APP_PASSWORD="${app_pw}" \
  "${SCRIPT_DIR}/../create-web-roles.sh"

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
echo "environment Production, mark them Sensitive, Save. Then tell Claude."
