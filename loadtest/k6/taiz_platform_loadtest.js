import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate, Trend } from 'k6/metrics';

/**
 * اختبارات الحمل والضغط لمنصة التعليم الإلكتروني بمحافظة تعز (الفصل 23.2 من SDD V2.0)
 * المراحل المرجعية: 1,000 -> 10,000 -> 50,000 -> 100,000 مستخدم متدرج
 *
 * للتشغيل (مثلاً سيناريو 1,000 مستخدم):
 *   k6 run -e TARGET_VUS=1000 -e BASE_URL=http://localhost:8080/api/v1 loadtest/k6/taiz_platform_loadtest.js
 *
 * لتشغيل سيناريو الذروة العالي:
 *   k6 run -e TARGET_VUS=100000 -e BASE_URL=http://localhost:8080/api/v1 loadtest/k6/taiz_platform_loadtest.js
 */

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080/api/v1';
const TARGET_VUS = parseInt(__ENV.TARGET_VUS || '1000', 10);

export const errorRate = new Rate('taiz_error_rate');
export const loginDuration = new Trend('taiz_login_duration_ms');
export const heartbeatDuration = new Trend('taiz_exam_heartbeat_duration_ms');
export const streamJoinDuration = new Trend('taiz_stream_join_duration_ms');

export const options = {
  stages: [
    { duration: '30s', target: Math.max(10, Math.floor(TARGET_VUS * 0.25)) },
    { duration: '1m',  target: Math.max(25, Math.floor(TARGET_VUS * 0.75)) },
    { duration: '1m',  target: TARGET_VUS },
    { duration: '30s', target: 0 },
  ],
  thresholds: {
    http_req_failed: ['rate<0.02'],        // نسبة الفشل أقل من 2%
    http_req_duration: ['p(95)<800'],      // زمن الاستجابة P95 أقل من 800ms
    'http_req_duration{name:heartbeat}': ['p(99)<500'], // حفظ إجابات الاختبار P99 أقل من 500ms
  },
};

export default function () {
  // 1. استعراض دليل المدارس والمديريات العام
  const schoolsRes = http.get(`${BASE_URL}/schools`, { tags: { name: 'public_schools' } });
  const schoolsOk = check(schoolsRes, {
    'schools status 200': (r) => r.status === 200,
  });
  errorRate.add(!schoolsOk);

  // 2. تسجيل الدخول الموحد (حساب الطالب التجريبي)
  const loginStart = Date.now();
  const loginRes = http.post(
    `${BASE_URL}/auth/login`,
    JSON.stringify({
      username: 'student.ahmed',
      password: 'TaizEdu@2026',
    }),
    {
      headers: { 'Content-Type': 'application/json' },
      tags: { name: 'sso_login' },
    }
  );
  loginDuration.add(Date.now() - loginStart);

  const loginOk = check(loginRes, {
    'login status 200': (r) => r.status === 200,
    'access_token present': (r) => Boolean(r.json('access_token')),
  });
  errorRate.add(!loginOk);

  if (!loginOk) {
    sleep(1);
    return;
  }

  const token = loginRes.json('access_token');
  const authHeaders = {
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token}`,
    },
  };

  // 3. جلب جدول حصص الطالب ودخول قاعة البث في وضع الإنترنت الضعيف (48 kbps)
  const schedRes = http.get(`${BASE_URL}/classrooms/my-schedule`, {
    headers: authHeaders.headers,
    tags: { name: 'my_schedule' },
  });
  check(schedRes, { 'schedule status 200': (r) => r.status === 200 });

  if (schedRes.status === 200 && Array.isArray(schedRes.json()) && schedRes.json().length > 0) {
    const firstSessionId = schedRes.json()[0].session_id;
    const joinStart = Date.now();
    const joinRes = http.post(
      `${BASE_URL}/live-sessions/${firstSessionId}/join?low_bandwidth=true`,
      null,
      {
        headers: authHeaders.headers,
        tags: { name: 'stream_join' },
      }
    );
    streamJoinDuration.add(Date.now() - joinStart);
    check(joinRes, { 'stream join status 200': (r) => r.status === 200 });
  }

  // 4. محاكاة نبضة الحفظ التلقائي أثناء الاختبار (Heartbeat)
  const examsRes = http.get(`${BASE_URL}/exams`, {
    headers: authHeaders.headers,
    tags: { name: 'exams_list' },
  });

  if (examsRes.status === 200 && Array.isArray(examsRes.json()) && examsRes.json().length > 0) {
    const activeExam = examsRes.json().find((e) => e.status === 'active');
    if (activeExam) {
      http.post(`${BASE_URL}/exams/${activeExam.id}/start`, null, {
        headers: authHeaders.headers,
        tags: { name: 'exam_start' },
      });

      const hbStart = Date.now();
      const hbRes = http.post(
        `${BASE_URL}/exams/${activeExam.id}/sessions/heartbeat`,
        JSON.stringify({
          answers: [],
          remainingSeconds: 2400,
        }),
        {
          headers: authHeaders.headers,
          tags: { name: 'heartbeat' },
        }
      );
      heartbeatDuration.add(Date.now() - hbStart);
      check(hbRes, { 'heartbeat status 200': (r) => r.status === 200 });
    }
  }

  sleep(1);
}
