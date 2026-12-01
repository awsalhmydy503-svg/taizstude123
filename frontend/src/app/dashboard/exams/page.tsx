'use client';

import { useEffect, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import { apiFetch } from '@/lib/api';

interface ExamSummary {
  id: string;
  exam_scope: string;
  title_ar: string;
  duration_minutes: number;
  total_marks: number;
  status: string;
  subject_name_ar: string;
}

interface QuestionItem {
  question_version_id: string;
  question_type: string;
  question_body: string;
  options: { key: string; text: string }[];
  marks: number;
}

interface ExamSessionData {
  session_id: string;
  exam_id: string;
  title_ar: string;
  remaining_seconds: number;
  total_marks: number;
  resumed_after_interruption: boolean;
  saved_answers: Record<string, string>;
  questions: QuestionItem[];
  message_ar: string;
}

interface PublishedResult {
  exam_title_ar: string;
  subject_name_ar: string;
  final_score: number;
  total_marks: number;
  graded_at: string;
}

export default function SecureExamsPortalPage() {
  const [exams, setExams] = useState<ExamSummary[]>([]);
  const [activeSession, setActiveSession] = useState<ExamSessionData | null>(null);
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [remainingSec, setRemainingSec] = useState<number>(2700);
  const [powerOutageSimulated, setPowerOutageSimulated] = useState(false);
  const [heartbeatStatus, setHeartbeatStatus] = useState<string>('جاهز للحفظ اللحظي');
  const [results, setResults] = useState<PublishedResult[]>([]);
  const [bannerMsg, setBannerMsg] = useState<string | null>(null);

  async function loadData() {
    try {
      const list = await apiFetch<ExamSummary[]>('/exams');
      setExams(list);
      const resList = await apiFetch<PublishedResult[]>('/results').catch(() => []);
      setResults(resList);
    } catch (err: unknown) {
      setBannerMsg(err instanceof Error ? err.message : 'يرجى تسجيل الدخول بحساب الطالب (student.ahmed)');
    }
  }

  useEffect(() => {
    loadData();
  }, []);

  useEffect(() => {
    if (!activeSession || powerOutageSimulated) return;
    const timer = setInterval(() => {
      setRemainingSec((prev) => (prev > 0 ? prev - 1 : 0));
    }, 1000);
    return () => clearInterval(timer);
  }, [activeSession, powerOutageSimulated]);

  async function handleStartOrResume(examId: string) {
    setBannerMsg(null);
    setPowerOutageSimulated(false);
    try {
      const sess = await apiFetch<ExamSessionData>(`/exams/${examId}/start`, { method: 'POST' });
      setActiveSession(sess);
      setRemainingSec(sess.remaining_seconds);
      setAnswers(sess.saved_answers || {});
      setBannerMsg(sess.message_ar);
    } catch (err: unknown) {
      setBannerMsg(err instanceof Error ? err.message : 'تعذر بدء الاختبار');
    }
  }

  async function handleSelectAnswer(qvid: string, optKey: string) {
    const updated = { ...answers, [qvid]: optKey };
    setAnswers(updated);
    localStorage.setItem(`taiz_exam_${activeSession?.exam_id}`, JSON.stringify(updated));

    if (!activeSession || powerOutageSimulated) {
      setHeartbeatStatus('⚠️ محفوظ محلياً أثناء انقطاع الاتصال (سيُزامن فور العودة)');
      return;
    }

    try {
      const payload = Object.entries(updated).map(([questionVersionId, selectedOption]) => ({
        questionVersionId,
        selectedOption,
      }));
      await apiFetch(`/exams/${activeSession.exam_id}/sessions/heartbeat`, {
        method: 'POST',
        body: JSON.stringify({ answers: payload, remainingSeconds: remainingSec }),
      });
      setHeartbeatStatus('✓ تم الحفظ التلقائي في خادم الاختبارات الآن');
    } catch {
      setHeartbeatStatus('⚠️ محفوظ محلياً — تعذر الوصول للخادم مؤقتاً');
    }
  }

  async function handleSubmitExam() {
    if (!activeSession) return;
    try {
      const payload = Object.entries(answers).map(([questionVersionId, selectedOption]) => ({
        questionVersionId,
        selectedOption,
      }));
      const res = await apiFetch<{ final_score: number; message_ar: string }>(
        `/exams/${activeSession.exam_id}/submit`,
        {
          method: 'POST',
          body: JSON.stringify({ answers: payload }),
        }
      );
      setBannerMsg(`${res.message_ar} — الدرجة المستحقة: ${res.final_score} من ${activeSession.total_marks}`);
      setActiveSession(null);
      loadData();
    } catch (err: unknown) {
      setBannerMsg(err instanceof Error ? err.message : 'تعذر تسليم الاختبار');
    }
  }

  const mins = Math.floor(remainingSec / 60);
  const secs = remainingSec % 60;

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main className="max-w-7xl w-full mx-auto px-4 py-8 space-y-6">
        <div className="bg-gradient-to-l from-[#071E3D] to-[#0B2D5B] text-white rounded-2xl p-6 border-2 border-[#D4AF37]">
          <span className="text-xs font-bold text-[#E8C95A]">الفصل 13 • منظومة الاختبارات المركزية والمدرسية المؤمّنة</span>
          <h2 className="text-2xl font-extrabold mt-1">بوابة الاختبارات الإلكترونية والحفظ التلقائي ضد انقطاع الكهرباء</h2>
        </div>

        {bannerMsg && (
          <div className="p-4 rounded-xl bg-emerald-50 border border-emerald-400 text-emerald-900 text-sm font-bold">
            {bannerMsg}
          </div>
        )}

        {/* Active Exam Session with Power Outage Recovery */}
        {activeSession && (
          <section className="bg-white rounded-2xl border-2 border-[#0B2D5B] p-6 shadow-lg space-y-5">
            <div className="flex flex-wrap justify-between items-center gap-3 border-b pb-4">
              <div>
                <h3 className="text-xl font-extrabold text-[#0B2D5B]">{activeSession.title_ar}</h3>
                <p className="text-xs text-[#168578] font-bold mt-1">{heartbeatStatus}</p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <span className="px-3 py-1.5 rounded-lg bg-red-100 text-red-800 font-mono font-extrabold text-sm">
                  ⏱️ {String(mins).padStart(2, '0')}:{String(secs).padStart(2, '0')}
                </span>
                <button
                  onClick={() => setPowerOutageSimulated(true)}
                  className="px-3.5 py-2 rounded-lg bg-[#D4AF37] text-[#071E3D] font-extrabold text-xs"
                >
                  ⚡ محاكاة انقطاع الكهرباء والإنترنت
                </button>
              </div>
            </div>

            {powerOutageSimulated ? (
              <div className="p-6 rounded-xl bg-red-50 border-2 border-red-400 text-center space-y-3">
                <h4 className="text-lg font-extrabold text-red-800">⚠️ انقطع الاتصال والكهرباء فجأة!</h4>
                <p className="text-sm text-slate-700">
                  تم تجميد المؤقت وحفظ جميع إجاباتك في الخادم والمخزن المحلي. اضغط أدناه لمحاكاة عودة الكهرباء واستعادة جلستك:
                </p>
                <button
                  onClick={() => handleStartOrResume(activeSession.exam_id)}
                  className="px-5 py-2.5 rounded-xl bg-[#0B2D5B] text-white font-extrabold text-sm"
                >
                  🔄 استعادة الجلسة الاختبارية وإجاباتي المحفوظة
                </button>
              </div>
            ) : (
              <div className="space-y-4">
                {activeSession.questions.map((q, idx) => (
                  <div key={q.question_version_id} className="p-4 rounded-xl bg-slate-50 border space-y-3">
                    <div className="flex justify-between font-bold text-[#0B2D5B]">
                      <span>السؤال ({idx + 1}): {q.question_body}</span>
                      <span className="text-xs px-2 py-0.5 rounded bg-[#0B2D5B]/10">{q.marks} درجات</span>
                    </div>
                    <div className="grid md:grid-cols-2 gap-2">
                      {q.options.map((opt) => (
                        <label
                          key={opt.key}
                          className={`p-3 rounded-lg border cursor-pointer flex items-center gap-2 text-sm font-semibold ${
                            answers[q.question_version_id] === opt.key
                              ? 'bg-[#0B2D5B] text-white border-[#D4AF37]'
                              : 'bg-white hover:border-[#0B2D5B]'
                          }`}
                        >
                          <input
                            type="radio"
                            name={q.question_version_id}
                            checked={answers[q.question_version_id] === opt.key}
                            onChange={() => handleSelectAnswer(q.question_version_id, opt.key)}
                          />
                          <span>{opt.text}</span>
                        </label>
                      ))}
                    </div>
                  </div>
                ))}

                <div className="flex justify-end">
                  <button
                    onClick={handleSubmitExam}
                    className="px-6 py-3 rounded-xl bg-[#168578] text-white font-extrabold text-sm shadow"
                  >
                    ✅ تسليم الاختبار واعتماد الإجابات
                  </button>
                </div>
              </div>
            )}
          </section>
        )}

        {/* Available Exams List */}
        <section className="grid md:grid-cols-2 gap-5">
          {exams.map((ex) => (
            <div key={ex.id} className="bg-white rounded-xl border border-slate-200 p-5 shadow-sm space-y-3">
              <div className="flex justify-between items-center">
                <span className="text-xs font-bold px-2.5 py-0.5 rounded-full bg-[#0B2D5B]/10 text-[#0B2D5B]">
                  {ex.exam_scope === 'central' ? 'اختبار مركزي لمكتب التربية' : 'اختبار مدرسي'}
                </span>
                <span className="text-xs font-bold px-2.5 py-0.5 rounded-full bg-[#168578]/15 text-[#168578]">
                  {ex.status}
                </span>
              </div>
              <h3 className="text-lg font-extrabold text-[#0B2D5B]">{ex.title_ar}</h3>
              <p className="text-xs text-slate-600">
                المادة: <strong>{ex.subject_name_ar}</strong> • المدة: <strong>{ex.duration_minutes} دقيقة</strong> • الدرجة: <strong>{ex.total_marks}</strong>
              </p>
              {ex.status === 'active' && (
                <button
                  onClick={() => handleStartOrResume(ex.id)}
                  className="w-full py-2.5 rounded-lg bg-[#0B2D5B] text-white font-extrabold text-sm hover:bg-[#071E3D]"
                >
                  ▶ دخول الاختبار المؤمّن (أو استعادة الجلسة)
                </button>
              )}
            </div>
          ))}
        </section>

        {/* Published Results */}
        <section className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-3">
          <h3 className="text-lg font-extrabold text-[#0B2D5B] border-b pb-2">📊 كشف النتائج المعتمدة والمنشورة</h3>
          <div className="overflow-x-auto border rounded-lg">
            <table className="w-full text-sm text-right">
              <thead className="bg-[#0B2D5B] text-white">
                <tr>
                  <th className="p-3">الاختبار</th>
                  <th className="p-3">المادة</th>
                  <th className="p-3">الدرجة المستحقة</th>
                  <th className="p-3">الدرجة العظمى</th>
                </tr>
              </thead>
              <tbody>
                {results.map((r, i) => (
                  <tr key={i} className="border-b even:bg-slate-50">
                    <td className="p-3 font-bold">{r.exam_title_ar}</td>
                    <td className="p-3">{r.subject_name_ar}</td>
                    <td className="p-3 font-extrabold text-[#168578]">{r.final_score}</td>
                    <td className="p-3">{r.total_marks}</td>
                  </tr>
                ))}
                {results.length === 0 && (
                  <tr>
                    <td colSpan={4} className="p-4 text-center text-slate-500 text-xs">
                      سجّل الدخول بحساب الطالب (student.ahmed) لعرض النتائج المعتمدة.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </section>
      </main>
    </div>
  );
}
