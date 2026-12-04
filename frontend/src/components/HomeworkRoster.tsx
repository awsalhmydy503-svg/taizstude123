'use client';
import {useEffect,useState} from 'react';
import {apiFetch} from '@/lib/api';
type Row={student_id:string;student_number:string;student_name:string;submission_id:string|null;score:number|null;submitted_at:string|null;status:string};
type Data={counts:Record<string,number>;rows:Row[];page:number};
const labels:Record<string,string>={all:'الكل',graded:'تم التصحيح',submitted:'بانتظار التصحيح',open:'لم يسلّم بعد',overdue:'انتهى الموعد دون تسليم'};
export default function HomeworkRoster({homeworkId,maxScore}:{homeworkId:string;maxScore:number}){
 const [data,setData]=useState<Data|null>(null),[error,setError]=useState(''),[loading,setLoading]=useState(true);
 const [status,setStatus]=useState('all'),[search,setSearch]=useState(''),[query,setQuery]=useState(''),[page,setPage]=useState(0),[revision,setRevision]=useState(0);
 useEffect(()=>{const controller=new AbortController();let active=true;setLoading(true);setData(null);setError('');
  const params=new URLSearchParams({status,search:query,page:String(page)});
  apiFetch<Data>('/homework/'+encodeURIComponent(homeworkId)+'/roster?'+params,{signal:controller.signal,cache:'no-store'}).then(d=>{if(active)setData(d);}).catch(e=>{if(active)setError(e instanceof Error?e.message:'تعذر تحميل كشف المتابعة');}).finally(()=>{if(active)setLoading(false);});
  return()=>{active=false;controller.abort();};
 },[homeworkId,status,query,page,revision]);
 const total=data?.counts[status==='all'?'total':status]||0;
 return <section className="rounded-xl border border-slate-200 p-4 space-y-3">
  <div className="flex flex-wrap justify-between gap-2"><div><h5 className="font-bold text-[#0B2D5B]">متابعة جميع طلاب الشعبة</h5><p className="text-xs text-slate-600">القيد الحالي المعتمد عند نشر الواجب؛ الغياب عن التسليم لا يعني درجة صفر تلقائيًا.</p></div><button type="button" disabled={loading} onClick={()=>setRevision(v=>v+1)} className="teds-shortcut">تحديث الكشف</button></div>
  <form className="flex flex-wrap gap-2" onSubmit={e=>{e.preventDefault();setPage(0);setQuery(search.trim());}}><input aria-label="البحث عن الطالب" maxLength={100} placeholder="اسم الطالب أو رقمه المدرسي" value={search} onChange={e=>setSearch(e.target.value)} className="flex-1 border rounded-lg p-2 text-sm"/><button className="teds-primary-button">بحث</button></form>
  <label className="block text-sm">حالة الواجب<select value={status} onChange={e=>{setStatus(e.target.value);setPage(0);}} className="block w-full border rounded-lg p-2">{Object.entries(labels).map(([k,v])=><option key={k} value={k}>{v}</option>)}</select></label>
  {loading&&<p role="status">جارٍ تحميل الكشف...</p>}{error&&<p role="alert" className="text-red-800">{error}</p>}
  {data&&<><div className="grid grid-cols-2 lg:grid-cols-4 gap-2">{Object.entries(labels).filter(([k])=>k!=='all').map(([k,v])=><div key={k} className="rounded-lg bg-slate-50 border p-2"><p className="text-xs">{v}</p><strong className="text-lg text-[#0B2D5B]">{data.counts[k]||0}</strong></div>)}</div>
  <div className="overflow-x-auto"><table className="w-full text-right text-sm"><thead className="bg-[#0B2D5B] text-white"><tr>{['الطالب','الحالة','الدرجة','وقت التسليم'].map(v=><th key={v} className="p-2">{v}</th>)}</tr></thead><tbody>{data.rows.map(s=><tr key={s.student_id} className="border-b"><td className="p-2">{s.student_name}<p className="text-xs text-slate-500">{s.student_number}</p></td><td className="p-2">{labels[s.status]}</td><td className="p-2">{s.score===null?'—':s.score+' / '+maxScore}</td><td className="p-2">{s.submitted_at?new Date(s.submitted_at).toLocaleString('ar-YE',{timeZone:'Asia/Aden'}):'—'}</td></tr>)}</tbody></table></div>
  {!data.rows.length&&<p className="text-sm text-slate-600">لا توجد سجلات مطابقة.</p>}
  <div className="flex items-center justify-between gap-2"><button type="button" disabled={page===0} onClick={()=>setPage(v=>v-1)} className="teds-shortcut">السابق</button><span className="text-sm">صفحة {page+1} • {total} طالب</span><button type="button" disabled={(page+1)*100>=total} onClick={()=>setPage(v=>v+1)} className="teds-shortcut">التالي</button></div></>}
 </section>;
}
