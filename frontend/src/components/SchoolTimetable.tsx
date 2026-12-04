'use client';
import {useEffect,useState} from 'react';
import {apiFetch} from '@/lib/api';
type Section={id:string;grade_name_ar:string;section_name:string};
type Assignment={id:string;class_section_id:string;title_ar:string;teacher_id:string;teacher_name_ar:string};
type Slot={id:string;day_of_week:string;period_number:number;start_time:string;end_time:string;course_title_ar:string;section_name:string;teacher_name_ar:string;class_section_id:string;teacher_id:string};
const days=[['saturday','السبت'],['sunday','الأحد'],['monday','الاثنين'],['tuesday','الثلاثاء'],['wednesday','الأربعاء'],['thursday','الخميس']];
type WeekResult={created:number;existing:number;failed:number;outcomes:{slot_id:string;date?:string;period_number?:number;course_title_ar?:string;status:string;message_ar:string}[]};
const field='w-full rounded-xl border bg-white p-2.5 text-sm';
export default function SchoolTimetable({sections,assignments,slots,onChanged}:{sections:Section[];assignments:Assignment[];slots:Slot[];onChanged:()=>void}){
 const [section,setSection]=useState(''),[assignment,setAssignment]=useState(''),[day,setDay]=useState('saturday'),[period,setPeriod]=useState(1),[start,setStart]=useState('08:00'),[end,setEnd]=useState('08:45');
 const [lessonDate,setLessonDate]=useState('');
 const [weekStart,setWeekStart]=useState(''),[weekResult,setWeekResult]=useState<WeekResult|null>(null);
 const [filter,setFilter]=useState(''),[teacherFilter,setTeacherFilter]=useState(''),[busy,setBusy]=useState(false),[error,setError]=useState(''),[notice,setNotice]=useState('');
 const options=assignments.filter(a=>a.class_section_id===section&&a.teacher_id);
 const selected=options.find(a=>a.id+':'+a.teacher_id===assignment);
 const teachers=Array.from(new Map([...assignments,...slots].map(a=>[a.teacher_id,a.teacher_name_ar])).entries()).filter(([id])=>!!id);
 const visible=slots.filter(s=>(!filter||s.class_section_id===filter)&&(!teacherFilter||s.teacher_id===teacherFilter));
 const daySlots=slots.filter(s=>s.class_section_id===section&&s.day_of_week===day);
 const previous=daySlots.find(s=>s.period_number===period-1);
 const previousEnd=previous?.end_time.slice(0,5);
 useEffect(()=>{
   const nextStart=period===1?'08:00':previousEnd||'';
   setStart(nextStart);
   if(!nextStart){setEnd('');return;}
   const [h,m]=nextStart.split(':').map(Number);
   const total=h*60+m+45;
   setEnd(total<1440?String(Math.floor(total/60)).padStart(2,'0')+':'+String(total%60).padStart(2,'0'):'');
 },[section,day,period,previousEnd]);
 const invalidTime=!start||!end||start>=end||(period===1?start!=='08:00':start<='08:00');
 const conflict=selected&&slots.some(s=>s.day_of_week===day&&(s.class_section_id===section||s.teacher_id===selected.teacher_id)&&(s.period_number===period||(s.start_time<end&&s.end_time>start)));
 async function save(e:React.FormEvent){
  e.preventDefault();if(busy||!selected)return;setError('');setNotice('');
  if(invalidTime){setError('تبدأ الحصة الأولى 08:00؛ اختر وقت بداية ونهاية صالحين للحصص التالية');return;}
  if(conflict){setError('توجد حصة متعارضة للمعلم أو الشعبة');return;}
  setBusy(true);
  try{const r=await apiFetch<{message_ar:string}>('/schools/me/timetable',{method:'POST',body:JSON.stringify({classSectionId:section,courseId:selected.id,teacherId:selected.teacher_id,dayOfWeek:day,periodNumber:period,startTime:start,endTime:end})});setNotice(r.message_ar);onChanged();}
  catch(e){setError(e instanceof Error?e.message:'تعذر حفظ الحصة');}finally{setBusy(false);}
 }
 async function scheduleWeek(){
   if(busy||!filter||!weekStart)return;
   if(new Date(weekStart+'T12:00:00Z').getUTCDay()!==6){setError('اختر يوم السبت لبداية الأسبوع');return;}
   if(!window.confirm('إنشاء جلسات الأسبوع للشعبة المختارة؟ لن يبدأ البث تلقائياً.'))return;
   setBusy(true);setError('');setNotice('');setWeekResult(null);
   try{
     const result=await apiFetch<WeekResult>('/schools/me/timetable/schedule-week',{method:'POST',body:JSON.stringify({classSectionId:filter,weekStart})});
     setWeekResult(result);
   }catch(e){setError((e instanceof Error?e.message:'تعذر إكمال الطلب')+' — يمكن إعادة المحاولة؛ لن تتكرر الجلسات المحفوظة.');}
   finally{setBusy(false);}
 }
 async function schedule(slot:Slot){
   if(busy||!lessonDate)return;setBusy(true);setError('');setNotice('');
   try{const r=await apiFetch<{message_ar:string}>('/schools/me/timetable/'+encodeURIComponent(slot.id)+'/schedule',{method:'POST',body:JSON.stringify({date:lessonDate})});setNotice(r.message_ar);}
   catch(e){setError(e instanceof Error?e.message:'تعذر جدولة الجلسة');}finally{setBusy(false);}
 }
 return <section className="teds-panel p-5 md:p-7 space-y-5" id="school-timetable">
 <div><h3 className="text-2xl font-extrabold text-[#0B2D5B]">الجدول الدراسي الأسبوعي</h3><p className="text-sm text-slate-600">العام الدراسي الحالي • توقيت اليمن • السبت إلى الخميس • 1–7 حصص تبدأ من 08:00</p></div>
 <form onSubmit={save} className="border rounded-xl bg-slate-50 p-4 space-y-3">
 <h4 className="font-bold text-[#0B2D5B]">إضافة حصة دراسية</h4>
 <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-3">
 <label className="text-sm font-bold">الشعبة<select className={field} value={section} onChange={e=>{setSection(e.target.value);setAssignment('');}} required><option value="">اختر الشعبة</option>{sections.map(s=><option key={s.id} value={s.id}>{s.grade_name_ar} — {s.section_name}</option>)}</select></label>
 <label className="text-sm font-bold">المقرر والمعلم المسند<select className={field} value={assignment} onChange={e=>setAssignment(e.target.value)} required><option value="">اختر المقرر والمعلم</option>{options.map(a=><option key={a.id+':'+a.teacher_id} value={a.id+':'+a.teacher_id}>{a.title_ar} — {a.teacher_name_ar}</option>)}</select></label>
 <label className="text-sm font-bold">اليوم<select className={field} value={day} onChange={e=>setDay(e.target.value)}>{days.map(([v,l])=><option key={v} value={v}>{l}</option>)}</select></label>
 <label className="text-sm font-bold">رقم الحصة<select className={field} value={period} onChange={e=>setPeriod(Number(e.target.value))}>{Array.from({length:7},(_,i)=><option key={i+1} value={i+1}>الحصة {i+1}</option>)}</select></label>
 <label className="text-sm font-bold">من<input className={field} type="time" required readOnly={period===1} min={period===1?'08:00':'08:01'} value={start} onChange={e=>setStart(e.target.value)}/></label>
 <label className="text-sm font-bold">إلى<input className={field} type="time" required value={end} onChange={e=>setEnd(e.target.value)}/></label>
 </div>
 {section&&!options.length&&<p className="text-sm text-amber-800">لا يوجد مقرر مسند لمعلم نشط لهذه الشعبة. أنشئ المقرر وأسند التدريس أولاً ثم حدّث بيانات المدرسة.</p>}
 {conflict&&<p role="alert" className="text-sm text-red-800">يتعارض الموعد مع حصة موجودة للمعلم أو الشعبة.</p>}
 <p className="text-xs text-slate-600">تُقترح بداية الحصة التالية من نهاية الحصة السابقة، والمدة المقترحة 45 دقيقة قابلة للتعديل وفق قرار الإدارة.</p>
 <button disabled={busy||!selected||!!conflict||invalidTime} className="teds-primary-button">حفظ الحصة</button>
 </form>
 {error&&<p role="alert" className="bg-red-50 text-red-800 p-3 rounded-xl">{error}</p>}{notice&&<p role="status" className="bg-emerald-50 text-emerald-800 p-3 rounded-xl">{notice}</p>}
 <div className="grid sm:grid-cols-2 gap-3"><label className="text-sm font-bold">تصفية الشعبة<select className={field} value={filter} disabled={busy} onChange={e=>{setFilter(e.target.value);setWeekResult(null);}}><option value="">كل الشعب</option>{sections.map(s=><option key={s.id} value={s.id}>{s.grade_name_ar} — {s.section_name}</option>)}</select></label><label className="text-sm font-bold">تصفية المعلم<select className={field} value={teacherFilter} onChange={e=>setTeacherFilter(e.target.value)}><option value="">كل المعلمين</option>{teachers.map(([id,name])=><option key={id} value={id}>{name}</option>)}</select></label></div>
 <div className="border rounded-xl p-4 bg-slate-50 space-y-3">
 <h4 className="font-bold text-[#0B2D5B]">جدولة جلسات أسبوع كامل للشعبة</h4>
 <p className="text-sm text-slate-600">اختر شعبة من التصفية أعلاه، وحدد تاريخ السبت. تُنشأ الجلسات بحسب الجدول الثابت، ويظهر تقرير بنتيجة كل حصة؛ ولا يتكرر الموعد المحفوظ.</p>
 <label className="block text-sm font-bold">بداية الأسبوع (السبت)<input className={field} type="date" disabled={busy} value={weekStart} onChange={e=>{setWeekStart(e.target.value);setWeekResult(null);}}/></label>
 <button type="button" className="teds-primary-button" disabled={busy||!filter||!weekStart} onClick={()=>void scheduleWeek()}>{busy?'جارٍ تنفيذ الطلب...':'جدولة الأسبوع للشعبة المختارة'}</button>
 {weekResult&&<div role="status" className="space-y-2"><p className="font-bold">جديدة: {weekResult.created} • موجودة سابقاً: {weekResult.existing} • غير مجدولة: {weekResult.failed}</p>
 <details><summary className="cursor-pointer font-bold">تفاصيل نتائج الحصص</summary><div className="max-h-80 overflow-auto space-y-1 mt-2">{weekResult.outcomes.map(o=><p key={o.slot_id} className={'text-sm rounded p-2 '+(o.status==='failed'?'bg-red-50 text-red-800':'bg-white text-slate-700')}>{o.date} — الحصة {o.period_number} — {o.course_title_ar} — {o.message_ar}</p>)}</div></details></div>}
 </div>
 <label className="block text-sm font-bold">تاريخ جلسة البث المطلوبة<input className={field} type="date" value={lessonDate} onChange={e=>setLessonDate(e.target.value)}/></label><p className="text-xs text-slate-600">اختر تاريخاً يوافق يوم الحصة ثم اضغط جدولة جلسة داخل خلية الجدول.</p>
 <div className="overflow-x-auto"><table className="w-full min-w-[850px] text-right text-xs border-collapse"><thead className="bg-[#0B2D5B] text-white"><tr><th className="p-3">الحصة</th>{days.map(([v,l])=><th key={v} className="p-3">{l}</th>)}</tr></thead><tbody>{Array.from({length:slots.some(s=>s.period_number===8)?8:7},(_,i)=><tr key={i} className="border-b"><th className="p-3 bg-slate-100">{i+1}{i===7?' (قديم)':''}</th>{days.map(([v])=><td key={v} className="align-top p-2 border-l min-w-[120px]">{visible.filter(s=>s.day_of_week===v&&s.period_number===i+1).map(s=><article key={s.id} className="rounded-lg bg-blue-50 border border-blue-100 p-2 mb-1"><p className="font-bold text-[#0B2D5B]">{s.course_title_ar}</p><p>{s.section_name}</p><p>{s.teacher_name_ar}</p><p dir="ltr" className="text-right font-mono text-slate-600">{s.start_time}–{s.end_time}</p><button type="button" disabled={!lessonDate||busy} onClick={()=>schedule(s)} className="mt-2 underline font-bold text-[#0B2D5B] disabled:opacity-40">جدولة جلسة</button></article>)}</td>)}</tr>)}</tbody></table></div>
 {!visible.length&&<p className="text-slate-600">لا توجد حصص مطابقة للتصفية.</p>}
 <p className="text-xs text-slate-500">جدولة جلسة بتاريخ محدد تنشئ سجلاً للحصة في الاستوديو؛ لا يبدأ البث تلقائياً.</p>
 </section>;
}
