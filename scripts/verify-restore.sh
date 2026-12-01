#!/usr/bin/env bash
set -euo pipefail
BACKUP_FILE="${1:?يرجى تمرير مسار ملف النسخة الاحتياطية .sql.gz}"
sha256sum -c "${BACKUP_FILE}.sha256"
echo "✓ تطابقت البصمة التشفيرية للنسخة الاحتياطية بنجاح."
echo "لاستعادتها على قاعدة بيانات اختبارية، استخدم:"
echo "  gunzip -c ${BACKUP_FILE} | docker exec -i taiz_edu_postgres psql -U taiz_edu_app -d taiz_elearning_restore_test"
