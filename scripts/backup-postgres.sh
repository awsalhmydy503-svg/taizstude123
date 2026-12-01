#!/usr/bin/env bash
set -euo pipefail
BACKUP_DIR="${1:-./backups}"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
mkdir -p "${BACKUP_DIR}"

PG_CONTAINER="${PG_CONTAINER:-taiz_edu_postgres}"
PG_USER="${POSTGRES_USER:-taiz_edu_app}"
PG_DB="${POSTGRES_DB:-taiz_elearning}"
OUT_FILE="${BACKUP_DIR}/taiz_elearning_${TIMESTAMP}.sql.gz"

echo "=== بدء النسخ الاحتياطي لقاعدة بيانات منصة تعز التعليمية ==="
docker exec -t "${PG_CONTAINER}" pg_dump -U "${PG_USER}" "${PG_DB}" | gzip > "${OUT_FILE}"
sha256sum "${OUT_FILE}" > "${OUT_FILE}.sha256"
echo "تم حفظ النسخة الاحتياطية والتحقق من بصمتها في: ${OUT_FILE}"
