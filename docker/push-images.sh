#!/usr/bin/env bash
set -e
# مثال لرفع صور الخدمات إلى Docker Hub أو سجل حاويات خاص
# الاستخدام: ./docker/push-images.sh اسم_المستخدم_او_السجل
REGISTRY_PREFIX="${1:-taiz-edu}"

docker build -t "${REGISTRY_PREFIX}/taiz-elearning-backend:v1.0.0" ./backend
docker build -t "${REGISTRY_PREFIX}/taiz-elearning-frontend:v1.0.0" ./frontend

docker push "${REGISTRY_PREFIX}/taiz-elearning-backend:v1.0.0"
docker push "${REGISTRY_PREFIX}/taiz-elearning-frontend:v1.0.0"
echo "تم رفع صور الخلفية والواجهة إلى ${REGISTRY_PREFIX} بنجاح."
