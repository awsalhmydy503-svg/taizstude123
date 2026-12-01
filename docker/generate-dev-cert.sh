#!/usr/bin/env bash
set -e
mkdir -p infra/nginx/certs
DOMAIN="${1:-edu-taiz.gov.ye}"

if [ ! -f infra/nginx/certs/fullchain.pem ] || [ ! -f infra/nginx/certs/privkey.pem ]; then
  echo "توليد شهادة TLS محلية مبدئية للنطاق ${DOMAIN} لأغراض الاختبار والتشغيل..."
  openssl req -x509 -nodes -days 365 -newkey rsa:2048     -keyout infra/nginx/certs/privkey.pem     -out infra/nginx/certs/fullchain.pem     -subj "/C=YE/ST=Taiz/L=Taiz/O=Taiz Education Office/CN=${DOMAIN}"
  echo "تم إنشاء الشهادات في infra/nginx/certs/ (استبدلها بشهادات مرجع مصدق معتمد CA عند النشر العام)."
fi
