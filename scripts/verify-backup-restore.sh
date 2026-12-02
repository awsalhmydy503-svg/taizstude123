#!/usr/bin/env bash
set -euo pipefail
umask 077
: "${TAIZ_BACKUP_KEY_FILE:?Set path to a private GPG passphrase file}"
[[ -f "$TAIZ_BACKUP_KEY_FILE" && -s "$TAIZ_BACKUP_KEY_FILE" && -r "$TAIZ_BACKUP_KEY_FILE" ]] || { echo "Invalid backup key file" >&2; exit 1; }
dir="${1:?Provide encrypted backup directory}"
[[ -f "$dir/database.dump.gpg" && -f "$dir/database.dump.gpg.sha256" ]]
# Verify expected filename only; do not let checksum manifest select arbitrary paths.
expected="$(awk 'NR==1 && $2=="database.dump.gpg" {print $1}' "$dir/database.dump.gpg.sha256")"
[[ "$expected" =~ ^[0-9a-f]{64}$ ]]
actual="$(sha256sum "$dir/database.dump.gpg" | awk '{print $1}')"
[[ "$expected" == "$actual" ]] || { echo "Backup checksum mismatch" >&2; exit 1; }
# A new disposable server, no network, no published ports, never a production target.
cid=""
cleanup(){ if [[ -n "$cid" ]]; then docker rm -f "$cid" >/dev/null 2>&1 || true; fi; }
trap cleanup EXIT
cid="$(docker run --detach --network none --env POSTGRES_HOST_AUTH_METHOD=trust --env POSTGRES_DB=restorecheck postgres:16-alpine)"
ready=false
for ((i=0;i<60;i++)); do
 if docker exec "$cid" pg_isready -U postgres -d restorecheck >/dev/null 2>&1 &&
    docker exec "$cid" psql -U postgres -d restorecheck -Atqc "SELECT NOT pg_is_in_recovery()" 2>/dev/null | grep -qx t; then
  # postgres image's temporary startup server also accepts local socket connections.
  # Require PID 1 postgres before proceeding.
  if docker exec "$cid" sh -c 'test "$(cat /proc/1/comm)" = postgres'; then ready=true; break; fi
 fi
 sleep 1
done
[[ "$ready" == true ]] || { echo "Disposable database not ready" >&2; exit 1; }
gpg --batch --pinentry-mode loopback --no-symkey-cache --passphrase-file "$TAIZ_BACKUP_KEY_FILE" --decrypt "$dir/database.dump.gpg" |
 docker exec -i "$cid" pg_restore -U postgres -d restorecheck --exit-on-error --no-owner --no-privileges
docker exec "$cid" psql -U postgres -d restorecheck -v ON_ERROR_STOP=1 -Atqc "SELECT count(*) FROM information_schema.tables WHERE table_schema NOT IN ('pg_catalog','information_schema')"
printf 'Restore drill succeeded in isolated disposable PostgreSQL at %s\n' "$(date -u +%FT%TZ)"
