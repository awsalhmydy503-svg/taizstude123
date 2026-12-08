'use client';

import { useEffect, useRef, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import WorkspaceNav from '@/components/WorkspaceNav';
import {WorkspaceScreen,ServiceLink} from '@/components/ServiceScreen';
import OfficialExamAdmin from '@/components/OfficialExamAdmin';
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
  const [role,setRole]=useState<string|null>(null);
  const [exams, setExams] = useState<ExamSummary[]>([]);
  const [activeSession, setActiveSession] = useState<ExamSessionData | null>(null);
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [remainingSec, setRemainingSec] = useState<number>(2700);
  const [busy,setBusy]=useState(false);
  const [online,setOnline]=useState(true);
  const draft=useRef<Record<string,string>>({});
  const deadline=useRef(0);
  const inFlight=useRef(false);
  const operationLock=useRef(false);
  const [syncBusy,setSyncBusy]=useState(false);
  const submitted=useRef(false);
  const dirty=useRef(false);
  const [heartbeatStatus, setHeartbeatStatus] = useState<string>('جاهز للحفظ اللحظي');
  const [results, setResults] = useState<PublishedResult[]>([]);
  const [bannerMsg, setBannerMsg] = useState<string | null>(null);

  async function loadData() {
    try {
      const list = await apiFetch<ExamSummary[]>('/exams',{cache:'no-store'});
      setExams(list);
      const resList = await apiFetch<PublishedResult[]>('/results',{cache:'no-store'}).catch(() => []);
      setResults(resList);
    } catch (err: unknown) {
      setBannerMsg(err instanceof Error ? err.message : 'يرجى تسجيل الدخول بحساب الطالب');
    }
  }

  useEffect(() => {
    try{setRole(JSON.parse(localStorage.getItem('taiz_edu_user')||'{}').role_code||'');}catch{setRole('');}
  }, []);
  useEffect(()=>{if(role==='student')void loadData();},[role]);

  useEffect(()=>{
    const update=()=>setOnline(navigator.onLine);
    update();window.addEventListener('online',update);window.addEventListener('offline',update);
    return()=>{window.removeEventListener('online',update);window.removeEventListener('offline',update);};
  },[]);
  function payload(values:Record<string,string>){
    return Object.entries(values).map(([questionVersionId,selectedOption])=>({questionVersionId,selectedOption}));
  }
  function storageKey(session:ExamSessionData){return 'taiz_exam_draft_v2_'+session.session_id;}
  function cache(session:ExamSessionData){
    try{sessionStorage.setItem(storageKey(session),JSON.stringify({answers:draft.current,dirty:dirty.current}));return true;}catch{return false;}
  }
  async function sync(session:ExamSessionData){
    if(inFlight.current||operationLock.current||submitted.current||!navigator.onLine||deadline.current<=Date.now())return;
    inFlight.current=true;setSyncBusy(true);
    const snapshot={...draft.current};const stamp=JSON.stringify(snapshot);
    try{
      const res=await apiFetch<{remaining_seconds:number}>(`/exams/${session.exam_id}/sessions/heartbeat`,{method:'POST',body:JSON.stringify({answers:payload(snapshot)})});
      if(submitted.current)return;
      deadline.current=Date.now()+res.remaining_seconds*1000;
      if(JSON.stringify(draft.current)===stamp){dirty.current=false;cache(session);setHeartbeatStatus('تم تأكيد حفظ الإجابات في الخادم');}
      else setHeartbeatStatus('توجد تغييرات تنتظر المزامنة');
    }catch{if(!submitted.current)setHeartbeatStatus('لم يؤكد الخادم الحفظ؛ ستتم إعادة المحاولة أثناء الوقت المتاح');}
    finally{inFlight.current=false;setSyncBusy(false);}
  }
  useEffect(()=>{
    if(!activeSession)return;
    const session=activeSession;
    const timer=window.setInterval(()=>setRemainingSec(Math.max(0,Math.floor((deadline.current-Date.now())/1000))),1000);
    const retry=window.setInterval(()=>{void sync(session);},5000);
    const reconnect=()=>{void sync(session);};
    window.addEventListener('online',reconnect);
    return()=>{window.clearInterval(timer);window.clearInterval(retry);window.removeEventListener('online',reconnect);};
  },[activeSession]);
  async function handleStartOrResume(examId:string){
    if(operationLock.current||busy||activeSession||inFlight.current||!navigator.onLine||!exams.some(e=>e.id===examId&&e.status==='active'))return;
    operationLock.current=true;setBusy(true);setBannerMsg(null);
    try{
      const sess=await apiFetch<ExamSessionData>(`/exams/${examId}/start`,{method:'POST'});
      const valid=new Map(sess.questions.map(q=>[q.question_version_id,new Set(q.options.map(o=>o.key))]));
      let restored:Record<string,string>={};
      try{
        const stored=JSON.parse(sessionStorage.getItem(storageKey(sess))||'null');
        if(stored?.dirty&&stored.answers&&typeof stored.answers==='object'){
          for(const [id,v] of Object.entries(stored.answers))if(typeof v==='string'&&valid.get(id)?.has(v))restored[id]=v;
        }
      }catch{}
      const merged={...sess.saved_answers,...restored};
      draft.current=merged;dirty.current=Object.keys(restored).length>0;submitted.current=false;
      deadline.current=Date.now()+sess.remaining_seconds*1000;
      setRemainingSec(sess.remaining_seconds);setAnswers(merged);setActiveSession(sess);
      setHeartbeatStatus(dirty.current?'تم استعادة مسودة محلية غير مؤكدة':'تم استعادة الإجابات التي أكد الخادم حفظها');
      setBannerMsg(sess.message_ar);
      // The active-session interval retries dirty drafts after the operation unlocks.
    }catch(e){setBannerMsg(e instanceof Error?e.message:'تعذر بدء الاختبار');}finally{operationLock.current=false;setBusy(false);}
  }
  function handleSelectAnswer(qvid:string,optKey:string){
    if(!activeSession||busy||operationLock.current||submitted.current||deadline.current<=Date.now()||!activeSession.questions.some(q=>q.question_version_id===qvid&&q.options.some(o=>o.key===optKey)))return;
    const updated={...draft.current,[qvid]:optKey};
    draft.current=updated;dirty.current=true;setAnswers(updated);
    const cached=cache(activeSession);
    setHeartbeatStatus(cached?'حُفظت مسودة في تبويب المتصفح؛ بانتظار تأكيد الخادم':'الإجابة في الذاكرة فقط؛ بانتظار تأكيد الخادم');
    void sync(activeSession);
  }
  async function handleSubmitExam(){
    if(!activeSession||busy||operationLock.current||submitted.current||inFlight.current||!navigator.onLine)return;
    const expired=deadline.current<=Date.now();
    if(!window.confirm(expired?'انتهى الوقت. تسليم الإجابات التي سبق حفظها في الخادم فقط؟':'تسليم الاختبار نهائياً؟'))return;
    operationLock.current=true;setBusy(true);submitted.current=true;
    try{
      const res=await apiFetch<{message_ar:string}>(`/exams/${activeSession.exam_id}/submit`,{method:'POST',body:JSON.stringify({answers:expired?[]:payload(draft.current)})});
      try{sessionStorage.removeItem(storageKey(activeSession));}catch{}
      setBannerMsg(res.message_ar);setActiveSession(null);draft.current={};dirty.current=false;void loadData();
    }catch(e){submitted.current=false;setBannerMsg(e instanceof Error?e.message:'تعذر تأكيد التسليم؛ أعد المحاولة');}finally{operationLock.current=false;setBusy(false);}
  }

  const mins = Math.floor(remainingSec / 60);
  const secs = remainingSec % 60;

  if(role!=='student')return <div className="flex-1 flex flex-col"><MinisterialHeader/><main id="main-content" className="teds-dashboard"><WorkspaceNav title="إدارة الاختبارات" items={[["#workspace-overview","نظرة عامة"],["#exam-management","إدارة الاختبارات"]]}/><div id="workspace-overview" className="teds-dashboard-content space-y-6">
<WorkspaceScreen id="workspace-overview">    <section className="teds-hero"><div><p className="text-xs font-bold text-[#F3D778]">منظومة الاختبارات المدرسية والمركزية</p><h2 className="text-3xl font-extrabold mt-2">إدارة الاختبارات والتقويم</h2><p className="text-sm text-blue-100 mt-3">إعداد الأوراق • المراجعة • الاعتماد • نشر النتائج</p></div></section></WorkspaceScreen>
<WorkspaceScreen id="exam-management" title="إدارة الاختبارات">    <div id="exam-management">{role===null?<p role="status">جارٍ تحميل مساحة العمل...</p>:['exam_committee','governorate_admin','school_principal'].includes(role)?<OfficialExamAdmin/>:<p className="teds-panel p-5">لا تتاح إدارة الاختبارات لهذا الدور. انتقل إلى مساحة عملك من القائمة الرئيسية.</p>}
    </div></WorkspaceScreen></div></main></div>;
  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main id="main-content" className="teds-dashboard"><WorkspaceNav title="اختباراتي" items={[["#workspace-overview","نظرة عامة"],["#exam-list","الاختبارات المتاحة"],["#exam-results","النتائج المنشورة"]]}/><div id="workspace-overview" className="teds-dashboard-content space-y-6">
<WorkspaceScreen id="workspace-overview">        <div className="bg-gradient-to-l from-[#071E3D] to-[#0B2D5B] text-white rounded-2xl p-6 border-2 border-[#D4AF37]">
          <span className="text-xs font-bold text-[#E8C95A]">منظومة الاختبارات المركزية والمدرسية</span>
          <h2 className="text-2xl font-extrabold mt-1">بوابة الاختبارات الإلكترونية وحفظ الإجابات</h2>
        </div></WorkspaceScreen>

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
                <span className="text-xs">{online?'الاتصال متاح':'الاتصال منقطع'}</span>
              </div>
            </div>
            <p className="text-sm text-slate-700">الوقت يستمر عند انقطاع الاتصال. تحفظ المسودة في التبويب نفسه إذا سمح المتصفح؛ لا يُعتمد إلا ما استلمه الخادم قبل الموعد. عند انتهاء الوقت يمكنك تسليم الإجابات المحفوظة سابقاً.</p>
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
                            disabled={busy||remainingSec<=0}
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
                    disabled={busy||syncBusy||!online}
                    onClick={handleSubmitExam}
                    className="px-6 py-3 rounded-xl bg-[#168578] text-white font-extrabold text-sm shadow"
                  >
                    {syncBusy?'جارٍ تأكيد حفظ الإجابات...':remainingSec<=0?'تسليم المحفوظ في الخادم':'تسليم الاختبار نهائياً'}
                  </button>
                </div>
              </div>
          </section>
        )}

        {/* Available Exams List */}
<WorkspaceScreen id="exam-list" title="الاختبارات المتاحة">        <section id="exam-list" className="grid md:grid-cols-2 gap-5">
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
                  disabled={busy||!online||!!activeSession}
                  onClick={() => handleStartOrResume(ex.id)}
                  className="w-full py-2.5 rounded-lg bg-[#0B2D5B] text-white font-extrabold text-sm hover:bg-[#071E3D]"
                >
                  دخول الاختبار أو استعادة الجلسة
                </button>
              )}
            </div>
          ))}
        </section></WorkspaceScreen>

        {/* Published Results */}
<WorkspaceScreen id="exam-results" title="النتائج المنشورة">        <section id="exam-results" className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-3">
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
                      لا توجد نتائج منشورة معروضة.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </section></WorkspaceScreen>
      </div></main>
    </div>
  );
}

