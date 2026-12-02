#!/usr/bin/env bash
set -euo pipefail
umask 077
: "${TAIZ_BACKUP_KEY_FILE:?Set path to a private GPG passphrase file}"
[[ -f "$TAIZ_BACKUP_KEY_FILE" && -s "$TAIZ_BACKUP_KEY_FILE" && -r "$TAIZ_BACKUP_KEY_FILE" ]] || { echo "Invalid backup key file" >&2; exit 1; }
for cmd in docker gpg sha256sum mktemp; do command -v "$cmd" >/dev/null; done
root="${1:-./backups}"
mkdir -p -- "$root"
work="$(mktemp -d "$root/.incomplete.XXXXXXXX")"
trap 'rm -rf -- "$work"' EXIT
container="${PG_CONTAINER:-taiz_edu_postgres}"
user="${POSTGRES_USER:-taiz_edu_app}"
db="${POSTGRES_DB:-taiz_elearning}"
# No TTY, no plaintext dump on disk. Both stages must succeed.
docker exec "$container" pg_dump -U "$user" -d "$db" -Fc --no-owner --no-privileges |
 gpg --batch --yes --pinentry-mode loopback --no-symkey-cache --passphrase-file "$TAIZ_BACKUP_KEY_FILE" --cipher-algo AES256 --symmetric --output "$work/database.dump.gpg"
test -s "$work/database.dump.gpg"
(cd "$work" && sha256sum database.dump.gpg > database.dump.gpg.sha256)
printf 'created_utc=%s\nformat=pg_dump_custom_gpg_aes256\nrestore_verified=false\n' "$(date -u +%FT%TZ)" > "$work/manifest.txt"
name="backup-$(date -u +%Y%m%dT%H%M%SZ)-${work##*.}"
# Publish only a complete backup directory.
mv -- "$work" "$root/$name"
trap - EXIT
printf '%s\n' "$root/$name"
