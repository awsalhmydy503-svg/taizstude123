'use client';
import { useEffect, useRef, useState } from 'react';
import { apiFetch } from '@/lib/api';

type Platform = {
  school_id: string; name_ar: string; ministry_code: string; education_stage: string;
  status: string; platform_url: string | null; verification_status: string | null;
};
type Detail = { platform: Platform; studios: {stage: string; enabled: boolean}[]; libraryProvisioned: boolean };
const names: Record<string,string> = {primary:'المرحلة الأساسية (1–6)',middle:'المرحلة الإعدادية (7–9)',secondary:'المرحلة الثانوية (10–12)'};

function validExternalUrl(raw:string){
 if(!raw.trim()||raw.length>500||/[\\?#]/.test(raw)||!/^https:\/\//i.test(raw.trim()))return false;
 try{
  const u=new URL(raw.trim());
  return u.protocol==='https:'&&!!u.hostname&&!u.username&&!u.password&&!u.search&&!u.hash&&!u.port&&!/\s/.test(raw.trim());
 }catch{return false;}
}
function Workspace({detail}:{detail:Detail}) {
  return <div className="space-y-4">
    <p className="font-bold text-[#0B2D5B]">{detail.platform.name_ar} — {detail.platform.ministry_code}</p>
    <div className="grid md:grid-cols-3 gap-3">
      {detail.studios.map(s=><div key={s.stage} className="rounded-xl bg-slate-50 border p-4">
        <p className="font-bold text-[#0B2D5B]">{names[s.stage] || s.stage}</p>
        <p className="text-sm mt-2 text-slate-600">مساحة استوديو مهيأة؛ ربط غرف البث قيد التطوير.</p>
      </div>)}
    </div>
    <p className="rounded-xl bg-slate-50 border p-4">{detail.libraryProvisioned?'تم إنشاء المكتبة المدرسية؛ إدارة الكتب متاحة في بوابة المدرسة.':'لم يتم تهيئة المكتبة.'}</p>
  </div>;
}

export function SchoolWorkspace() {
  const [detail,setDetail]=useState<Detail|null>(null);
  const [error,setError]=useState('');
  useEffect(()=>{let active=true;apiFetch<Detail>('/school-platforms/me',{cache:'no-store'}).then(d=>{if(active)setDetail(d);}).catch(e=>{if(active)setError(e instanceof Error?e.message:'تعذر تحميل المنصة');});return()=>{active=false};},[]);
  return <section className="teds-panel p-6 space-y-4"><h3 className="text-xl font-extrabold text-[#0B2D5B]">مساحات المدرسة الرقمية</h3>
    {error?<p role="alert" className="text-red-700">{error}</p>:detail?<Workspace detail={detail}/>:<p role="status">جارٍ تحميل مساحات المدرسة...</p>}
  </section>;
}

export default function PlatformRegistry() {
  const [rows,setRows]=useState<Platform[]>([]);
  const [selected,setSelected]=useState('');
  const [detail,setDetail]=useState<Detail|null>(null);
  const [url,setUrl]=useState('');
  const [message,setMessage]=useState('');
  const [error,setError]=useState('');
  const [busy,setBusy]=useState(false);
  const [loading,setLoading]=useState(true);
  const loadLock=useRef(false),saveLock=useRef(false),version=useRef(0),selection=useRef('');
  const [detailLoading,setDetailLoading]=useState(false),[detailError,setDetailError]=useState('');
  async function loadDetail(id:string,current:number){
    setDetail(null);setUrl('');setDetailError('');setDetailLoading(!!id);
    if(!id)return;
    try{
      const next=await apiFetch<Detail>('/school-platforms/'+encodeURIComponent(id),{cache:'no-store'});
      if(current!==version.current||selection.current!==id)return;
      if(next.platform.school_id!==id)throw new Error('المنصة المعادة لا تطابق المدرسة المحددة');
      setDetail(next);setUrl(next.platform.platform_url||'');
    }catch(e){if(current===version.current&&selection.current===id)setDetailError(e instanceof Error?e.message:'تعذر تحميل المنصة');}
    finally{if(current===version.current&&selection.current===id)setDetailLoading(false);}
  }
  async function refresh(){
    const current=++version.current;
    loadLock.current=true;setLoading(true);setError('');setRows([]);setDetail(null);setUrl('');setDetailError('');setDetailLoading(false);
    try{
      const next=await apiFetch<Platform[]>('/school-platforms',{cache:'no-store'});
      if(current!==version.current)return;
      setRows(next);
      const id=selection.current;
      if(id&&!next.some(r=>r.school_id===id)){selection.current='';setSelected('');setDetailError('المدرسة المحددة لم تعد ضمن نطاق السجل.');}
      else if(id)await loadDetail(id,current);
    }catch(e){if(current===version.current){selection.current='';setSelected('');setError(e instanceof Error?e.message:'تعذر تحميل سجل المنصات');}}
    finally{if(current===version.current){loadLock.current=false;setLoading(false);}}
  }
  useEffect(()=>{void refresh();return()=>{version.current++;loadLock.current=false;};},[]);
  function choose(id:string){
    if(loadLock.current||saveLock.current||(id&&!rows.some(r=>r.school_id===id)))return;
    selection.current=id;setSelected(id);setMessage('');void loadDetail(id,++version.current);
  }
  async function save(e:React.FormEvent){
    e.preventDefault();
    if(loadLock.current||saveLock.current||busy||detailLoading||!selected||selection.current!==selected||detail?.platform.school_id!==selected||!rows.some(r=>r.school_id===selected)||!validExternalUrl(url))return;
    if(!window.confirm('حفظ رابط منصة '+detail.platform.name_ar+' للمراجعة؟'))return;
    saveLock.current=true;setBusy(true);setMessage('');setDetailError('');
    try{
      const result=await apiFetch<{message_ar:string}>('/school-platforms/'+encodeURIComponent(selected)+'/external-link',{method:'POST',body:JSON.stringify({url:url.trim()})});
      setMessage(result.message_ar);
      await refresh();
    }catch(e){await refresh();setDetailError((e instanceof Error?e.message:'تعذر تأكيد الحفظ')+' — تحقق من الرابط المسجل قبل إعادة المحاولة.');}
    finally{saveLock.current=false;setBusy(false);}
  }
  return <section className="teds-panel p-6 space-y-4">
    <div className="flex flex-wrap justify-between items-center gap-3"><h3 className="text-xl font-extrabold text-[#0B2D5B]">سجل المنصات المدرسية</h3><button type="button" onClick={()=>{if(!loadLock.current&&!saveLock.current){setMessage('');void refresh();}}} disabled={loading||busy} className="teds-primary-button">تحديث السجل</button></div>
    <p className="text-sm text-slate-600">يتم إنشاء المساحات تلقائياً عند تسجيل مدرسة جديدة. اختر مدرسة لمراجعة مساحاتها أو تسجيل رابط منصة خارجية.</p>
    {error&&<p role="alert" className="text-red-700">{error}</p>}
    {loading?<p role="status">جارٍ تحميل المنصات...</p>:error?<p className="text-sm">العدد غير متاح.</p>:<p className="text-sm font-bold">المنصات في نطاق الصلاحية: {rows.length}</p>}
    <label className="block font-bold text-sm" htmlFor="platform-school">المدرسة</label>
    <select id="platform-school" value={selected} disabled={busy||loading} onChange={e=>choose(e.target.value)} className="w-full border rounded-xl p-3">
      <option value="">اختر مدرسة</option>{rows.map(r=><option key={r.school_id} value={r.school_id}>{r.name_ar} — {r.ministry_code}</option>)}
    </select>
    {detailLoading&&!loading&&<p role="status">جارٍ تحميل تفاصيل المدرسة...</p>}
    {detailError&&<p role="alert" className="text-red-700">{detailError}</p>}
    {detail&&detail.platform.school_id===selected&&!loading&&<><Workspace detail={detail}/><form onSubmit={save} className="space-y-3 border-t pt-4">
      <label htmlFor="external-platform-url" className="block font-bold">تسجيل رابط منصة مدرسية خارجية</label>
      <input id="external-platform-url" dir="ltr" type="url" required maxLength={500} value={url} disabled={busy||detailLoading} onChange={e=>setUrl(e.target.value)} placeholder="https://school.example.edu" className="w-full border rounded-xl p-3"/>
      <p className="text-sm text-slate-600">حالة التحقق: {detail.platform.verification_status==='pending_review'?'بانتظار المراجعة':detail.platform.verification_status==='verified'?'تم التحقق':detail.platform.verification_status==='rejected'?'مرفوض':'لم يسجل رابط بعد'} — تسجيل الرابط لا يعني اتصال API أو مزامنة البيانات.</p>
      {url&&!validExternalUrl(url)&&<p className="text-sm text-red-700">استخدم عنوان HTTPS دون اسم مستخدم أو كلمة مرور أو معاملات أو جزء مرجعي.</p>}
      <button disabled={busy||detailLoading||!validExternalUrl(url)} className="teds-primary-button" type="submit">{busy?'جارٍ الحفظ...':'حفظ الرابط للمراجعة'}</button>
    </form></>}
    {message&&<p role="status" className="rounded-xl bg-slate-50 border p-3">{message}</p>}
  </section>;
}
