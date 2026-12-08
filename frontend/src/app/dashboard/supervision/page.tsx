'use client';

import { useEffect, useRef, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import WorkspaceNav from '@/components/WorkspaceNav';
import {WorkspaceScreen,ServiceLink} from '@/components/ServiceScreen';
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
  const [loadError, setLoadError] = useState<string | null>(null);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const submitting = useRef(false);
  const validSchool = schools.some(s => s.id === selectedSchool);
  const validScores = TEN_AXES.every(ax => Number.isInteger(scores[ax.key]) && scores[ax.key] >= 0 && scores[ax.key] <= 100);
  const canSubmit = !loading && !busy && !loadError && validSchool && validScores && Boolean(recommendations.trim()) && recommendations.length <= 4000 && evidenceNotes.length <= 4000;

  function changeSchool(next: string) {
    if (next === selectedSchool || submitting.current || loading) return;
    const hasDraft = Object.keys(scores).length > 0 || Boolean(recommendations.trim()) || Boolean(evidenceNotes.trim());
    if (hasDraft && !window.confirm("تغيير المدرسة سيؤدي إلى مسح التقييم غير المحفوظ. هل تريد المتابعة؟")) return;
    setScores({});
    setRecommendations('');
    setEvidenceNotes('');
    setSubmitError(null);
    setMsg(null);
    setSelectedSchool(next);
  }

  async function loadAll() {
    setLoading(true);
    setLoadError(null);
    try {
      const [schList, visList] = await Promise.all([
        apiFetch<AssignedSchool[]>('/supervision/my-schools'),
        apiFetch<InspectionVisit[]>('/inspection-visits'),
      ]);
      setSchools(schList);
      // Never silently transfer an existing evaluation draft to another school.
      setSelectedSchool(prev => schList.some(s => s.id === prev) ? prev : '');
      setVisits(visList);
    } catch (err: unknown) {
      setSchools([]);
      setVisits([]);
      setSelectedSchool('');
      setLoadError(err instanceof Error ? err.message : 'تعذر تحميل بيانات التوجيه التربوي');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadAll();
  }, []);

  async function handleSubmitVisit(e: React.FormEvent) {
    e.preventDefault();
    if (!canSubmit || submitting.current) return;
    submitting.current = true;
    setBusy(true);
    setMsg(null);
    setSubmitError(null);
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
      await loadAll();
    } catch (err: unknown) {
      setSubmitError(err instanceof Error ? err.message : 'تعذر تأكيد حفظ تقرير الزيارة؛ تحقق من السجل قبل إعادة المحاولة.');
    } finally {
      submitting.current = false;
      setBusy(false);
    }
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main id="main-content" className="teds-dashboard"><WorkspaceNav title="الإشراف والتوجيه" items={[["#workspace-overview","نظرة عامة"],["#inspection-new","تسجيل زيارة"],["#inspection-history","سجل الزيارات"],["#inspection-followups","المتابعة"],["#learning-reports","تقارير التعليم"]]}/><div id="workspace-overview" className="teds-dashboard-content space-y-6">
<WorkspaceScreen id="workspace-overview">        <div className="bg-gradient-to-l from-[#071E3D] to-[#0B2D5B] text-white rounded-2xl p-6 border-2 border-[#D4AF37]">
          <span className="text-xs font-bold text-[#E8C95A]">الفصل 12 • بوابة التوجيه والرقابة وتقييم الجودة</span>
          <h2 className="text-2xl font-extrabold mt-1">بطاقة التقييم التوجيهي ذات المحاور العشرة المستقلة</h2>
          <p className="text-xs text-slate-300 mt-1">
            يُعرض كل محور من محاور التقييم العشرة بصورة مستقلة دون اختزال جودة المدرسة في رقم واحد
          </p>
        </div>

        {loading && <p role="status" className="text-sm text-slate-600">جارٍ تحميل المدارس والزيارات...</p>}
        {loadError && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-red-800">
          <p>{loadError}</p><button type="button" disabled={loading || busy} onClick={() => void loadAll()} className="mt-2 font-bold underline">إعادة تحميل البيانات</button>
        </div>}
        {submitError && <p role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-red-800">{submitError} — تحقق من سجل الزيارات قبل إعادة الإرسال.</p>}
        {msg && (
          <div role="status" className="p-3 rounded-lg bg-emerald-50 border border-emerald-400 text-emerald-900 text-sm font-bold">
            {msg}
          </div>
        )}

        {/* Evaluation Form */}</WorkspaceScreen>
<WorkspaceScreen id="inspection-new" title="تسجيل زيارة">        <section id="inspection-new" className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-4">
          <h3 className="text-lg font-extrabold text-[#0B2D5B] border-b pb-2">
            + توثيق زيارة توجيهية جديدة (المدارس المكلف بها: {loading || loadError ? '—' : schools.length})
          </h3>
          <form onSubmit={handleSubmitVisit}>
            <fieldset disabled={loading || busy || Boolean(loadError) || schools.length === 0} className="space-y-4 min-w-0">
            <div className="grid md:grid-cols-2 gap-4">
              <div>
                <label htmlFor="inspection-school" className="block text-xs font-bold mb-1">المدرسة المستهدفة (ضمن نطاق التكليف):</label>
                <select
                  id="inspection-school"
                  required
                  value={selectedSchool}
                  onChange={(e) => changeSchool(e.target.value)}
                  className="w-full border rounded-lg px-3 py-2 text-sm font-bold"
                >
                  <option value="">اختر المدرسة المستهدفة</option>
                  {schools.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.name_ar} — مديرية {s.district_name_ar} ({s.ministry_code})
                    </option>
                  ))}
                </select>
              </div>
              <div>
                <label htmlFor="inspection-type" className="block text-xs font-bold mb-1">نوع الزيارة التوجيهية:</label>
                <select
                  id="inspection-type"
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
                  <label htmlFor={"inspection-"+ax.key} className="block text-xs font-bold text-[#0B2D5B] mb-1">{ax.label}</label>
                  <input
                    id={"inspection-"+ax.key}
                    type="number"
                    step={1}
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
                aria-label="التوصيات التوجيهية"
                maxLength={4000}
                value={recommendations}
                onChange={(e) => setRecommendations(e.target.value)}
                placeholder="التوصيات التوجيهية وخطط التحسين المطلوبة من إدارة المدرسة..."
                className="border rounded-lg p-3 text-sm"
              />
              <textarea
                rows={2}
                aria-label="الأدلة والشواهد"
                maxLength={4000}
                value={evidenceNotes}
                onChange={(e) => setEvidenceNotes(e.target.value)}
                placeholder="الأدلة والشواهد المرصودة أثناء الزيارة..."
                className="border rounded-lg p-3 text-sm"
              />
            </div>

            <button
              type="submit"
              disabled={!canSubmit}
              className="px-6 py-2.5 rounded-lg bg-[#0B2D5B] text-white font-extrabold text-sm hover:bg-[#071E3D]"
            >
              {busy ? 'جارٍ حفظ التقرير...' : 'اعتماد تقرير الزيارة التوجيهية'}
            </button>
            </fieldset>
            {!loading && !loadError && schools.length === 0 && <p role="status" className="mt-3 text-sm text-slate-600">لا توجد مدارس ضمن نطاق التكليف الحالي.</p>}
          </form>
        </section></WorkspaceScreen>

        {/* Documented Inspection Visits */}
<WorkspaceScreen id="inspection-history" title="سجل الزيارات">        <section id="inspection-history" className="space-y-4">
          <h3 className="text-lg font-extrabold text-[#0B2D5B]">📋 سجل الزيارات التوجيهية الموثقة ({loading || loadError ? '—' : visits.length})</h3>
          {!loading && !loadError && visits.length === 0 && <p className="text-sm text-slate-600">لا توجد زيارات موثقة ضمن نطاق التكليف.</p>}
          {!loading && !loadError && visits.map((v) => (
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
        </section></WorkspaceScreen>
<WorkspaceScreen id="inspection-followups" title="المتابعة">        <InspectionFollowups mode="supervisor"/></WorkspaceScreen>
<WorkspaceScreen id="learning-reports" title="تقارير التعليم">        <LearningReports /></WorkspaceScreen>
      </div></main>
    </div>
  );
}
