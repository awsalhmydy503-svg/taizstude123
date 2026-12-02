'use client';

import { useEffect, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import InspectionFollowups from '@/components/InspectionFollowups';
import WorkspaceNav from '@/components/WorkspaceNav';
import LearningReports from '@/components/LearningReports';
import AccountReadiness from '@/components/AccountReadiness';
import OfficialExamAdmin from '@/components/OfficialExamAdmin';
import { apiFetch } from '@/lib/api';
import PlatformRegistry from '@/components/PlatformRegistry';

type District={id:string;code:string;name_ar:string;is_active:boolean};
type School={id:string;district_id:string;district_name:string;ministry_code:string;name_ar:string;
  school_type:string;education_stage:string;status:string;platform_provisioned:boolean;library_provisioned:boolean;
  studios:number;books:number;student_accounts:number;teacher_accounts:number;principal_accounts:number;external_status:string|null};
type Overview={districts:District[];schools:School[];canApprove:boolean;scope:string};
type AuditLog={id:string;actor_username:string;action_code:string;target_table:string;details:string;created_at:string};
const statuses:Record<string,string>={active:'معتمدة',pending:'بانتظار الاعتماد',suspended:'موقوفة'};
const stages:Record<string,string>={basic:'أساسي وإعدادي',secondary:'ثانوي',combined:'المراحل الثلاث'};
const types:Record<string,string>={public:'حكومية',private:'أهلية',model:'نموذجية'};
const external:Record<string,string>={pending_review:'بانتظار المراجعة',verified:'تم التحقق',rejected:'مرفوض'};
const fmt=(n:number)=>n.toLocaleString('ar-YE');
const input='w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm bg-white';
export default function CentralDashboardPage(){
  const [data,setData]=useState<Overview|null>(null);
  const [logs,setLogs]=useState<AuditLog[]|null>(null);
  const [logError,setLogError]=useState('');
  const [loading,setLoading]=useState(true);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState('');
  const [notice,setNotice]=useState('');
  const [districtId,setDistrictId]=useState('');
  const [ministryCode,setMinistryCode]=useState('');
  const [nameAr,setNameAr]=useState('');
  const [schoolType,setSchoolType]=useState('public');
  const [educationStage,setEducationStage]=useState('combined');
  const [districtFilter,setDistrictFilter]=useState('');
  const [statusFilter,setStatusFilter]=useState('');
  const [search,setSearch]=useState('');
  const [selected,setSelected]=useState('');
  const [revision,setRevision]=useState(0);
  async function refresh(){
    setLoading(true);setError('');
    try{
      const next=await apiFetch<Overview>('/control-center/overview');
      setData(next);
      setDistrictId(prev=>next.districts.some(d=>d.id===prev&&d.is_active)?prev:next.districts.find(d=>d.is_active)?.id||'');
    }catch(e){setData(null);setError(e instanceof Error?e.message:'تعذر تحميل مركز التحكم');}
    finally{setLoading(false);}
    try{setLogs(await apiFetch<AuditLog[]>('/audit-logs'));setLogError('');}
    catch{setLogs(null);setLogError('سجل التدقيق غير متاح لهذا الحساب أو تعذر الاتصال.');}
  }
  useEffect(()=>{void refresh();},[]);
  async function add(e:React.FormEvent){
    e.preventDefault();if(busy||!districtId)return;
    setBusy(true);setError('');setNotice('');
    try{
      const school=await apiFetch<{status:string}>('/schools',{method:'POST',body:JSON.stringify({districtId,ministryCode,nameAr,schoolType,educationStage})});
      setNotice(school.status==='active'?'تم اعتماد المدرسة وتهيئة منصتها.':'تم تسجيل المدرسة وتهيئة منصتها بانتظار اعتماد الإدارة العليا.');
      setMinistryCode('');setNameAr('');setRevision(v=>v+1);await refresh();
    }catch(e){setError(e instanceof Error?e.message:'تعذر إضافة المدرسة');}finally{setBusy(false);}
  }
  async function approve(s:School){
    if(busy||!data?.canApprove||!window.confirm('اعتماد المدرسة: '+s.name_ar+'؟'))return;
    setBusy(true);setError('');setNotice('');
    try{const result=await apiFetch<{message_ar:string}>('/control-center/schools/'+encodeURIComponent(s.id)+'/approve',{method:'POST'});setNotice(result.message_ar);setRevision(v=>v+1);await refresh();}
    catch(e){setError(e instanceof Error?e.message:'تعذر الاعتماد');}finally{setBusy(false);}
  }
  const schools=data?.schools||[];
  const visible=schools.filter(s=>(!districtFilter||s.district_id===districtFilter)&&(!statusFilter||s.status===statusFilter)&&(!search.trim()||(s.name_ar+' '+s.ministry_code).toLowerCase().includes(search.trim().toLowerCase())));
  const active=schools.find(s=>s.id===selected);
  const sum=(key:'student_accounts'|'teacher_accounts'|'principal_accounts'|'studios'|'books')=>schools.reduce((n,s)=>n+s[key],0);
  const metrics:[string,number][]=[['المديريات في نطاقك',data?.districts.length||0],['المدارس المسجلة',schools.length],['المنصات المهيأة',schools.filter(s=>s.platform_provisioned).length],['مدارس بانتظار الاعتماد',schools.filter(s=>s.status==='pending').length],['حسابات الطلاب النشطة',sum('student_accounts')],['حسابات المعلمين النشطة',sum('teacher_accounts')],['مساحات الاستوديو',sum('studios')],['الكتب الرقمية',sum('books')]];
  return <div className="flex-1 flex flex-col"><MinisterialHeader/>
    <main id="main-content" className="max-w-7xl w-full mx-auto px-4 py-8 space-y-6">
        <WorkspaceNav title="مركز القيادة والتحكم" items={[["#platform-registry","منصات المدارس"],["#learning-reports","مؤشرات التعليم"],["#account-readiness","جاهزية الحسابات"],["#official-exam-admin","إدارة الاختبارات"]]}/>
      <div className="teds-hero !grid-cols-1">
        <p className="text-[#F3D778] font-bold text-sm">الإدارة العامة للمنصة الإلكترونية • البوابة الأولى</p>
        <h2 className="text-3xl md:text-4xl font-extrabold">مركز القيادة والتحكم بمنصات المدارس</h2>
        <p className="text-blue-100">إدارة المدارس الرقمية واعتمادها، ومتابعة الموارد التعليمية في نطاق الصلاحية.</p>
        <div className="flex flex-wrap gap-2"><button onClick={()=>{setRevision(v=>v+1);void refresh();}} disabled={loading||busy} className="teds-gold-button">تحديث البيانات</button><a href="#create-school" className="rounded-xl border border-white/40 px-4 py-3 font-bold">إضافة مدرسة</a><a href="#school-directory" className="rounded-xl border border-white/40 px-4 py-3 font-bold">دليل المدارس</a><a href="#platform-registry" className="rounded-xl border border-white/40 px-4 py-3 font-bold">ربط المنصات</a></div>
      </div>
      {error&&<p role="alert" className="rounded-xl bg-red-50 text-red-800 border border-red-200 p-4">{error}</p>}
      {notice&&<p role="status" className="rounded-xl bg-emerald-50 text-emerald-800 p-4">{notice}</p>}
      <section aria-label="المؤشرات" className="space-y-2">
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">{metrics.map(([label,value])=><article key={label} className="teds-panel p-4 border-t-4 border-t-[#D4AF37]"><p className="text-sm text-slate-600">{label}</p><p className="text-3xl font-extrabold text-[#0B2D5B] mt-2">{data&&!loading?fmt(value):'—'}</p></article>)}</div>
        <p className="text-xs text-slate-600">{loading?'جارٍ تحميل المؤشرات...':data?'مؤشرات مستمدة من السجلات الفعلية ضمن نطاق الصلاحية. الحسابات النشطة ليست عدد المتصلين الآن، ومساحات الاستوديو ليست بثاً حياً.':'البيانات غير متاحة.'}</p>
      </section>
      <section id="create-school" className="teds-panel p-6 space-y-4 scroll-mt-40">
        <h3 className="text-xl font-extrabold text-[#0B2D5B]">إنشاء منصة مدرسية جديدة</h3>
        <p className="text-sm text-slate-600">تُهيأ المكتبة ومساحات الاستوديو تلقائياً. يعتمد مكتب التربية الطلبات المقدمة من الإدارات الأخرى.</p>
        <form onSubmit={add} className="grid md:grid-cols-3 gap-3">
          <label className="text-sm font-bold">المديرية<select className={input} value={districtId} onChange={e=>setDistrictId(e.target.value)} required><option value="">اختر المديرية</option>{data?.districts.filter(d=>d.is_active).map(d=><option key={d.id} value={d.id}>{d.name_ar}</option>)}</select></label>
          <label className="text-sm font-bold">الرمز الوزاري<input className={input} value={ministryCode} onChange={e=>setMinistryCode(e.target.value)} required maxLength={50}/></label>
          <label className="text-sm font-bold">اسم المدرسة<input className={input} value={nameAr} onChange={e=>setNameAr(e.target.value)} required maxLength={250}/></label>
          <label className="text-sm font-bold">نوع المدرسة<select className={input} value={schoolType} onChange={e=>setSchoolType(e.target.value)}>{Object.entries(types).map(([v,l])=><option key={v} value={v}>{l}</option>)}</select></label>
          <label className="text-sm font-bold">المراحل التعليمية<select className={input} value={educationStage} onChange={e=>setEducationStage(e.target.value)}>{Object.entries(stages).map(([v,l])=><option key={v} value={v}>{l}</option>)}</select></label>
          <button type="submit" className="teds-primary-button self-end" disabled={!data||loading||busy||!districtId}>{busy?'جارٍ التنفيذ...':'إنشاء المنصة المدرسية'}</button>
        </form>
      </section>
      <section id="school-directory" className="teds-panel p-6 space-y-4 scroll-mt-40">
        <h3 className="text-xl font-extrabold text-[#0B2D5B]">دليل المدارس الرقمية</h3>
        <div className="grid md:grid-cols-3 gap-3">
          <label className="text-sm font-bold">البحث<input className={input} value={search} onChange={e=>setSearch(e.target.value)} placeholder="اسم المدرسة أو رمزها"/></label>
          <label className="text-sm font-bold">المديرية<select className={input} value={districtFilter} onChange={e=>setDistrictFilter(e.target.value)}><option value="">جميع المديريات المتاحة</option>{data?.districts.map(d=><option key={d.id} value={d.id}>{d.name_ar}</option>)}</select></label>
          <label className="text-sm font-bold">حالة المدرسة<select className={input} value={statusFilter} onChange={e=>setStatusFilter(e.target.value)}><option value="">جميع الحالات</option>{Object.entries(statuses).map(([v,l])=><option key={v} value={v}>{l}</option>)}</select></label>
        </div>
        {data&&<p className="text-sm text-slate-600">{fmt(visible.length)} مدرسة مطابقة</p>}
        <div className="overflow-x-auto"><table className="w-full text-right text-sm"><thead className="bg-[#0B2D5B] text-white"><tr>{['المدرسة','المديرية','النوع والمراحل','الحالة','الإجراء'].map(t=><th key={t} className="p-3">{t}</th>)}</tr></thead><tbody>
          {visible.map(s=><tr key={s.id} className="border-b even:bg-slate-50"><td className="p-3 font-bold">{s.name_ar}<p className="text-xs text-slate-500 font-mono">{s.ministry_code}</p></td><td className="p-3">{s.district_name}</td><td className="p-3">{types[s.school_type]||s.school_type} · {stages[s.education_stage]||s.education_stage}</td><td className="p-3">{statuses[s.status]||s.status}</td><td className="p-3"><button className="text-[#0B2D5B] underline font-bold" onClick={()=>setSelected(s.id)}>عرض المنصة</button>{data?.canApprove&&s.status==='pending'&&<button disabled={busy||loading} onClick={()=>approve(s)} className="block mt-2 text-emerald-800 underline font-bold">اعتماد</button>}</td></tr>)}
        </tbody></table></div>
        {!loading&&data&&visible.length===0&&<p className="text-slate-600">لا توجد مدارس مطابقة.</p>}
        {active&&<article className="rounded-2xl border border-[#D4AF37] p-5 bg-slate-50 space-y-3"><div className="flex justify-between gap-3"><h4 className="text-lg font-extrabold text-[#0B2D5B]">{active.name_ar}</h4><button className="underline text-sm" onClick={()=>setSelected('')}>إغلاق</button></div><p>{active.district_name} · {active.ministry_code}</p><p>المنصة: {active.platform_provisioned?'مهيأة':'غير مهيأة'} · المكتبة: {active.library_provisioned?'مهيأة':'غير مهيأة'}</p><div className="grid grid-cols-2 md:grid-cols-5 gap-2">{([['الطلاب',active.student_accounts],['المعلمون',active.teacher_accounts],['الإدارة المدرسية',active.principal_accounts],['الاستوديوهات',active.studios],['الكتب',active.books]] as [string,number][]).map(([l,n])=><div key={l} className="bg-white rounded-xl border p-3"><p className="text-xs">{l}</p><p className="font-bold text-[#0B2D5B] text-xl">{fmt(n)}</p></div>)}</div><p className="text-sm">المنصة الخارجية: {active.external_status?external[active.external_status]||active.external_status:'لم تسجل'}</p><a href="#platform-registry" className="font-bold underline text-[#0B2D5B]">إدارة الربط في سجل المنصات</a></article>}
      </section>
      <div id="platform-registry" className="scroll-mt-40"><PlatformRegistry key={revision}/></div>
      <section className="teds-panel p-6 space-y-3"><h3 className="text-xl font-extrabold text-[#0B2D5B]">سجل التدقيق الأمني</h3>{logError&&<p className="text-slate-600">{logError}</p>}{logs&&<div className="overflow-x-auto max-h-80"><table className="w-full text-sm text-right"><thead className="bg-[#0B2D5B] text-white"><tr>{['المنفذ','العملية','الجدول','التفاصيل'].map(x=><th key={x} className="p-3">{x}</th>)}</tr></thead><tbody>{logs.map(l=><tr key={l.id} className="border-b"><td className="p-3">{l.actor_username}</td><td className="p-3">{l.action_code}</td><td className="p-3">{l.target_table}</td><td className="p-3 break-all">{l.details}</td></tr>)}</tbody></table>{logs.length===0&&<p className="p-3">لا توجد سجلات.</p>}</div>}</section>
        <InspectionFollowups mode="read"/>
        <LearningReports />
        <div id="account-readiness"><AccountReadiness /></div>
        <OfficialExamAdmin />
    </main></div>;
}
