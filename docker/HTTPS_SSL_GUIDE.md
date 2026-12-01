# دليل تفعيل HTTPS / SSL على Nginx لمنصة التعليم الإلكتروني (محافظة تعز)

## 1. تحضير شهادات TLS
- في بيئة الإنتاج الرسمية: ضع ملف الشهادة الكاملة (`fullchain.pem`) والمفتاح الخاص (`privkey.pem`) داخل المجلد `infra/nginx/certs/`.
- في بيئة الاختبار أو العرض المحلي السريع: شغّل السكربت التالي لتوليد شهادة اختبار:
  ```bash
  chmod +x docker/generate-dev-cert.sh
  ./docker/generate-dev-cert.sh edu-taiz.gov.ye
  ```

## 2. تشغيل الحزمة مع تفعيل HTTPS
```bash
docker compose -f docker-compose.yml -f docker-compose.ssl.yml up -d --build
```
سيقوم `Nginx` تلقائياً بتحويل طلبات `HTTP (80)` إلى `HTTPS (443)` مع تفعيل `TLS 1.2 / 1.3` ورؤوس الأمان.
