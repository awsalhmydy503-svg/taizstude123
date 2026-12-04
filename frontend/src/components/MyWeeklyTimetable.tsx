'use client';
import {useEffect,useState} from 'react';
import {apiFetch} from '@/lib/api';

type Slot={id:string;day_of_week:string;period_number:number;start_time:string;end_time:string;course_title_ar:string;section_name:string;grade_name_ar:string;teacher_name_ar:string};
const days=[['saturday','السبت'],['sunday','الأحد'],['monday','الاثنين'],['tuesday','الثلاثاء'],['wednesday','الأربعاء'],['thursday','الخميس']];
function clock(value:string){return value.slice(0,5);}
export default function MyWeeklyTimetable({teacher=false}:{teacher?:boolean}){
 const [slots,setSlots]=useState<Slot[]|null>(null),[error,setError]=useState(''),[revision,setRevision]=useState(0);
 useEffect(()=>{
   let active=true;
   const controller=new AbortController();
   setSlots(null);setError('');
   apiFetch<Slot[]>('/schools/me/my-timetable',{cache:'no-store',signal:controller.signal})
     .then(data=>{if(!Array.isArray(data))throw new Error('استجابة الجدول غير صالحة');if(active)setSlots(data);})
     .catch(err=>{if(active)setError(err instanceof Error?err.message:'تعذر تحميل الجدول الأسبوعي');});
   return()=>{active=false;controller.abort();};
 },[revision,teacher]);
 const today=new Intl.DateTimeFormat('en-US',{weekday:'long',timeZone:'Asia/Aden'}).format(new Date()).toLowerCase();
 return <section id="my-weekly-timetable" dir="rtl" className="teds-panel p-4 md:p-6 space-y-4">
   <div className="flex flex-wrap items-start justify-between gap-3">
     <div><h3 className="text-2xl font-extrabold text-[#0B2D5B]">{teacher?'جدول تدريسي الأسبوعي':'جدول حصصي الأسبوعي'}</h3>
     <p className="text-sm text-slate-600">الجدول الثابت للعام الدراسي الحالي — توقيت اليمن. تظهر جلسة البث في قسم الحصص المباشرة عند جدولة موعدها.</p></div>
     <button type="button" className="teds-primary-button" disabled={slots===null&&!error} onClick={()=>setRevision(v=>v+1)}>تحديث الجدول</button>
   </div>
   {slots===null&&!error&&<p role="status">جارٍ تحميل الجدول الأسبوعي...</p>}
   {error&&<p role="alert" className="bg-red-50 text-red-800 rounded-xl p-3">{error}</p>}
   {slots?.length===0&&<p className="text-slate-600">لا توجد حصص أسبوعية مسندة لحسابك حالياً. راجع إدارة المدرسة.</p>}
   {slots&&slots.length>0&&<div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-3">
     {days.map(([key,label])=>{
       const entries=slots.filter(s=>s.day_of_week===key).sort((a,b)=>a.period_number-b.period_number||a.start_time.localeCompare(b.start_time));
       return <article key={key} className="border rounded-xl overflow-hidden bg-white">
         <h4 className={'font-extrabold p-3 '+(today===key?'bg-[#0B2D5B] text-white':'bg-slate-100 text-[#0B2D5B]')}>{label}{today===key?' — اليوم':''}<span className="text-xs font-normal mr-2">({entries.length} حصص)</span></h4>
         <div className="p-3 space-y-2">{entries.length===0?<p className="text-sm text-slate-500">لا توجد حصص مجدولة</p>:entries.map(s=><div key={s.id} className="border rounded-lg p-2.5 space-y-1">
           <div className="flex flex-wrap justify-between gap-1 text-xs"><span>الحصة {s.period_number}</span><span dir="ltr" className="font-mono">{clock(s.start_time)} – {clock(s.end_time)}</span></div>
           <p className="font-bold text-[#0B2D5B] break-words">{s.course_title_ar}</p>
           <p className="text-xs text-slate-600">{s.grade_name_ar} — {s.section_name}{!teacher?' • '+s.teacher_name_ar:''}</p>
         </div>)}</div>
       </article>;
     })}
   </div>}
 </section>;
}
