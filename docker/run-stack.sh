#!/usr/bin/env bash
set -e
cp -n .env.example .env || true
echo "=== بناء وتشغيل حزمة منصة التعليم الإلكتروني بمحافظة تعز على Docker ==="
docker compose up -d --build
docker compose ps
echo "المنصة متاحة عبر المنفذ 80 (Nginx) والواجهة المباشرة 3000 والـ API على 8080"
