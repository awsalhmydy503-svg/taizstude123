'use client';
import {useEffect,useRef,useState} from 'react';
import {apiFetch} from '@/lib/api';
import {downloadReport,printReport,type Cell} from '@/lib/reportExport';

type Row={school_id:string;school_name:string;district_name:string;day:string;ended_lessons:number;recorded:number;present:number;late:number;absent:number;excused:number};
type Data={from:string;to:string;rows:Row[];scope:string;generated_at:string};
const metrics=[['ended_lessons','الحصص المنتهية'],['recorded','السجلات المثبتة'],['present','حاضر'],['late','متأخر'],['absent','غياب مسجل'],['excused','غياب بعذر']] as const;
const note='يعرض التقرير سجلات الحضور المسجلة للحصص المدرسية المنتهية، بحسب تاريخ الحصة بتوقيت اليمن. عدم وجود سجل لا يعني الغياب، ولا تمثل السجلات نسبة حضور جميع الطلبة. لا يشمل البث المركزي.';
const number=(n:number)=>n.toLocaleString('ar-YE');
function today(){const p=new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Aden',year:'numeric',month:'2-digit',day:'2-digit'}).formatToParts(new Date());return ['year','month','day'].map(k=>p.find(x=>x.type===k)?.value).join('-');}
function shift(day:string,delta:number){const d=new Date(day+'T12:00:00Z');d.setUTCDate(d.getUTCDate()+delta);return d.toISOString().slice(0,10);}
export default function AttendanceReports(){
 const [from,setFrom]=useState(''),[to,setTo]=useState(''),[data,setData]=useState<Data|null>(null),[loading,setLoading]=useState(false),[error,setError]=useState(''),[search,setSearch]=useState('');
 const generation=useRef(0);const controller=useRef<AbortController|null>(null);
 useEffect(()=>{const d=today();setFrom(d);setTo(d);return()=>{generation.current++;controller.current?.abort();};},[]);
 function invalidate(){generation.current++;controller.current?.abort();setLoading(false);setData(null);setError('');}
 function preset(days:number){const d=today();invalidate();setTo(d);setFrom(shift(d,1-days));}
 async function load(){
   if(!from||!to||from>to||to>today()||Date.parse(to)-Date.parse(from)>30*86400000){setError('اختر فترة صحيحة لا تزيد على 31 يوماً ولا تتجاوز اليوم.');return;}
   controller.current?.abort();const abort=new AbortController();controller.current=abort;const version=++generation.current;
   setLoading(true);setData(null);setError('');
   try{const r=await apiFetch<Data>('/learning-reports/attendance?'+new URLSearchParams({from,to}),{cache:'no-store',signal:abort.signal});if(!Array.isArray(r.rows)||r.from!==from||r.to!==to)throw new Error('استجابة التقرير غير صالحة');if(version===generation.current)setData(r);}
   catch(e){if(version===generation.current)setError(e instanceof Error?e.message:'تعذر تحميل تقرير الحضور');}
   finally{if(version===generation.current)setLoading(false);}
 }
 const rows=(data?.rows||[]).filter(r=>!search.trim()||r.school_name.includes(search.trim())||r.district_name.includes(search.trim()));
 const total=(key:typeof metrics[number][0])=>rows.reduce((n,r)=>n+Number(r[key]||0),0);
 const head=['التاريخ','المدرسة','المديرية',...metrics.map(([,v])=>v)];
 const values=():Cell[][]=>rows.map(r=>[r.day,r.school_name,r.district_name,...metrics.map(([k])=>Number(r[k]))]);
 const summary=():Cell[][]=>metrics.map(([k,v])=>[v,total(k)]);
 const metadata=()=>['الفترة: '+data?.from+' إلى '+data?.to,'التصفية: '+(search.trim()||'جميع المدارس المخولة'),'عدد صفوف التقرير: '+rows.length];
 function exportData(print:boolean){if(!data||loading||!rows.length)return;try{if(print)printReport('تقرير الحضور والغياب',metadata(),head,values(),summary(),note);else downloadReport([['تقرير الحضور والغياب'],...metadata().map(v=>[v]),[],['المؤشر','القيمة'],...summary(),[],head,...values(),[],[note]],'taiz-attendance-'+data.from+'-'+data.to+'.csv');}catch(e){setError(e instanceof Error?e.message:'تعذر التصدير');}}
 return <section id="attendance-reports" className="teds-panel p-4 md:p-6 space-y-4" dir="rtl">
  <div><h3 className="teds-workspace-section-title text-xl">تقارير الحضور والغياب</h3><p className="text-sm text-slate-600 mt-1">متابعة السجلات اليومية والأسبوعية والشهرية للمدارس المخولة.</p></div>
  <div className="flex flex-wrap gap-2">{[[1,'اليوم'],[7,'آخر 7 أيام'],[30,'آخر 30 يوماً']].map(([days,label])=><button type="button" key={days} className="teds-shortcut" onClick={()=>preset(Number(days))}>{label}</button>)}</div>
  <form className="grid sm:grid-cols-3 gap-3 items-end" onSubmit={e=>{e.preventDefault();void load();}}>
   <label className="text-sm font-bold">من<input type="date" required value={from} max={to||undefined} className="block w-full border p-2" onChange={e=>{invalidate();setFrom(e.target.value);}}/></label>
   <label className="text-sm font-bold">إلى<input type="date" required value={to} min={from||undefined} max={today()} className="block w-full border p-2" onChange={e=>{invalidate();setTo(e.target.value);}}/></label>
   <button className="teds-primary-button" disabled={loading||!from||!to}>{loading?'جارٍ تحميل التقرير...':'عرض التقرير'}</button>
  </form>
  {error&&<p role="alert" className="rounded-xl bg-red-50 text-red-800 p-3">{error}</p>}
  {loading&&<p role="status">جارٍ استرجاع السجلات...</p>}
  {data&&<><div className="flex flex-wrap justify-between items-end gap-2"><label className="text-sm font-bold">بحث عن مدرسة أو مديرية<input className="block border p-2 w-full" value={search} onChange={e=>setSearch(e.target.value)}/></label><div className="flex flex-wrap gap-2"><button type="button" className="teds-primary-button" disabled={!rows.length} onClick={()=>exportData(false)}>تصدير Excel (CSV)</button><button type="button" className="teds-shortcut" disabled={!rows.length} onClick={()=>exportData(true)}>طباعة / PDF</button></div></div>
  <div className="grid grid-cols-2 md:grid-cols-3 gap-3">{metrics.map(([k,label])=><div key={k} className="teds-kpi-card"><p className="teds-kpi-label">{label}</p><p className="teds-kpi-value">{number(total(k))}</p></div>)}</div>
  {rows.length>0?<div className="overflow-x-auto"><table className="w-full text-sm text-right"><thead className="bg-[#0B2D5B] text-white"><tr>{head.map(h=><th className="p-3" key={h}>{h}</th>)}</tr></thead><tbody>{rows.map(r=><tr key={r.school_id+':'+r.day} className="border-b"><td className="p-3">{r.day}</td><td className="p-3 font-bold">{r.school_name}</td><td className="p-3">{r.district_name}</td>{metrics.map(([k])=><td key={k} className="p-3">{number(Number(r[k]))}</td>)}</tr>)}</tbody></table></div>:<p role="status" className="text-slate-600">لا توجد حصص منتهية مطابقة لهذه الفترة والتصفية.</p>}
  </>}
  <p className="text-xs text-slate-600 leading-relaxed">{note}</p>
 </section>;
}
