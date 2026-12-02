'use client';

import { useEffect, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import InspectionFollowups from '@/components/InspectionFollowups';
import LearningReports from '@/components/LearningReports';
import { apiFetch } from '@/lib/api';

interface AssignedSchool {
  id: string;
  ministry_code: string;
  name_ar: string;
  district_name_ar: string;
}

interface InspectionVisit {
  id: string;
  school_name_ar: string;
  supervisor_name_ar: string;
  visit_type: string;
  scheduled_date: string;
  axes_scores: Record<string, number>;
  recommendations: string;
  completion_percentage: number;
  status: string;
}

const TEN_AXES: { key: string; label: string }[] = [
  { key: 'study_regularity', label: '1. انتظام الدراسة' },
  { key: 'teaching_quality', label: '2. جودة التعليم' },
  { key: 'teacher_performance', label: '3. أداء المعلمين' },
  { key: 'student_level', label: '4. مستوى الطلاب' },
  { key: 'tech_infrastructure', label: '5. البنية التقنية' },
  { key: 'stream_quality', label: '6. جودة البث' },
  { key: 'school_admin', label: '7. الإدارة المدرسية' },
  { key: 'curriculum_execution', label: '8. تنفيذ المناهج' },
  { key: 'exams_integrity', label: '9. الاختبارات' },
  { key: 'learning_environment', label: '10. البيئة التعليمية' },
];

export default function SupervisionPortalPage() {
  const [schools, setSchools] = useState<AssignedSchool[]>([]);
  const [visits, setVisits] = useState<InspectionVisit[]>([]);
  const [selectedSchool, setSelectedSchool] = useState('');
  const [visitType, setVisitType] = useState('virtual');
  const [recommendations, setRecommendations] = useState('');
  const [evidenceNotes, setEvidenceNotes] = useState('');
  const [scores, setScores] = useState<Record<string, number>>({});
  const [msg, setMsg] = useState<string | null>(null);

  async function loadAll() {
    try {
      const [schList, visList] = await Promise.all([
        apiFetch<AssignedSchool[]>('/supervision/my-schools'),
        apiFetch<InspectionVisit[]>('/inspection-visits'),
      ]);
      setSchools(schList);
      if (schList.length > 0 && !selectedSchool) {
        setSelectedSchool(schList[0].id);
      }
      setVisits(visList);
    } catch (err: unknown) {
      setMsg(err instanceof Error ? err.message : 'يرجى تسجيل الدخول بحساب الموجه التربوي');
    }
  }

  useEffect(() => {
    loadAll();
  }, []);

  async function handleSubmitVisit(e: React.FormEvent) {
    e.preventDefault();
    setMsg(null);
    try {
      const res = await apiFetch<{ message_ar: string }>('/inspection-visits', {
        method: 'POST',
        body: JSON.stringify({
          schoolId: selectedSchool,
          visitType,
          axesScores: scores,
          recommendations,
          evidenceNotes,
        }),
      });
      setMsg(res.message_ar);
      setRecommendations('');
      setEvidenceNotes('');
      setScores({});
      loadAll();
    } catch (err: unknown) {
      setMsg(err instanceof Error ? err.message : 'تعذر حفظ تقرير الزيارة');
    }
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main id="main-content" className="max-w-7xl w-full mx-auto px-4 py-8 space-y-6">
        <div className="bg-gradient-to-l from-[#071E3D] to-[#0B2D5B] text-white rounded-2xl p-6 border-2 border-[#D4AF37]">
          <span className="text-xs font-bold text-[#E8C95A]">الفصل 12 • بوابة التوجيه والرقابة وتقييم الجودة</span>
          <h2 className="text-2xl font-extrabold mt-1">بطاقة التقييم التوجيهي ذات المحاور العشرة المستقلة</h2>
          <p className="text-xs text-slate-300 mt-1">
            يُعرض كل محور من محاور التقييم العشرة بصورة مستقلة دون اختزال جودة المدرسة في رقم واحد
          </p>
        </div>

        {msg && (
          <div className="p-3 rounded-lg bg-emerald-50 border border-emerald-400 text-emerald-900 text-sm font-bold">
            {msg}
          </div>
        )}

        {/* Evaluation Form */}
        <section className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-4">
          <h3 className="text-lg font-extrabold text-[#0B2D5B] border-b pb-2">
            + توثيق زيارة توجيهية جديدة (المدارس المكلف بها: {schools.length})
          </h3>
          <form onSubmit={handleSubmitVisit} className="space-y-4">
            <div className="grid md:grid-cols-2 gap-4">
              <div>
                <label className="block text-xs font-bold mb-1">المدرسة المستهدفة (ضمن نطاق التكليف):</label>
                <select
                  value={selectedSchool}
                  onChange={(e) => setSelectedSchool(e.target.value)}
                  className="w-full border rounded-lg px-3 py-2 text-sm font-bold"
                >
                  {schools.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.name_ar} — مديرية {s.district_name_ar} ({s.ministry_code})
                    </option>
                  ))}
                </select>
              </div>
              <div>
                <label className="block text-xs font-bold mb-1">نوع الزيارة التوجيهية:</label>
                <select
                  value={visitType}
                  onChange={(e) => setVisitType(e.target.value)}
                  className="w-full border rounded-lg px-3 py-2 text-sm font-bold"
                >
                  <option value="virtual">زيارة إلكترونية (حضور حصص البث المباشر)</option>
                  <option value="field">زيارة ميدانية للمدرسة</option>
                </select>
              </div>
            </div>

            <div className="grid grid-cols-2 md:grid-cols-5 gap-3">
              {TEN_AXES.map((ax) => (
                <div key={ax.key} className="p-3 rounded-lg bg-slate-50 border">
                  <label className="block text-xs font-bold text-[#0B2D5B] mb-1">{ax.label}</label>
                  <input
                    type="number"
                    min={0}
                    max={100}
                    required
                    value={scores[ax.key] ?? ''}
                    onChange={(e) =>
                      setScores(old => { const next={...old}; if(e.target.value==='')delete next[ax.key];else next[ax.key]=Number(e.target.value);return next; })
                    }
                    className="w-full border rounded px-2 py-1 text-sm font-extrabold text-center"
                  />
                </div>
              ))}
            </div>

            <div className="grid md:grid-cols-2 gap-4">
              <textarea
                required
                rows={2}
                value={recommendations}
                onChange={(e) => setRecommendations(e.target.value)}
                placeholder="التوصيات التوجيهية وخطط التحسين المطلوبة من إدارة المدرسة..."
                className="border rounded-lg p-3 text-sm"
              />
              <textarea
                rows={2}
                value={evidenceNotes}
                onChange={(e) => setEvidenceNotes(e.target.value)}
                placeholder="الأدلة والشواهد المرصودة أثناء الزيارة..."
                className="border rounded-lg p-3 text-sm"
              />
            </div>

            <button
              type="submit"
              className="px-6 py-2.5 rounded-lg bg-[#0B2D5B] text-white font-extrabold text-sm hover:bg-[#071E3D]"
            >
              اعتماد تقرير الزيارة التوجيهية
            </button>
          </form>
        </section>

        {/* Documented Inspection Visits */}
        <section className="space-y-4">
          <h3 className="text-lg font-extrabold text-[#0B2D5B]">📋 سجل الزيارات التوجيهية الموثقة ({visits.length})</h3>
          {visits.map((v) => (
            <div key={v.id} className="bg-white rounded-xl border border-slate-200 p-5 shadow-sm space-y-3">
              <div className="flex flex-wrap justify-between items-center gap-2 border-b pb-2">
                <div>
                  <h4 className="text-base font-extrabold text-[#0B2D5B]">{v.school_name_ar}</h4>
                  <p className="text-xs text-slate-500">
                    الموجه: {v.supervisor_name_ar} • التاريخ: {v.scheduled_date} • النوع: {v.visit_type === 'virtual' ? 'إلكترونية' : 'ميدانية'}
                  </p>
                </div>
                <span className="px-3 py-1 rounded-full bg-[#168578]/15 text-[#168578] text-xs font-bold">
                  حالة المتابعة: {v.completion_percentage===100?'مغلقة':'غير مغلقة'}
                </span>
              </div>

              <div className="flex flex-wrap gap-2">
                {TEN_AXES.map((ax) => (
                  <span key={ax.key} className="px-2.5 py-1 rounded-lg bg-slate-100 text-xs font-bold text-[#0B2D5B]">
                    {ax.label}: <strong className="text-[#168578]">{v.axes_scores[ax.key] ?? '—'}%</strong>
                  </span>
                ))}
              </div>

              <p className="text-xs text-slate-700 bg-amber-50 p-3 rounded-lg border border-amber-200">
                <strong>التوصيات:</strong> {v.recommendations}
              </p>
            </div>
          ))}
        </section>
        <InspectionFollowups mode="supervisor"/>
        <LearningReports />
      </main>
    </div>
  );
}
