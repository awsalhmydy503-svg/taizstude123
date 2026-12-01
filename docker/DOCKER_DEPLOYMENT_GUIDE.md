# دليل التجميع والرفع والتشغيل على Docker — منصة التعليم الإلكتروني (محافظة تعز)
**الجهة المالكة:** مكتب التربية والتعليم بمحافظة تعز – الجمهورية اليمنية  
**المرجع الهندسي:** وثيقة التصميم الهندسي والتشغيلي التأسيسية `SDD V2.0`

---

## 1. الخدمات المجمّعة في حزمة Docker (`docker-compose.yml`)
تجمع هذه الحزمة جميع مكونات النظام في منظومة حاويات متكاملة:
1. **`postgres` (`postgres:16-alpine`):** قاعدة البيانات العلائقية مع ترحيلات `Flyway (V1..V8)` وسياسات العزل المؤسسي (`Row-Level Security`).
2. **`redis` (`redis:7-alpine`):** التخزين المؤقت وإدارة الجلسات.
3. **`mediamtx` (`bluenviron/mediamtx:latest`):** استقبال وتوزيع البث المباشر (`RTMP :1935`, `LL-HLS :8888`, `WebRTC :8889`) ودعم وضع الإنترنت الضعيف (`48 kbps`).
4. **`backend` (`Java 21 / Spring Boot 3.3`):** خدمات المصادقة، الصلاحيات والعزل، المدرسة الافتراضية، الاختبارات المؤمّنة، بوابة ولي الأمر، التوجيه والرقابة، ومركز العمليات `NOC/SOC`.
5. **`frontend` (`Next.js 14 Standalone + RTL`):** واجهة المنصة بالهوية الوزارية المعتمدة والشعار الرسمي الأصلي والخطوط المعتمدة.
6. **`nginx` (`nginx:1.27-alpine`):** بوابة دخول موحدة على المنفذ `80` لتوجيه طلبات الواجهة والـ `API` ومسارات البث.

---

## 2. خطوات التشغيل الفوري على Docker
```bash
unzip taiz_elearning_docker_bundle.zip
cd taiz_elearning_docker_bundle
cp .env.example .env
docker compose up -d --build
```
وللتحقق من حالة الحاويات:
```bash
docker compose ps
docker compose logs -f backend
```

---

## 3. خطوات بناء ورفع الصور (Images) إلى Docker Hub أو سجل خاص
```bash
chmod +x docker/push-images.sh
./docker/push-images.sh your-dockerhub-username
```
