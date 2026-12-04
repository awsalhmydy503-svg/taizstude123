'use client';
import {useEffect,useRef,useState} from 'react';
import {apiFetch} from '@/lib/api';
type Row={session_id:string;student_id:string;student_number:string;student_name:string;grade_name:string;section_name:string;lesson_title:string;teacher_name:string;scheduled_start:string;session_status:string;status:string};
type Report={rows:Row[];counts:Record<string,number>;from:string;to:string;page:number};
const labels:Record<string,string>={present:'حاضر',late:'متأخر',absent:'غائب',excused:'غائب بعذر',unreviewed:'غير مرصود'};
const colors:Record<string,string>={present:'bg-emerald-50 text-emerald-800',late:'bg-amber-50 text-amber-900',absent:'bg-red-50 text-red-800',excused:'bg-blue-50 text-blue-800',unreviewed:'bg-slate-100 text-slate-700'};
function today(){const p=new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Aden',year:'numeric',month:'2-digit',day:'2-digit'}).formatToParts(new Date());return ['year','month','day'].map(k=>p.find(x=>x.type===k)?.value).join('-');}
export default function AttendanceReport({staff=false,studentId}:{staff?:boolean;studentId?:string}){
 const [date,setDate]=useState(today),[period,setPeriod]=useState('week'),[page,setPage]=useState(0),[revision,setRevision]=useState(0);
 const [report,setReport]=useState<Report|null>(null),[loading,setLoading]=useState(true),[error,setError]=useState(''),[notice,setNotice]=useState(''),[busy,setBusy]=useState(false);
 const [search,setSearch]=useState(''),[query,setQuery]=useState('');
 const lock=useRef(false);
 useEffect(()=>{const controller=new AbortController();let active=true;setReport(null);setLoading(true);setError('');
  const p=new URLSearchParams({date,period,page:String(page),search:query});if(studentId)p.set('studentId',studentId);
  apiFetch<Report>('/attendance/report?'+p.toString(),{signal:controller.signal,cache:'no-store'}).then(d=>{if(active)setReport(d);}).catch(e=>{if(active)setError(e instanceof Error?e.message:'تعذر تحميل الكشف');}).finally(()=>{if(active)setLoading(false);});
  return()=>{active=false;controller.abort();};
 },[date,period,page,query,revision,studentId]);
 async function mark(row:Row,status:string){if(lock.current||loading||!status||status===row.status)return;
  if(!window.confirm('اعتماد حالة '+labels[status]+' للطالب '+row.student_name+'؟'))return;
  lock.current=true;setBusy(true);setError('');setNotice('');
  try{const d=await apiFetch<{message_ar:string}>('/attendance/sessions/'+encodeURIComponent(row.session_id)+'/mark',{method:'POST',body:JSON.stringify({studentId:row.student_id,status})});setNotice(d.message_ar);setRevision(v=>v+1);}
  catch(e){setError(e instanceof Error?e.message:'تعذر حفظ الحالة');}
  finally{lock.current=false;setBusy(false);}
 }
 return <section id="attendance-report" className="teds-panel p-4 md:p-6 space-y-4">
  <div className="flex flex-wrap justify-between gap-3"><div><h3 className="text-xl font-extrabold text-[#0B2D5B]">كشف الحضور والغياب</h3><p className="text-sm text-slate-600">لكل حصة مدرسية بدأت أو انتهت في العام الحالي • توقيت اليمن</p></div><button disabled={loading||busy} onClick={()=>setRevision(v=>v+1)} className="teds-primary-button">تحديث الكشف</button></div>
  <div className="grid sm:grid-cols-2 gap-3"><label className="text-sm font-bold">الفترة<select className="block w-full border rounded-lg p-2 mt-1" value={period} disabled={busy} onChange={e=>{setPeriod(e.target.value);setPage(0);}}><option value="day">يومي</option><option value="week">أسبوعي (السبت–الجمعة)</option><option value="month">شهري</option></select></label><label className="text-sm font-bold">التاريخ<input type="date" value={date} max={today()} disabled={busy} className="block w-full border rounded-lg p-2 mt-1" onChange={e=>{if(e.target.value){setDate(e.target.value);setPage(0);}}}/></label></div>
  {staff&&<form className="flex gap-2 flex-wrap" onSubmit={e=>{e.preventDefault();setQuery(search.trim());setPage(0);}}><input aria-label="بحث الطالب" placeholder="اسم الطالب أو رقمه المدرسي" maxLength={100} value={search} onChange={e=>setSearch(e.target.value)} className="flex-1 border rounded-lg p-2"/><button disabled={busy} className="teds-primary-button">بحث</button></form>}
  {notice&&<p role="status" className="bg-emerald-50 text-emerald-800 p-3 rounded-lg">{notice}</p>}
  {error&&<p role="alert" className="bg-red-50 text-red-800 p-3 rounded-lg">{error}</p>}
  {loading&&<p role="status">جارٍ تحميل الكشف...</p>}
  {report&&<><p className="text-sm">من {report.from} إلى {report.to} • إجمالي سجلات الحصص والطلاب: {report.counts.total}</p>
   <div className="grid grid-cols-2 lg:grid-cols-5 gap-2">{Object.entries(labels).map(([k,v])=><div key={k} className={'rounded-lg p-3 '+colors[k]}><p className="text-xs">{v}</p><strong className="text-xl">{report.counts[k+'_count']||0}</strong></div>)}</div>
   <div className="overflow-x-auto"><table className="w-full text-sm text-right min-w-[760px]"><thead className="bg-[#0B2D5B] text-white"><tr>{['الطالب','الصف والشعبة','الحصة','الموعد','الحالة',...(staff?['اعتماد الحالة']:[])].map(h=><th key={h} className="p-2">{h}</th>)}</tr></thead><tbody>{report.rows.map(row=><tr key={row.session_id+':'+row.student_id} className="border-b"><td className="p-2">{row.student_name}<p className="text-xs text-slate-500">{row.student_number}</p></td><td className="p-2">{row.grade_name} / {row.section_name}</td><td className="p-2">{row.lesson_title}<p className="text-xs">{row.teacher_name}</p></td><td className="p-2">{new Date(row.scheduled_start).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})}</td><td className="p-2"><span className={'rounded-lg px-2 py-1 '+(colors[row.status]||'')}>{labels[row.status]||row.status}</span></td>{staff&&<td className="p-2"><select aria-label="اعتماد الحضور" disabled={busy||loading} value="" onChange={e=>void mark(row,e.target.value)} className="border rounded-lg p-2"><option value="">اختر الحالة</option>{Object.entries(labels).filter(([k])=>k!=='unreviewed'&&(row.session_status==='ended'||k==='present'||k==='late')).map(([k,v])=><option key={k} value={k}>{v}</option>)}</select></td>}</tr>)}</tbody></table></div>
   {!report.rows.length&&<p className="text-sm text-slate-600">لا توجد سجلات مطابقة في هذه الصفحة.</p>}
   <div className="flex justify-between gap-2"><button disabled={page===0||busy} onClick={()=>setPage(v=>v-1)} className="teds-shortcut">السابق</button><span>صفحة {page+1}</span><button disabled={(page+1)*100>=report.counts.total||busy} onClick={()=>setPage(v=>v+1)} className="teds-shortcut">التالي</button></div>
  </>}
  <p className="text-xs text-slate-600">غير مرصود لا يعني غائبًا. يعتمد الغياب أو العذر بعد انتهاء الحصة. الحضور المسجل عند الدخول لا يثبت استمرار مشاهدة الفيديو. هذا الكشف للحصص المدرسية المحلية والقيد الحالي، وليس سجلًا تاريخيًا لجميع الأعوام أو القاعات المركزية.</p>
 </section>;
}
