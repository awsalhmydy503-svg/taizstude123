'use client';
import {useEffect,useRef,useState} from 'react';
import Link from 'next/link';
import MinisterialHeader from '@/components/MinisterialHeader';
import {apiFetch} from '@/lib/api';
const roles=[['student','الطالب','school'],['lecturer','المعلم','school'],['guardian','ولي الأمر','school'],['school_principal','مدير المدرسة','school'],['district_director','مدير المديرية','district'],['supervisor','الموجّه التربوي','district'],['governorate_admin','الإدارة العليا','office'],['central_ops','إدارة المنصة','office'],['exam_committee','لجنة الاختبارات','office'],['noc_soc_engineer','الدعم الفني','office']];
type District={id:string;nameAr:string;isActive?:boolean;active?:boolean};
type School={id:string;nameAr:string;districtId:string;status:string};
const field='w-full rounded-xl border p-3 bg-white text-sm';
const labels:Record<string,string>={pending:'قيد المراجعة',approved:'معتمد إدارياً — راجع الجهة لإصدار الحساب',returned_for_correction:'مطلوب تصحيح البيانات — راجع الجهة قبل تقديم طلب جديد',rejected:'لم يُعتمد الطلب'};
export default function RegisterPage(){
 const [districts,setDistricts]=useState<District[]>([]),[schools,setSchools]=useState<School[]>([]);
 const [loading,setLoading]=useState(true),[directoryError,setDirectoryError]=useState('');
 const [role,setRole]=useState(''),[district,setDistrict]=useState(''),[school,setSchool]=useState(''),[username,setUsername]=useState(''),[name,setName]=useState('');
 const [mode,setMode]=useState<'apply'|'track'>('apply'),[code,setCode]=useState(''),[issued,setIssued]=useState(''),[status,setStatus]=useState(''),[error,setError]=useState(''),[busy,setBusy]=useState(false);
 const lock=useRef(false);
 useEffect(()=>{let active=true;Promise.all([apiFetch<District[]>('/districts',{cache:'no-store'}),apiFetch<School[]>('/schools',{cache:'no-store'})]).then(([d,s])=>{if(active){setDistricts(d.filter(x=>x.isActive!==false&&x.active!==false));setSchools(s.filter(x=>x.status==='active'));}}).catch(()=>{if(active)setDirectoryError('تعذر تحميل دليل الجهات. أعد تحميل الصفحة.');}).finally(()=>{if(active)setLoading(false);});return()=>{active=false;};},[]);
 const type=roles.find(r=>r[0]===role)?.[2];
 async function submit(e:React.FormEvent){e.preventDefault();if(lock.current||!role||!district||(type==='school'&&!school)||!username.trim()||!name.trim())return;
 if(issued&&!window.confirm('هل حفظت رمز طلبك السابق؟'))return;
 lock.current=true;setBusy(true);setError('');setStatus('');setIssued('');
 try{const r=await apiFetch<{tracking_code:string;status:string}>('/account-registration/submit',{method:'POST',body:JSON.stringify({role,institutionId:type==='school'?school:district,username:username.trim(),fullNameAr:name.trim()})});setIssued(r.tracking_code);setCode(r.tracking_code);setStatus(r.status);setName('');setUsername('');}
 catch(e){setError((e instanceof Error?e.message:'تعذر تأكيد الطلب')+' — لا تكرر الإرسال قبل مراجعة الجهة إن شككت في وصوله.');}finally{lock.current=false;setBusy(false);}
 }
 async function track(e:React.FormEvent){e.preventDefault();if(lock.current||!/^[a-fA-F0-9]{64}$/.test(code.trim()))return;lock.current=true;setBusy(true);setError('');setStatus('');
 try{const r=await apiFetch<{request_status:string}>('/account-registration/track',{method:'POST',body:JSON.stringify({code:code.trim()})});setStatus(r.request_status);}catch(e){setError(e instanceof Error?e.message:'تعذر التحقق');}finally{lock.current=false;setBusy(false);}
 }
 return <div className="flex-1 flex flex-col"><MinisterialHeader/><main id="main-content" className="max-w-3xl w-full mx-auto p-4 md:py-8 space-y-4"><section className="teds-panel p-6 md:p-8 space-y-4"><span className="portal-section-kicker">الهوية الرقمية · انتساب المستخدمين</span><h2 className="text-2xl font-extrabold text-[#0B2D5B]">طلب حساب ومتابعة الاعتماد</h2><p className="text-sm text-slate-600">يُحال الطلب للجهة المختصة بحسب الصفة. الطلب ليس حساباً نشطاً ولا يغني عن الالتحاق المدرسي أو ربط ولي الأمر.</p><div className="flex gap-2 flex-wrap"><button type="button" disabled={busy} aria-pressed={mode==='apply'} onClick={()=>{setMode('apply');setError('');setStatus('');}} className="teds-view-control">طلب جديد</button><button type="button" disabled={busy} aria-pressed={mode==='track'} onClick={()=>{setMode('track');setError('');setStatus('');}} className="teds-view-control">متابعة الطلب</button><Link href="/activate" className="teds-view-control">تفعيل حساب معتمد</Link><Link href="/login?signin=1" className="teds-view-control">لدي حساب</Link></div>
 {error&&<p role="alert" className="bg-red-50 text-red-800 p-3 rounded-xl">{error}</p>}
 {mode==='apply'?<form className="space-y-3" onSubmit={submit}>{loading&&<p role="status">جارٍ تحميل الجهات...</p>}{directoryError&&<p role="alert">{directoryError}</p>}
 <label className="block text-sm font-bold">الصفة المطلوبة<select required disabled={busy} className={field} value={role} onChange={e=>{setRole(e.target.value);setDistrict('');setSchool('');}}><option value="">اختر الصفة</option>{roles.map(([v,l])=><option key={v} value={v}>{l}</option>)}</select></label>
 <label className="block text-sm font-bold">{type==='office'?'مديرية تابعة للمحافظة لتحديد المكتب':'المديرية'}<select required disabled={busy||loading||!role} className={field} value={district} onChange={e=>{setDistrict(e.target.value);setSchool('');}}><option value="">اختر المديرية</option>{districts.map(d=><option key={d.id} value={d.id}>{d.nameAr}</option>)}</select></label>
 {type==='school'&&<label className="block text-sm font-bold">المدرسة<select required disabled={busy||!district} className={field} value={school} onChange={e=>setSchool(e.target.value)}><option value="">اختر المدرسة</option>{schools.filter(s=>s.districtId===district).map(s=><option key={s.id} value={s.id}>{s.nameAr}</option>)}</select></label>}
 <label className="block text-sm font-bold">الاسم الكامل كما في السجل الرسمي<input required disabled={busy} className={field} maxLength={250} value={name} onChange={e=>setName(e.target.value)}/></label>
 <label className="block text-sm font-bold">اسم المستخدم المرجعي الذي حددته لك الإدارة<input required disabled={busy} className={field} maxLength={100} autoComplete="off" value={username} onChange={e=>setUsername(e.target.value)}/></label>
 <p className="text-xs text-slate-600">لا ترسل كلمة مرور أو رقم هوية أو وثائق شخصية. تحقق من اسم المستخدم لدى الجهة المعنية.</p>
 <button className="teds-primary-button" disabled={busy||loading||!!directoryError||!role||!district||(type==='school'&&!school)}>إرسال طلب الحساب</button></form>:<form onSubmit={track} className="space-y-3"><label className="block text-sm font-bold">رمز المتابعة الخاص<input required type="password" dir="ltr" autoComplete="off" className={field} value={code} maxLength={64} onChange={e=>setCode(e.target.value)} disabled={busy}/></label><button disabled={busy||!/^[a-fA-F0-9]{64}$/.test(code.trim())} className="teds-primary-button">عرض الحالة</button></form>}
 {status&&<div role="status" className="border rounded-xl p-3"><strong>{labels[status]||'حالة غير معروفة'}</strong></div>}
 {issued&&<div className="border rounded-xl p-4 space-y-2"><p className="font-bold">احتفظ بهذا الرمز سراً؛ لا يمكن استعادته من هذه الشاشة بعد مغادرتها.</p><input readOnly value={issued} dir="ltr" className={field} aria-label="رمز المتابعة الصادر" onFocus={e=>e.target.select()}/><button type="button" className="teds-view-control" onClick={()=>{setMode('track');setCode(issued);}}>متابعة هذا الطلب</button></div>}
 <p className="text-xs text-slate-600">تُراجع الحالة برمز المتابعة. يتاح تفعيل حساب الطالب وولي الأمر بعد إصدار رمز خاص من المدرسة؛ لا توجد رسائل SMS.</p></section></main></div>;
}
