'use client';

import { useEffect, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import { apiFetch } from '@/lib/api';

interface ChildProfile {
  student_id: string;
  student_number: string;
  full_name_ar: string;
  school_name_ar: string;
  grade_name_ar: string;
  section_name: string;
  relationship_type: string;
  attended_lessons_count: number;
  homework: {title:string;subject:string;max_score:number;score:number|null;status:string;feedback:string|null}[];
  practice: {title:string;subject:string;score:number;total:number}[];
  published_grades: { exam_title_ar: string; final_score: number; total_marks: number }[];
}

export default function GuardianPortalPage() {
  const [children, setChildren] = useState<ChildProfile[]>([]);
  const [selectedIdx, setSelectedIdx] = useState(0);
  const [studentNumberInput, setStudentNumberInput] = useState('');
  const [relationship, setRelationship] = useState('father');
  const [msg, setMsg] = useState<string | null>(null);

  async function loadChildren() {
    try {
      const data = await apiFetch<ChildProfile[]>('/guardians/my-children');
      setChildren(data);setSelectedIdx(0);
    } catch (err: unknown) {
      setChildren([]);setMsg(err instanceof Error ? err.message : 'تعذر عرض بيانات الأبناء');
    }
  }

  useEffect(() => {
    loadChildren();
  }, []);

  async function handleLinkRequest(e: React.FormEvent) {
    e.preventDefault();
    try {
      const res = await apiFetch<{ message_ar: string }>('/guardians/links', {
        method: 'POST',
        body: JSON.stringify({ studentNumber: studentNumberInput, relationshipType: relationship }),
      });
      setMsg(res.message_ar);
      setStudentNumberInput('');
    } catch (err: unknown) {
      setMsg(err instanceof Error ? err.message : 'تعذر إرسال طلب الربط');
    }
  }

  const activeChild = children[selectedIdx];

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main id="main-content" className="max-w-7xl w-full mx-auto px-4 py-8 space-y-6">
        <div className="bg-gradient-to-l from-[#071E3D] to-[#0B2D5B] text-white rounded-2xl p-6 border-2 border-[#D4AF37]">
          <span className="text-xs font-bold text-[#E8C95A]">الفصل 11 • بوابة ولي الأمر والمتابعة الأسرية الموثقة</span>
          <h2 className="text-2xl font-extrabold mt-1">متابعة الأبناء المرتبطين والموثقين لدى مدارسهم</h2>
        </div>

        {msg && (
          <div className="p-3 rounded-lg bg-amber-50 border border-amber-300 text-amber-900 text-sm font-bold">
            {msg}
          </div>
        )}

        {/* Independent Child Switcher Cards */}
        <div className="grid md:grid-cols-2 gap-4">
          {children.map((ch, idx) => (
            <div
              key={ch.student_id}
              onClick={() => setSelectedIdx(idx)}
              className={`p-5 rounded-xl border-2 cursor-pointer transition ${
                selectedIdx === idx
                  ? 'bg-[#0B2D5B]/5 border-[#0B2D5B] shadow-md'
                  : 'bg-white border-slate-200 hover:border-[#D4AF37]'
              }`}
            >
              <div className="flex justify-between items-center">
                <div>
                  <span className="text-xs font-bold px-2.5 py-0.5 rounded-full bg-[#168578]/15 text-[#168578]">
                    ✓ ارتباط موثق • {ch.student_number}
                  </span>
                  <h3 className="text-lg font-extrabold text-[#0B2D5B] mt-2">{ch.full_name_ar}</h3>
                  <p className="text-xs text-slate-600">
                    {ch.school_name_ar} • {ch.grade_name_ar} ({ch.section_name})
                  </p>
                </div>
                <div className="text-3xl">🎓</div>
              </div>
            </div>
          ))}
        </div>

        {/* Active Child Details */}
        {activeChild && (
          <section className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-4">
            <h3 className="text-lg font-extrabold text-[#0B2D5B] border-b pb-2">
              التقرير الأكاديمي والحضور: {activeChild.full_name_ar}
            </h3>
            <div className="grid md:grid-cols-3 gap-4 text-center">
              <div className="p-4 rounded-xl bg-slate-50 border">
                <div className="text-xs text-slate-500">الحصص المسجلة بحالة حاضر (العام الحالي)</div>
                <div className="text-2xl font-extrabold text-[#168578] mt-1">{activeChild.attended_lessons_count} حصة</div>
              </div>
              <div className="p-4 rounded-xl bg-slate-50 border">
                <div className="text-xs text-slate-500">المدرسة والصف</div>
                <div className="text-sm font-extrabold text-[#0B2D5B] mt-2">
                  {activeChild.school_name_ar} — {activeChild.grade_name_ar}
                </div>
              </div>
              <div className="p-4 rounded-xl bg-slate-50 border">
                <div className="text-xs text-slate-500">النتائج المنشورة المعروضة</div>
                <div className="text-2xl font-extrabold text-[#0B2D5B] mt-1">{activeChild.published_grades.length}</div>
              </div>
            </div>

            <div className="overflow-x-auto border rounded-lg">
              <table className="w-full text-sm text-right">
                <thead className="bg-[#0B2D5B] text-white">
                  <tr>
                    <th className="p-3">الاختبار المعتمد</th>
                    <th className="p-3">الدرجة</th>
                    <th className="p-3">النهاية العظمى</th>
                  </tr>
                </thead>
                <tbody>
                  {activeChild.published_grades.map((g, i) => (
                    <tr key={i} className="border-b even:bg-slate-50">
                      <td className="p-3 font-bold">{g.exam_title_ar}</td>
                      <td className="p-3 font-extrabold text-[#168578]">{g.final_score}</td>
                      <td className="p-3">{g.total_marks}</td>
                    </tr>
                  ))}
                  {activeChild.published_grades.length === 0 && (
                    <tr>
                      <td colSpan={3} className="p-4 text-center text-slate-500 text-xs">
                        لا توجد نتائج اختبارات منشورة لهذا الطالب بعد.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
            <h4 className="font-bold text-[#0B2D5B]">الواجبات المنزلية — العام الحالي</h4>
            <div className="space-y-2">{activeChild.homework.map((h,i)=><article key={i} className="border rounded-lg p-3 text-sm"><strong>{h.title} — {h.subject}</strong><p>{({graded:'تم التصحيح',submitted:'تم التسليم',overdue:'انتهى الموعد دون تسليم',open:'متاح للتسليم'} as Record<string,string>)[h.status]}{h.score!==null?' • '+h.score+' / '+h.max_score:''}</p>{h.feedback&&<p className="text-slate-600">ملاحظات المعلم: {h.feedback}</p>}</article>)}{!activeChild.homework.length&&<p className="text-sm text-slate-600">لا توجد واجبات معروضة.</p>}</div>
            <h4 className="font-bold text-[#0B2D5B]">نتائج التدريبات (غير رسمية)</h4>
            {activeChild.practice.map((p,i)=><div key={i} className="border rounded-lg p-3 text-sm">{p.title} — {p.subject}: {p.score} / {p.total}</div>)}{!activeChild.practice.length&&<p className="text-sm text-slate-600">لا توجد محاولات تدريب معروضة.</p>}
          </section>
        )}

        {/* Request Linking Another Child */}
        <section className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-3">
          <h3 className="text-base font-extrabold text-[#0B2D5B]">+ ربط ابن/ابنة إضافي بالرقم المدرسي</h3>
          <form onSubmit={handleLinkRequest} className="flex flex-wrap gap-3">
            <input
              type="text"
              required
              value={studentNumberInput}
              onChange={(e) => setStudentNumberInput(e.target.value)}
              maxLength={50}
              placeholder="الرقم المدرسي للطالب"
              className="flex-1 border rounded-lg px-3 py-2 text-sm"
            />
            <select
              value={relationship}
              onChange={(e) => setRelationship(e.target.value)}
              className="border rounded-lg px-3 py-2 text-sm"
            >
              <option value="father">أب</option>
              <option value="mother">أم</option>
              <option value="legal_guardian">ولي أمر شرعي</option>
            </select>
            <button type="submit" className="px-5 py-2 rounded-lg bg-[#0B2D5B] text-white font-extrabold text-sm">
              إرسال طلب التحقق للمدرسة
            </button>
          </form>
        </section>
      </main>
    </div>
  );
}
