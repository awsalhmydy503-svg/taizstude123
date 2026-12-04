'use client';
import {useRef,useState} from 'react';
import {apiFetch} from '@/lib/api';
type Section={id:string;grade_name_ar:string;section_name:string};
type Assignment={id:string;class_section_id:string;title_ar:string;teacher_id:string;teacher_name_ar:string};
type Slot={id:string;day_of_week:string;period_number:number;start_time:string;end_time:string;course_title_ar:string;section_name:string;teacher_name_ar:string;class_section_id:string;teacher_id:string};
const days=[['saturday','السبت'],['sunday','الأحد'],['monday','الاثنين'],['tuesday','الثلاثاء'],['wednesday','الأربعاء'],['thursday','الخميس']];
const field='w-full rounded-xl border bg-white p-2.5 text-sm';
export default function SchoolTimetable({sections,assignments,slots,onChanged,refreshing=false}:{sections:Section[];assignments:Assignment[];slots:Slot[];onChanged:()=>void;refreshing?:boolean}){
 const [section,setSection]=useState(''),[assignment,setAssignment]=useState(''),[day,setDay]=useState('saturday'),[period,setPeriod]=useState(1),[start,setStart]=useState('08:00'),[end,setEnd]=useState('08:45');
 const [lessonDate,setLessonDate]=useState('');
 const [filter,setFilter]=useState(''),[teacherFilter,setTeacherFilter]=useState(''),[busy,setBusy]=useState(false),[error,setError]=useState(''),[notice,setNotice]=useState('');
 const mutation=useRef(false);
 const [fixedSection,setFixedSection]=useState(''),[fixedDay,setFixedDay]=useState('saturday'),[minutes,setMinutes]=useState(45),[fixedCount,setFixedCount]=useState(4),[fixedChoices,setFixedChoices]=useState<Record<number,string>>({});
 const fixedOptions=assignments.filter(a=>a.class_section_id===fixedSection&&a.teacher_id);
 const alreadyPlanned=slots.some(s=>s.class_section_id===fixedSection&&s.day_of_week===fixedDay);
 const fixedRows=Array.from({length:fixedCount},(_,i)=>fixedOptions.find(a=>a.id+':'+a.teacher_id===fixedChoices[i]));
 const clock=(n:number)=>String(Math.floor(n/60)).padStart(2,'0')+':'+String(n%60).padStart(2,'0');
 const validFixed=!!fixedSection&&!alreadyPlanned&&fixedRows.every(Boolean)&&minutes>=15&&minutes<=90&&Number.isInteger(minutes);
 const options=assignments.filter(a=>a.class_section_id===section&&a.teacher_id);
 const selected=options.find(a=>a.id+':'+a.teacher_id===assignment);
 const teachers=Array.from(new Map([...assignments,...slots].map(a=>[a.teacher_id,a.teacher_name_ar])).entries()).filter(([id])=>!!id);
 const visible=slots.filter(s=>(!filter||s.class_section_id===filter)&&(!teacherFilter||s.teacher_id===teacherFilter));
 const dateDay=lessonDate?['sunday','monday','tuesday','wednesday','thursday','friday','saturday'][new Date(lessonDate+'T12:00:00Z').getUTCDay()]:'';
 const today=new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Aden',year:'numeric',month:'2-digit',day:'2-digit'}).formatToParts(new Date());
 const todayDate=['year','month','day'].map(k=>today.find(p=>p.type===k)?.value).join('-');
 const conflict=selected&&slots.some(s=>s.day_of_week===day&&(s.class_section_id===section||s.teacher_id===selected.teacher_id)&&(s.period_number===period||(s.start_time<end&&s.end_time>start)));
 async function saveFixed(e:React.FormEvent){
   e.preventDefault();if(mutation.current||refreshing||!validFixed)return;
   mutation.current=true;setBusy(true);setError('');setNotice('');
   try{
     const result=await apiFetch<{message_ar:string}>('/schools/me/timetable/fixed-day',{method:'POST',body:JSON.stringify({classSectionId:fixedSection,dayOfWeek:fixedDay,lessonMinutes:minutes,periods:fixedRows.map(a=>({courseId:a!.id,teacherId:a!.teacher_id}))})});
     setNotice(result.message_ar);setFixedChoices({});onChanged();
   }catch(e){setError(e instanceof Error?e.message:'تعذر حفظ اليوم الدراسي');}
   finally{mutation.current=false;setBusy(false);}
 }
 async function save(e:React.FormEvent){
  e.preventDefault();if(mutation.current||refreshing||!selected)return;setError('');setNotice('');
  if(start>=end){setError('وقت النهاية يجب أن يكون بعد البداية');return;}
  if(conflict){setError('توجد حصة متعارضة للمعلم أو الشعبة');return;}
  mutation.current=true;setBusy(true);
  try{const r=await apiFetch<{message_ar:string}>('/schools/me/timetable',{method:'POST',body:JSON.stringify({classSectionId:section,courseId:selected.id,teacherId:selected.teacher_id,dayOfWeek:day,periodNumber:period,startTime:start,endTime:end})});setNotice(r.message_ar);onChanged();}
  catch(e){setError(e instanceof Error?e.message:'تعذر حفظ الحصة');}finally{mutation.current=false;setBusy(false);}
 }
 async function schedule(slot:Slot){
   if(mutation.current||refreshing||!lessonDate||lessonDate<todayDate||dateDay!==slot.day_of_week)return;mutation.current=true;setBusy(true);setError('');setNotice('');
   try{const r=await apiFetch<{message_ar:string}>('/schools/me/timetable/'+encodeURIComponent(slot.id)+'/schedule',{method:'POST',body:JSON.stringify({date:lessonDate})});setNotice(r.message_ar);}
   catch(e){setError(e instanceof Error?e.message:'تعذر جدولة الجلسة');}finally{mutation.current=false;setBusy(false);}
 }
 return <section className="teds-panel p-5 md:p-7 space-y-5" id="school-timetable">
 <div><h3 className="text-2xl font-extrabold text-[#0B2D5B]">الجدول الدراسي الأسبوعي</h3><p className="text-sm text-slate-600">العام الدراسي الحالي • توقيت اليمن • السبت إلى الخميس</p></div>
 <form onSubmit={saveFixed} className="border-2 border-[#D4AF37] rounded-xl bg-white p-4 space-y-4">
   <h4 className="font-extrabold text-[#0B2D5B]">تنظيم يوم دراسي ثابت — يبدأ الساعة 08:00 صباحًا</h4>
   <p className="text-sm text-slate-600">اختر الشعبة واليوم وعدد الحصص من 1 إلى 7. تُحسب المواعيد المتتالية تلقائيًا وفق مدة الحصة. يحفظ النموذج يومًا جديدًا كاملًا دون استبدال أي جدول سابق.</p>
   <div className="grid sm:grid-cols-2 lg:grid-cols-4 gap-3">
    <label className="text-sm font-bold">الشعبة<select className={field} value={fixedSection} onChange={e=>{setFixedSection(e.target.value);setFixedChoices({});}} required><option value="">اختر الشعبة</option>{sections.map(s=><option key={s.id} value={s.id}>{s.grade_name_ar} — {s.section_name}</option>)}</select></label>
    <label className="text-sm font-bold">اليوم<select className={field} value={fixedDay} onChange={e=>setFixedDay(e.target.value)}>{days.map(([k,l])=><option key={k} value={k}>{l}</option>)}</select></label>
    <label className="text-sm font-bold">عدد الحصص<select className={field} value={fixedCount} onChange={e=>setFixedCount(Number(e.target.value))}>{Array.from({length:7},(_,i)=><option key={i+1} value={i+1}>{i+1}</option>)}</select></label>
    <label className="text-sm font-bold">مدة الحصة بالدقائق<input className={field} type="number" min={15} max={90} step={1} required value={minutes} onChange={e=>setMinutes(Number(e.target.value))}/></label>
   </div>
   {alreadyPlanned&&<p role="alert" className="text-sm text-amber-800">هذا اليوم له جدول قائم. لن يحذف النظام حصصه أو يستبدلها.</p>}
   <div className="space-y-2">{fixedRows.map((a,i)=><label key={i} className="grid sm:grid-cols-[160px_1fr] items-center gap-2 rounded-lg bg-slate-50 p-2 text-sm"><span>الحصة {i+1} <span dir="ltr" className="block font-mono text-[#087568]">{clock(480+i*minutes)} – {clock(480+(i+1)*minutes)}</span></span><select className={field} required value={fixedChoices[i]||''} onChange={e=>setFixedChoices(prev=>({...prev,[i]:e.target.value}))}><option value="">اختر المادة والمعلم</option>{fixedOptions.map(o=><option key={o.id+':'+o.teacher_id} value={o.id+':'+o.teacher_id}>{o.title_ar} — {o.teacher_name_ar}</option>)}</select></label>)}</div>
   <p className="text-sm font-bold text-[#0B2D5B]">نهاية اليوم الدراسي: <span dir="ltr">{clock(480+fixedCount*minutes)}</span></p>
   <button disabled={busy||refreshing||!validFixed} className="teds-primary-button">حفظ اليوم الدراسي الثابت</button>
 </form>
 <form onSubmit={save} className="border rounded-xl bg-slate-50 p-4 space-y-3">
 <h4 className="font-bold text-[#0B2D5B]">إضافة حصة منفردة إلى جدول قائم</h4>
 <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-3">
 <label className="text-sm font-bold">الشعبة<select className={field} value={section} onChange={e=>{setSection(e.target.value);setAssignment('');}} required><option value="">اختر الشعبة</option>{sections.map(s=><option key={s.id} value={s.id}>{s.grade_name_ar} — {s.section_name}</option>)}</select></label>
 <label className="text-sm font-bold">المقرر والمعلم المسند<select className={field} value={assignment} onChange={e=>setAssignment(e.target.value)} required><option value="">اختر المقرر والمعلم</option>{options.map(a=><option key={a.id+':'+a.teacher_id} value={a.id+':'+a.teacher_id}>{a.title_ar} — {a.teacher_name_ar}</option>)}</select></label>
 <label className="text-sm font-bold">اليوم<select className={field} value={day} onChange={e=>setDay(e.target.value)}>{days.map(([v,l])=><option key={v} value={v}>{l}</option>)}</select></label>
 <label className="text-sm font-bold">رقم الحصة<select className={field} value={period} onChange={e=>setPeriod(Number(e.target.value))}>{Array.from({length:8},(_,i)=><option key={i+1} value={i+1}>الحصة {i+1}</option>)}</select></label>
 <label className="text-sm font-bold">من<input className={field} type="time" required value={start} onChange={e=>setStart(e.target.value)}/></label>
 <label className="text-sm font-bold">إلى<input className={field} type="time" required value={end} onChange={e=>setEnd(e.target.value)}/></label>
 </div>
 {section&&!options.length&&<p className="text-sm text-amber-800">لا يوجد مقرر مسند لمعلم نشط لهذه الشعبة. أنشئ المقرر وأسند التدريس أولاً وسيتم تحديث الجدول بعد حفظ الإسناد.</p>}
 {conflict&&<p role="alert" className="text-sm text-red-800">يتعارض الموعد مع حصة موجودة للمعلم أو الشعبة.</p>}
 <button disabled={busy||refreshing||!selected||!!conflict||start>=end} className="teds-primary-button">حفظ الحصة</button>
 </form>
 {error&&<p role="alert" className="bg-red-50 text-red-800 p-3 rounded-xl">{error}</p>}{notice&&<p role="status" className="bg-emerald-50 text-emerald-800 p-3 rounded-xl">{notice}</p>}
 <div className="grid sm:grid-cols-2 gap-3"><label className="text-sm font-bold">تصفية الشعبة<select className={field} value={filter} onChange={e=>setFilter(e.target.value)}><option value="">كل الشعب</option>{sections.map(s=><option key={s.id} value={s.id}>{s.grade_name_ar} — {s.section_name}</option>)}</select></label><label className="text-sm font-bold">تصفية المعلم<select className={field} value={teacherFilter} onChange={e=>setTeacherFilter(e.target.value)}><option value="">كل المعلمين</option>{teachers.map(([id,name])=><option key={id} value={id}>{name}</option>)}</select></label></div>
 <label className="block text-sm font-bold">تاريخ جلسة البث المطلوبة<input className={field} type="date" min={todayDate} value={lessonDate} onChange={e=>setLessonDate(e.target.value)}/></label><p className="text-xs text-slate-600">اختر تاريخًا يوافق يوم الحصة. تتاح الجدولة فقط في خلايا اليوم المطابق؛ يتحقق الخادم من الموعد والسنة الدراسية.</p>
 <div className="overflow-x-auto"><table className="w-full min-w-[850px] text-right text-xs border-collapse"><thead className="bg-[#0B2D5B] text-white"><tr><th className="p-3">الحصة</th>{days.map(([v,l])=><th key={v} className="p-3">{l}</th>)}</tr></thead><tbody>{Array.from({length:8},(_,i)=><tr key={i} className="border-b"><th className="p-3 bg-slate-100">{i+1}</th>{days.map(([v])=><td key={v} className="align-top p-2 border-l min-w-[120px]">{visible.filter(s=>s.day_of_week===v&&s.period_number===i+1).map(s=><article key={s.id} className="rounded-lg bg-blue-50 border border-blue-100 p-2 mb-1"><p className="font-bold text-[#0B2D5B]">{s.course_title_ar}</p><p>{s.section_name}</p><p>{s.teacher_name_ar}</p><p dir="ltr" className="text-right font-mono text-slate-600">{s.start_time}–{s.end_time}</p><button type="button" disabled={!lessonDate||busy||refreshing||lessonDate<todayDate||dateDay!==s.day_of_week} onClick={()=>schedule(s)} className="mt-2 underline font-bold text-[#0B2D5B] disabled:opacity-40">جدولة جلسة</button></article>)}</td>)}</tr>)}</tbody></table></div>
 {!visible.length&&<p className="text-slate-600">لا توجد حصص مطابقة للتصفية.</p>}
 <p className="text-xs text-slate-500">جدولة جلسة بتاريخ محدد تنشئ سجلاً للحصة في الاستوديو؛ لا يبدأ البث تلقائياً.</p>
 </section>;
}
