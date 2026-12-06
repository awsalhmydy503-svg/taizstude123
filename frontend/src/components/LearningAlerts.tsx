'use client';
import {useEffect,useId,useRef,useState} from 'react';
import Link from 'next/link';
import {apiFetch} from '@/lib/api';
type Alert={kind:string;event_id:string;title:string;event_at:string;target:string};
const labels:Record<string,string>={lesson:'الحصص',homework:'الواجبات',exam:'الاختبارات',grade:'التصحيح',result:'النتائج',review:'مهام المراجعة'};
export default function LearningAlerts({role}:{role:string}){
 const supported=['student','lecturer','guardian','school_principal'].includes(role);
 const panelId=useId(),trigger=useRef<HTMLButtonElement>(null);
 const [open,setOpen]=useState(false),[items,setItems]=useState<Alert[]|null>(null),[err,setErr]=useState(''),[loading,setLoading]=useState(false),[filter,setFilter]=useState('all');
 useEffect(()=>{if(!supported||!open)return;let alive=true;let pending=false;
  const refresh=async()=>{if(pending)return;pending=true;setLoading(true);try{const data=await apiFetch<Alert[]>('/learning-alerts',{cache:'no-store'});if(alive){setItems(data);setErr('');}}catch(e){if(alive){setItems(null);setErr(e instanceof Error?e.message:'تعذر تحميل التنبيهات');}}finally{pending=false;if(alive)setLoading(false);}};
  void refresh();const timer=window.setInterval(refresh,60000);
  return()=>{alive=false;window.clearInterval(timer);};
 },[supported,open]);
 useEffect(()=>{if(!open)return;const close=(e:KeyboardEvent)=>{if(e.key==='Escape'){setOpen(false);trigger.current?.focus();}};window.addEventListener('keydown',close);return()=>window.removeEventListener('keydown',close);},[open]);
 if(!supported)return null;
 const visible=(items||[]).filter(a=>filter==='all'||a.kind===filter);
 return <div className="relative">
 <button ref={trigger} type="button" aria-expanded={open} aria-controls={panelId} onClick={()=>setOpen(v=>!v)} className="teds-alert-trigger"><svg aria-hidden="true" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round"><path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4"/></svg>التنبيهات</button>
 {open&&<section id={panelId} aria-label="مركز التنبيهات" className="teds-alert-panel fixed inset-x-3 top-24 md:absolute md:inset-x-auto md:left-0 md:top-full md:w-96 mt-2 bg-white text-slate-800 rounded-xl border shadow-xl p-4 space-y-3 max-h-[70vh] overflow-y-auto z-[60]">
 <div className="flex justify-between items-center"><h3 className="font-extrabold text-[#0B2D5B] text-base">مركز التنبيهات التعليمية</h3><button type="button" onClick={()=>{setOpen(false);trigger.current?.focus();}} className="teds-view-control">إغلاق</button></div>
 <p className="text-xs font-normal text-slate-600">مواعيد الأيام السبعة القادمة والتحديثات الأخيرة والمهام المعلقة. تحديث دوري عند فتح القائمة، وليست رسائل دفع إلى الهاتف.</p>
 <label className="block">النوع<select className="block w-full border rounded-lg p-2 mt-1" value={filter} onChange={e=>setFilter(e.target.value)}><option value="all">جميع التنبيهات</option>{Object.entries(labels).map(([v,l])=><option key={v} value={v}>{l}{items?` (${items.filter(a=>a.kind===v).length})`:``}</option>)}</select></label>
 {loading&&!items&&<p>جارٍ التحميل...</p>}{err&&<p role="alert" className="text-red-800">{err}</p>}{items&&<><p className="font-normal">{visible.length} تنبيه معروض</p>{visible.map(a=><Link key={a.kind+':'+a.event_id} href={a.target} onClick={()=>setOpen(false)} className="teds-alert-item block border rounded-lg p-3 hover:bg-slate-50"><span className="text-xs text-[#087568]">{labels[a.kind]||a.kind}</span><strong className="block text-sm text-[#0B2D5B] break-words">{a.title}</strong><span className="text-xs font-normal text-slate-600">{new Date(a.event_at).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})}</span></Link>)}{!visible.length&&<p className="font-normal">لا توجد تنبيهات مطابقة.</p>}</>}
 </section>}</div>;
}
