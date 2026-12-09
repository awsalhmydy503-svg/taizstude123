'use client';
import {useEffect,useRef,useState} from 'react';
import {apiFetch} from '@/lib/api';
import {useService} from '@/components/ServiceScreen';
type Case={id:string;school_id:string;school_name:string;district_name:string;title:string;cause:string;severity:string;learning_mode:string;response_plan:string;state:string;version:number;created_at:string;updated_at:string;activated_at:string|null;closed_at:string|null;closure_note:string|null};
type Data={cases:Case[];counts:{total:number;drafts:number;active:number;resolved:number;cancelled:number};schools:{id:string;name_ar:string;district_name:string}[];canApprove:boolean;scope:string;limit:number};
const causes:Record<string,string>={security:'ظروف أمنية',connectivity:'انقطاع الاتصال أو الكهرباء',closure:'إغلاق المدرسة',disaster:'كارثة أو ظرف طارئ',other:'أخرى'};
const severity:Record<string,string>={medium:'متوسطة',high:'مرتفعة',critical:'حرجة'};
const modes:Record<string,string>={synchronous:'التعليم المتزامن',asynchronous:'التعليم غير المتزامن',alternative:'الوسائل البديلة',community:'التعليم المجتمعي المرن',paused:'توقف مؤقت'};
const states:Record<string,string>={draft:'مسودة بانتظار الاعتماد',active:'استجابة مفعلة',resolved:'مغلقة',cancelled:'ملغاة'};
const field='w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm bg-white';
const fmt=(n:number)=>n.toLocaleString('ar-YE');
function time(v:string|null){return v?new Date(v).toLocaleString('ar-YE',{timeZone:'Asia/Aden'}):'—';}
export default function EmergencyResponse(){
 const service=useService(),[data,setData]=useState<Data|null>(null),[loading,setLoading]=useState(false),[busy,setBusy]=useState(false),[error,setError]=useState(''),[notice,setNotice]=useState('');
 const [school,setSchool]=useState(''),[title,setTitle]=useState(''),[cause,setCause]=useState('connectivity'),[level,setLevel]=useState('high'),[mode,setMode]=useState('asynchronous'),[plan,setPlan]=useState('');
 const [filter,setFilter]=useState(''),[selected,setSelected]=useState(''),[note,setNote]=useState('');
 const requestId=useRef(''),lock=useRef(false),revision=useRef(0);
 async function refresh(){
  const n=++revision.current;setLoading(true);setError('');setData(null);
  try{const d=await apiFetch<Data>('/emergency-cases',{cache:'no-store'});if(n!==revision.current)return;setData(d);setSchool(v=>d.schools.some(s=>s.id===v)?v:'');setSelected(v=>d.cases.some(c=>c.id===v)?v:'');}
  catch(e){if(n===revision.current)setError(e instanceof Error?e.message:'تعذر تحميل حالات الطوارئ');}
  finally{if(n===revision.current)setLoading(false);}
 }
 useEffect(()=>{if(service==='emergency-operations')void refresh();else{revision.current++;setData(null);setLoading(false);setSelected('');setNote('');}return()=>{revision.current++;};},[service]);
 async function create(e:React.FormEvent){
  e.preventDefault();if(lock.current||loading||!data?.schools.some(s=>s.id===school)||title.trim().length<3||plan.trim().length<10)return;
  if(!requestId.current)requestId.current=crypto.randomUUID();
  lock.current=true;setBusy(true);setNotice('');setError('');
  try{await apiFetch('/emergency-cases',{method:'POST',body:JSON.stringify({id:requestId.current,schoolId:school,title:title.trim(),cause,severity:level,learningMode:mode,responsePlan:plan.trim()})});requestId.current='';setTitle('');setPlan('');setNotice('تم تسجيل المسودة. يلزم اعتماد الإدارة المركزية لتفعيلها.');await refresh();}
  catch(e){const message=e instanceof Error?e.message:'تعذر تأكيد إنشاء الحالة';await refresh();setError(message+' — تحقق من السجل قبل إعادة المحاولة.');}
  finally{lock.current=false;setBusy(false);}
 }
 async function transition(c:Case,action:'activate'|'resolve'|'cancel'){
  if(lock.current||loading||!data?.canApprove||!data.cases.some(x=>x.id===c.id&&x.version===c.version))return;
  if(action!=='activate'&&note.trim().length<3)return;
  const label=action==='activate'?'اعتماد وتفعيل الاستجابة':action==='resolve'?'إغلاق الحالة وتوثيق النتيجة':'إلغاء المسودة';
  if(!window.confirm(label+' للمدرسة: '+c.school_name+'؟'))return;
  lock.current=true;setBusy(true);setNotice('');setError('');
  try{await apiFetch('/emergency-cases/'+encodeURIComponent(c.id)+'/transition',{method:'POST',body:JSON.stringify({version:c.version,action,note:action==='activate'?null:note.trim()})});setNote('');setNotice('تم '+label+'.');await refresh();}
  catch(e){const message=e instanceof Error?e.message:'تعذر تأكيد الإجراء';await refresh();setError(message+' — تحقق من حالة السجل قبل إعادة المحاولة.');}
  finally{lock.current=false;setBusy(false);}
 }
 const current=data?.cases.find(c=>c.id===selected),visible=data?.cases.filter(c=>!filter||c.state===filter)||[];
 return <section aria-label="إدارة حالات الطوارئ" className="space-y-4">
 <div className="teds-panel p-5 space-y-3"><div className="flex flex-wrap justify-between gap-3"><div><h3 className="text-2xl font-extrabold text-[#0B2D5B]">سجل حالات الطوارئ وخطط الاستجابة</h3><p className="text-sm text-slate-600">تسجيل ومراجعة واعتماد الاستجابة المدرسية وتوثيق الإغلاق. التفعيل يسجل القرار فقط ولا يغيّر الجدول أو البث أو الحضور تلقائيًا.</p></div><button type="button" className="teds-primary-button" disabled={busy||loading} onClick={()=>void refresh()}>تحديث الحالات</button></div>
 {loading&&<p role="status">جارٍ تحميل الحالات...</p>}{error&&<p role="alert" className="text-red-800 bg-red-50 rounded-xl p-3">{error}</p>}{notice&&<p role="status" className="text-emerald-800 bg-emerald-50 rounded-xl p-3">{notice}</p>}
 {data&&<><p className="text-xs text-slate-600">{data.scope==='district'?'المديرية المخولة — إعداد المسودات والمتابعة':'المحافظة — إعداد المسودات والاعتماد والإغلاق'}</p><div className="grid grid-cols-2 lg:grid-cols-4 gap-3">{([['المسودات',data.counts.drafts],['الحالات المفعلة',data.counts.active],['الحالات المغلقة',data.counts.resolved],['الحالات الملغاة',data.counts.cancelled]] as [string,number][]).map(([label,n])=><article key={label} className="teds-panel p-3 border-t-4 border-t-[#D4AF37]"><p className="text-sm">{label}</p><strong className="text-2xl text-[#0B2D5B]">{fmt(n)}</strong></article>)}</div></>}
 </div>
 {data&&<><form onSubmit={create} className="teds-panel p-5 space-y-3"><h4 className="font-extrabold text-xl">تسجيل حالة جديدة</h4><p className="text-xs text-slate-600">حالة واحدة مفتوحة لكل مدرسة. لا تدرج أسماء الطلبة أو تفاصيل أمنية حساسة في وصف الحالة.</p>
 <div className="grid md:grid-cols-2 gap-3"><label className="text-sm font-bold">المدرسة<select aria-label="المدرسة" className={field} required disabled={busy} value={school} onChange={e=>setSchool(e.target.value)}><option value="">اختر مدرسة نشطة</option>{data.schools.map(s=><option key={s.id} value={s.id}>{s.name_ar} — {s.district_name}</option>)}</select></label>
 <label className="text-sm font-bold">عنوان الحالة<input className={field} required minLength={3} maxLength={180} disabled={busy} value={title} onChange={e=>setTitle(e.target.value)}/></label>
 {([[ 'سبب الطوارئ',cause,setCause,causes],['درجة الخطورة',level,setLevel,severity],['نمط التعليم المقترح',mode,setMode,modes]] as [string,string,(v:string)=>void,Record<string,string>][]).map(([label,value,set,options])=><label key={label} className="text-sm font-bold">{label}<select className={field} value={value} disabled={busy} onChange={e=>set(e.target.value)}>{Object.entries(options).map(([k,v])=><option key={k} value={k}>{v}</option>)}</select></label>)}
 </div><label className="text-sm font-bold block">خطة الاستجابة<textarea className={field} rows={4} required minLength={10} maxLength={4000} disabled={busy} value={plan} onChange={e=>setPlan(e.target.value)} placeholder="الإجراء المقترح، المسؤولية، وسيلة التعليم البديلة، وآلية المتابعة"/></label><button type="submit" className="teds-primary-button" disabled={busy||loading||!school||title.trim().length<3||plan.trim().length<10}>{busy?'جارٍ التنفيذ...':'حفظ مسودة الاستجابة'}</button></form>
 <section className="teds-panel p-5 space-y-3"><h4 className="text-xl font-extrabold">سجل الحالات</h4><label className="block text-sm font-bold">تصفية الحالة<select className={field} value={filter} onChange={e=>setFilter(e.target.value)}><option value="">جميع الحالات</option>{Object.entries(states).map(([k,v])=><option key={k} value={k}>{v}</option>)}</select></label><p className="text-xs text-slate-600">يعرض السجل حتى {data.limit} حالة، مع أولوية للحالات المفتوحة. إجمالي الحالات في نطاق الحساب: {fmt(data.counts.total)}.</p>
 <div className="grid md:grid-cols-2 gap-3">{visible.map(c=><article key={c.id} className="border rounded-xl p-4 space-y-2"><p className="text-sm font-bold text-[#087568]">{states[c.state]} · {severity[c.severity]}</p><h5 className="font-extrabold break-words">{c.title}</h5><p className="text-sm">{c.school_name} — {c.district_name}</p><p className="text-xs">{modes[c.learning_mode]}</p><button className="teds-shortcut" type="button" onClick={()=>{setSelected(c.id);setNote('');}}>عرض الحالة والخطة</button></article>)}</div>{!visible.length&&<p>لا توجد حالات مطابقة في السجل.</p>}
 {current&&<article className="border border-[#D4AF37] rounded-xl p-4 space-y-3"><div className="flex justify-between gap-2"><h5 className="font-extrabold break-words">{current.title}</h5><button type="button" className="underline" onClick={()=>{setSelected('');setNote('');}}>إخفاء التفاصيل</button></div><p>{current.school_name} — {states[current.state]}</p><p>{causes[current.cause]} · {severity[current.severity]} · {modes[current.learning_mode]}</p><p className="whitespace-pre-wrap break-words">{current.response_plan}</p><div className="grid md:grid-cols-3 gap-2 text-xs"><p>التسجيل: {time(current.created_at)}</p><p>التفعيل: {time(current.activated_at)}</p><p>الإغلاق: {time(current.closed_at)}</p></div>{current.activated_at&&current.closed_at&&current.state==='resolved'&&<p className="text-sm">مدة الحالة بين التفعيل والإغلاق المسجل: {fmt(Math.max(0,Math.round((Date.parse(current.closed_at)-Date.parse(current.activated_at))/60000)))} دقيقة. لا تمثل قياسًا آليًا لعودة الخدمة.</p>}{current.closure_note&&<p className="whitespace-pre-wrap break-words">نتيجة الإغلاق: {current.closure_note}</p>}
 {data.canApprove&&['draft','active'].includes(current.state)&&<><label className="block text-sm font-bold">ملاحظة الإغلاق أو الإلغاء<textarea className={field} rows={3} maxLength={2000} value={note} disabled={busy} onChange={e=>setNote(e.target.value)}/></label><div className="flex flex-wrap gap-2">{current.state==='draft'?<><button type="button" className="teds-primary-button" disabled={busy} onClick={()=>void transition(current,'activate')}>اعتماد وتفعيل الاستجابة</button><button type="button" className="teds-shortcut" disabled={busy||note.trim().length<3} onClick={()=>void transition(current,'cancel')}>إلغاء المسودة</button></>:<button type="button" className="teds-primary-button" disabled={busy||note.trim().length<3} onClick={()=>void transition(current,'resolve')}>إغلاق الحالة وتوثيق النتيجة</button>}</div></>}</article>}
 </section></>}
 </section>;
}
