'use client';
import {useEffect,useRef,useState} from 'react';
import {apiFetch} from '@/lib/api';
type Session={id:string;title_ar:string;section_name:string;session_status:string;scheduled_start:string};
type Student={student_id:string;student_number:string;student_name_ar:string;status:string|null};
const labels:Record<string,string>={present:'حاضر',late:'متأخر',absent:'غائب',excused:'معذور'};
export default function AttendanceManagement(){
 const [sessions,setSessions]=useState<Session[]>([]),[selected,setSelected]=useState(''),[rows,setRows]=useState<Student[]>([]);
 const [busy,setBusy]=useState(false),[error,setError]=useState(''),[message,setMessage]=useState(''),[drafts,setDrafts]=useState<Record<string,string>>({});
 const lock=useRef(false),version=useRef(0);
 async function run(action:(v:number)=>Promise<void>){
   if(lock.current)return;lock.current=true;const v=++version.current;setBusy(true);setError('');setMessage('');
   try{await action(v);}catch(e){if(v===version.current)setError(e instanceof Error?e.message:'تعذر تنفيذ الطلب');}
   finally{if(v===version.current){lock.current=false;setBusy(false);}}
 }
 async function loadSessions(){await run(async v=>{setRows([]);setSelected('');setDrafts({});setSessions([]);
   const items=await apiFetch<Session[]>('/attendance/manage/sessions',{cache:'no-store'});
   if(v===version.current)setSessions(items);
 });}
 async function loadRoster(id:string){await run(async v=>{setSelected(id);setRows([]);setDrafts({});
   if(!id)return;
   const items=await apiFetch<Student[]>('/attendance/manage/sessions/'+encodeURIComponent(id),{cache:'no-store'});
   if(v===version.current)setRows(items);
 });}
 useEffect(()=>{void loadSessions();return()=>{version.current++;lock.current=false;};},[]);
 async function save(row:Student){const id=selected,status=drafts[row.student_id];if(!id||!status)return;
   await run(async v=>{
     const result=await apiFetch<{status:string}>('/attendance/manage/sessions/'+encodeURIComponent(id),{method:'PUT',body:JSON.stringify({studentId:row.student_id,status,expectedStatus:row.status})});
     if(v!==version.current)return;
     setRows(old=>old.map(r=>r.student_id===row.student_id?{...r,status:result.status}:r));
     setDrafts(old=>{const next={...old};delete next[row.student_id];return next;});setMessage('تم حفظ الحالة في سجل الحضور');
   });
 }
 const session=sessions.find(s=>s.id===selected);
 return <section id="attendance-management" className="teds-panel p-5 space-y-4">
 <div className="flex flex-wrap justify-between gap-2"><div><h3 className="text-xl font-extrabold text-[#0B2D5B]">رصد حضور الطلاب</h3><p className="text-sm text-slate-600">كشف الشعبة للحصص المباشرة والمنتهية (أحدث 100 حصة). لا يُحتسب غير المسجل غائباً تلقائياً.</p></div><button disabled={busy} className="teds-primary-button" onClick={()=>void loadSessions()}>تحديث الحصص</button></div>
 {error&&<p role="alert" className="text-red-800">{error}</p>}{message&&<p role="status" className="text-green-800">{message}</p>}{busy&&<p role="status">جارٍ معالجة الطلب...</p>}
 <label className="block text-sm font-bold">الحصة<select className="w-full border rounded-lg p-2" value={selected} disabled={busy} onChange={e=>void loadRoster(e.target.value)}><option value="">اختر حصة</option>{sessions.map(s=><option key={s.id} value={s.id}>{s.title_ar} — {s.section_name} — {new Date(s.scheduled_start).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})}</option>)}</select></label>
 {!busy&&!sessions.length&&!error&&<p>لا توجد حصص ضمن نطاقك.</p>}
 {session&&<><button className="teds-shortcut" disabled={busy} onClick={()=>void loadRoster(selected)}>تحديث الكشف</button>
 <p className="text-sm">عدد الطلاب: {rows.length} • غير مرصود: {rows.filter(r=>!r.status).length} • {session.session_status==='live'?'حصة مباشرة — الغياب والعذر بعد الإنهاء':'حصة منتهية'}</p>
 <div className="overflow-x-auto"><table className="w-full text-sm text-right"><thead className="bg-[#0B2D5B] text-white"><tr>{['الطالب','الرقم','الحالة الحالية','تعديل الحالة','حفظ'].map(h=><th key={h} className="p-3">{h}</th>)}</tr></thead><tbody>
 {rows.map(r=><tr key={r.student_id} className="border-b"><td className="p-3">{r.student_name_ar}</td><td className="p-3">{r.student_number}</td><td className="p-3">{r.status?labels[r.status]:'غير مرصود'}</td><td className="p-3"><select aria-label={'حالة '+r.student_name_ar} disabled={busy} className="border rounded p-2" value={drafts[r.student_id]||''} onChange={e=>setDrafts(old=>({...old,[r.student_id]:e.target.value}))}><option value="">اختر الحالة</option>{Object.entries(labels).filter(([k])=>session.session_status==='ended'||k==='present'||k==='late').map(([k,v])=><option key={k} value={k}>{v}</option>)}</select></td><td className="p-3"><button className="teds-primary-button" disabled={busy||!drafts[r.student_id]} onClick={()=>void save(r)}>حفظ</button></td></tr>)}
 </tbody></table></div>{!rows.length&&!busy&&!error&&<p>لا يوجد طلاب بقيد نشط في الشعبة.</p>}</>}
 </section>;
}
