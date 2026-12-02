'use client';
import { useEffect, useState } from 'react';
import { apiFetch } from '@/lib/api';

type Platform = {
  school_id: string; name_ar: string; ministry_code: string; education_stage: string;
  status: string; platform_url: string | null; verification_status: string | null;
};
type Detail = { platform: Platform; studios: {stage: string; enabled: boolean}[]; libraryProvisioned: boolean };
const names: Record<string,string> = {primary:'المرحلة الأساسية (1–6)',middle:'المرحلة الإعدادية (7–9)',secondary:'المرحلة الثانوية (10–12)'};

function Workspace({detail}:{detail:Detail}) {
  return <div className="space-y-4">
    <p className="font-bold text-[#0B2D5B]">{detail.platform.name_ar} — {detail.platform.ministry_code}</p>
    <div className="grid md:grid-cols-3 gap-3">
      {detail.studios.map(s=><div key={s.stage} className="rounded-xl bg-slate-50 border p-4">
        <p className="font-bold text-[#0B2D5B]">{names[s.stage] || s.stage}</p>
        <p className="text-sm mt-2 text-slate-600">مساحة استوديو مهيأة؛ ربط غرف البث قيد التطوير.</p>
      </div>)}
    </div>
    <p className="rounded-xl bg-slate-50 border p-4">{detail.libraryProvisioned?'تم إنشاء مساحة المكتبة المدرسية؛ إدارة الكتب والملفات قيد التطوير.':'لم يتم تهيئة المكتبة.'}</p>
  </div>;
}

export function SchoolWorkspace() {
  const [detail,setDetail]=useState<Detail|null>(null);
  const [error,setError]=useState('');
  useEffect(()=>{let active=true;apiFetch<Detail>('/school-platforms/me').then(d=>{if(active)setDetail(d);}).catch(e=>{if(active)setError(e instanceof Error?e.message:'تعذر تحميل المنصة');});return()=>{active=false};},[]);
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
  async function refresh() {
    setLoading(true);setError('');
    try {setRows(await apiFetch<Platform[]>('/school-platforms'));}
    catch(e){setRows([]);setError(e instanceof Error?e.message:'تعذر تحميل سجل المنصات');}
    finally{setLoading(false);}
  }
  useEffect(()=>{void refresh();},[]);
  useEffect(()=>{
    setDetail(null);setMessage('');setUrl('');
    if(!selected)return;
    let active=true;
    apiFetch<Detail>('/school-platforms/'+encodeURIComponent(selected)).then(d=>{if(active){setDetail(d);setUrl(d.platform.platform_url||'');}}).catch(e=>{if(active)setMessage(e instanceof Error?e.message:'تعذر تحميل المنصة');});
    return()=>{active=false;};
  },[selected]);
  async function save(e:React.FormEvent) {
    e.preventDefault();if(!selected||busy||!detail)return;
    setBusy(true);setMessage('');
    try {
      const result=await apiFetch<{message_ar:string}>('/school-platforms/'+encodeURIComponent(selected)+'/external-link',{method:'POST',body:JSON.stringify({url})});
      setMessage(result.message_ar);
      setDetail(await apiFetch<Detail>('/school-platforms/'+encodeURIComponent(selected)));
      await refresh();
    } catch(e){setMessage(e instanceof Error?e.message:'تعذر التسجيل');}
    finally{setBusy(false);}
  }
  return <section className="teds-panel p-6 space-y-4">
    <div className="flex flex-wrap justify-between items-center gap-3"><h3 className="text-xl font-extrabold text-[#0B2D5B]">سجل المنصات المدرسية</h3><button type="button" onClick={refresh} disabled={loading||busy} className="teds-primary-button">تحديث السجل</button></div>
    <p className="text-sm text-slate-600">يتم إنشاء المساحات تلقائياً عند تسجيل مدرسة جديدة. اختر مدرسة لمراجعة مساحاتها أو تسجيل رابط منصة خارجية.</p>
    {error&&<p role="alert" className="text-red-700">{error}</p>}
    {loading?<p role="status">جارٍ تحميل المنصات...</p>:<p className="text-sm font-bold">المنصات في نطاق الصلاحية: {rows.length}</p>}
    <label className="block font-bold text-sm" htmlFor="platform-school">المدرسة</label>
    <select id="platform-school" value={selected} disabled={busy} onChange={e=>setSelected(e.target.value)} className="w-full border rounded-xl p-3">
      <option value="">اختر مدرسة</option>{rows.map(r=><option key={r.school_id} value={r.school_id}>{r.name_ar} — {r.ministry_code}</option>)}
    </select>
    {detail&&<><Workspace detail={detail}/><form onSubmit={save} className="space-y-3 border-t pt-4">
      <label htmlFor="external-platform-url" className="block font-bold">تسجيل رابط منصة مدرسية خارجية</label>
      <input id="external-platform-url" dir="ltr" type="url" required maxLength={500} value={url} onChange={e=>setUrl(e.target.value)} placeholder="https://school.example.edu" className="w-full border rounded-xl p-3"/>
      <p className="text-sm text-slate-600">حالة التحقق: {detail.platform.verification_status==='pending_review'?'بانتظار المراجعة':detail.platform.verification_status==='verified'?'تم التحقق':detail.platform.verification_status==='rejected'?'مرفوض':'لم يسجل رابط بعد'} — تسجيل الرابط لا يعني اتصال API أو مزامنة البيانات.</p>
      <button disabled={busy} className="teds-primary-button" type="submit">{busy?'جارٍ الحفظ...':'حفظ الرابط للمراجعة'}</button>
    </form></>}
    {message&&<p role="status" className="rounded-xl bg-slate-50 border p-3">{message}</p>}
  </section>;
}
