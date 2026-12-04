'use client';
import {useEffect,useState} from 'react';
import {apiFetch} from '@/lib/api';

type Slot={id:string;day_of_week:string;period_number:number;start_time:string;end_time:string;course_title_ar:string;grade_name_ar:string;section_name:string;teacher_name_ar:string};
const days=[['saturday','السبت'],['sunday','الأحد'],['monday','الاثنين'],['tuesday','الثلاثاء'],['wednesday','الأربعاء'],['thursday','الخميس']];
const time=(s:string)=>s.slice(0,5);
export default function PersonalWeeklyTimetable({teacher=false}:{teacher?:boolean}){
 const [slots,setSlots]=useState<Slot[]>([]),[loading,setLoading]=useState(true),[error,setError]=useState(''),[revision,setRevision]=useState(0);
 useEffect(()=>{
  const controller=new AbortController();let active=true;
  setLoading(true);setError('');
  apiFetch<Slot[]>('/schools/me/timetable/personal',{cache:'no-store',signal:controller.signal}).then(rows=>{
    if(active){setSlots(rows);setLoading(false);}
  }).catch(e=>{if(active){setSlots([]);setError(e instanceof Error?e.message:'تعذر تحميل الجدول');setLoading(false);}});
  return()=>{active=false;controller.abort();};
 },[revision]);
 return <section id="personal-weekly-timetable" className="teds-panel p-4 md:p-6 space-y-4">
   <div className="flex flex-wrap justify-between gap-2"><div>
    <p className="text-xs font-bold text-[#087568]">الجدول الأسبوعي الثابت • توقيت اليمن</p>
    <h3 className="text-xl font-extrabold text-[#0B2D5B]">{teacher?'جدول حصص التدريس':'جدول حصصي طوال الأسبوع'}</h3>
    <p className="text-sm text-slate-600">يعرض المواعيد التي نظمتها المدرسة للعام الدراسي الحالي، سواء كانت جلسة البث قد فتحت أم لا.</p>
   </div><button type="button" disabled={loading} onClick={()=>setRevision(v=>v+1)} className="teds-primary-button">تحديث الجدول</button></div>
   {loading?<p role="status">جارٍ تحميل الجدول...</p>:error?<p role="alert" className="rounded-lg bg-red-50 text-red-800 p-3">{error}</p>:<>
    <div className="grid sm:grid-cols-2 xl:grid-cols-3 gap-3">
      {days.map(([key,label])=>{const day=slots.filter(s=>s.day_of_week===key);return <article key={key} className="rounded-xl border border-slate-200 overflow-hidden">
       <div className="flex items-center justify-between bg-[#0B2D5B] text-white px-3 py-2"><strong>{label}</strong><span className="text-xs">{day.length} حصص</span></div>
       <div className="p-3 space-y-2">{day.length===0?<p className="text-sm text-slate-500">لا توجد حصص مدرجة</p>:day.map(s=><div key={s.id} className="rounded-lg bg-slate-50 border p-2.5">
         <div className="flex flex-wrap items-center justify-between gap-1"><span className="text-xs font-bold text-[#087568]">الحصة {s.period_number}</span><span dir="ltr" className="font-mono text-xs text-slate-600">{time(s.start_time)} – {time(s.end_time)}</span></div>
         <p className="font-bold text-[#0B2D5B] mt-1">{s.course_title_ar}</p><p className="text-xs text-slate-600">{s.grade_name_ar} • {s.section_name} • {s.teacher_name_ar}</p>
       </div>)}</div>
      </article>})}
    </div>
    {!slots.length&&<p className="text-sm text-slate-600">لم تنظم المدرسة حصصًا لهذا الحساب بعد، أو لا يوجد قيد أو إسناد معتمد في السنة الحالية.</p>}
   </>}
   <p className="text-xs text-slate-600">الجدول الأسبوعي لا يثبت أن الفيديو يعمل الآن. للانضمام إلى بث مفتوح استخدم قسم الحصص المباشرة.</p>
 </section>;
}
