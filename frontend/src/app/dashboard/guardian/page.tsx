'use client';

import { useEffect, useRef, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import WorkspaceNav from '@/components/WorkspaceNav';
import {WorkspaceScreen,ServiceLink} from '@/components/ServiceScreen';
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

function findChild(children: ChildProfile[], selectedId: string | null){return children.find(ch=>ch.student_id===selectedId)}
function validLink(number: string,relationship: string){return number.trim().length>0&&number.trim().length<=50&&["father","mother","legal_guardian"].includes(relationship)}

export default function GuardianPortalPage() {
  const [children, setChildren] = useState<ChildProfile[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [studentNumberInput, setStudentNumberInput] = useState('');
  const [relationship, setRelationship] = useState('father');
  const [msg, setMsg] = useState<string | null>(null);
  const [loadState,setLoadState]=useState<'loading'|'ready'|'error'>('loading');
  const [loadError,setLoadError]=useState<string | null>(null);
  const [linkError,setLinkError]=useState<string | null>(null);
  const [revision,setRevision]=useState(0);
  const [sending,setSending]=useState(false);
  const linkLock=useRef(false);

  useEffect(() => {
    let active=true;
    setLoadState('loading');setLoadError(null);setChildren([]);
    apiFetch<ChildProfile[]>('/guardians/my-children',{cache:'no-store'})
      .then(data=>{if(active){setChildren(data);setSelectedId(prev=>findChild(data,prev)?.student_id??(data.length===1?data[0].student_id:null));setLoadState('ready');}})
      .catch(err=>{if(active){setChildren([]);setSelectedId(null);setLoadError(err instanceof Error?err.message:'تعذر عرض بيانات الأبناء');setLoadState('error');}});
    return ()=>{active=false;};
  }, [revision]);

  async function handleLinkRequest(e: React.FormEvent) {
    e.preventDefault();
    if(linkLock.current||loadState!=='ready'||!validLink(studentNumberInput,relationship))return;
    linkLock.current=true;setSending(true);setMsg(null);setLinkError(null);
    try {
      const res = await apiFetch<{ message_ar: string }>('/guardians/links', {
        method: 'POST',
        body: JSON.stringify({ studentNumber: studentNumberInput.trim(), relationshipType: relationship }),
      });
      setMsg(res.message_ar);
      setStudentNumberInput('');
    } catch (err: unknown) {
      setLinkError(err instanceof Error ? err.message : 'تعذر إرسال طلب الربط');
    } finally {linkLock.current=false;setSending(false);}
  }

  const activeChild = loadState==='ready'?findChild(children,selectedId):undefined;
  const homeworkCounts = activeChild ? ['open','overdue','submitted','graded'].map(status=>activeChild.homework.filter(h=>h.status===status).length) : [];
  const [homeworkFilter,setHomeworkFilter]=useState('all');
  const shownHomework=activeChild?.homework.filter(h=>homeworkFilter==='all'||h.status===homeworkFilter)||[];

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main id="main-content" className="teds-dashboard"><WorkspaceNav title="متابعة أبنائي" items={[["#workspace-overview","نظرة عامة"],["#guardian-children","الأبناء وتقاريرهم"],["#guardian-link","طلب ربط ابن أو ابنة"]]}/><div id="workspace-overview" className="teds-dashboard-content space-y-6">
<WorkspaceScreen id="workspace-overview">        <div className="bg-gradient-to-l from-[#071E3D] to-[#0B2D5B] text-white rounded-2xl p-6 border-2 border-[#D4AF37]">
          <span className="text-xs font-bold text-[#E8C95A]">بوابة ولي الأمر • المتابعة الأسرية الموثقة</span>
          <h2 className="text-2xl font-extrabold mt-1">متابعة الأبناء المرتبطين والموثقين لدى مدارسهم</h2>
        </div></WorkspaceScreen>

        {loadState==='loading'&&<p role="status" className="text-sm text-slate-600">جارٍ تحميل بيانات الأبناء الموثقين...</p>}
        {loadState==='error'&&<p role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-red-800">{loadError}</p>}
        {loadState!=='loading'&&<button type="button" disabled={sending} onClick={()=>{if(linkLock.current)return;setChildren([]);setLoadState('loading');setRevision(v=>v+1);}} className="font-bold text-sm underline text-[#0B2D5B]">تحديث بيانات الأبناء</button>}
        {loadState==='ready'&&!children.length&&<p role="status" className="teds-panel p-4 text-slate-600">لا توجد روابط موثقة مع أبناء حتى الآن. يمكنك تقديم طلب ربط للمدرسة.</p>}
        {loadState==='ready'&&children.length>0&&!activeChild&&<p className="text-sm text-slate-600">اختر الابن أو الابنة لعرض التقرير الخاص به.</p>}
        {linkError&&<p role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-red-800">{linkError}</p>}
        {msg && (
          <div role="status" className="p-3 rounded-lg bg-amber-50 border border-amber-300 text-amber-900 text-sm font-bold">
            {msg}
          </div>
        )}

        {/* Independent Child Switcher Cards */}
<WorkspaceScreen id="guardian-children" title="الأبناء وتقاريرهم">        <div id="guardian-children" className="grid md:grid-cols-2 gap-4">
          {loadState==='ready'&&children.map(ch => (
            <button type="button"
              key={ch.student_id}
              aria-pressed={selectedId===ch.student_id}
              onClick={() => {setSelectedId(ch.student_id);setHomeworkFilter('all');}}
              className={`w-full text-right p-5 rounded-xl border-2 transition ${
                selectedId === ch.student_id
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
                <div className="text-3xl" aria-hidden="true">🎓</div>
              </div>
            </button>
          ))}
        </div>

        {/* Active Child Details */}
        {activeChild && (
          <section className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-4">
            <h3 className="text-lg font-extrabold text-[#0B2D5B] border-b pb-2">
              التقرير الأكاديمي والحضور: {activeChild.full_name_ar}
            </h3>
            <div className="grid md:grid-cols-3 gap-4 text-center">
              <div className="teds-kpi-card">
                <div className="text-xs text-slate-500">الحصص المسجلة بحالة حاضر (العام الحالي)</div>
                <div className="text-2xl font-extrabold text-[#168578] mt-1">{activeChild.attended_lessons_count} حصة</div>
              </div>
              <div className="teds-kpi-card">
                <div className="text-xs text-slate-500">المدرسة والصف</div>
                <div className="text-sm font-extrabold text-[#0B2D5B] mt-2">
                  {activeChild.school_name_ar} — {activeChild.grade_name_ar}
                </div>
              </div>
              <div className="teds-kpi-card">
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
            <h4 className="teds-workspace-section-title">الواجبات المنزلية — العام الحالي</h4>
            <div className="grid grid-cols-2 lg:grid-cols-4 gap-2" aria-label="حالات الواجبات">{[["open","متاحة للتسليم"],["overdue","متأخرة"],["submitted","بانتظار التصحيح"],["graded","مصححة"]].map(([status,label],i)=><button type="button" key={status} aria-pressed={homeworkFilter===status} onClick={()=>setHomeworkFilter(v=>v===status?"all":status)} className={"teds-kpi-card text-right "+(homeworkFilter===status?"ring-2 ring-[#0B2D5B]":"")}><div className="teds-kpi-value">{homeworkCounts[i]}</div><div className="teds-kpi-label">{label}</div></button>)}</div>
            <div className="flex justify-between items-center text-sm"><span>الواجبات المعروضة: {shownHomework.length}</span><button type="button" className="font-bold underline text-[#0B2D5B]" onClick={()=>setHomeworkFilter("all")}>عرض الكل</button></div>
            <div className="space-y-2">{shownHomework.map((h,i)=><article key={i} className="border rounded-lg p-3 text-sm"><strong>{h.title} — {h.subject}</strong><p>{({graded:'تم التصحيح',submitted:'تم التسليم',overdue:'انتهى الموعد دون تسليم',open:'متاح للتسليم'} as Record<string,string>)[h.status]}{h.score!==null?' • '+h.score+' / '+h.max_score:''}</p>{h.feedback&&<p className="text-slate-600">ملاحظات المعلم: {h.feedback}</p>}</article>)}{!shownHomework.length&&<p className="text-sm text-slate-600">لا توجد واجبات مطابقة للتصفية.</p>}</div>
            <h4 className="teds-workspace-section-title">نتائج التدريبات (غير رسمية)</h4>
            {activeChild.practice.map((p,i)=><div key={i} className="border rounded-lg p-3 text-sm">{p.title} — {p.subject}: {p.score} / {p.total}</div>)}{!activeChild.practice.length&&<p className="text-sm text-slate-600">لا توجد محاولات تدريب معروضة.</p>}
          </section>
        )}</WorkspaceScreen>

        {/* Request Linking Another Child */}
<WorkspaceScreen id="guardian-link" title="طلب ربط ابن أو ابنة">        <section id="guardian-link" className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-3">
          <h3 className="text-base font-extrabold text-[#0B2D5B]">+ ربط ابن/ابنة إضافي بالرقم المدرسي</h3>
          <form onSubmit={handleLinkRequest} className="flex flex-wrap gap-3">
            <input
              type="text"
              required
              disabled={sending||loadState!=='ready'}
              aria-label="الرقم المدرسي للطالب"
              value={studentNumberInput}
              onChange={(e) => setStudentNumberInput(e.target.value)}
              maxLength={50}
              placeholder="الرقم المدرسي للطالب"
              className="flex-1 border rounded-lg px-3 py-2 text-sm"
            />
            <select
              disabled={sending||loadState!=='ready'}
              aria-label="صلة القرابة"
              value={relationship}
              onChange={(e) => setRelationship(e.target.value)}
              className="border rounded-lg px-3 py-2 text-sm"
            >
              <option value="father">أب</option>
              <option value="mother">أم</option>
              <option value="legal_guardian">ولي أمر شرعي</option>
            </select>
            <button type="submit" disabled={sending||loadState!=='ready'||!validLink(studentNumberInput,relationship)} className="disabled:opacity-60 px-5 py-2 rounded-lg bg-[#0B2D5B] text-white font-extrabold text-sm">
              {sending?'جارٍ إرسال الطلب...':'إرسال طلب التحقق للمدرسة'}
            </button>
          </form>
        </section></WorkspaceScreen>
      </div></main>
    </div>
  );
}
