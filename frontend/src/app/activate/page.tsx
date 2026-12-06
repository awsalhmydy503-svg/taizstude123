'use client';
import {useRef,useState} from 'react';
import Link from 'next/link';
import MinisterialHeader from '@/components/MinisterialHeader';
import {apiFetch} from '@/lib/api';
const field='block w-full border rounded-xl p-3 bg-white';
export default function ActivatePage(){
 const [tracking,setTracking]=useState(''),[activation,setActivation]=useState(''),[password,setPassword]=useState(''),[confirm,setConfirm]=useState(''),[busy,setBusy]=useState(false),[error,setError]=useState(''),[done,setDone]=useState(false);
 const lock=useRef(false);
 const valid=/^[a-fA-F0-9]{64}$/.test(tracking.trim())&&/^[a-fA-F0-9]{64}$/.test(activation.trim())&&password.length>=12&&new TextEncoder().encode(password).length<=72&&password===confirm;
 async function submit(e:React.FormEvent){e.preventDefault();if(lock.current||!valid)return;lock.current=true;setBusy(true);setError('');
 try{await apiFetch('/account-activation/redeem',{method:'POST',body:JSON.stringify({trackingCode:tracking.trim(),activationCode:activation.trim(),password})});setDone(true);setTracking('');setActivation('');setPassword('');setConfirm('');}
 catch(e){setError(e instanceof Error?e.message:'تعذر تأكيد التفعيل؛ راجع المدرسة قبل إعادة المحاولة');}finally{lock.current=false;setBusy(false);}
 }
 return <div className="flex flex-col flex-1"><MinisterialHeader/><main id="main-content" className="max-w-2xl w-full mx-auto p-4 md:py-8"><section className="teds-panel p-6 md:p-8 space-y-4"><span className="portal-section-kicker">الهوية الرقمية · التفعيل الآمن</span><h2 className="text-2xl font-extrabold text-[#0B2D5B]">تفعيل الحساب المدرسي</h2><p className="text-sm text-slate-600">خاص بالطلاب وأولياء الأمور الذين صدرت لهم دعوة من إدارة المدرسة. الرمز صالح لمدة 24 ساعة، ويستخدم مرة واحدة مع رمز متابعة الطلب.</p>
 {error&&<p role="alert" className="bg-red-50 text-red-800 p-3 rounded-xl">{error}</p>}
 {done?<div className="space-y-3"><p role="status" className="bg-emerald-50 text-emerald-800 p-3 rounded-xl">تم تفعيل حسابك بنجاح. استخدم اسم المستخدم المرجعي وكلمة المرور التي اخترتها.</p><Link href="/login?signin=1" className="teds-primary-button">تسجيل الدخول</Link></div>:<form className="space-y-3" onSubmit={submit}>
 <label className="block text-sm font-bold">رمز متابعة الطلب<input className={field} type="password" dir="ltr" required autoComplete="off" maxLength={64} value={tracking} disabled={busy} onChange={e=>setTracking(e.target.value)}/></label>
 <label className="block text-sm font-bold">رمز التفعيل من المدرسة<input className={field} type="password" dir="ltr" required autoComplete="off" maxLength={64} value={activation} disabled={busy} onChange={e=>setActivation(e.target.value)}/></label>
 <label className="block text-sm font-bold">كلمة مرور جديدة<input className={field} type="password" required autoComplete="new-password" minLength={12} maxLength={72} value={password} disabled={busy} onChange={e=>setPassword(e.target.value)}/></label>
 <label className="block text-sm font-bold">تأكيد كلمة المرور<input className={field} type="password" required autoComplete="new-password" maxLength={72} value={confirm} disabled={busy} onChange={e=>setConfirm(e.target.value)}/></label>
 <p className="text-xs text-slate-600">اختر كلمة مرور قوية لا تقل عن 12 حرفاً ولا تتجاوز 72 بايت، ولا تشارك الرموز أو كلمة المرور مع أي شخص.</p>
 <button className="teds-gold-button" disabled={busy||!valid}>{busy?'جارٍ التفعيل...':'تفعيل الحساب'}</button><Link href="/register" className="teds-view-control">متابعة الطلب</Link></form>}</section></main></div>;
}
